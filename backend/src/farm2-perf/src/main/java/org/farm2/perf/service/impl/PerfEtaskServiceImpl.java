package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfProcessConstants;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.dto.etask.EtaskAdminQueryDto;
import org.farm2.perf.dto.etask.EtaskAssignResult;
import org.farm2.perf.dto.etask.MyPendingEtaskView;
import org.farm2.perf.dto.etask.MyTaskQuery;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.dto.etask.TicketView;
import org.farm2.perf.dto.etask.UnitRaterView;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评价任务/人工票服务实现（F3-1 M3c）。
 * 属主过滤在服务端硬编码（RATERKEY=登录人），不依赖前端传参，防横向越权（工程审查 M4）。
 * 运行期单元/挂接配置读 CONFJSON 快照（经 CycleSchemeAssembler），与重算同源，杜绝展示/算分漂移。
 *
 * @author farm2-perf
 */
@Service
public class PerfEtaskServiceImpl implements PerfEtaskServiceInter {

    /** 退回原因上限=perf_etask.NOTE 列长 varchar(512) */
    private static final int NOTE_MAX_LENGTH = 512;
    /** /mine 手工分页默认页大小（与 DataQuery 内置默认、契约 default 对齐，M2 挂账核销） */
    private static final int DEFAULT_MINE_PAGESIZE = 10;
    /** 动态行态：1 草稿 / 2 正式 */
    private static final String ROWSTATE_DRAFT = "1";
    private static final String ROWSTATE_FORMAL = "2";

    private final PerfEtaskDao perfEtaskDao;
    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfCycleWindowDao windowDao;
    /** 窗口行 FOR UPDATE 与全态预读走 Mapper（与 PerfEtaskReconcileService 同范式） */
    private final PerfCycleWindowMapper windowMapper;
    private final PerfScoreMapper scoreMapper;
    private final PerfDynitemMapper dynitemMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfSheetMapper sheetMapper;
    private final CycleSchemeAssembler schemeAssembler;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final PrereqGuard prereqGuard;
    private final TicketValueValidator valueValidator;
    private final PerfDraftWriter draftWriter;
    private final PerfAuditServiceInter auditService;
    private final PerfRecalcService recalcService;
    private final SchemeViewAssembler schemeViewAssembler;
    private final PerfEunitDao eunitDao;
    private final PerfGroupDao groupDao;
    /** 跳过占位原因富化（F3-2b M4 备注列：NONE 行的跳过原因取自失败台账 FSTATE=3） */
    private final PerfResolveFailMapper resolveFailMapper;
    /** D-50 账号闸：指定/改派对象必须全部是启用非接口账号 */
    private final PerfScopeMapper scopeMapper;
    /** D-50 任务装配工厂（与开窗物化/台账指派同一套实体清单） */
    private final PerfEtaskFactory etaskFactory;
    /** D-50 新任务落库器（ID/骨架/emoji/分批统一收口） */
    private final PerfRuntimeWriter runtimeWriter;
    /** F3-3 取票附件元数据批量反解（D-56） */
    private final PerfAttachmentService attachmentService;
    /** F7-S3 刀5b：共评重开解冻门面（共评行无评价人维度，解冻按 sheet+group） */
    private final PerfSharedServiceInter sharedService;
    /**
     * P8-3 纠错重开补派通知（WINDOW_OPEN/source=REOPEN）。字段注入避免扩构造器，
     * 测试经 ReflectionTestUtils 塞 mock。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfEventEmitter eventEmitter;

    public PerfEtaskServiceImpl(PerfEtaskDao perfEtaskDao, PerfSheetDao sheetDao,
                                PerfCycleDao cycleDao, PerfCycleWindowDao windowDao,
                                PerfCycleWindowMapper windowMapper,
                                PerfScoreMapper scoreMapper, PerfDynitemMapper dynitemMapper,
                                PerfEtaskMapper etaskMapper, PerfSheetMapper sheetMapper,
                                CycleSchemeAssembler schemeAssembler,
                                SchemeSnapshotLoader schemeSnapshotLoader,
                                PrereqGuard prereqGuard, TicketValueValidator valueValidator,
                                PerfDraftWriter draftWriter, PerfAuditServiceInter auditService,
                                PerfRecalcService recalcService,
                                SchemeViewAssembler schemeViewAssembler,
                                PerfEunitDao eunitDao,
                                PerfGroupDao groupDao,
                                PerfResolveFailMapper resolveFailMapper,
                                PerfScopeMapper scopeMapper,
                                PerfEtaskFactory etaskFactory,
                                PerfRuntimeWriter runtimeWriter,
                                PerfAttachmentService attachmentService,
                                PerfSharedServiceInter sharedService) {
        this.perfEtaskDao = perfEtaskDao;
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.windowDao = windowDao;
        this.windowMapper = windowMapper;
        this.scoreMapper = scoreMapper;
        this.dynitemMapper = dynitemMapper;
        this.etaskMapper = etaskMapper;
        this.sheetMapper = sheetMapper;
        this.schemeAssembler = schemeAssembler;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.prereqGuard = prereqGuard;
        this.valueValidator = valueValidator;
        this.draftWriter = draftWriter;
        this.auditService = auditService;
        this.recalcService = recalcService;
        this.schemeViewAssembler = schemeViewAssembler;
        this.eunitDao = eunitDao;
        this.groupDao = groupDao;
        this.resolveFailMapper = resolveFailMapper;
        this.scopeMapper = scopeMapper;
        this.etaskFactory = etaskFactory;
        this.runtimeWriter = runtimeWriter;
        this.attachmentService = attachmentService;
        this.sharedService = sharedService;
    }

    @Override
    public DataResult mine(MyTaskQuery query, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法获取我的评价任务");
        }
        String keyword = query == null ? null : StringUtils.trimToNull(query.getKeyword());
        if (keyword == null) {
            //无 keyword：保持 DataQuery SQL 分页（默认 page=1/pageSize=10），当前页批量富化零 N+1
            DataResult result = perfEtaskDao.queryData(buildMineQuery(query, loginname, false));
            enrichTaskRows(result.getData());
            return result;
        }
        //keyword 非空：单人有界全量（setPageSizeAll 关 LIMIT，idx_perf_etask_rater_state 支撑）
        //富化后内存过滤+手工分页，totalSize 为过滤后总数，避免 SQL 分页与内存过滤打架
        DataQuery allQuery = buildMineQuery(query, loginname, true);
        allQuery.setPageSizeAll();
        List<Map<String, Object>> rows = new ArrayList<>(perfEtaskDao.queryData(allQuery).getData());
        enrichTaskRows(rows);
        String kw = keyword.toLowerCase();
        List<Map<String, Object>> filtered = rows.stream()
                .filter(row -> containsKeyword(row, kw))
                .collect(Collectors.toList());
        int page = query != null && query.getPage() != null && query.getPage() > 0 ? query.getPage() : 1;
        int pageSize = query != null && query.getPagesize() != null && query.getPagesize() > 0
                ? query.getPagesize() : DEFAULT_MINE_PAGESIZE;
        int from = Math.min((page - 1) * pageSize, filtered.size());
        int to = Math.min(from + pageSize, filtered.size());
        return new DataResult(new ArrayList<>(filtered.subList(from, to)), page, pageSize, filtered.size());
    }

    @Override
    public MyPendingEtaskView myPendingTasks(String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法获取我的待评价任务");
        }
        String login = loginname.trim();
        MyPendingEtaskView view = new MyPendingEtaskView();
        view.setPendingCount(etaskMapper.countMyPendingEtask(login));
        List<Map<String, Object>> rows = new ArrayList<>(etaskMapper.listMyPendingEtask(login));
        //组型派生填写模式（与 /mine 富化 putGroupMode 同尺），前端据此分流环评窗/共填窗；
        //组注销 GROUPTYPE 为 null 时 fillModeOf 兜底 ticket
        for (Map<String, Object> row : rows) {
            Object groupType = row.get("GROUPTYPE");
            row.put("FILLMODE", PerfGroupType.fillModeOf(groupType == null ? null : String.valueOf(groupType)));
        }
        view.setRows(rows);
        return view;
    }

    /** /mine 查询条件装配（属主硬条+任务态+周期+固定排序；paging=false 时不设分页由调用方 setPageSizeAll） */
    private DataQuery buildMineQuery(MyTaskQuery query, String loginname, boolean ignorePaging) {
        DataQuery dataQuery = DataQuery.getInstance();
        //属主硬条：只看本人任务，任何入参无法扩大作用域
        dataQuery.addRule(new SqlRule(" and A.RATERKEY = ?", loginname));
        dataQuery.addRule(new SqlRule(" and A.STATE = '1'"));
        //默认仅待评；scope=all 含已交历史（只读）。N16：共评组（GROUPTYPE=4）历史档另放开已关闭 4 态
        //只读回看（共评值在 perf_shared_score 无评价人维度，任务关了格子里仍有本人参与合填的内容）；
        //环评组 4 态无票可看，维持 1/2 老口径，跳过态 3 任何组型都不进 029 列表
        if (query != null && "all".equalsIgnoreCase(query.getScope())) {
            dataQuery.addRule(new SqlRule(" and (A.TSTATE IN ('1','2') OR (A.TSTATE = '4' AND A.GROUPID IN "
                    + "(SELECT ID FROM PERF_GROUP WHERE STATE = '1' AND GROUPTYPE = '4')))"));
        } else {
            dataQuery.addRule(new SqlRule(" and A.TSTATE = '1'"));
        }
        if (query != null && StringUtils.isNotBlank(query.getCycleid())) {
            dataQuery.addRule(new SqlRule(" and A.CYCLEID = ?", query.getCycleid().trim()));
        }
        //待评在前、同态按物化时间（addDefaultSort 是单值字段会互相覆盖，多字段必须 addSort）
        dataQuery.addSort(new DBSort("A.TSTATE", DBSort.SORT_TYPE.ASC));
        dataQuery.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.ASC));
        if (!ignorePaging
                && query != null && query.getPage() != null && query.getPage() > 0) {
            dataQuery.setPage(query.getPage());
        }
        if (!ignorePaging
                && query != null && query.getPagesize() != null && query.getPagesize() > 0) {
            dataQuery.setPageSize(query.getPagesize());
        }
        return dataQuery;
    }

    /** 列表行富化：周期名/被评人名/评价组名/单元名四个大写列，四类 ID 各一次 IN 批量查禁逐行 findById */
    private void enrichTaskRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, String> cycleNames = cycleDao.findByIds(distinctIds(rows, "CYCLEID")).stream()
                .collect(Collectors.toMap(PerfCycle::getId, PerfCycle::getName, (a, b) -> a));
        Map<String, String> objNames = sheetDao.findByIds(distinctIds(rows, "SHEETID")).stream()
                .collect(Collectors.toMap(PerfSheet::getId, PerfSheet::getObjname, (a, b) -> a));
        //F7-S3 刀6：同一次组批量查同时装组名与组型，组型派生 FILLMODE，零额外查询
        List<PerfGroup> groups = groupDao.findByIds(distinctIds(rows, "GROUPID"));
        Map<String, String> groupNames = groups.stream()
                .collect(Collectors.toMap(PerfGroup::getId, PerfGroup::getName, (a, b) -> a));
        Map<String, String> groupTypes = groups.stream()
                .collect(Collectors.toMap(PerfGroup::getId,
                        g -> StringUtils.defaultString(g.getGrouptype()), (a, b) -> a));
        Map<String, String> unitNames = eunitDao.findByIds(distinctIds(rows, "UNITID")).stream()
                .collect(Collectors.toMap(PerfEunit::getId, PerfEunit::getName, (a, b) -> a));
        for (Map<String, Object> row : rows) {
            row.put("CYCLENAME", cycleNames.get(String.valueOf(row.get("CYCLEID"))));
            row.put("OBJNAME", objNames.get(String.valueOf(row.get("SHEETID"))));
            row.put("GROUPNAME", groupNames.get(String.valueOf(row.get("GROUPID"))));
            row.put("UNITNAME", unitNames.get(String.valueOf(row.get("UNITID"))));
            putGroupMode(row, groupTypes);
        }
    }

    /**
     * 管理员 /query 行富化：只补 GROUPTYPE/FILLMODE 两列（名称富化按 F3-2b 口径在前端钻取面做）。
     * 一次组 ID IN 批量查禁逐行 N+1；组已注销/查不到时 GROUPTYPE 落 null、FILLMODE 兜底 ticket。
     */
    private void enrichGroupMode(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, String> groupTypes = groupDao.findByIds(distinctIds(rows, "GROUPID")).stream()
                .collect(Collectors.toMap(PerfGroup::getId,
                        g -> StringUtils.defaultString(g.getGrouptype()), (a, b) -> a));
        for (Map<String, Object> row : rows) {
            putGroupMode(row, groupTypes);
        }
    }

    /** 按行 GROUPID 装组型与填写模式；map 未命中/空白（组注销、历史脏数据）给 null+ticket 兜底，不抛异常 */
    private void putGroupMode(Map<String, Object> row, Map<String, String> groupTypes) {
        //map 构建期 defaultString 把实体 null 组型转成空串防 toMap NPE，出库统一归一为 null
        String groupType = StringUtils.trimToNull(groupTypes.get(String.valueOf(row.get("GROUPID"))));
        row.put("GROUPTYPE", groupType);
        row.put("FILLMODE", PerfGroupType.fillModeOf(groupType));
    }

    private List<String> distinctIds(List<Map<String, Object>> rows, String key) {
        return rows.stream().map(r -> r.get(key)).filter(Objects::nonNull)
                .map(String::valueOf).filter(StringUtils::isNotBlank).distinct().toList();
    }

    /** keyword 命中周期名/被评人名/评价组名/单元名任一（大小写不敏感，null 名称安全跳过） */
    private boolean containsKeyword(Map<String, Object> row, String kwLower) {
        for (String key : List.of("CYCLENAME", "OBJNAME", "GROUPNAME", "UNITNAME")) {
            Object v = row.get(key);
            if (v != null && v.toString().toLowerCase().contains(kwLower)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public TicketView getTicket(String etaskId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法取票");
        }
        PerfEtask etask = requireExistingEtask(etaskId);
        //属主硬条：非本人任务拒绝（NONE 占位不会落 029，双重保险）
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return buildTicketView(etask, loginname);
    }

    @Override
    public TicketView getTicketForAdmin(String etaskId) {
        //F3-4 管理员只读旁路：093 点码在 Controller 闸；按属主视角装配（草稿动态行完整可见），方法本身零写入
        PerfEtask etask = requireExistingEtask(etaskId);
        return buildTicketView(etask, etask.getRaterkey());
    }

    /** 任务存在且未逻辑删除，否则点名 */
    private PerfEtask requireExistingEtask(String etaskId) {
        PerfEtask etask = perfEtaskDao.findById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        return etask;
    }

    /** 取票装配（属主视角；viewLoginname 决定草稿动态行可见性，管理员旁路传任务属主） */
    private TicketView buildTicketView(PerfEtask etask, String viewLoginname) {
        PerfSheet sheet = sheetDao.findById(etask.getSheetid());
        PerfCycle cycle = cycleDao.findById(etask.getCycleid());
        PerfCycleWindow window = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        //快照装配（与重算同源；skipped 取票不关心，传空集）
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Scheme.Unit unit = findUnit(scheme, etask.getUnitid());
        Map<String, String> gitemIdMap = buildGitemIdMap(scheme);

        TicketView view = new TicketView();
        view.setEtaskId(etask.getId());
        view.setCycleId(etask.getCycleid());
        view.setCycleName(cycle == null ? null : cycle.getName());
        view.setSheetId(etask.getSheetid());
        view.setGroupId(etask.getGroupid());
        view.setUnitId(etask.getUnitid());
        view.setUnitName(unit == null ? null : unit.getName());
        view.setTstate(etask.getTstate());
        view.setAnonymous(etask.getAnonymous());
        view.setSubmittime(etask.getSubmittime());
        view.setReturnNote(etask.getNote());
        view.setReopenflag(etask.getReopenflag());
        view.setForceflag(etask.getForceflag());
        view.setWstate(window == null ? null : window.getWstate());
        if (sheet != null) {
            view.setObjkey(sheet.getObjkey());
            view.setObjname(sheet.getObjname());
            view.setOrgname(sheet.getOrgname());
            view.setPostname(sheet.getPostname());
            //D-40 + P5-R2 成绩闸：综合分只在 CSTATE=6/7 下发；5 校准中、8 已停止等阶段
            //即使知道本人任务 ID 也不能借旧取票接口绕过成绩可见性，过程票行仍按原属主规则装配。
            if (cycle != null && cycle.getCstate() != null
                    && PerfProcessConstants.SCORE_VISIBLE_CSTATES.contains(cycle.getCstate())) {
                view.setTotalScore(sheet.getTotalscore());
            }
        }
        //D-40：有效票轻量 COUNT + 快照下限，撤回确认框"撤回后有效票 X/下限 Y"取数口
        view.setValidVotes(etaskMapper.countValidVotes(etask.getSheetid(), etask.getUnitid()));
        view.setMinRater(unit == null ? null : unit.getMinrater());

        //票行按 gitem 分组（SQL 已 ORDER BY INDKEY,DYNID,CTIME,ID）
        List<PerfScore> scoreRows = scoreMapper.listByTask(
                etask.getSheetid(), etask.getUnitid(), etask.getRaterkey());
        //F3-3 D-56 附件回显：注册行一次 IN 查+文件缓存读，零 N+1；无附件指标时内部短路零查询
        Map<String, Map<String, List<AttachmentView>>> metasByRow = attachmentService.resolveRowMetas(
                scoreRows, attachmentService.collectFileValueKeys(scheme));
        view.setItems(groupItems(scoreRows, gitemIdMap, metasByRow));
        view.setEtag(scoreRows.stream().map(PerfScore::getEtime)
                .filter(StringUtils::isNotBlank).max(String::compareTo).orElse(null));

        //动态指标行（草稿仅属主可见，正式行限同单元评价人只读；管理员旁路传任务属主，故草稿行完整可见）
        Set<String> unitRaterKeys = new HashSet<>(etaskMapper.listRaterKeysByUnit(
                etask.getCycleid(), etask.getSheetid(), etask.getUnitid()));
        view.setDynRows(loadDynRows(scheme, etask, viewLoginname, unitRaterKeys));

        //D-26 护栏真实装配（FORCEFLAG 旁路在 PrereqGuard 内判定）
        PrereqGuard.Result guard = prereqGuard.check(etask, scheme);
        view.setPrereqReady(guard.ready());
        view.setPrereqNames(guard.blockingUnitNames());
        return view;
    }

    @Override
    public SchemeView getScheme(String etaskId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法取评分方案");
        }
        PerfEtask etask = requireExistingEtask(etaskId);
        //属主硬条：与 getTicket 同尺子，员工只够得着本人任务的方案面
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return buildSchemeView(etask);
    }

    @Override
    public SchemeView getSchemeForAdmin(String etaskId) {
        //F3-4 管理员只读旁路：093 点码在 Controller 闸，跳过属主硬条
        PerfEtask etask = requireExistingEtask(etaskId);
        return buildSchemeView(etask);
    }

    /** 方案面装配（快照同源，与属主/管理员通道无关的公共部分） */
    private SchemeView buildSchemeView(PerfEtask etask) {
        PerfCycle cycle = cycleDao.findById(etask.getCycleid());
        //快照同源：与取票/提交校验/重算同一装配入口，禁混 /design 活表装配
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);
        return schemeViewAssembler.assemble(etask, scheme, universe);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String saveDraft(DraftSaveDto dto, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法保存草稿");
        }
        if (dto == null || StringUtils.isBlank(dto.getEtaskId())) {
            throw new RuntimeException("缺少评价任务标识");
        }
        lockEvaluationCycleByTaskId(dto.getEtaskId());
        //S2 同任务写串行锁：FOR UPDATE 互斥双击/多设备并发，防 dynitem 无 uk 下重复行与漏删
        PerfEtask etask = lockOwnedTask(dto.getEtaskId(), loginname);
        //F7-S3 共评组（4 型）任务走 /api/perfshared 专属链路，老票写端点双向门禁（审查 M3 前拉）
        rejectSharedTask(etask);
        //已交任务不接受草稿，须先撤回（TSTATE=2）；跳过/关闭态同样拒绝
        if (!"1".equals(etask.getTstate())) {
            throw new RuntimeException("当前任务状态不允许保存草稿（已提交请先撤回）");
        }
        //D-42：行锁内 etag 比对，多设备陈旧覆盖在此拦截
        checkEtag(etask, loginname, dto.getEtag());
        //M8 草稿口窗口谓词，与交票同尺子（D-34：关窗后任何动作走特许通道）：
        //仅"窗口开着（WSTATE=2）"或"已关窗但带重开标记"放行；无窗/待开（WSTATE=1）一律拒绝
        PerfCycleWindow window = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        boolean windowOpen = window != null && "2".equals(window.getWstate());
        boolean reopened = window != null && "3".equals(window.getWstate())
                && "1".equals(etask.getReopenflag());
        if (!windowOpen && !reopened) {
            throw new RuntimeException("评价窗口未开放或已关闭，当前不能保存草稿");
        }
        PerfCycle cycle = cycleDao.findById(etask.getCycleid());
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);

        //D-26 护栏服务端硬校（FORCEFLAG=1 旁路），未就绪一次性点名
        PrereqGuard.Result guard = prereqGuard.check(etask, scheme);
        if (!guard.ready()) {
            throw new RuntimeException("填写顺序护栏未就绪，请先完成：" + String.join("、", guard.blockingUnitNames()));
        }
        //草稿三校验（宇宙/越界/选项），不查必填；错误聚合前 5 条
        List<String> errors = valueValidator.validateDraft(scheme, universe, etask.getUnitid(), dto.getItems());
        if (!errors.isEmpty()) {
            throw new RuntimeException("草稿校验未通过：" + String.join("；", errors));
        }

        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        draftWriter.write(etask, scheme, dto, user);

        return currentEtag(etask, loginname);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String submit(DraftSaveDto dto, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法提交评价");
        }
        if (dto == null || StringUtils.isBlank(dto.getEtaskId())) {
            throw new RuntimeException("缺少评价任务标识");
        }
        lockEvaluationCycleByTaskId(dto.getEtaskId());
        //①etask 行锁+属主+任务态（与草稿同锁，提交/存草稿/双击互斥）
        PerfEtask etask = lockOwnedTask(dto.getEtaskId(), loginname);
        //F7-S3 共评组（4 型）任务走 /api/perfshared 专属链路，老票写端点双向门禁
        rejectSharedTask(etask);
        if (!"1".equals(etask.getTstate())) {
            throw new RuntimeException("当前任务状态不允许提交（已提交请先撤回）");
        }
        //D-42：行锁内 etag 比对，与草稿同尺子
        checkEtag(etask, loginname, dto.getEtag());
        //②D-30 特许谓词：开窗中，或关窗重开特许任务（REOPENFLAG=1，F3-4 重开后置位）
        PerfCycleWindow window = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        boolean windowOpen = window != null && "2".equals(window.getWstate());
        boolean reopenAllowed = "1".equals(etask.getReopenflag());
        if (!windowOpen && !reopenAllowed) {
            throw new RuntimeException("评价窗口未开放或已关闭，当前不能提交评价");
        }
        PerfCycle cycle = cycleDao.findById(etask.getCycleid());
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);

        //③D-26 护栏硬校（与 D-30 串联 AND、各自报错；补评不豁免护栏，FORCEFLAG 旁路在 Guard 内）
        PrereqGuard.Result guard = prereqGuard.check(etask, scheme);
        if (!guard.ready()) {
            throw new RuntimeException("填写顺序护栏未就绪，请先完成：" + String.join("、", guard.blockingUnitNames()));
        }
        //④四校验：草稿三校验（宇宙/越界/选项）+提交覆盖+必填，残票硬拦（M1：防空 items 直调绕过）
        List<String> errors = new ArrayList<>();
        errors.addAll(valueValidator.validateDraft(scheme, universe, etask.getUnitid(), dto.getItems()));
        errors.addAll(valueValidator.validateCoverage(scheme, universe, etask.getUnitid(),
                etask.getGroupid(), dto.getItems()));
        errors.addAll(valueValidator.validateRequired(scheme, universe, etask.getUnitid(), dto.getItems()));
        if (!errors.isEmpty()) {
            throw new RuntimeException("提交校验未通过：" + String.join("；", errors));
        }

        //⑤全量落库（与草稿同一写入器：三验+属主硬条+删行引用硬拦）
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        draftWriter.write(etask, scheme, dto, user);

        String now = FarmTimeTool.getTimeDate14();
        //⑥票行翻转：TSTATE=1 下票恒草稿，先立不变量再断言翻转行数（防部分翻转）
        List<PerfScore> draftRows = scoreMapper.listByTask(
                etask.getSheetid(), etask.getUnitid(), loginname);
        if (draftRows.stream().anyMatch(s -> "1".equals(s.getSubmitted()))) {
            throw new RuntimeException("任务存在已锁定票行，状态不一致，请撤回后重试");
        }
        if (!draftRows.isEmpty()) {
            int flipped = scoreMapper.markSubmitted(etask.getSheetid(), etask.getUnitid(), loginname, now);
            if (flipped != draftRows.size()) {
                throw new RuntimeException("票行提交翻转行数不一致，预期 " + draftRows.size() + " 实际 " + flipped);
            }
        }
        //⑦动态行翻转：仅本任务组内本人草稿行（M10 组收窄+ROWSTATE 谓词）
        List<String> draftDynIds = dynitemMapper.listIdsByOwner(etask.getCycleid(), etask.getSheetid(),
                etask.getGroupid(), loginname, ROWSTATE_DRAFT);
        if (!draftDynIds.isEmpty()) {
            int formalized = dynitemMapper.markFormal(draftDynIds, loginname, now);
            if (formalized != draftDynIds.size()) {
                throw new RuntimeException("动态行提交翻转行数不一致，预期 " + draftDynIds.size()
                        + " 实际 " + formalized);
            }
        }
        //⑧etask 条件认领（属主+期望态双闸，0 行=并发/越权，友好报错整笔回滚）
        int claimed = etaskMapper.claimSubmit(etask.getId(), loginname, now);
        if (claimed != 1) {
            throw new RuntimeException("提交失败：无权操作该任务或任务状态已变更");
        }
        //⑨清机器标记：FORCEFLAG/REOPENFLAG 置 0、NOTE 置 NULL（审查必做，退票原因不残留）
        int cleared = etaskMapper.clearSubmitFlags(etask.getId(), now, loginname);
        if (cleared != 1) {
            throw new RuntimeException("提交后标记清理失败，任务状态不一致");
        }
        //⑩sheet 3→4 期望态推进（重开场景已由 F3-4 同事务回退到 4，0 行正常）
        sheetMapper.advanceToEvalInProgress(etask.getSheetid(), now);
        //⑪审计（OBJTYPE=ETASK，按任务可溯）
        auditService.append("ETASK", etask.getId(), "TASK_SUBMIT", null,
                Map.of("tstate", "2", "sheet_id", etask.getSheetid(), "unit_id", etask.getUnitid()), null);
        //⑫afterCommit 重算（独立 bean+REQUIRES_NEW，失败 D-27 留痕不污染主事务）
        registerRecalcAfterCommit(etask.getSheetid());
        return currentEtag(etask, loginname);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String withdraw(String etaskId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法撤回评价");
        }
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        PerfEtask etask = findOwnedTask(etaskId, loginname);
        lockEvaluationCycle(etask.getCycleid());
        //F7-S3 共评组（4 型）无撤回概念（个人提交自锁由共评提交链路管理），老端点门禁
        rejectSharedTask(etask);
        if (!"2".equals(etask.getTstate())) {
            throw new RuntimeException("仅已提交的任务可以撤回");
        }
        //统一锁顺序：窗口行 FOR UPDATE → etask 条件 UPDATE（§20.7 吸收项1），防关窗交错悬挂
        lockOpenWindowOrReject(etask);
        String now = FarmTimeTool.getTimeDate14();
        int claimed = etaskMapper.claimWithdraw(etask.getId(), loginname, now);
        if (claimed != 1) {
            throw new RuntimeException("撤回失败：无权操作该任务或任务状态已变更");
        }
        flipBackToDraft(etask, loginname, now);
        //sheet SSTATE 不回退（留 4 是正确语义，关窗护栏本就检查有无 TSTATE=1）
        auditService.append("ETASK", etask.getId(), "TASK_WITHDRAW",
                Map.of("tstate", "2",
                        "submittime", StringUtils.defaultString(etask.getSubmittime())),
                Map.of("tstate", "1"), null);
        //D-28：撤回跌破 MIN_RATER 不硬拦，重算诚实出空分，重交自动恢复
        registerRecalcAfterCommit(etask.getSheetid());
        return currentEtag(etask, loginname);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ticketReturn(String etaskId, String reason, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法退回评价");
        }
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        if (StringUtils.isBlank(reason)) {
            throw new RuntimeException("退回原因必填");
        }
        String trimmedReason = reason.trim();
        if (trimmedReason.length() > NOTE_MAX_LENGTH) {
            throw new RuntimeException("退回原因不能超过 " + NOTE_MAX_LENGTH + " 字");
        }
        //管理员权限（点码 089）在 Controller 闸；服务层不校验属主
        PerfEtask etask = perfEtaskDao.findById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        lockEvaluationCycle(etask.getCycleid());
        //F7-S3 刀5b 四禁：共评组无退回概念，补填走统一重开
        rejectSharedTask(etask);
        if (!"2".equals(etask.getTstate())) {
            throw new RuntimeException("仅已提交的任务可以退回");
        }
        //F3-1 只接开窗期退回；关窗后走 F3-4 统一重开通道（D-34）
        lockOpenWindowOrReject(etask);
        String now = FarmTimeTool.getTimeDate14();
        int claimed = etaskMapper.claimReturn(etask.getId(), trimmedReason, now, editorLoginname);
        if (claimed != 1) {
            throw new RuntimeException("退回失败：任务状态已变更，请刷新后重试");
        }
        flipBackToDraft(etask, etask.getRaterkey(), now);
        auditService.append("ETASK", etask.getId(), "TASK_RETURN",
                Map.of("tstate", "2"), Map.of("tstate", "1"), trimmedReason);
        registerRecalcAfterCommit(etask.getSheetid());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void forcePrereq(String etaskId, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法强制放行");
        }
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        PerfEtask etask = perfEtaskDao.findById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        lockEvaluationCycle(etask.getCycleid());
        //F7-S3 刀5b 四禁：护栏是人工票填写顺序概念，共评组不适用
        rejectSharedTask(etask);
        if (!"1".equals(etask.getTstate())) {
            throw new RuntimeException("仅待评任务可以强制放行护栏");
        }
        String now = FarmTimeTool.getTimeDate14();
        int rows = etaskMapper.forceFlag(etaskId, now, editorLoginname);
        if (rows != 1) {
            throw new RuntimeException("强制放行失败：任务状态已变更，请刷新后重试");
        }
        //一次性放行，提交成功由 clearSubmitFlags 清 0；不推任务态、不重算
        auditService.append("ETASK", etaskId, "FORCE_PREREQ",
                Map.of("forceflag", StringUtils.defaultString(etask.getForceflag())),
                Map.of("forceflag", "1"), null);
    }

    /*--------------------------------- F3-4 管理员任务纠错 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reopen(String etaskId, String reason, String editorLoginname, String newWinEndD8) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法重开任务");
        }
        //审查 M2 修复：先无锁预读做状态初判，再先锁周期行后锁任务行——与强停 stop 的
        //cycle→etask 锁序同向，杜绝两者并发时在已强停周期里复活窗口/任务/共评行（老实现先锁
        //etask、周期态普通读，与强停无共享锁可交错）。锁内终态以 lockCorrectableCycle 为准。
        //独立审查 M1 修复：共评路径在周期锁与任务锁之间插入窗口行锁（见下方 W→E 段）。
        PerfEtask pre = perfEtaskDao.findById(etaskId);
        if (pre == null || "9".equals(pre.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        String sourceState = pre.getTstate();
        if (!"2".equals(sourceState) && !"4".equals(sourceState)) {
            throw new RuntimeException("仅已提交或已关闭的任务可以重开");
        }
        lockCorrectableCycle(pre);
        //独立审查 M1 修复（2026-11-20）：共评重开会联动窗口行（已关窗重开/开窗态顺带改期），
        //窗口行锁必须先于任务行锁——旧顺序 etask→window 与关窗（含 F5 扫描器自动关窗）、
        //共评保存的 window→etask 锁序相反，并发可成 1213 死锁环。组型用无锁预读判定：
        //分组属定义层配置，运行期 GROUPTYPE 不可变。
        PerfGroup preGroup = groupDao.findById(pre.getGroupid());
        boolean shared = preGroup != null && "4".equals(preGroup.getGrouptype());
        PerfCycleWindow window;
        if (shared) {
            //锁内当前读同时承担防御预读（仅开窗 2/已关窗 3 放行），顺带收口"锁前快照判 WSTATE"
            //的同类窄竞态；uk_perf_cycle_window(CYCLEID,UNITID) 唯一键命中，仅记录锁无间隙锁
            window = windowMapper.lockByUnit(pre.getCycleid(), pre.getUnitid());
            if (window == null) {
                throw new RuntimeException("评价窗口不存在，当前操作被拒绝");
            }
            if ("1".equals(window.getWstate())) {
                throw new RuntimeException("评价窗口尚未开放，当前操作被拒绝");
            }
        } else {
            //非共评重开不触碰窗口行，无需窗口锁，维持原无锁防御预读
            window = requireOpenOrClosedWindow(pre);
        }
        PerfEtask etask = perfEtaskDao.lockById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        //F7-S3 刀5b：共评重开的窗口联动（§4.9）——已关窗必须给新的未来截止日同事务 3→2；
        //开窗中留空=不动窗口，给日期=顺带调整本单元窗口截止日（挂账1：任务工作流内开放改期入口）；
        //非共评组一律不受理该参数
        if (shared) {
            applySharedReopenWindow(etask, window, newWinEndD8, editorLoginname);
        } else if (StringUtils.isNotBlank(newWinEndD8)) {
            throw new RuntimeException("仅共评组重开已关窗口时需要新截止日，当前任务无需提供");
        }
        String normalizedReason = normalizeOptionalReason(reason);
        String now = FarmTimeTool.getTimeDate14();
        int claimed = etaskMapper.claimReopen(etask.getId(), now, editorLoginname, normalizedReason);
        if (claimed != 1) {
            throw new RuntimeException("重开失败：任务状态已变更，请刷新后重试");
        }
        //F5（D-78 挂点②）：重开视同新待办，复位催办标记，否则继承 WARNED=1 永远不再被催
        etaskMapper.resetWarnedByTask(etask.getId(), now, editorLoginname);
        //源 2=返工：环评票行/动态行转草稿；源 4=补评：关窗定格不删草稿，原样留存无票动作。
        //共评值在 perf_shared_score 无评价人维度，重开不删值，显式跳过翻票
        if ("2".equals(sourceState) && !shared) {
            flipBackToDraft(etask, etask.getRaterkey(), now);
        }
        //考核表 5→4（开窗期本就 4，返 0 幂等忽略；同表多任务先后纠错仅首次生效）
        sheetMapper.revertToEvalInProgress(etask.getSheetid(), now, editorLoginname);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("tstate", "1");
        after.put("reopenflag", "1");
        after.put("sheet_id", etask.getSheetid());
        if (shared) {
            //F7-S3 刀5b：共评行按 sheet+group 解冻（共同锁内；无定格行零操作），只解本组不涉他组
            int unfrozen = sharedService.unfreezeOnReopen(etask.getId(), etask.getSheetid(),
                    etask.getGroupid(), normalizedReason);
            after.put("shared_unfrozen_rows", unfrozen);
            after.put("window_reopened", "3".equals(window.getWstate()));
            //挂账1：开窗态重开顺带改期的事实留痕（窗口侧另有 WINDOW_RESCHEDULE 明细审计）
            after.put("window_rescheduled",
                    "2".equals(window.getWstate()) && StringUtils.isNotBlank(newWinEndD8));
        }
        auditService.append("ETASK", etask.getId(), "TASK_REOPEN",
                Map.of("tstate", sourceState,
                        "reopenflag", StringUtils.defaultString(etask.getReopenflag()),
                        "closesource", StringUtils.defaultString(etask.getClosesource())),
                after, normalizedReason);
        //P8-3：重开=重新派活，发补派事件（source=REOPEN，单评价人）；事件异常不外抛
        PerfCycle reopenCycle = cycleDao.findById(etask.getCycleid());
        PerfEunit reopenUnit = eunitDao.findById(etask.getUnitid());
        String reopenUnitName = reopenUnit != null ? reopenUnit.getName() : etask.getUnitid();
        String reopenGroupName = preGroup != null ? preGroup.getName() : etask.getGroupid();
        if (reopenCycle != null) {
            eventEmitter.emitWindowSupplement(reopenCycle, reopenGroupName, reopenUnitName,
                    window.getWinend(), List.of(etask.getRaterkey()),
                    org.farm2.perf.event.PerfEventEmitter.SOURCE_REOPEN);
        }
        //口径统一挂重算：补评无票变化时无害（审查 N1）
        registerRecalcAfterCommit(etask.getSheetid());
    }

    /**
     * F7-S3 刀5b 共评重开的窗口联动（§4.9）：
     * 已关窗（WSTATE=3）必须给晚于当前的 yyyyMMdd 截止日，同事务窗口 3→2 并清关窗时间；
     * 开窗中（WSTATE=2）留空=不动窗口，给日期=顺带把本单元窗口截止日改到该日（挂账1：
     * 管理员在任务纠错工作流内即可调期限，无需另去窗口管理改期；起始日保持原值不动）。
     * 两态同一把尺：严格晚于今天，归一当日 23:59:59。
     */
    private void applySharedReopenWindow(PerfEtask etask, PerfCycleWindow window,
                                         String newWinEndD8, String editorLoginname) {
        if ("2".equals(window.getWstate())) {
            if (StringUtils.isBlank(newWinEndD8)) {
                return;
            }
            String winEnd14 = normalizeFutureWinEnd(newWinEndD8);
            String now = FarmTimeTool.getTimeDate14();
            //复用窗口改期 SQL（条件 WSTATE IN 1,2，开窗态天然成立）；起始日传现值只改截止日
            int rows = windowMapper.reschedule(etask.getCycleid(), etask.getUnitid(),
                    window.getWinbegin(), winEnd14, now);
            if (rows != 1) {
                throw new RuntimeException("窗口截止日调整失败：窗口状态已变更，请刷新后重试");
            }
            //期限变化后该单元已催办票复位，按新窗口可再催一次（与独立改期 /window/reschedule 同尺）
            etaskMapper.resetWarnedByWindow(etask.getCycleid(), etask.getUnitid(), now, editorLoginname);
            //窗口侧独立留痕，与窗口管理改期同一审计动作，after 标注来源为重开顺带触发
            Map<String, Object> rescheduleAfter = new LinkedHashMap<>();
            rescheduleAfter.put("unit_id", etask.getUnitid());
            rescheduleAfter.put("wstate", "2");
            rescheduleAfter.put("win_end_before", window.getWinend());
            rescheduleAfter.put("win_end", winEnd14);
            rescheduleAfter.put("via", "TASK_REOPEN");
            auditService.append("CYCLE", etask.getCycleid(), "WINDOW_RESCHEDULE",
                    null, rescheduleAfter, null);
            return;
        }
        String winEnd14 = normalizeFutureWinEnd(newWinEndD8);
        int rows = windowMapper.reopenWindow(etask.getCycleid(), etask.getUnitid(),
                winEnd14, FarmTimeTool.getTimeDate14());
        if (rows != 1) {
            throw new RuntimeException("评价窗口重开失败：窗口状态已变更，请刷新后重试");
        }
    }

    /**
     * yyyyMMdd 入参归一为 yyyyMMdd235959，并断言严格晚于今天（审查 L2：与契约"须晚于当前日期"
     * 同口径，当天即拒，避免给当晚就到点的窗口）。
     */
    private String normalizeFutureWinEnd(String d8) {
        String trimmed = StringUtils.trimToNull(d8);
        if (trimmed == null) {
            throw new RuntimeException("共评组窗口已关闭，重开必须填写新的窗口截止日");
        }
        if (!trimmed.matches("^\\d{8}$")) {
            throw new RuntimeException("窗口截止日格式应为 yyyyMMdd（8 位日期）");
        }
        String today = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        if (trimmed.compareTo(today) <= 0) {
            throw new RuntimeException("新的窗口截止日必须晚于今天");
        }
        return trimmed + "235959";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignSharedRater(String etaskId, String targetRaterKey, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法指派评价人");
        }
        if (StringUtils.isBlank(targetRaterKey)) {
            throw new RuntimeException("请选择新的评价人");
        }
        String target = targetRaterKey.trim();
        PerfEtask etask = lockTaskForCorrect(etaskId);
        //本端点仅共评组受理，反向门禁：非 4 型走老的指定/改派接口
        PerfGroup group = groupDao.findById(etask.getGroupid());
        if (group == null || !"4".equals(group.getGrouptype())) {
            throw new RuntimeException("仅共评组任务适用单人指派，其他组请使用指定/改派接口");
        }
        if (!"1".equals(etask.getTstate())) {
            throw new RuntimeException("仅待评任务可以单人指派；已提交或已关闭的任务请先重开");
        }
        requireCorrectableCycle(etask);
        PerfCycleWindow window = requireOpenOrClosedWindow(etask);
        if (!"2".equals(window.getWstate())) {
            throw new RuntimeException("共评单人指派仅在窗口开放期可用；窗口已关请先重开任务");
        }
        if (target.equals(etask.getRaterkey())) {
            throw new RuntimeException("新评价人与当前评价人相同，无需指派");
        }
        //账号闸：与开窗指派/改派同一把闸
        List<String> enabled = scopeMapper.filterEnabledLoginnames(List.of(target));
        if (enabled.isEmpty()) {
            throw new RuntimeException("评价人 " + target + " 不存在或为停用/离职/接口账号，不能指派");
        }
        //撞键预检：uk_perf_etask_biz(SHEETID,UNITID,RATERKEY)，DuplicateKeyException 兜底保留
        if (etaskMapper.existsByBizKey(etask.getSheetid(), etask.getUnitid(), target) > 0) {
            throw new RuntimeException("目标评价人在该评分单元已有评价任务，不能重复指派");
        }
        Map<String, String> nameMap = etaskFactory.loadNameMap(Set.of(target));
        String targetName = nameMap.getOrDefault(target, target);
        String now = FarmTimeTool.getTimeDate14();
        int claimed;
        try {
            //只过户责任人两列：任务态保持 1、REOPENFLAG 不动；共评值/dynitem 无评价人维度零迁移
            claimed = etaskMapper.reassignSharedRater(etask.getId(), target, targetName, now, editorLoginname);
        } catch (DuplicateKeyException e) {
            throw new RuntimeException("目标评价人在该评分单元已有评价任务，不能重复指派", e);
        }
        if (claimed != 1) {
            throw new RuntimeException("指派失败：任务状态已变更，请刷新后重试");
        }
        auditService.append("ETASK", etask.getId(), "ETASK_ASSIGN",
                Map.of("raterkey", StringUtils.defaultString(etask.getRaterkey()),
                        "ratername", StringUtils.defaultString(etask.getRatername()),
                        "grouptype", "4"),
                Map.of("raterkey", target, "ratername", targetName, "shared_single", "1"), null);
        //不触发重算：共评当前值不随责任人变化，引擎读 perf_shared_score 与 RATERKEY 无关
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reassign(String etaskId, String targetRaterKey, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法改派任务");
        }
        if (StringUtils.isBlank(targetRaterKey)) {
            throw new RuntimeException("请选择新的评价人");
        }
        String target = targetRaterKey.trim();
        PerfEtask etask = lockTaskForCorrect(etaskId);
        //F7-S3 刀5b 四禁：共评组改派走 /shared-assign 单人过户分支（不迁票/动态行）
        rejectSharedTask(etask);
        String sourceState = etask.getTstate();
        if (!"1".equals(sourceState) && !"2".equals(sourceState) && !"4".equals(sourceState)) {
            throw new RuntimeException("当前任务状态不允许改派（跳过占位任务不可改派）");
        }
        requireCorrectableCycle(etask);
        PerfCycleWindow window = requireOpenOrClosedWindow(etask);
        if (target.equals(etask.getRaterkey())) {
            throw new RuntimeException("新评价人与当前评价人相同，无需改派");
        }
        //账号闸：目标必须是启用非接口账号（与开窗指派/台账指派同一把闸）
        List<String> enabled = scopeMapper.filterEnabledLoginnames(List.of(target));
        if (enabled.isEmpty()) {
            throw new RuntimeException("评价人 " + target + " 不存在或为停用/离职/接口账号，不能改派");
        }
        //撞键预检：uk_perf_etask_biz 含 RATERKEY，目标在同（考核表,单元）已有任务即撞；
        //预检与 UPDATE 间有竞态窗口，DuplicateKeyException 兜底仍保留
        if (etaskMapper.existsByBizKey(etask.getSheetid(), etask.getUnitid(), target) > 0) {
            throw new RuntimeException("目标评价人在该评分单元已有评价任务，不能重复改派");
        }
        //D-62：动态行是组级共享池，旧人同组还有在途兄弟任务时过户会误伤，拦截点名整笔不动
        if (etaskMapper.countSiblingTasks(etask.getSheetid(), etask.getGroupid(),
                etask.getRaterkey(), etask.getId()) > 0) {
            throw new RuntimeException("该评价人在同组其他单元还有在途评价任务，请先逐单元处理");
        }
        Map<String, String> nameMap = etaskFactory.loadNameMap(Set.of(target));
        String targetName = nameMap.getOrDefault(target, target);
        //关窗改派给新人特许交票资格（D-34 标记随迁）；开窗改派是普通待评票
        String reopenFlag = "3".equals(window.getWstate()) ? "1" : "0";
        String now = FarmTimeTool.getTimeDate14();
        try {
            //三表迁移顺序：票（0 行合法，已交同语句转草稿）→ 动态行（0 行合法，一律草稿换属主）→ 任务（断言 1）
            scoreMapper.reassignRaterByTask(etask.getCycleid(), etask.getSheetid(), etask.getUnitid(),
                    etask.getRaterkey(), target, now, editorLoginname);
            dynitemMapper.reassignOwnerByScope(etask.getCycleid(), etask.getSheetid(), etask.getGroupid(),
                    etask.getRaterkey(), target, now, editorLoginname);
            int claimed = etaskMapper.reassignRater(etask.getId(), target, targetName,
                    reopenFlag, now, editorLoginname);
            if (claimed != 1) {
                throw new RuntimeException("改派失败：任务状态已变更，请刷新后重试");
            }
            //F5（D-78 挂点③）：新人接手视同新待办，复位催办标记，防旧人已催状态被新人继承
            etaskMapper.resetWarnedByTask(etask.getId(), now, editorLoginname);
        } catch (DuplicateKeyException e) {
            //预检竞态兜底：并发改派/指派撞 etask 或 score 唯一键，转友好文案（全局处理器只给脱敏通用文案）
            throw new RuntimeException("目标评价人在该评分单元已有评价任务，不能重复改派", e);
        }
        //关窗期考核表 5→4，开窗期返 0 幂等
        sheetMapper.revertToEvalInProgress(etask.getSheetid(), now, editorLoginname);
        auditService.append("ETASK", etask.getId(), "TASK_REASSIGN",
                Map.of("raterkey", StringUtils.defaultString(etask.getRaterkey()),
                        "ratername", StringUtils.defaultString(etask.getRatername()),
                        "tstate", sourceState, "wstate", window.getWstate()),
                Map.of("raterkey", target, "ratername", targetName, "reopenflag", reopenFlag), null);
        //引擎只认 SUBMITTED=1 且按 RATERKEY 取票：旧人名下无票、新人票为草稿不计票，自动不重复计票
        registerRecalcAfterCommit(etask.getSheetid());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void manualClose(String etaskId, String reason, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法关闭任务");
        }
        PerfEtask etask = lockTaskForCorrect(etaskId);
        if (!"1".equals(etask.getTstate())) {
            throw new RuntimeException("仅待评任务可以人工关闭");
        }
        PerfCycle cycle = requireCorrectableCycle(etask);
        PerfCycleWindow window = requireOpenOrClosedWindow(etask);
        //D-62：同组有在途兄弟任务时草稿动态行仍共享，拦截（SQL NOT EXISTS 守卫双保险）
        if (etaskMapper.countSiblingTasks(etask.getSheetid(), etask.getGroupid(),
                etask.getRaterkey(), etask.getId()) > 0) {
            throw new RuntimeException("该评价人在同组其他单元还有在途评价任务，请先逐单元处理");
        }
        String normalizedReason = normalizeOptionalReason(reason);
        String now = FarmTimeTool.getTimeDate14();
        //草稿清理同撤任务范式：先注销附件归属再物理删票，防孤儿注册
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        if (!fileValueKeys.isEmpty()) {
            List<PerfScore> drafts = scoreMapper.listDraftByTask(
                    etask.getSheetid(), etask.getUnitid(), etask.getRaterkey());
            attachmentService.cancelByRows(drafts, fileValueKeys);
        }
        scoreMapper.deleteDraftByTask(etask.getSheetid(), etask.getUnitid(), etask.getRaterkey());
        //动态行窄删：只认在途兄弟的 NOT EXISTS 守卫，正式行不动
        dynitemMapper.deleteDraftByOwnerWithGuard(etask.getCycleid(), etask.getSheetid(),
                etask.getGroupid(), etask.getRaterkey(), etask.getId());
        int claimed = etaskMapper.claimManualClose(etask.getId(), now, editorLoginname, normalizedReason);
        if (claimed != 1) {
            throw new RuntimeException("人工关闭失败：任务状态已变更，请刷新后重试");
        }
        //TASK_CLOSE 双 objtype：本处 ETASK；perfsheet /reclose 用 SHEET（SQL COMMENT 注明）
        auditService.append("ETASK", etask.getId(), "TASK_CLOSE",
                Map.of("tstate", "1", "wstate", window.getWstate(),
                        "reopenflag", StringUtils.defaultString(etask.getReopenflag())),
                Map.of("tstate", "4", "closesource", "2"), normalizedReason);
        //台账不联动（归 086 端点、关窗定格收口自愈）；考核表不自动推进，管理员确认后走 /reclose
        registerRecalcAfterCommit(etask.getSheetid());
    }

    /** F3-4 纠错动作行锁取任务（管理员面不校验属主，090 点码在 Controller 闸） */
    private PerfEtask lockTaskForCorrect(String etaskId) {
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        PerfEtask locked = perfEtaskDao.lockById(etaskId.trim());
        if (locked == null || "9".equals(locked.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        return locked;
    }

    /**
     * 刀5 审查 M2：周期行加锁版双终态闸（重开专用）。先于任务行拿周期锁，与强停 stop 的
     * cycle→etask 锁序同向：强停在先则本处阻塞后读到 CSTATE=8 被拒，重开在先则强停等其提交后
     * 统一收口，杜绝已终止周期里复活窗口/任务/共评行。
     */
    private PerfCycle lockCorrectableCycle(PerfEtask etask) {
        return lockEvaluationCycle(etask.getCycleid());
    }

    /** 所有人工票/任务写口的第一把锁：先锁周期，再按既有窗口→任务→考核表顺序。 */
    private PerfCycle lockEvaluationCycle(String cycleId) {
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("评价已收口，原评价写入口已关闭");
        }
        return cycle;
    }

    private PerfCycle lockEvaluationCycleByTaskId(String etaskId) {
        PerfEtask task = perfEtaskDao.findById(etaskId);
        if (task == null || "9".equals(task.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        return lockEvaluationCycle(task.getCycleid());
    }

    /** 改派/人工关闭与重开同走周期行锁，且仅评价收口前可操作。 */
    private PerfCycle requireCorrectableCycle(PerfEtask etask) {
        return lockCorrectableCycle(etask);
    }

    /** F3-4 窗口防御预读：仅开窗(2)/已关窗(3)放行；无窗/待开(1)拒绝 */
    private PerfCycleWindow requireOpenOrClosedWindow(PerfEtask etask) {
        PerfCycleWindow window = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        if (window == null) {
            throw new RuntimeException("评价窗口不存在，当前操作被拒绝");
        }
        if ("1".equals(window.getWstate())) {
            throw new RuntimeException("评价窗口尚未开放，当前操作被拒绝");
        }
        return window;
    }

    /** F3-4 可选原因归一（D-59）：空白（含纯空格）→null（语句显式清 NOTE），超 512 字拒绝 */
    private String normalizeOptionalReason(String reason) {
        String trimmed = StringUtils.trimToNull(reason);
        if (trimmed != null && trimmed.length() > NOTE_MAX_LENGTH) {
            throw new RuntimeException("原因不能超过 " + NOTE_MAX_LENGTH + " 字");
        }
        return trimmed;
    }

    @Override
    public DataResult adminQuery(EtaskAdminQueryDto dataQuery) {
        //D-41：管理员面不加 RATERKEY 硬条，越权防护纯靠 093 点码（Controller 注解，ROLE-EMP 不授）
        DataQuery query = dataQuery == null ? DataQuery.getInstance() : DataQuery.getInstance(dataQuery);
        //L1（D-52 单审）：有效行硬条不信前端——全模块 etask 读 SQL 均硬编码 STATE='1'，
        //本端点成为看板数字对账入口后同口径收口，防将来引入逻辑删（STATE=9）时钻取数静默多于看板
        query.addRule(new SqlRule(" and A.STATE = '1'"));
        //默认物化时间倒序（前端未显式带 sorts 时兜底，与 PerfCycle /query 同范式）
        if (query.getSorts() == null || query.getSorts().isEmpty()) {
            query.addDefaultSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        }
        applyAdminKeywordRules(query, dataQuery);
        applyTstateRule(query, dataQuery);
        applyReopenFlagRule(query, dataQuery);
        DataResult result = perfEtaskDao.queryData(query);
        //D-44：补行级护栏阻塞标记，管理面"强制放行"按钮仅在真会拦票时出现
        enrichPrereqBlocked(result.getData());
        //备注列：NONE 跳过占位补原因（失败台账 FSTATE=3，按周期一次有界查，零 N+1）
        enrichExemptReasons(result.getData());
        //F7-S3 刀6：补组型/填写模式，前端据 FILLMODE 分流环评老窗与共填窗（一次 IN 批量查）
        enrichGroupMode(result.getData());
        return result;
    }

    @Override
    public List<UnitRaterView> listUnitRaters(String etaskId) {
        PerfEtask anchor = requireActiveEtask(etaskId);
        List<PerfEtask> all = etaskMapper.listByKeys(anchor.getCycleid(),
                List.of(SheetUnitKey.of(anchor.getSheetid(), anchor.getUnitid())));
        List<UnitRaterView> views = new ArrayList<>();
        for (PerfEtask t : all) {
            //NONE 占位与已关闭(4)票不是当前评价人；仅待评(1)/已交(2)真人票回显
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())
                    || (!"1".equals(t.getTstate()) && !"2".equals(t.getTstate()))) {
                continue;
            }
            UnitRaterView v = new UnitRaterView();
            v.setEtaskId(t.getId());
            v.setRaterKey(t.getRaterkey());
            v.setRaterName(StringUtils.defaultIfBlank(t.getRatername(), t.getRaterkey()));
            v.setTstate(t.getTstate());
            views.add(v);
        }
        return views;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public EtaskAssignResult assignUnitRaters(String etaskId, List<String> rawRaterKeys, String editorLoginname) {
        if (StringUtils.isBlank(editorLoginname)) {
            throw new RuntimeException("登录态失效，无法指定评价人");
        }
        List<String> wanted = normalizeRaterKeys(rawRaterKeys);
        if (wanted.isEmpty()) {
            //空集合=该单元无人可评，归失败台账「人工跳过」职责，不在本入口混语义
            throw new RuntimeException("请至少保留一名评价人；如需跳过该单元请在失败台账执行人工跳过");
        }
        PerfEtask anchor = requireActiveEtask(etaskId);
        //F7-S3 刀5b 四禁：共评组不支持集合名单编辑，单人过户走 /shared-assign
        rejectSharedTask(anchor);

        //周期门禁：先锁周期再锁窗口，与评价收口同一互斥顺序
        PerfCycle cycle = lockEvaluationCycle(anchor.getCycleid());
        //窗口门禁：锁开窗中行（与退回/关窗抢同一把锁），锁空按无窗/待开/已关分别报错
        lockOpenWindowOrReject(anchor);

        //快照单元有效性（与提交校验同源，杜绝悬空单元直调）
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Scheme.Unit unit = null;
        if (scheme.getUnits() != null) {
            for (Scheme.Unit u : scheme.getUnits()) {
                if (anchor.getUnitid().equals(u.getId())) {
                    unit = u;
                    break;
                }
            }
        }
        if (unit == null) {
            throw new RuntimeException("评价人单元在周期结构快照中不存在，不能处置");
        }
        PerfSheet sheet = sheetDao.findById(anchor.getSheetid());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("关联的考核表不存在或已移除");
        }

        //账号闸：指派对象必须全部是启用非接口账号（与解析取人/台账指派同一把闸）
        List<String> enabled = scopeMapper.filterEnabledLoginnames(wanted);
        if (enabled.size() != wanted.size()) {
            List<String> bad = new ArrayList<>(wanted);
            bad.removeAll(enabled);
            throw new RuntimeException("评价人 " + String.join("、", bad)
                    + " 不存在或为停用/离职/接口账号，不能指派");
        }

        //同键全量票（全 TSTATE 取数，4 态行也要对差量可见，否则只以 uk 裸冲突冒出）
        List<PerfEtask> existing = etaskMapper.listByKeys(cycle.getId(),
                List.of(SheetUnitKey.of(sheet.getId(), unit.getId())));
        Map<String, PerfEtask> realByRater = new LinkedHashMap<>();
        List<String> toDelete = new ArrayList<>();
        List<String> beforeRaters = new ArrayList<>();
        int placeholderRemoved = 0;
        for (PerfEtask t : existing) {
            if (PerfEtaskFactory.NONE_RATER.equals(t.getRaterkey())) {
                //补真人时 NONE 占位必删（同单元 uk 只许一行占位；deleteByIds 允许 TSTATE=3）
                toDelete.add(t.getId());
                placeholderRemoved++;
                continue;
            }
            realByRater.put(t.getRaterkey(), t);
            if ("1".equals(t.getTstate()) || "2".equals(t.getTstate())) {
                beforeRaters.add(t.getRaterkey());
            }
        }

        //移除集：现存真人不在新集合——已交硬拦（先退回），待评撤票，已关闭留着不动（本就不是当前评价人）
        for (Map.Entry<String, PerfEtask> e : realByRater.entrySet()) {
            if (wanted.contains(e.getKey())) {
                continue;
            }
            PerfEtask t = e.getValue();
            if ("2".equals(t.getTstate())) {
                throw new RuntimeException("评价人「" + StringUtils.defaultIfBlank(t.getRatername(), t.getRaterkey())
                        + "」已提交评价，请先退回再移除");
            }
            if ("1".equals(t.getTstate())) {
                toDelete.add(t.getId());
            }
        }

        //新增/重开集：无任何存量票→建待评票；同名关闭票→4→1 重开（撞 uk 的唯一合法路径）；1/2 幂等不动
        List<PerfEtask> toInsert = new ArrayList<>();
        List<String> toReopen = new ArrayList<>();
        for (String key : wanted) {
            PerfEtask t = realByRater.get(key);
            if (t == null) {
                toInsert.add(etaskFactory.buildTask(cycle.getId(), sheet, unit, key));
            } else if ("4".equals(t.getTstate())) {
                toReopen.add(t.getId());
            }
        }

        String now = FarmTimeTool.getTimeDate14();
        //F3-3 审查 M1：撤票先注销附件归属并清草稿票（与对账 runReconcile 同编排），
        //否则被移除评价人的 perf_score 草稿与 PERF_SCORE 注册成孤儿、文件常驻 STATE=1 直到整周期删除
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        Map<String, PerfEtask> etaskById = new LinkedHashMap<>();
        for (PerfEtask t : existing) {
            etaskById.put(t.getId(), t);
        }
        for (String id : toDelete) {
            PerfEtask victim = etaskById.get(id);
            //NONE 占位无草稿无归属，跳过省查询
            if (victim == null || PerfEtaskFactory.NONE_RATER.equals(victim.getRaterkey())) {
                continue;
            }
            if (!fileValueKeys.isEmpty()) {
                List<PerfScore> victimDrafts = scoreMapper.listDraftByTask(
                        victim.getSheetid(), victim.getUnitid(), victim.getRaterkey());
                attachmentService.cancelByRows(victimDrafts, fileValueKeys);
            }
            scoreMapper.deleteDraftByTask(victim.getSheetid(), victim.getUnitid(), victim.getRaterkey());
        }
        //撤票：SQL 带 TSTATE IN('1','3') 硬守卫，行数对账防并发提交被无声物理删除
        if (!toDelete.isEmpty()) {
            int deleted = etaskMapper.deleteByIds(toDelete);
            if (deleted != toDelete.size()) {
                throw new RuntimeException("评价任务状态在调整期间发生变化（可能已提交），请刷新后重试（预期删除 "
                        + toDelete.size() + " 个，实际 " + deleted + " 个）");
            }
        }
        if (!toInsert.isEmpty()) {
            runtimeWriter.insertEtasks(etaskFactory.fillNames(toInsert),
                    FarmUserContextLoader.getCurrentUser());
        }
        if (!toReopen.isEmpty()) {
            //F3-4 N8：reopenByIds 带 CLOSESOURCE='1' 过滤，人工关闭票（=2）不会被自动通道恢复；
            //返行数对账防"提示重开 N 实际 0"假成功，不符点名整笔回滚
            int reopened = etaskMapper.reopenByIds(toReopen, now, editorLoginname);
            if (reopened != toReopen.size()) {
                throw new RuntimeException("存在人工关闭任务未自动恢复，请走任务纠错-重开（预期重开 "
                        + toReopen.size() + " 个，实际 " + reopened + " 个）");
            }
        }

        //台账联动：同键 1/2/3 态统一收口已指派（含 SYSTEM 自动跳过死路），已废弃(4) 不碰
        String firstKey = wanted.get(0);
        Map<String, String> nameMap = etaskFactory.loadNameMap(Set.of(firstKey));
        int failsSettled = resolveFailMapper.settleAssignedByKey(cycle.getId(), sheet.getId(), unit.getId(),
                firstKey, nameMap.getOrDefault(firstKey, firstKey), now, editorLoginname);

        //有真人票落位才推考核表 2→3（9 态 SQL 自身过滤，天然幂等）
        int sheetsAdvanced = 0;
        if (!toInsert.isEmpty() || !toReopen.isEmpty()) {
            sheetsAdvanced = sheetDao.advanceToPendingEval(List.of(sheet.getId()), now);
        }

        //审计：完整记录调整前后评价人集合与各项差量
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("sheetId", sheet.getId());
        before.put("unitId", unit.getId());
        before.put("raters", beforeRaters);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("sheetId", sheet.getId());
        after.put("unitId", unit.getId());
        after.put("raters", wanted);
        after.put("etask_added", toInsert.size());
        after.put("etask_reopened", toReopen.size());
        after.put("etask_removed", toDelete.size() - placeholderRemoved);
        after.put("placeholder_removed", placeholderRemoved);
        after.put("fails_settled", failsSettled);
        auditService.append("ETASK", anchor.getId(), "ETASK_ASSIGN", before, after, null);

        EtaskAssignResult result = new EtaskAssignResult();
        result.setEtaskAdded(toInsert.size());
        result.setEtaskReopened(toReopen.size());
        result.setEtaskRemoved(toDelete.size() - placeholderRemoved);
        result.setPlaceholderRemoved(placeholderRemoved);
        result.setFailsSettled(failsSettled);
        result.setSheetsAdvanced(sheetsAdvanced);
        return result;
    }

    /** D-50 入规一：去空白、去重保序；空数组/纯空白返空集由调用方按业务报错 */
    private static List<String> normalizeRaterKeys(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String key : raw) {
            if (key != null && !key.isBlank() && seen.add(key.trim())) {
                out.add(key.trim());
            }
        }
        return out;
    }

    /** D-50 锚点票存在性校验（管理员面不校验属主） */
    private PerfEtask requireActiveEtask(String etaskId) {
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        PerfEtask etask = perfEtaskDao.findById(etaskId.trim());
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        return etask;
    }

    /**
     * 跳过原因富化：TSTATE=3 的 NONE 占位行按 考核表|单元 成对键回填失败台账的 REASON。
     * 台账缺失/原因为空时置 null，由前端展示兜底文案；同键多行 putIfAbsent 取首条。
     */
    private void enrichExemptReasons(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> exemptCycles = rows.stream()
                .filter(r -> "3".equals(Objects.toString(r.get("TSTATE"), "")))
                .map(r -> Objects.toString(r.get("CYCLEID"), ""))
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (exemptCycles.isEmpty()) {
            return;
        }
        Map<String, Map<String, String>> reasonByCycle = new HashMap<>();
        for (String cid : exemptCycles) {
            Map<String, String> keyed = new HashMap<>();
            for (Map<String, Object> f : resolveFailMapper.listSkippedReasons(cid)) {
                keyed.putIfAbsent(f.get("SID") + "|" + f.get("UID"), Objects.toString(f.get("RSN"), ""));
            }
            reasonByCycle.put(cid, keyed);
        }
        for (Map<String, Object> row : rows) {
            if (!"3".equals(Objects.toString(row.get("TSTATE"), ""))) {
                continue;
            }
            Map<String, String> keyed = reasonByCycle.get(Objects.toString(row.get("CYCLEID"), ""));
            String reason = keyed == null ? null
                    : keyed.get(row.get("SHEETID") + "|" + row.get("UNITID"));
            row.put("EXEMPTREASON", StringUtils.trimToNull(reason));
        }
    }

    /**
     * 两个人名关键字翻译（D-45）：
     * 评价人关键字仅匹配实名票（ANONYMOUS='0'）的 RATERNAME/RATERKEY，匿名票不参与——守 D-43 匿名承诺，
     * 管理员也无法按真名反查匿名归属；被评人关键字先反查 perf_sheet 主键集合再走 WhereInRule，
     * 空命中由 WhereInRule 自动落 NONE 永假，不生成非法 IN ()。
     */
    private void applyAdminKeywordRules(DataQuery query, EtaskAdminQueryDto dataQuery) {
        if (dataQuery == null) {
            return;
        }
        String raterKeyword = StringUtils.trimToNull(dataQuery.getRaterKeyword());
        if (raterKeyword != null) {
            String like = "%" + raterKeyword + "%";
            query.addRule(new SqlRule(
                    " and A.ANONYMOUS = '0' and (A.RATERNAME like ? or A.RATERKEY like ?)", like, like));
        }
        String objKeyword = StringUtils.trimToNull(dataQuery.getObjKeyword());
        if (objKeyword != null) {
            List<String> sheetIds = sheetMapper.searchIdsByKeyword("%" + objKeyword + "%");
            query.addRule(new WhereInRule("A.SHEETID", new java.util.HashSet<>(sheetIds)));
        }
    }

    /**
     * 多任务态合集过滤（D-52 进度看板「应评」钻取）：tstates 非空时按 1/2/3/4 白名单清洗
     * （trim、去空白、去重保序）后拼参数化 WhereInRule——服务端自拼 SQL，不经前端
     * DBRule 比较符白名单（wipeVirus_compara 不收 IN）。入参全为非法/空白值时清洗后为空集，
     * WhereInRule 自动落 NONE 永假查零行，不生成非法 IN ()，也不报错。
     */
    private void applyTstateRule(DataQuery query, EtaskAdminQueryDto dataQuery) {
        if (dataQuery == null || dataQuery.getTstates() == null || dataQuery.getTstates().isEmpty()) {
            return;
        }
        Set<String> allowed = Set.of("1", "2", "3", "4");
        Set<String> states = dataQuery.getTstates().stream()
                .filter(StringUtils::isNotBlank)
                .map(String::trim)
                .filter(allowed::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        query.addRule(new WhereInRule("A.TSTATE", states));
    }

    /**
     * F3-4 D-61 待再关闭钻取：reopenFlag 按 '0'/'1' 白名单清洗后拼参数化等值规则，
     * 非法/空白值忽略不拼（防注入且不误伤全量查询）。
     */
    private void applyReopenFlagRule(DataQuery query, EtaskAdminQueryDto dataQuery) {
        if (dataQuery == null || StringUtils.isBlank(dataQuery.getReopenFlag())) {
            return;
        }
        String flag = dataQuery.getReopenFlag().trim();
        if ("0".equals(flag) || "1".equals(flag)) {
            query.addRule(new SqlRule(" and A.REOPENFLAG = ?", flag));
        }
    }

    /**
     * 行级护栏阻塞标记（D-44）：PREREQBLOCKED=1 表示该待评真人票当前会被填写顺序护栏（D-26）拦截。
     * 判定复用 PrereqGuard 权威口径——无回显源/前置票已终结/FORCEFLAG=1 已放行均判 0，口径零复刻；
     * 同周期快照只装配一次；非待评（TSTATE≠1）与 NONE 系统票直接置 0 不查库；周期缺失无法判定时安全置 0。
     */
    private void enrichPrereqBlocked(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, Scheme> schemeCache = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String tstate = Objects.toString(row.get("TSTATE"), "");
            String raterkey = Objects.toString(row.get("RATERKEY"), "");
            if (!"1".equals(tstate) || "NONE".equals(raterkey)) {
                row.put("PREREQBLOCKED", "0");
                continue;
            }
            String cycleId = Objects.toString(row.get("CYCLEID"), "");
            Scheme scheme = null;
            if (StringUtils.isNotBlank(cycleId)) {
                PerfCycle cycle = cycleDao.findById(cycleId);
                if (cycle != null) {
                    scheme = schemeCache.computeIfAbsent(cycleId,
                            cid -> schemeAssembler.assemble(cycle, Set.of()));
                }
            }
            if (scheme == null) {
                row.put("PREREQBLOCKED", "0");
                continue;
            }
            PerfEtask probe = new PerfEtask();
            probe.setSheetid(Objects.toString(row.get("SHEETID"), ""));
            probe.setUnitid(Objects.toString(row.get("UNITID"), ""));
            probe.setForceflag(Objects.toString(row.get("FORCEFLAG"), "0"));
            PrereqGuard.Result guard = prereqGuard.check(probe, scheme);
            row.put("PREREQBLOCKED", guard.ready() ? "0" : "1");
        }
    }

    /*--------------------------------- 写路径私有辅助 ---------------------------------*/

    /** 行锁取任务并做存在性+属主双校验（草稿/提交共用） */
    /**
     * F7-S3 老票写端点双向门禁：共评组（GROUPTYPE=4）任务只受理 /api/perfshared 专属链路，
     * 防直调老接口往共评任务写 perf_score 暗数据（前端分流不能替代服务端门禁，审查 M3）。
     */
    private void rejectSharedTask(PerfEtask etask) {
        PerfGroup group = groupDao.findById(etask.getGroupid());
        if (group != null && "4".equals(group.getGrouptype())) {
            throw new RuntimeException("共评组任务请使用共评填写接口（/api/perfshared），本接口不受理");
        }
    }

    private PerfEtask lockOwnedTask(String etaskId, String loginname) {
        PerfEtask locked = perfEtaskDao.lockById(etaskId);
        if (locked == null || "9".equals(locked.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        if (!loginname.equals(locked.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return locked;
    }

    /** 无锁取任务并做存在性+属主双校验（撤回前置读取，权威写靠条件 UPDATE） */
    private PerfEtask findOwnedTask(String etaskId, String loginname) {
        PerfEtask etask = perfEtaskDao.findById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return etask;
    }

    /**
     * 2→1 方向统一窗口门禁：先锁开窗中行（与关窗 claim 抢同一把锁），
     * 锁空按 L3 非锁预读区分无窗/待开/已关分别报错，杜绝无锁放行制造 WSTATE=3+TSTATE=1 悬挂。
     */
    private void lockOpenWindowOrReject(PerfEtask etask) {
        List<PerfCycleWindow> locked = windowMapper.lockOpenUnitWindows(
                etask.getCycleid(), List.of(etask.getUnitid()));
        if (!locked.isEmpty()) {
            return;//SQL 已过滤 WSTATE=2，锁内即开窗中
        }
        PerfCycleWindow pre = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        if (pre == null) {
            throw new RuntimeException("评价窗口不存在，当前操作被拒绝");
        }
        if ("1".equals(pre.getWstate())) {
            throw new RuntimeException("评价窗口尚未开放，当前操作被拒绝");
        }
        throw new RuntimeException("评价窗口已关闭，窗口开放期外不可操作；如需修改请联系管理员走任务纠错通道");
    }

    /** 撤回/退回共用：票行与动态行翻回草稿，全部带行数断言防部分翻转 */
    private void flipBackToDraft(PerfEtask etask, String raterKey, String now) {
        List<PerfScore> submittedRows = scoreMapper.listByTask(
                etask.getSheetid(), etask.getUnitid(), raterKey).stream()
                .filter(s -> "1".equals(s.getSubmitted())).toList();
        if (!submittedRows.isEmpty()) {
            int flipped = scoreMapper.markDraft(etask.getSheetid(), etask.getUnitid(), raterKey, now);
            if (flipped != submittedRows.size()) {
                throw new RuntimeException("票行撤回翻转行数不一致，预期 " + submittedRows.size()
                        + " 实际 " + flipped);
            }
        }
        List<String> formalDynIds = dynitemMapper.listIdsByOwner(etask.getCycleid(), etask.getSheetid(),
                etask.getGroupid(), raterKey, ROWSTATE_FORMAL);
        if (!formalDynIds.isEmpty()) {
            int flipped = dynitemMapper.markDraft(formalDynIds, raterKey, now);
            if (flipped != formalDynIds.size()) {
                throw new RuntimeException("动态行撤回翻转行数不一致，预期 " + formalDynIds.size()
                        + " 实际 " + flipped);
            }
        }
    }

    /** afterCommit 注册重算（先例 FlowSegmentServiceImpl）；无事务同步上下文时直调兜底 */
    private void registerRecalcAfterCommit(String sheetId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    recalcService.recalc(sheetId);
                }
            });
        } else {
            recalcService.recalc(sheetId);
        }
    }

    /**
     * D-42 etag 行锁内比对（调用点已在 lockOwnedTask 的 FOR UPDATE 事务内，无竞态窗口）：
     * 客户端 etag 空白=首次保存语义，仅当服务端也无票行（current=null）时接受；
     * 非空则必须与当前 etag 全等，否则报冲突让前端重新取票。
     */
    private void checkEtag(PerfEtask etask, String loginname, String clientEtag) {
        String current = currentEtag(etask, loginname);
        if (StringUtils.isBlank(clientEtag)) {
            if (current != null) {
                throw new RuntimeException("内容已在他处修改，请重新取票");
            }
            return;
        }
        if (!clientEtag.equals(current)) {
            throw new RuntimeException("内容已在他处修改，请重新取票");
        }
    }

    /** 版本 token=该任务票行最大 ETIME（无票行给 null） */
    private String currentEtag(PerfEtask etask, String loginname) {
        return scoreMapper.listByTask(etask.getSheetid(), etask.getUnitid(), loginname).stream()
                .map(PerfScore::getEtime).filter(StringUtils::isNotBlank)
                .max(String::compareTo).orElse(null);
    }

    /*--------------------------------- 装配私有方法 ---------------------------------*/

    private List<TicketView.TicketItem> groupItems(List<PerfScore> rows, Map<String, String> gitemIdMap,
                                                   Map<String, Map<String, List<AttachmentView>>> metasByRow) {
        Map<String, TicketView.TicketItem> byGitem = new LinkedHashMap<>();
        for (PerfScore score : rows) {
            String gitemId = gitemIdMap.get(score.getGroupid() + "|" + score.getIndkey());
            if (gitemId == null) {
                //快照挂接已删：与 Normalizer 同口径跳过，不造孤儿项
                continue;
            }
            TicketView.TicketItem item = byGitem.computeIfAbsent(gitemId, k -> {
                TicketView.TicketItem t = new TicketView.TicketItem();
                t.setGitemId(k);
                t.setIndkey(score.getIndkey());
                t.setRows(new ArrayList<>());
                return t;
            });
            TicketView.Row row = new TicketView.Row();
            row.setDynId(StringUtils.defaultIfBlank(score.getDynid(), "NONE"));
            row.setValues(PerfScoreValues.parse(score.getValuesjson()));
            row.setSubmitted(score.getSubmitted());
            row.setEtime(score.getEtime());
            //F3-3 附件回显（无附件行为 null，前端按 null 兜底；不可变 Map 不接受 null 键，空值防御）
            row.setFileMetas(score.getId() == null ? null : metasByRow.get(score.getId()));
            item.getRows().add(row);
        }
        return new ArrayList<>(byGitem.values());
    }

    /**
     * 动态行视图装配。可见性两条件：
     * ①草稿行（ROWSTATE=1）仅属主可见；②正式行（ROWSTATE=2）仅同单元评价人可读——
     * 注册表 PERF_DYNITEM 按组共享无单元列，跨单元评价人的行由 SHOWUNITS 前排回显承担展示，
     * 不进本视图的"已提交行（只读）"灰条（刀7 修复：旧实现按组全量下发导致跨单元串台且被宇宙裁剪成残行）。
     */
    private List<TicketView.DynRow> loadDynRows(Scheme scheme, PerfEtask etask, String loginname,
                                               Set<String> unitRaterKeys) {
        List<TicketView.DynRow> out = new ArrayList<>();
        //动态行 ID → 属主 raterkey（取匿名化之前的原始值，供附件桥接精确匹配属主票行）
        Map<String, String> ownerRaterByDynId = new LinkedHashMap<>();
        if (scheme.getGitems() == null) {
            return out;
        }
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            if (!"1".equals(gitem.getDynamicadd()) || !etask.getGroupid().equals(gitem.getGroupId())) {
                continue;
            }
            List<PerfDynitem> rows = dynitemMapper.listByScope(
                    etask.getCycleid(), etask.getSheetid(), gitem.getGroupId(), gitem.getIndkey());
            for (PerfDynitem d : rows) {
                boolean mine = loginname.equals(d.getRaterkey());
                //草稿行仅属主可见；他人正式行限同单元（属主自己的行不受单元集合影响）
                if (!mine && (!"2".equals(d.getRowstate()) || !unitRaterKeys.contains(d.getRaterkey()))) {
                    continue;
                }
                TicketView.DynRow view = new TicketView.DynRow();
                view.setId(d.getId());
                view.setIndkey(d.getIndkey());
                view.setValuesjson(d.getValuesjson());
                view.setSortcode(d.getSortcode());
                view.setRowstate(d.getRowstate());
                //M6 核销：匿名单元动态行属主身份不出库（mine 保留，前端增删判定改走 mine）
                view.setRaterkey(PerfAnonymizer.raterKeyOrNull(d.getRaterkey(), etask.getAnonymous()));
                view.setMine(mine);
                out.add(view);
                ownerRaterByDynId.putIfAbsent(d.getId(), d.getRaterkey());
            }
        }
        attachDynRowMetas(scheme, etask, out, ownerRaterByDynId);
        return out;
    }

    /**
     * B 切片：给动态行视图装配附件元数据。附件注册锚是票行 ID 而非动态行 ID，
     * 经"票行 DYNID=动态行 ID"一次 IN 查搭桥后复用 {@link PerfAttachmentService#resolveRowMetas}；
     * 快照无附件型值槽或无可见动态行时短路，与 files 模块零交互；无票行/无注册的动态行不出键。
     *
     * <p><b>双重隔离（审查 S1 修复）</b>：动态行是组级共享池，同一 DYNID 跨单元/跨评价人本就
     * 可能对应多条票（uk_perf_score_biz 含 UNITID/RATERKEY）。SQL 先硬限本单元 UNITID，
     * 服务层再按动态行属主 raterkey 精确匹配属主票行；找不到属主票行宁可不出元数据，
     * 绝不随机取首行，防他单元附件错挂进本单元灰条。
     */
    private void attachDynRowMetas(Scheme scheme, PerfEtask etask, List<TicketView.DynRow> out,
                                   Map<String, String> ownerRaterByDynId) {
        if (out.isEmpty()) {
            return;
        }
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        if (fileValueKeys.isEmpty()) {
            return;
        }
        Set<String> dynIds = new LinkedHashSet<>();
        for (TicketView.DynRow dv : out) {
            dynIds.add(dv.getId());
        }
        //SQL 硬条件带本单元 UNITID：他单元对同一动态行的打分票不会被捞回
        List<PerfScore> scoreRows = scoreMapper.listByDynIds(
                etask.getSheetid(), etask.getUnitid(), dynIds);
        if (scoreRows.isEmpty()) {
            return;
        }
        Map<String, Map<String, List<AttachmentView>>> metasByRow =
                attachmentService.resolveRowMetas(scoreRows, fileValueKeys);
        if (metasByRow.isEmpty()) {
            return;
        }
        //动态行 ID → 属主票行 ID：本单元内再按动态行属主 raterkey 精确匹配，不做随机取首
        Map<String, String> scoreIdByDynId = new LinkedHashMap<>();
        for (PerfScore s : scoreRows) {
            String owner = ownerRaterByDynId.get(s.getDynid());
            if (owner != null && owner.equals(s.getRaterkey())) {
                scoreIdByDynId.putIfAbsent(s.getDynid(), s.getId());
            }
        }
        for (TicketView.DynRow dv : out) {
            String scoreId = scoreIdByDynId.get(dv.getId());
            if (scoreId != null) {
                dv.setFileMetas(metasByRow.get(scoreId));
            }
        }
    }

    private Scheme.Unit findUnit(Scheme scheme, String unitId) {
        if (scheme.getUnits() == null) {
            return null;
        }
        return scheme.getUnits().stream().filter(u -> unitId.equals(u.getId())).findFirst().orElse(null);
    }

    private Map<String, String> buildGitemIdMap(Scheme scheme) {
        Map<String, String> map = new LinkedHashMap<>();
        if (scheme.getGitems() != null) {
            for (Scheme.Gitem g : scheme.getGitems()) {
                map.put(g.getGroupId() + "|" + g.getIndkey(), g.getId());
            }
        }
        return map;
    }
}
