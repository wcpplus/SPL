package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfRrunDao;
import org.farm2.perf.dao.PerfRuleHistoryMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRrun;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.rrun.PerfRuleRunPage;
import org.farm2.perf.dto.rrun.PerfRuleRunView;
import org.farm2.perf.utils.PerfRuleHistoryEvaluator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 结果规则求值与执行记录（P5-R4b，详设 §8.2）。
 *
 * <p>两个职责：①{@link #generateForCycle} 在发布事务内（不加自有事务，加入发布方事务）按冻结规则
 * 逐人翻同项目已发布历史、求值命中并落 perf_rrun（RSTATE=0 待发射，R4c 才派发）；
 * ②{@link #queryRuns} 执行记录分页（JOIN 考核表/周期表取名，白名单 DTO）。
 *
 * <p>历史取数走项目级单查询（{@link PerfRuleHistoryMapper}），内存按 OBJKEY 分组、按周期骨架重建
 * 每人时序，规避 N+1；求值本身是无 IO 纯函数 {@link PerfRuleHistoryEvaluator}，边界由黄金单测覆盖。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfRuleRunService {

    /** 正常表（EXEMPTTYPE=0）发布后的有效参与表态：7 已发布/8 点评面谈跟踪完成 */
    private static final Set<String> NORMAL_PARTICIPANT_SSTATES = Set.of("7", "8");
    /** 特殊处理表（EXEMPTTYPE≠0）的有效参与表态恒为 9 */
    private static final String EXEMPT_PARTICIPANT_SSTATE = "9";

    private final PerfRuleHistoryMapper historyMapper;
    private final PerfRrunDao rrunDao;
    private final PerfSheetDao sheetDao;
    private final ConfSnapshotParser snapshotParser;

    public PerfRuleRunService(PerfRuleHistoryMapper historyMapper, PerfRrunDao rrunDao,
                              PerfSheetDao sheetDao, ConfSnapshotParser snapshotParser) {
        this.historyMapper = historyMapper;
        this.rrunDao = rrunDao;
        this.sheetDao = sheetDao;
        this.snapshotParser = snapshotParser;
    }

    /**
     * 发布同事务生成执行记录。返实际新建条数（重复发布重入幂等，已存在的 EXECKEY 跳过）。
     * 无规则/不定档项目/无考核表均合法返 0，不阻断发布。
     */
    public int generateForCycle(PerfCycle cycle) {
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        List<ConfSnapshot.ResultRule> rules = snapshot.getRrules();
        if (rules == null || rules.isEmpty()) {
            return 0;
        }
        //不定档项目配置期已拒配规则，此处防御性跳过（规则 GRADE 无从比对）
        if (snapshot.getProject() != null && snapshot.getProject().isNoGrade()) {
            log.info("R4b 不定档项目跳过结果规则求值 cycleId={}", cycle.getId());
            return 0;
        }
        List<PerfSheet> sheets = sheetDao.listByCycle(cycle.getId());
        if (sheets == null || sheets.isEmpty()) {
            return 0;
        }

        //项目级单查询：同项目全部已发布且更早的周期骨架 + 全员有效参与行（空档周期参与列为 NULL）
        List<Map<String, Object>> historyRows = historyMapper.listHistoryRows(
                cycle.getProjectid(), cycle.getEnddate(), cycle.getPublishtime(), cycle.getId());
        //骨架保序去重（LinkedHashMap 保 SQL 时序），参与行按 objkey→cycleId 二级分组
        LinkedHashMap<String, Map<String, Object>> skeleton = new LinkedHashMap<>();
        Map<String, Map<String, Map<String, Object>>> participation = new HashMap<>();
        for (Map<String, Object> row : historyRows) {
            String cid = str(row, "CYCLEID");
            skeleton.putIfAbsent(cid, row);
            String objkey = str(row, "OBJKEY");
            if (objkey != null) {
                participation.computeIfAbsent(objkey, k -> new HashMap<>()).put(cid, row);
            }
        }

        String now = FarmTimeTool.getTimeDate14();
        String editor = currentEditor();
        int created = 0;
        for (PerfSheet sheet : sheets) {
            if (!"1".equals(sheet.getState())) {
                continue;
            }
            List<PerfRuleHistoryEvaluator.Slot> sequence = buildSequence(
                    cycle, sheet, skeleton, participation.getOrDefault(sheet.getObjkey(), Map.of()));
            for (ConfSnapshot.ResultRule rule : rules) {
                PerfRuleHistoryEvaluator.EvalResult eval =
                        PerfRuleHistoryEvaluator.evaluate(rule, sequence);
                if (!eval.matched()) {
                    continue;
                }
                if (insertIfAbsent(cycle, sheet, rule, eval, now, editor)) {
                    created++;
                }
            }
        }
        return created;
    }

    /** 组装某人的完整时序：历史骨架（空档参与标志 false）＋当前周期槽位（末位）。 */
    private List<PerfRuleHistoryEvaluator.Slot> buildSequence(
            PerfCycle cycle, PerfSheet sheet,
            LinkedHashMap<String, Map<String, Object>> skeleton,
            Map<String, Map<String, Object>> mine) {
        List<PerfRuleHistoryEvaluator.Slot> sequence = new ArrayList<>(skeleton.size() + 1);
        for (Map.Entry<String, Map<String, Object>> entry : skeleton.entrySet()) {
            String cid = entry.getKey();
            Map<String, Object> meta = entry.getValue();
            Map<String, Object> participated = mine.get(cid);
            if (participated != null) {
                //SQL ON 谓词已保证连回的行是有效参与（含 resigned=false/特殊处理 9 态）
                sequence.add(new PerfRuleHistoryEvaluator.Slot(
                        cid, str(meta, "CYCLENAME"), str(meta, "ENDDATE"), str(meta, "PUBLISHTIME"),
                        true, str(participated, "GRADE"), str(participated, "EXEMPTTYPE")));
            } else {
                //空档：周期已发布但本人无有效参与（未参评/离职/特殊处理未完成），断连续依据
                sequence.add(new PerfRuleHistoryEvaluator.Slot(
                        cid, str(meta, "CYCLENAME"), str(meta, "ENDDATE"), str(meta, "PUBLISHTIME"),
                        false, null, null));
            }
        }
        boolean currentParticipated = isCurrentParticipant(sheet);
        sequence.add(new PerfRuleHistoryEvaluator.Slot(
                cycle.getId(), cycle.getName(), cycle.getEnddate(), cycle.getPublishtime(),
                currentParticipated, sheet.getGrade(), sheet.getExempttype()));
        return sequence;
    }

    /**
     * 当前周期参与判定，与历史 Mapper 的 publishedParticipant SQL 谓词同口径：
     * 正常表 EXEMPTTYPE=0 且 SSTATE∈(7,8) 且未离职；特殊处理表 EXEMPTTYPE≠0 且 SSTATE=9。
     */
    private boolean isCurrentParticipant(PerfSheet sheet) {
        if (!"1".equals(sheet.getState())) {
            return false;
        }
        String exemptType = sheet.getExempttype() == null ? "0" : sheet.getExempttype();
        if (!"0".equals(exemptType)) {
            return EXEMPT_PARTICIPANT_SSTATE.equals(sheet.getSstate());
        }
        if (!NORMAL_PARTICIPANT_SSTATES.contains(sheet.getSstate())) {
            return false;
        }
        return !isResigned(sheet.getResultjson());
    }

    /** 解析冻结快照的离职标志；空/坏 JSON 防御性按未离职处理（正常出分表预期显式 false）。 */
    private boolean isResigned(String resultJson) {
        if (resultJson == null || resultJson.isBlank()) {
            return false;
        }
        try {
            PerfSheetResultSnapshot snapshot =
                    JSON.parseObject(resultJson, PerfSheetResultSnapshot.class);
            return snapshot != null && snapshot.isResigned();
        } catch (Exception e) {
            log.warn("R4b 解析 RESULTJSON.resigned 失败，按未离职处理: {}", e.getMessage());
            return false;
        }
    }

    /** 先查后插＋uk 双保险；撞唯一键按幂等分流返 false，不冒 500。 */
    private boolean insertIfAbsent(PerfCycle cycle, PerfSheet sheet, ConfSnapshot.ResultRule rule,
                                   PerfRuleHistoryEvaluator.EvalResult eval, String now, String editor) {
        String execKey = rule.getId() + PerfR4Constants.EXECKEY_SEP + cycle.getId()
                + PerfR4Constants.EXECKEY_SEP + sheet.getId();
        if (rrunDao.findByExecKey(execKey) != null) {
            return false;
        }
        PerfRrun run = new PerfRrun();
        run.setState("1");
        run.setCtime(now);
        run.setEtime(now);
        run.setCuserkey(editor);
        run.setEuserkey(editor);
        run.setRuleid(rule.getId());
        run.setCycleid(cycle.getId());
        run.setSheetid(sheet.getId());
        run.setExeckey(execKey);
        run.setActiontype(rule.getActionType());
        run.setRstate(PerfR4Constants.RSTATE_PENDING);
        run.setAttempts(0);
        run.setMatchjson(eval.matchJson());
        //R4b 先存规则静态参数快照；R4c 派发时再合并运行期参数并按目标事件 paramSpecs 过滤
        run.setParasjson(rule.getParasJson());
        try {
            rrunDao.insert(run);
            return true;
        } catch (DuplicateKeyException e) {
            //并发/重入撞 uk_perf_rrun_exec，幂等跳过
            log.info("R4b 执行记录已存在，幂等跳过 execKey={}", execKey);
            return false;
        }
    }

    /*--------------------------------- runs 分页查询 ---------------------------------*/

    /** 执行记录分页（点码 134）：JOIN 取名后的大写列 Map 转白名单 DTO。 */
    public PerfRuleRunPage queryRuns(DataQuery query) {
        DataResult data = rrunDao.queryRuns(query);
        List<Map<String, Object>> rows = data.getData() == null ? List.of() : data.getData();
        List<PerfRuleRunView> views = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            views.add(toView(row));
        }
        PerfRuleRunPage page = new PerfRuleRunPage();
        page.setRows(views);
        page.setTotalSize(data.getTotalSize());
        page.setTotalPage(data.getTotalPage());
        page.setPage(data.getPage());
        page.setPageSize(data.getPageSize());
        return page;
    }

    private PerfRuleRunView toView(Map<String, Object> row) {
        PerfRuleRunView v = new PerfRuleRunView();
        v.setId(str(row, "ID"));
        v.setCycleId(str(row, "CYCLEID"));
        v.setCycleName(str(row, "CYCLENAME"));
        v.setSheetId(str(row, "SHEETID"));
        v.setObjName(str(row, "OBJNAME"));
        v.setOrgName(str(row, "ORGNAME"));
        v.setRuleId(str(row, "RULEID"));
        v.setExecKey(str(row, "EXECKEY"));
        v.setActionType(str(row, "ACTIONTYPE"));
        v.setRState(str(row, "RSTATE"));
        Object attempts = row.get("ATTEMPTS");
        if (attempts instanceof Number num) {
            v.setAttempts(num.intValue());
        }
        v.setMatchJson(str(row, "MATCHJSON"));
        v.setParasJson(str(row, "PARASJSON"));
        v.setClaimTime(str(row, "CLAIMTIME"));
        v.setEmitTime(str(row, "EMITTIME"));
        v.setLastError(str(row, "LASTERROR"));
        v.setCtime(str(row, "CTIME"));
        return v;
    }

    private static String str(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : v.toString();
    }

    private String currentEditor() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || user.getLoginname() == null || user.getLoginname().isBlank()) {
            return "NONE";
        }
        return user.getLoginname();
    }
}
