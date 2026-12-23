package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.AppealCountRow;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.confirm.ConfirmSchemeView;
import org.farm2.perf.dto.confirm.ConfirmStatsView;
import org.farm2.perf.dto.confirm.ConfirmTodoQuery;
import org.farm2.perf.dto.confirm.MyPendingConfirmView;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 目标确认服务实现（F1b D-66~D-73）。
 *
 * <p>状态机：考核表 SSTATE=1 待目标确认，本人/上级两签齐（SELFCONFIRM=1 且 MGRCONFIRM=1）
 * 条件推进到 2 执行中；周期内再无 SSTATE=1 表时周期 2→3。全部写语句为条件 UPDATE（免行锁、自带幂等），
 * 9 态特殊处理表被 SSTATE 闸挡住不参与确认；强停（CSTATE=8）等非确认态由周期护栏硬拒。
 *
 * <p>批量强制确认走 {@link Lazy} 自注入代理，逐人独立事务、部分失败不连坐（D-48 范式）。
 *
 * @author farm2-perf
 */
@Service
public class PerfConfirmServiceImpl implements PerfConfirmServiceInter {

    /** 审计动作（OBJTYPE 用短名 SHEET/CYCLE） */
    private static final String ACT_SELF = "CONFIRM_SELF";
    private static final String ACT_MGR = "CONFIRM_MGR";
    private static final String ACT_FORCE = "CONFIRM_FORCE";
    private static final String ACT_ADVANCE = "CONFIRM_ADVANCE";
    private static final String ACT_DEADLINE = "CONFIRM_DEADLINE_CHANGE";
    private static final String OBJ_SHEET = "SHEET";
    private static final String OBJ_CYCLE = "CYCLE";
    private static final String NONE = "NONE";
    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MARK_BATCH = 500;

    private final PerfSheetDao perfSheetDao;
    private final PerfSheetMapper perfSheetMapper;
    private final PerfCycleDao perfCycleDao;
    private final PerfCycleMapper perfCycleMapper;
    private final PerfAuditServiceInter auditService;
    private final ConfSnapshotParser snapshotParser;
    private final ConfirmSchemeAssembler schemeAssembler;
    /** R3a：我的绩效列表逐行富化未办结申诉数（一次 GROUP BY 窄查） */
    private final PerfAppealDao appealDao;

    /**
     * 批量编排自注入：经 Spring 代理调用 {@link #forceConfirmSingle} 的 @Transactional 方法，
     * 保证逐人独立事务、部分失败不连坐；单测由 ReflectionTestUtils 注入自身（mock mapper 下行为等价）。
     */
    @Autowired
    @Lazy
    private PerfConfirmServiceInter self;

    /**
     * P8-2 2→3 阶段推进收口（含 EXECUTION_ENTER 发射）。字段注入避免扩构造器影响测试，
     * 单测经 ReflectionTestUtils 塞 mock。
     */
    @Autowired
    private PerfCycleStageAdvancer stageAdvancer;

    /**
     * 门户 E2 方案名富化：enrichRows 经周期 PROJECTID 二次窄查 PERF_PROJECT。
     * 字段注入避免扩构造器影响既有测试，单测经 ReflectionTestUtils 塞 mock（同 stageAdvancer 范式）。
     */
    @Autowired
    private PerfProjectDao perfProjectDao;

    public PerfConfirmServiceImpl(PerfSheetDao perfSheetDao,
                                  PerfSheetMapper perfSheetMapper,
                                  PerfCycleDao perfCycleDao,
                                  PerfCycleMapper perfCycleMapper,
                                  PerfAuditServiceInter auditService,
                                  ConfSnapshotParser snapshotParser,
                                  ConfirmSchemeAssembler schemeAssembler,
                                  PerfAppealDao appealDao) {
        this.perfSheetDao = perfSheetDao;
        this.perfSheetMapper = perfSheetMapper;
        this.perfCycleDao = perfCycleDao;
        this.perfCycleMapper = perfCycleMapper;
        this.auditService = auditService;
        this.snapshotParser = snapshotParser;
        this.schemeAssembler = schemeAssembler;
        this.appealDao = appealDao;
    }

    /*--------------------------------- 混排待办（D-68） ---------------------------------*/

    @Override
    public DataResult mineConfirm(ConfirmTodoQuery query, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法获取我的绩效列表");
        }
        String login = loginname.trim();
        //默认“绩效记录”含未结束与已发布；“已停止”单独查看。列表分档不改变流程终态定义。
        boolean stoppedMode = query != null && "stopped".equalsIgnoreCase(query.getScope());
        String keyword = query == null ? null : StringUtils.trimToNull(query.getKeyword());

        DataQuery dataQuery = buildMineConfirmQuery(login, stoppedMode,
                query == null ? null : query.getCycleid(), false);

        if (keyword == null) {
            if (query != null && query.getPage() != null && query.getPage() > 0) {
                dataQuery.setPage(query.getPage());
            }
            if (query != null && query.getPagesize() != null && query.getPagesize() > 0) {
                dataQuery.setPageSize(query.getPagesize());
            }
            DataResult result = perfSheetDao.queryData(dataQuery);
            enrichRows(result.getData());
            return result;
        }

        //关键字：单人有界全量→富化→内存过滤→手工分页（范式同 etask /mine，避免 SQL 分页与内存过滤打架）
        dataQuery.setPageSizeAll();
        List<Map<String, Object>> rows = new ArrayList<>(perfSheetDao.queryData(dataQuery).getData());
        enrichRows(rows);
        String kw = keyword.toLowerCase();
        List<Map<String, Object>> filtered = rows.stream()
                .filter(row -> containsKeyword(row, kw))
                .collect(Collectors.toList());
        int page = query != null && query.getPage() != null && query.getPage() > 0 ? query.getPage() : 1;
        int pageSize = query != null && query.getPagesize() != null && query.getPagesize() > 0
                ? query.getPagesize() : DEFAULT_PAGE_SIZE;
        int from = Math.min((page - 1) * pageSize, filtered.size());
        int to = Math.min(from + pageSize, filtered.size());
        return new DataResult(new ArrayList<>(filtered.subList(from, to)), page, pageSize, filtered.size());
    }

    /**
     * 095 列表查询条件构造（mineConfirm 与门户 E2 共用，保证两处归档/周期态谓词同源不漂移）。
     * 不带分页，由调用方按分页或 setPageSizeAll 决定。
     *
     * @param ownOnly true=仅本人作为被考核人的考核表（门户 E2 我的绩效卡，2026-11-30 走查收紧：
     *                下属复核行不进员工视图卡片）；false=本人或直属上级双身份（095 列表原口径）
     */
    private DataQuery buildMineConfirmQuery(String login, boolean stoppedMode, String cycleId, boolean ownOnly) {
        DataQuery dataQuery = DataQuery.getInstance();
        dataQuery.addRule(new SqlRule(" and A.STATE = '1'"));
        if (ownOnly) {
            //门户我的绩效卡：只显本人考核表，下属复核去 095 后台页
            dataQuery.addRule(new SqlRule(" and A.OBJKEY = ?", login));
        } else {
            //两档均保留身份范围：我是被考核人或直属上级；待签字不再做筛选维度，由行标签与置顶表达
            dataQuery.addRule(new SqlRule(" and (A.OBJKEY = ? or A.MGRKEY = ?)", login, login));
        }
        //周期态白名单走子查询，分页/排序仍留在 SQL 层；集合常量单一事实源在 PerfProcessConstants，
        //排序后拼接保证 SQL 文本稳定（Set.of 迭代序不保证）。默认档必须含 7 已发布，8 已停止仅进独立档。
        Set<String> stateSet = stoppedMode
                ? PerfProcessConstants.MINE_STOPPED_CSTATES : PerfProcessConstants.MINE_NORMAL_CSTATES;
        String stateList = stateSet.stream().sorted()
                .map(state -> "'" + state + "'").collect(Collectors.joining(","));
        dataQuery.addRule(new SqlRule(" and A.CYCLEID IN (SELECT ID FROM PERF_CYCLE "
                + "WHERE STATE = '1' AND ARCHSTATE = '0' AND CSTATE IN (" + stateList + "))"));
        if (StringUtils.isNotBlank(cycleId)) {
            dataQuery.addRule(new SqlRule(" and A.CYCLEID = ?", cycleId.trim()));
        }
        //待办置顶：SSTATE='1' 待目标确认字典序最小天然排前；同态内按创建时间倒序，避免新发布结果被旧记录淹没
        dataQuery.addSort(new DBSort("A.SSTATE", DBSort.SORT_TYPE.ASC));
        dataQuery.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        return dataQuery;
    }

    @Override
    public MyPendingConfirmView myPendingConfirm(String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法获取我的待确认任务");
        }
        String login = loginname.trim();
        MyPendingConfirmView view = new MyPendingConfirmView();
        Map<String, Object> stats = perfSheetMapper.countMyPendingConfirm(login);
        if (stats != null) {
            view.setSelfPending(asInt(stats.get("SELFPENDING")));
            view.setMgrPending(asInt(stats.get("MGRPENDING")));
        }
        view.setRows(perfSheetMapper.listMyPendingConfirm(login));
        return view;
    }

    @Override
    public List<Map<String, Object>> listMineActiveRows(String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法获取我的绩效周期");
        }
        String login = loginname.trim();
        //在途周期数有界（个位数），全量取出由门户卡自行截前 N 条；富化与 095 列表完全同源。
        //ownOnly=true：员工视图"我的绩效"卡只显本人考核表，下属复核行走 095 后台页（2026-11-30 走查拍板）
        DataQuery dataQuery = buildMineConfirmQuery(login, false, null, true);
        dataQuery.setPageSizeAll();
        List<Map<String, Object>> rows = new ArrayList<>(perfSheetDao.queryData(dataQuery).getData());
        enrichRows(rows);
        return rows;
    }

    /** 富化周期名+方案名+确认截止日（各一次 IN 窄查，禁逐行 findById） */
    private void enrichRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> cycleIds = rows.stream()
                .map(r -> r.get("CYCLEID")).filter(java.util.Objects::nonNull)
                .map(String::valueOf).filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, PerfCycle> cycleMap = perfCycleDao.findConfirmBriefByIds(cycleIds).stream()
                .collect(Collectors.toMap(PerfCycle::getId, c -> c, (a, b) -> a));
        //门户 E2：经周期 PROJECTID 二次窄查方案名（周期名跨方案易重名，门户以方案名为首标题）；
        //软删项目落空，map 取不到时 PROJECTNAME=null，前端回退周期名
        List<String> projectIds = cycleMap.values().stream()
                .map(PerfCycle::getProjectid).filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, String> projectNameMap = perfProjectDao.findBriefByIds(projectIds).stream()
                .collect(Collectors.toMap(PerfProject::getId, PerfProject::getName, (a, b) -> a));
        for (Map<String, Object> row : rows) {
            PerfCycle cycle = cycleMap.get(String.valueOf(row.get("CYCLEID")));
            if (cycle != null) {
                row.put("CYCLENAME", cycle.getName());
                row.put("PROJECTNAME", projectNameMap.get(cycle.getProjectid()));
                row.put("CONFIRMDEADLINE", cycle.getConfirmdeadline());
                //F4：行带周期态，前端据此显周期状态标签并在已结束档把过程沟通转只读
                row.put("CSTATE", cycle.getCstate());
                //F4：过程沟通日期选择器限周期区间
                row.put("BEGINDATE", cycle.getBegindate());
                row.put("ENDDATE", cycle.getEnddate());
            }
            //P5-R2c S2：成绩列仅公示中 6/已发布 7 对本人及上级可见；其余周期态（含校准中 5、
            //已停止 8）逐行剥离五列，防“我的绩效”列表在公示前泄漏总分/等次/排名/系数（D1/D2 拍板）。
            //GRADENAME 是下方新增的展示富化列，同样先清后按可见态回填；周期查不到时 fail-safe 剥离。
            row.remove("GRADENAME");
            if (cycle == null || !PerfProcessConstants.SCORE_VISIBLE_CSTATES.contains(cycle.getCstate())) {
                PerfProcessConstants.CONFIDENTIAL_SHEET_COLUMNS.forEach(row::remove);
            }
        }
        enrichVisibleGradeNames(rows, cycleMap);
        enrichOpenAppealCounts(rows);
    }

    /**
     * R3a：本页考核表未办结申诉数（ASTATE 1/2/3）一次 GROUP BY 窄查，回填 OPENAPPEALCOUNT。
     * 无未办结单的 sheet 缺省 0；前端只在本人公示中行的「申诉」入口旁展示。
     */
    private void enrichOpenAppealCounts(List<Map<String, Object>> rows) {
        List<String> sheetIds = rows.stream()
                .map(r -> r.get("ID")).filter(java.util.Objects::nonNull)
                .map(String::valueOf).filter(StringUtils::isNotBlank).distinct().toList();
        if (sheetIds.isEmpty()) {
            return;
        }
        Map<String, Integer> countMap = new HashMap<>();
        List<AppealCountRow> countRows = appealDao.countOpenBySheets(sheetIds);
        if (countRows != null) {
            for (AppealCountRow row : countRows) {
                countMap.put(row.getSheetid(), row.getCnt() == null ? 0 : row.getCnt());
            }
        }
        for (Map<String, Object> row : rows) {
            Integer cnt = countMap.get(String.valueOf(row.get("ID")));
            row.put("OPENAPPEALCOUNT", cnt == null ? 0 : cnt);
        }
    }

    /** 仅为 6/7 可见行批量补最终等次中文名；非可见阶段不读取 CONFJSON 大字段。 */
    private void enrichVisibleGradeNames(List<Map<String, Object>> rows, Map<String, PerfCycle> cycleMap) {
        List<String> visibleCycleIds = rows.stream()
                .map(row -> cycleMap.get(String.valueOf(row.get("CYCLEID"))))
                .filter(cycle -> cycle != null
                        && PerfProcessConstants.SCORE_VISIBLE_CSTATES.contains(cycle.getCstate()))
                .map(PerfCycle::getId).distinct().toList();
        if (visibleCycleIds.isEmpty()) {
            return;
        }
        Map<String, PerfCycle> snapshotCycles = new HashMap<>();
        for (int from = 0; from < visibleCycleIds.size(); from += MARK_BATCH) {
            List<String> batch = visibleCycleIds.subList(from, Math.min(from + MARK_BATCH, visibleCycleIds.size()));
            for (PerfCycle cycle : perfCycleDao.findSnapshotsByIds(batch)) {
                snapshotCycles.put(cycle.getId(), cycle);
            }
        }
        for (Map<String, Object> row : rows) {
            String cycleId = String.valueOf(row.get("CYCLEID"));
            PerfCycle brief = cycleMap.get(cycleId);
            if (brief == null || !PerfProcessConstants.SCORE_VISIBLE_CSTATES.contains(brief.getCstate())) {
                continue;
            }
            PerfCycle snapshotCycle = snapshotCycles.get(cycleId);
            if (snapshotCycle == null) {
                throw new RuntimeException("周期结果配置缺失，无法展示最终等次");
            }
            ConfSnapshot snapshot = snapshotParser.parse(snapshotCycle);
            boolean noGrade = snapshot.getProject() != null && snapshot.getProject().isNoGrade();
            Object rawGrade = row.get("GRADE");
            row.put("GRADENAME", PerfGradeOptionUtils.displayName(noGrade,
                    rawGrade == null ? null : String.valueOf(rawGrade),
                    PerfGradeOptionUtils.gradeNameMap(snapshot)));
        }
    }

    /** 关键字命中被考核人姓名/登录名/周期名（大小写不敏感） */
    private boolean containsKeyword(Map<String, Object> row, String kwLower) {
        for (String key : List.of("OBJNAME", "OBJKEY", "CYCLENAME")) {
            Object v = row.get(key);
            if (v != null && v.toString().toLowerCase().contains(kwLower)) {
                return true;
            }
        }
        return false;
    }

    /*--------------------------------- 两签（D-66/D-69） ---------------------------------*/

    @Transactional
    @Override
    public void selfConfirm(String sheetId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法确认目标");
        }
        PerfSheet sheet = requireConfirmableSheet(sheetId);
        String login = loginname.trim();
        if (!login.equals(sheet.getObjkey())) {
            throw new RuntimeException("只能确认本人的考核目标，不能代他人确认");
        }
        if ("1".equals(sheet.getSelfconfirm())) {
            throw new RuntimeException("您已确认过目标，请勿重复操作");
        }
        String now = FarmTimeTool.getTimeDate14();
        int rows = perfSheetMapper.confirmSelf(sheet.getId(), login, now);
        if (rows == 0) {
            throw new RuntimeException("确认失败：考核表状态已变化，请刷新后重试");
        }
        auditService.append(OBJ_SHEET, sheet.getId(), ACT_SELF,
                Map.of("selfconfirm", "0"), Map.of("selfconfirm", "1", "selfconfirmtime", now), null);
        advanceAfterSign(sheet, now);
    }

    @Transactional
    @Override
    public void mgrConfirm(String sheetId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法复核目标");
        }
        PerfSheet sheet = requireConfirmableSheet(sheetId);
        String login = loginname.trim();
        if (NONE.equals(sheet.getMgrkey())) {
            //双签模式下无上级：唯一通道是管理员强制确认（D-70 边界矩阵）
            throw new RuntimeException("该考核表无直属上级，复核只能由管理员强制确认");
        }
        if (!login.equals(sheet.getMgrkey())) {
            throw new RuntimeException("只有该考核表的直属上级能复核确认");
        }
        if ("1".equals(sheet.getMgrconfirm())) {
            throw new RuntimeException("您已复核过，请勿重复操作");
        }
        String now = FarmTimeTool.getTimeDate14();
        int rows = perfSheetMapper.confirmMgr(sheet.getId(), login, now);
        if (rows == 0) {
            throw new RuntimeException("复核失败：考核表状态已变化，请刷新后重试");
        }
        auditService.append(OBJ_SHEET, sheet.getId(), ACT_MGR,
                Map.of("mgrconfirm", "0"), Map.of("mgrconfirm", "1", "mgrconfirmtime", now), null);
        advanceAfterSign(sheet, now);
    }

    /** 签字后条件推进：表 1→2（双签齐才生效，0 行幂等忽略），表推进成功再试周期 2→3 */
    private void advanceAfterSign(PerfSheet sheet, String now) {
        int moved = perfSheetMapper.advanceIfConfirmed(sheet.getId(), now);
        if (moved > 0) {
            //周期推进为原子 NOT EXISTS，尚有未确认表时返 0，属正常幂等不报错；P8-2 收口到 advancer 发阶段事件
            stageAdvancer.tryEnterExecutionByAllConfirmed(sheet.getCycleid(), now);
        }
    }

    /*--------------------------------- 管理员强制（D-73） ---------------------------------*/

    @Override
    public PerfBatchResult<Void> forceConfirm(List<String> ids, String reason, String operLogin) {
        PerfBatchResult<Void> result = new PerfBatchResult<>();
        if (ids == null || ids.isEmpty()) {
            return result;
        }
        LinkedHashSet<String> uniq = new LinkedHashSet<>();
        for (String id : ids) {
            if (StringUtils.isNotBlank(id)) {
                uniq.add(id.trim());
            }
        }
        result.setTotal(uniq.size());
        for (String id : uniq) {
            String name = id;
            try {
                name = self.forceConfirmSingle(id, reason, operLogin);
                result.addSuccess(id, name, null);
            } catch (RuntimeException ex) {
                result.addFailure(id, name, ex.getMessage());
            }
        }
        return result;
    }

    @Transactional
    @Override
    public String forceConfirmSingle(String sheetId, String reason, String operLogin) {
        PerfSheet sheet = requireConfirmableSheet(sheetId);
        PerfCycle cycle = perfCycleDao.findById(sheet.getCycleid());
        //模式取自冻结快照：仅本人模式只翻本人位（其 MGR 位启动已占位 1），双签模式两位都翻
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        boolean mgrMode = snapshot.getProject() == null || snapshot.getProject().isNeedMgrConfirm();
        int maskSelf = 1;
        int maskMgr = mgrMode ? 1 : 0;
        String now = FarmTimeTool.getTimeDate14();
        Map<String, Object> before = Map.of(
                "selfconfirm", nz(sheet.getSelfconfirm()), "mgrconfirm", nz(sheet.getMgrconfirm()));
        int rows = perfSheetMapper.forceConfirm(sheet.getId(), now, maskSelf, maskMgr);
        if (rows == 0) {
            throw new RuntimeException("强制确认失败：考核表状态已变化，请刷新后重试");
        }
        Map<String, Object> after = Map.of("maskSelf", maskSelf, "maskMgr", maskMgr,
                "operator", nz(operLogin));
        auditService.append(OBJ_SHEET, sheet.getId(), ACT_FORCE, before, after,
                StringUtils.trimToNull(reason));
        advanceAfterSign(sheet, now);
        return sheet.getObjname();
    }

    /*--------------------------------- 周期级强制推进/改期（D-71/D-72） ---------------------------------*/

    /**
     * 周期级强制推进（2026-11-15 方案 A 改版）：先把全部待确认正常考核表逐张强制确认
     * （每人一条 CONFIRM_FORCE 审计），全部成功后周期才进进行中——杜绝"周期在跑、
     * 人还挂待确认却照常被打分"的半吊子状态。不加 @Transactional：逐人确认走 self 代理
     * 独立事务（与 forceConfirm 同范式，部分失败不连坐），有人失败则周期不推进。
     * 零待确认死局（零考核表/全员特殊处理）直接翻周期，行为同旧版。
     */
    @Override
    public void forceAdvanceCycle(String cycleId, String operLogin) {
        PerfCycle cycle = requireCycle(cycleId);
        if (!"2".equals(cycle.getCstate())) {
            throw new RuntimeException("仅确认中的周期可强制推进，当前周期态：" + cycle.getCstate());
        }
        //待确认=有效且正常（EXEMPTTYPE=0）且仍在待目标确认态的表；9 态特殊处理不进确认分母
        List<PerfSheet> sheets = perfSheetDao.listByCycle(cycleId);
        List<String> pendingIds = sheets == null ? List.of() : sheets.stream()
                .filter(s -> "1".equals(s.getState()) && "1".equals(s.getSstate())
                        && "0".equals(s.getExempttype()))
                .map(PerfSheet::getId)
                .toList();

        int forceConfirmed = 0;
        if (!pendingIds.isEmpty()) {
            PerfBatchResult<Void> result = forceConfirm(pendingIds, "周期强制推进代确认", operLogin);
            List<PerfBatchResult.Item<Void>> failed = result.getItems().stream()
                    .filter(i -> !i.isSuccess())
                    .toList();
            if (!failed.isEmpty()) {
                //已成功者确认留痕保留（独立事务已提交），周期停留 CSTATE=2，管理员处理后可重试
                String names = failed.stream()
                        .map(i -> i.getUnitName() + "（" + nz(i.getError()) + "）")
                        .collect(Collectors.joining("、"));
                throw new RuntimeException("以下 " + failed.size()
                        + " 人强制确认失败，周期未推进：" + names);
            }
            forceConfirmed = result.getSucceeded();
        }

        //末张表确认可能已触发 NOT EXISTS 自动推进：重读周期态，已在进行中则不重复 UPDATE
        PerfCycle fresh = perfCycleDao.findById(cycleId);
        String beforeState = fresh.getCstate();
        if ("2".equals(beforeState)) {
            String now = FarmTimeTool.getTimeDate14();
            //P8-2：强制推进收口到 advancer，返 1 时发 EXECUTION_ENTER
            int rows = stageAdvancer.forceEnterExecution(cycle.getId(), now, nz(operLogin));
            if (rows == 0) {
                throw new RuntimeException("强制推进失败：周期状态已变化，请刷新后重试");
            }
        }
        Map<String, Object> after = new java.util.LinkedHashMap<>();
        after.put("cstate", "3");
        after.put("operator", nz(operLogin));
        after.put("forceConfirmed", forceConfirmed);
        auditService.append(OBJ_CYCLE, cycle.getId(), ACT_ADVANCE,
                Map.of("cstate", beforeState, "forceConfirmed", 0), after,
                forceConfirmed > 0
                        ? "管理员代 " + forceConfirmed + " 名未确认者补齐签位后强制结束目标确认"
                        : "管理员强制结束目标确认");
    }

    @Transactional
    @Override
    public void changeDeadline(String cycleId, String deadline, String operLogin) {
        PerfCycle cycle = requireCycle(cycleId);
        if (!"2".equals(cycle.getCstate())) {
            throw new RuntimeException("仅确认中的周期可调整确认截止日，当前周期态：" + cycle.getCstate());
        }
        String date8 = StringUtils.trimToNull(deadline);
        if (date8 == null || !date8.matches("^\\d{8}$")) {
            throw new RuntimeException("截止日须为 yyyyMMdd 8 位日期");
        }
        final LocalDate target;
        try {
            target = LocalDate.parse(date8, D8);
        } catch (DateTimeParseException e) {
            throw new RuntimeException("截止日不是合法日期:" + date8);
        }
        //管理员手改护栏：选不回过去日（启动按负期限落过去日不受此限，那是系统计算路径）
        if (target.isBefore(LocalDate.now())) {
            throw new RuntimeException("调整后的截止日不能早于今天");
        }
        String now = FarmTimeTool.getTimeDate14();
        int rows = perfCycleMapper.updateConfirmDeadline(cycle.getId(), date8, now, nz(operLogin));
        if (rows == 0) {
            throw new RuntimeException("改期失败：周期状态已变化，请刷新后重试");
        }
        auditService.append(OBJ_CYCLE, cycle.getId(), ACT_DEADLINE,
                Map.of("confirmdeadline", nz(cycle.getConfirmdeadline())),
                Map.of("confirmdeadline", date8, "operator", nz(operLogin)), null);
    }

    /*--------------------------------- 进度统计（D-71/D-73） ---------------------------------*/

    @Override
    public ConfirmStatsView confirmStats(String cycleId) {
        requireCycle(cycleId);
        Map<String, Object> row = perfSheetMapper.countConfirmStats(cycleId);
        ConfirmStatsView view = new ConfirmStatsView();
        if (row != null) {
            view.setDueTotal(asInt(row.get("dueTotal")));
            view.setDoneCount(asInt(row.get("doneCount")));
            view.setPendingCount(asInt(row.get("pendingCount")));
            view.setExemptCount(asInt(row.get("exemptCount")));
        }
        return view;
    }

    /*--------------------------------- 知情卡（D-67/D-74，只读） ---------------------------------*/

    @Override
    public ConfirmSchemeView getConfirmScheme(String sheetId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法查看知情卡");
        }
        PerfSheet sheet = requireSchemeSheet(sheetId);
        String login = loginname.trim();
        //员工本人或其直属上级可读（上级也要凭此复核）；其余横向越权硬拦
        if (!login.equals(sheet.getObjkey()) && !login.equals(sheet.getMgrkey())) {
            throw new RuntimeException("只能查看本人或直属下级的目标确认知情卡");
        }
        return schemeAssembler.assemble(sheet);
    }

    @Override
    public ConfirmSchemeView getConfirmSchemeForAdmin(String sheetId) {
        //管理员旁路：无属主条，横向越权由点码 perfSheet.query（081，不授 ROLE-EMP）在控制器层拦
        return schemeAssembler.assemble(requireSchemeSheet(sheetId));
    }

    /** 知情卡读面护栏：表/周期存在且有效，但不要求处于确认环节（已推进/完成后仍可回看） */
    private PerfSheet requireSchemeSheet(String sheetId) {
        if (StringUtils.isBlank(sheetId)) {
            throw new RuntimeException("考核表不能为空");
        }
        PerfSheet sheet = perfSheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已移除");
        }
        PerfCycle cycle = perfCycleDao.findById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        return sheet;
    }

    /*--------------------------------- 护栏与公共 ---------------------------------*/

    private PerfSheet requireConfirmableSheet(String sheetId) {
        if (StringUtils.isBlank(sheetId)) {
            throw new RuntimeException("考核表不能为空");
        }
        PerfSheet sheet = perfSheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已移除");
        }
        PerfCycle cycle = perfCycleDao.findById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if ("8".equals(cycle.getCstate())) {
            throw new RuntimeException("周期已停止，不能再做目标确认");
        }
        if (!"2".equals(cycle.getCstate())) {
            throw new RuntimeException("周期当前不在目标确认环节，不能确认（当前周期态：" + cycle.getCstate() + "）");
        }
        if (!"1".equals(sheet.getSstate())) {
            //9 态特殊处理/已推进表统一拦，文案点明特殊处理便于管理员理解
            throw new RuntimeException("该考核表当前不是待目标确认状态（表态：" + sheet.getSstate() + "），不能确认");
        }
        return sheet;
    }

    private PerfCycle requireCycle(String cycleId) {
        if (StringUtils.isBlank(cycleId)) {
            throw new RuntimeException("周期不能为空");
        }
        PerfCycle cycle = perfCycleDao.findById(cycleId.trim());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if ("8".equals(cycle.getCstate())) {
            throw new RuntimeException("周期已停止，不能再调整");
        }
        return cycle;
    }

    private int asInt(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }

    private String nz(String value) {
        return value == null ? "" : value;
    }
}
