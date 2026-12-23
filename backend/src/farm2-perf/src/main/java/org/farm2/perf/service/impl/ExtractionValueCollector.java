package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.perf.constant.PerfAggrEnum;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfValueType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F7-S4：7 型数据提取的<b>无落库收集器</b>，从 {@link ExtractionResolver} 抽出，
 * 与"写到哪张表"彻底解耦——环评组写 perf_score 系统票、共评组写 perf_shared_score 共填行，
 * 两类写入器共用本组件的同一份取数口径（主体解析/机构上溯/区间取行/聚合折叠/零行三策）。
 *
 * <p>纯读组件：只依赖注册行/池行 DAO 与组织服务，不注入任何写 DAO，不触发事务写。
 * skip 仍保持单元级原子语义：任一值槽零行且策略=skip，整个单元标记 skipped（收集期不触库，
 * 撤票/台账由各写入器按自己的落点处理）。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class ExtractionValueCollector {

    private final PerfDataRegisterDao registerDao;
    private final PerfDataValueDao dataValueDao;
    private final LocalOrgServiceInter localOrgService;

    public ExtractionValueCollector(PerfDataRegisterDao registerDao,
                                    PerfDataValueDao dataValueDao,
                                    LocalOrgServiceInter localOrgService) {
        this.registerDao = registerDao;
        this.dataValueDao = dataValueDao;
        this.localOrgService = localOrgService;
    }

    /** 单槽折叠值与来源池行（defval 时 srcIds 为空列表） */
    public record SlotValue(Object value, List<String> srcIds) {
    }

    /** 单个挂接的收集结局 */
    public sealed interface GitemOutcome permits Collected, Blocked {
        Scheme.Gitem gitem();
    }

    /** 正常产出：gitem →（valuekey → 折叠值），至少含一个槽 */
    public record Collected(Scheme.Gitem gitem, Map<String, SlotValue> slots) implements GitemOutcome {
    }

    /** 拦住：零行 block 导致整挂接不出值；managedSlots=EVALREF 接管的全部槽，供写入器只撤系统槽 */
    public record Blocked(Scheme.Gitem gitem, Set<String> managedSlots) implements GitemOutcome {
    }

    /**
     * 单元收集结果。
     *
     * @param skipped   整单元 skip（零行+skip 策略），此时 outcomes 为空、skipFails 非空
     * @param outcomes  按 EVALREF gitem 顺序的挂接结局（快照缺失挂接静默跳过、不出现）
     * @param skipFails 仅 skipped 时非空，构造未持久化的 FAILTYPE=7 台账
     */
    public record CollectedUnit(String unitId, boolean skipped, List<PerfResolveFail> skipFails,
                                List<GitemOutcome> outcomes) {
    }

    /** 单 sheet×单 7 型单元取数（方案快照取自周期 CONFJSON，保证本场考核口径冻结） */
    public CollectedUnit collect(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit, Scheme scheme) {
        PerfExtractConfig config = PerfEvalRefUtils.parseExtract(unit.getEvalref());
        List<GitemOutcome> outcomes = new ArrayList<>();
        List<PerfResolveFail> skipFails = new ArrayList<>();
        String now = org.farm2.tools.time.FarmTimeTool.getTimeDate14();

        for (String gitemId : config.gitemIds()) {
            Scheme.Gitem gitem = scheme.gitemById == null ? null : scheme.gitemById.get(gitemId);
            if (gitem == null) {
                //快照完整性问题不炸整表：该挂接本轮不出值（看板按预期−实际差异现算缺采），
                //无 indkey 无法精准撤值，留 warn 等快照修复后的下轮刷新收口
                log.warn("F6 取数遇到快照缺失挂接 gitemId={}，本轮跳过该挂接（看板将显缺采）", gitemId);
                continue;
            }
            Map<String, SlotValue> slotValues = new LinkedHashMap<>();
            Set<String> managedSlots = new LinkedHashSet<>();
            boolean gitemBlocked = false;

            for (Map.Entry<String, PerfExtractConfig.ValueConf> e : config.valuesOf(gitemId).entrySet()) {
                String valuekey = e.getKey();
                managedSlots.add(valuekey);
                PerfExtractConfig.ValueConf vc = e.getValue();
                List<PerfDataRegister> registers =
                        registerDao.listEnabledByIndAndValue(gitem.getIndid(), valuekey);
                List<PerfDataValue> rows = collectRows(registers, sheet, cycle);

                if (rows.isEmpty()) {
                    switch (vc.missing()) {
                        case SKIP -> {
                            //单元级跳过：整单元不产出任何值。收集期零触库，直接返回保证 skip 原子语义，
                            //撤票/跳过台账由写入器按落点处理
                            skipFails.add(buildSkipFail(cycle, sheet, unit, gitem, valuekey, now));
                            return new CollectedUnit(unit.getId(), true, skipFails, List.of());
                        }
                        case DEFVAL -> slotValues.put(valuekey,
                                new SlotValue(parseDefval(vc.defval(), registers, gitem, valuekey), List.of()));
                        case BLOCK -> //整挂接不出值，看板按预期−实际差异现算缺采，补推后下轮刷新自动出分
                                gitemBlocked = true;
                    }
                    continue;
                }

                //同坐标多主体注册行共享同值定义快照，取首行快照做折叠依据
                PerfDataRegister snapshot = registers.get(0);
                PerfPoolAggregator.Fold fold =
                        PerfPoolAggregator.fold(rows, snapshot, PerfAggrEnum.parse(vc.aggr()));
                if (fold.degraded()) {
                    log.info("F6 取数截尾降级 sheet={} unit={} gitem={} value={} note={}",
                            sheet.getId(), unit.getId(), gitemId, valuekey, fold.note());
                }
                slotValues.put(valuekey, new SlotValue(fold.value(), fold.srcIds()));
            }

            if (gitemBlocked || slotValues.isEmpty()) {
                //block=整挂接不出值；空槽不产生结局行（defval 至少有值，空只可能来自全 block）
                outcomes.add(new Blocked(gitem, managedSlots));
            } else {
                outcomes.add(new Collected(gitem, slotValues));
            }
        }
        return new CollectedUnit(unit.getId(), false, List.of(), outcomes);
    }

    /*--------------------------------- 主体解析与区间取行 ---------------------------------*/

    /** 合并同坐标全部启用注册行的池行（每行按自身 SUBJECTTYPE 解析主体） */
    private List<PerfDataValue> collectRows(List<PerfDataRegister> registers, PerfSheet sheet, PerfCycle cycle) {
        List<PerfDataValue> all = new ArrayList<>();
        for (PerfDataRegister reg : registers) {
            all.addAll(rowsForRegister(reg, sheet, cycle));
        }
        return all;
    }

    private List<PerfDataValue> rowsForRegister(PerfDataRegister reg, PerfSheet sheet, PerfCycle cycle) {
        String subjectType = reg.getSubjecttype();
        if (PerfDataSubjectEnum.PERSON.getCode().equals(subjectType)) {
            return dataValueDao.listForExtract(reg.getId(), sheet.getObjkey(),
                    cycle.getBegindate(), cycle.getEnddate());
        }
        if (PerfDataSubjectEnum.COMPANY.getCode().equals(subjectType)) {
            return dataValueDao.listForExtract(reg.getId(), PerfDataConstants.COMPANY_SUBJECTKEY,
                    cycle.getBegindate(), cycle.getEnddate());
        }
        if (PerfDataSubjectEnum.ORG.getCode().equals(subjectType)) {
            return orgRows(reg, sheet, cycle);
        }
        log.warn("F6 取数遇到非法主体类型注册行 registerId={} subjectType={}", reg.getId(), subjectType);
        return List.of();
    }

    /**
     * 机构上溯：getOrgPath 按 treecode 切段查回（顺序不保证），本地按 treecode 长度降序
     * 得到"本级→根"链，逐级查池，首个有数据机构的周期区间全部行即折叠输入。
     * 链断（机构已删/无 treecode）返回空集，交空值三策结构化处置，不抛 500。
     */
    private List<PerfDataValue> orgRows(PerfDataRegister reg, PerfSheet sheet, PerfCycle cycle) {
        if (sheet.getOrgid() == null || sheet.getOrgid().isBlank()) {
            return List.of();
        }
        List<LocalOrg> path = localOrgService.getOrgPath(sheet.getOrgid());
        if (path == null || path.isEmpty()) {
            return List.of();
        }
        List<LocalOrg> selfToRoot = path.stream()
                .sorted(Comparator.comparingInt((LocalOrg o) ->
                        o.getTreecode() == null ? 0 : o.getTreecode().length()).reversed())
                .toList();
        for (LocalOrg org : selfToRoot) {
            List<PerfDataValue> rows = dataValueDao.listForExtract(reg.getId(), org.getId(),
                    cycle.getBegindate(), cycle.getEnddate());
            if (!rows.isEmpty()) {
                return rows;
            }
        }
        return List.of();
    }

    /*--------------------------------- 台账与默认值 ---------------------------------*/

    private PerfResolveFail buildSkipFail(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit,
                                          Scheme.Gitem gitem, String valuekey, String now) {
        PerfResolveFail f = new PerfResolveFail();
        f.setState("1");
        f.setCycleid(cycle.getId());
        f.setSheetid(sheet.getId());
        f.setGroupid(unit.getGroupId());
        f.setUnitid(unit.getId());
        f.setEvaltype(unit.getEvaltype());
        f.setFailtype("7");
        f.setReason("数据提取零行且空值策略=跳过：指标 " + gitem.getIndkey() + " 值 " + valuekey);
        f.setFailsafe(unit.getFailsafe());
        f.setFstate("3");
        f.setHandlerkey(PerfEtaskReconcileService.SYSTEM_HANDLER);
        f.setHandletime(now);
        return f;
    }

    /** defval 同型解析：数字→BigDecimal（精度/区间保存期已校），选项/其他→字符串 */
    private Object parseDefval(String defval, List<PerfDataRegister> registers,
                               Scheme.Gitem gitem, String valuekey) {
        String valueType = registers.isEmpty() ? valueTypeOf(gitem, valuekey) : registers.get(0).getValuetype();
        if (valueType == null) {
            //注册行全停用/删除且快照值定义也缺失：显式失败，禁止把数字默认值静默落成 JSON 字符串
            throw new IllegalStateException("默认值类型推断失败：指标 " + gitem.getIndkey()
                    + " 的值 " + valuekey + " 无启用注册行且方案快照缺值定义");
        }
        if (PerfValueType.isNumber(valueType)) {
            return new BigDecimal(defval);
        }
        return defval;
    }

    private String valueTypeOf(Scheme.Gitem gitem, String valuekey) {
        if (gitem.getValues() == null) {
            return null;
        }
        return gitem.getValues().stream()
                .filter(v -> valuekey.equals(v.getValuekey()))
                .map(Scheme.ValueDef::getValuetype).findFirst().orElse(null);
    }
}
