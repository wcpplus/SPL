package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.dao.PerfScoreDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F6-4 取数器（环评组 2 型落点）：7 型数据提取单元运行期写 perf_score 系统票的写入器。
 *
 * <p>F7-S4 重构：取数口径（主体解析/区间取行/折叠/零行三策）全部下沉到无落库依赖的
 * {@link ExtractionValueCollector}，本类只负责把收集结果落到 perf_score（RATERKEY='NONE' 系统票，
 * 插入即 SUBMITTED=1、FROZEN=0、uk 幂等），共评组落点由 {@code SharedExtractionWriter} 承担，
 * 两个写入器共用同一 collector 保证口径一致。
 *
 * <p>零行按值级 missing 三策收口（collector 产出结局）：block 整票不写并物理撤同指标旧系统票
 * （看板缺采，补推后下轮刷新）、defval 写默认值票（SRCIDS 空）、skip 登记 FAILTYPE=7 终态台账
 * 且整单元跳过、同单元历史系统票整组物理撤。
 *
 * <p>本组件只负责取数与写票/撤票；afterCommit 重算、台账批量落库、状态推进由调用方
 * （开窗服务/异步刷新 bean）按各自事务边界编排。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class ExtractionResolver {

    private static final String STATIC_DYN = "NONE";

    private final PerfScoreDao scoreDao;
    /**
     * 收集器内部自建实例（与 Spring 容器中的 collector bean 同构、无状态）。
     * 保留四参构造器签名使 F6 既有测试零改动；生产侧 SharedExtractionWriter 注入容器 collector。
     */
    private final ExtractionValueCollector collector;

    public ExtractionResolver(PerfDataRegisterDao registerDao,
                              PerfDataValueDao dataValueDao,
                              PerfScoreDao scoreDao,
                              LocalOrgServiceInter localOrgService) {
        this.scoreDao = scoreDao;
        this.collector = new ExtractionValueCollector(registerDao, dataValueDao, localOrgService);
    }

    /**
     * 取数结果。tickets 已 upsert 落库；skipFails 仅构造未持久化（FAILTYPE=7、FSTATE=3），
     * 由调用方并入自己的台账批次；skipped=true 表示整单元跳过不产出任何票；
     * retracted=本轮物理撤掉的旧系统票行数（block/skip 结局必须清走陈旧票，>0 时调用方须重算）。
     * F6-5 看板四态改为查看板时按"预期指标−实际系统票"现算，不持久化运行时缺采清单，
     * 故无 blocked 字段（N1 挂账核销：原 blocked 返回值全仓无消费方，已删）。
     */
    public record ExtractResult(String unitId, List<PerfScore> tickets, List<PerfResolveFail> skipFails,
                                boolean skipped, int retracted) {
    }

    /** 单 sheet×单 7 型单元取数（方案快照取自周期 CONFJSON，保证本场考核口径冻结） */
    public ExtractResult resolve(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit, Scheme scheme) {
        ExtractionValueCollector.CollectedUnit collected = collector.collect(cycle, sheet, unit, scheme);
        String now = FarmTimeTool.getTimeDate14();

        //SKIP 单元级原子：整单元不产出，同单元历史系统票整组物理撤（定格票 SQL 层自动豁免）
        if (collected.skipped()) {
            int removed = scoreDao.retractSystemTicketsByUnit(sheet.getId(), unit.getId());
            if (removed > 0) {
                log.info("F6 取数 SKIP 撤票 sheet={} unit={} 撤掉旧系统票 {} 行",
                        sheet.getId(), unit.getId(), removed);
            }
            return new ExtractResult(unit.getId(), List.of(), collected.skipFails(), true, removed);
        }

        List<PerfScore> tickets = new ArrayList<>();
        int retracted = 0;
        for (ExtractionValueCollector.GitemOutcome outcome : collected.outcomes()) {
            if (outcome instanceof ExtractionValueCollector.Blocked blocked) {
                //block=该挂接不出票；此前可能已生成过系统票（数据作废/注册行停用致零行），
                //不主动撤就会赖在 PERF_SCORE 照常算分；定格票由 SQL 的 FROZEN='0' 谓词豁免
                int removed = scoreDao.retractSystemTicket(
                        sheet.getId(), unit.getId(), blocked.gitem().getIndkey());
                if (removed > 0) {
                    log.info("F6 取数 BLOCK 撤票 sheet={} unit={} indkey={} 撤掉旧系统票 {} 行",
                            sheet.getId(), unit.getId(), blocked.gitem().getIndkey(), removed);
                    retracted += removed;
                }
                continue;
            }
            ExtractionValueCollector.Collected ok = (ExtractionValueCollector.Collected) outcome;
            Map<String, Object> valuesJson = new LinkedHashMap<>();
            Set<String> srcIds = new LinkedHashSet<>();
            ok.slots().forEach((vk, sv) -> {
                valuesJson.put(vk, sv.value());
                srcIds.addAll(sv.srcIds());
            });
            //全量扫描结局统一落票（重取走 uk 幂等覆盖）
            tickets.add(upsertSystemTicket(cycle, sheet, unit, ok.gitem(), valuesJson, srcIds, now));
        }
        return new ExtractResult(unit.getId(), tickets, List.of(), false, retracted);
    }

    /*--------------------------------- 系统票落库 ---------------------------------*/

    private PerfScore upsertSystemTicket(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit,
                                         Scheme.Gitem gitem, Map<String, Object> valuesJson,
                                         Set<String> srcIds, String now) {
        PerfScore score = new PerfScore();
        score.setId(FarmUUID.getUUID32());
        score.setCtime(now);
        score.setEtime(now);
        score.setCuserkey(PerfProcessConstants.SYSTEM_LOGIN);
        score.setEuserkey(PerfProcessConstants.SYSTEM_LOGIN);
        score.setCusername(PerfProcessConstants.SYSTEM_NAME);
        score.setEusername(PerfProcessConstants.SYSTEM_NAME);
        score.setState("1");
        score.setCycleid(cycle.getId());
        score.setSheetid(sheet.getId());
        score.setGroupid(unit.getGroupId());
        score.setUnitid(unit.getId());
        score.setIndkey(gitem.getIndkey());
        score.setRaterkey(PerfDataConstants.NONE);
        score.setDynid(STATIC_DYN);
        score.setValuesjson(JSON.toJSONString(valuesJson));
        score.setSubmitted("1");
        score.setFrozen("0");
        score.setSrcids(org.farm2.perf.constant.PerfSharedSource.joinSrcIds(srcIds));
        scoreDao.upsertSystemRow(score);
        return score;
    }
}
