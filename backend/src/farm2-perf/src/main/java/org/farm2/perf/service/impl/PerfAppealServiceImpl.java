package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfAppealLogDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfAppealLog;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRversionItem;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.appeal.EvidenceAnchor;
import org.farm2.perf.dto.appeal.HandlerAppealView;
import org.farm2.perf.dto.appeal.HandlerCandidateView;
import org.farm2.perf.dto.appeal.HandlerTaskPageResult;
import org.farm2.perf.dto.appeal.HandlerTaskView;
import org.farm2.perf.dto.appeal.MineAppealView;
import org.farm2.perf.dto.appeal.NotifyRecord;
import org.farm2.perf.dto.appeal.PerfAppealAssignRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchPurgeRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchVoidRequest;
import org.farm2.perf.dto.appeal.PerfAppealCreateRequest;
import org.farm2.perf.dto.appeal.AppealVersionView;
import org.farm2.perf.dto.appeal.PerfAppealDraftRequest;
import org.farm2.perf.dto.appeal.PerfAppealDraftView;
import org.farm2.perf.dto.appeal.PerfAppealFinishRequest;
import org.farm2.perf.dto.appeal.PerfAppealFinishResult;
import org.farm2.perf.dto.appeal.PerfAppealFinishView;
import org.farm2.perf.dto.appeal.PerfAppealPreviewView;
import org.farm2.perf.dto.appeal.PerfAppealProxyRequest;
import org.farm2.perf.dto.appeal.PerfAppealRestoreRequest;
import org.farm2.perf.dto.appeal.PerfAppealRestoreView;
import org.farm2.perf.dto.appeal.PerfAppealReturnRequest;
import org.farm2.perf.dto.appeal.PerfAppealVoidRequest;
import org.farm2.perf.dto.appeal.ReceiptDetailView;
import org.farm2.perf.dto.appeal.ReceiptLogNode;
import org.farm2.perf.dto.appeal.ReceiptPageResult;
import org.farm2.perf.dto.appeal.ReceiptView;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.dto.cycle.PerfCalibrationPreview;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfCalibrationVersionEntry;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.event.PerfEventEmitter;
import org.farm2.perf.service.PerfAppealServiceInter;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 申诉工单服务实现（P5-R3a/R3b，详设 §20.1~20.5 拍板口径）。
 *
 * <p>R3a 员工侧链路：本人提单/撤回/列表详情/证据上传与受理台代登记；
 * R3b 受理总台：分页/全过程详情/候选人/分派改派/作废/批量作废/物理删除。
 * 纪律：①资格判定读 perf_sheet.RESULTJSON 冻结快照，不查实时 HR；②周期锁内重查 CSTATE=6；
 * ③文本统一 removeEmoji 并按 4000/512 封顶；④只发事件不直发消息；⑤OBJKEY 仅服务端鉴权，
 * 永不进入本人端/总台端 DTO；批量动作经 @Lazy 自代理逐单独立事务。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfAppealServiceImpl implements PerfAppealServiceInter {

    /**
     * 批量编排自注入：经 Spring 代理调用 voidAppeal/purgeOne 的 @Transactional 方法，
     * 保证逐单独立事务、部分失败不连坐（范式同 PerfConfirmServiceImpl.forceConfirm）；
     * 单测由 ReflectionTestUtils 注入自身，mock 下行为等价。
     */
    @Autowired
    @Lazy
    private PerfAppealServiceInter self;

    /** 单工单证据附件数量上限（防海量锚点拖垮 EVIDENCEJSON 与装载） */
    private static final int EVIDENCE_MAX = 20;

    /** 本人时间线可见动作白名单：草稿/恢复等内部动作不下发（§20.5 第 6 条） */
    private static final Set<String> MINE_VISIBLE_LOG_ACTIONS = Set.of(
            PerfAppealConstants.LOG_CREATE, PerfAppealConstants.LOG_ASSIGN,
            PerfAppealConstants.LOG_REASSIGN, PerfAppealConstants.LOG_RETURN,
            PerfAppealConstants.LOG_FINISH, PerfAppealConstants.LOG_WITHDRAW,
            PerfAppealConstants.LOG_VOID, PerfAppealConstants.LOG_CANCEL);

    /** 总台列表骨架规则与默认排序的列别名（PerfAppealDao.queryData 固定 A 别名） */
    private static final String TABLE_ALIAS = "A";
    private static final DateTimeFormatter FMT_14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PerfAppealDao appealDao;
    private final PerfAppealLogDao logDao;
    private final PerfCycleDao cycleDao;
    private final PerfSheetDao sheetDao;
    private final PerfScopeMapper scopeMapper;
    private final ResourceFileServiceInter resourceFileService;
    private final PerfAttachmentService attachmentService;
    private final PerfEventEmitter eventEmitter;
    /** R3b：处理人解析（候选人/零处理人/写口持权硬校） */
    private final PerfAppealHandlerResolver handlerResolver;
    /** R3b：改派/作废时草稿块属主转移 */
    private final PerfRsnapshotChunkDao chunkDao;
    /** R3b：分派窗结果版本数提示 */
    private final PerfRversionDao rversionDao;
    /** R3c：版本"维持原值"标记，按版本影响明细目标行前后值比对 */
    private final PerfRversionItemDao rversionItemDao;
    /** R3b：总台详情草稿快照经块定位读取 */
    private final PerfResultSnapshotService snapshotService;
    /** R3c：办案视图工作台数据复用校准装配（含匿名脱敏单点 fillView），同模块 bean 调用不经 HTTP/点码 */
    private final PerfCalibrationServiceInter calibrationService;
    /**
     * R4a 发布闸第④道结果完整性装配（字段注入避构造器膨胀；该组件只依赖 PerfSheetDao，无循环风险）。
     * buildPublishGateView 用它 loadCycleOutcomes + collectErrors 逐人点名，只收集不抛异常。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private PerfResultCompleteness resultCompleteness;

    /**
     * 门户申诉待办方案名富化（字段注入避构造器膨胀，同 resultCompleteness 范式；
     * 单测经 ReflectionTestUtils 塞 mock）。周期→项目 ID→项目名两次批量窄查，禁逐行点查。
     */
    @Autowired
    private PerfProjectDao perfProjectDao;

    public PerfAppealServiceImpl(PerfAppealDao appealDao, PerfAppealLogDao logDao,
                                 PerfCycleDao cycleDao, PerfSheetDao sheetDao,
                                 PerfScopeMapper scopeMapper,
                                 ResourceFileServiceInter resourceFileService,
                                 PerfAttachmentService attachmentService,
                                 PerfEventEmitter eventEmitter,
                                 PerfAppealHandlerResolver handlerResolver,
                                 PerfRsnapshotChunkDao chunkDao,
                                 PerfRversionDao rversionDao,
                                 PerfRversionItemDao rversionItemDao,
                                 PerfResultSnapshotService snapshotService,
                                 PerfCalibrationServiceInter calibrationService) {
        this.appealDao = appealDao;
        this.logDao = logDao;
        this.cycleDao = cycleDao;
        this.sheetDao = sheetDao;
        this.scopeMapper = scopeMapper;
        this.resourceFileService = resourceFileService;
        this.attachmentService = attachmentService;
        this.eventEmitter = eventEmitter;
        this.handlerResolver = handlerResolver;
        this.chunkDao = chunkDao;
        this.rversionDao = rversionDao;
        this.rversionItemDao = rversionItemDao;
        this.snapshotService = snapshotService;
        this.calibrationService = calibrationService;
    }

    /*--------------------------------- 端点 1：本人提交 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdResult createMine(PerfAppealCreateRequest request, String loginname) {
        String login = requireLogin(loginname);
        if (request == null || StringUtils.isBlank(request.getSheetId())) {
            throw new RuntimeException("缺少考核表参数，无法提交申诉");
        }
        String reason = normalizeText(request.getReason(), PerfAppealConstants.REASON_MAX_LEN, "申诉理由");
        PerfSheet sheet = sheetDao.findById(request.getSheetId());
        if (sheet == null || !PerfAppealConstants.STATE_ACTIVE.equals(sheet.getState())
                || !login.equals(sheet.getObjkey())) {
            throw new RuntimeException("考核表不存在或不属于本人，无法提交申诉");
        }
        PerfCycle cycle = lockPublicCycle(sheet.getCycleid());
        assertWithinAppealDeadline(cycle);
        assertAppealable(sheet);

        PerfAppeal appeal = newAppeal(sheet, cycle, reason,
                PerfAppealConstants.SOURCE_SELF, PerfAppealConstants.CONTACT_SELF, null);
        appeal.setObjkey(login);
        appeal.setObjname(sheet.getObjname());
        List<EvidenceAnchor> anchors = registerEvidence(request.getEvidenceFileIds(), appeal.getId());
        appeal.setEvidencejson(anchors.isEmpty() ? null : JSON.toJSONString(anchors));
        appealDao.insert(appeal);
        submitEvidence(anchors, appeal.getId());

        writeLog(appeal.getId(), PerfAppealConstants.LOG_CREATE, login,
                PerfAppealConstants.NONE, PerfAppealConstants.NONE, null, "本人提交申诉");
        eventEmitter.emitAppealSubmit(appeal, cycle.getName());
        return new IdResult(appeal.getId());
    }

    /*--------------------------------- 端点 2：受理台代登记（界面 R3b） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdResult proxy(PerfAppealProxyRequest request, String operator) {
        String login = requireLogin(operator);
        if (request == null || StringUtils.isBlank(request.getSheetId())) {
            throw new RuntimeException("缺少考核表参数，无法代登记申诉");
        }
        if (!PerfAppealConstants.PROXY_CONTACT_WAYS.contains(
                StringUtils.trimToEmpty(request.getContactway()))) {
            throw new RuntimeException("代登记必须指定合法联系渠道（电话/线下/邮件/其他）");
        }
        String proxyReason = normalizeText(request.getProxyreason(),
                PerfAppealConstants.SHORT_REASON_MAX_LEN, "代登记原因");
        String reason = normalizeText(request.getReason(), PerfAppealConstants.REASON_MAX_LEN, "申诉理由");

        PerfSheet sheet = sheetDao.findById(request.getSheetId());
        if (sheet == null || !PerfAppealConstants.STATE_ACTIVE.equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在，无法代登记申诉");
        }
        PerfCycle cycle = lockPublicCycle(sheet.getCycleid());
        assertWithinAppealDeadline(cycle);
        assertAppealable(sheet);

        PerfAppeal appeal = newAppeal(sheet, cycle, reason,
                PerfAppealConstants.SOURCE_PROXY, request.getContactway().trim(), proxyReason);
        appeal.setObjkey(sheet.getObjkey());
        appeal.setObjname(sheet.getObjname());
        List<NotifyRecord> notifyRecords = normalizeNotifyRecords(request.getNotifyRecords());
        appeal.setNotifyjson(notifyRecords.isEmpty() ? null : JSON.toJSONString(notifyRecords));
        List<EvidenceAnchor> anchors = registerEvidence(request.getEvidenceFileIds(), appeal.getId());
        appeal.setEvidencejson(anchors.isEmpty() ? null : JSON.toJSONString(anchors));
        appealDao.insert(appeal);
        submitEvidence(anchors, appeal.getId());

        writeLog(appeal.getId(), PerfAppealConstants.LOG_CREATE, login,
                PerfAppealConstants.NONE, PerfAppealConstants.NONE, null,
                "受理台代登记申诉（渠道：" + request.getContactway().trim() + "）");
        eventEmitter.emitAppealProxy(appeal, cycle.getName(), currentDisplayName(login));
        return new IdResult(appeal.getId());
    }

    /*--------------------------------- 端点 3：本人列表/详情 ---------------------------------*/

    @Override
    public List<MineAppealView> mineList(String loginname, String cycleId) {
        String login = requireLogin(loginname);
        List<PerfAppeal> rows = appealDao.listMine(login, StringUtils.trimToNull(cycleId));
        //建单人姓名一次批量解析，避免逐单点查（N+1）；查不到的登录名在 displayName 内回落
        LinkedHashSet<String> creatorKeys = new LinkedHashSet<>();
        for (PerfAppeal row : rows) {
            if (StringUtils.isNotBlank(row.getCuserkey())
                    && !PerfAppealConstants.NONE.equals(row.getCuserkey())) {
                creatorKeys.add(row.getCuserkey());
            }
        }
        Map<String, String> nameMap = new LinkedHashMap<>();
        if (!creatorKeys.isEmpty()) {
            for (NameRow nr : scopeMapper.findNameRows(new ArrayList<>(creatorKeys))) {
                nameMap.put(nr.getUserkey(), nr.getName());
            }
        }
        List<MineAppealView> views = new ArrayList<>(rows.size());
        for (PerfAppeal row : rows) {
            views.add(toView(row, false, nameMap));
        }
        return views;
    }

    @Override
    public MineAppealView mineDetail(String appealId, String loginname) {
        String login = requireLogin(loginname);
        if (StringUtils.isBlank(appealId)) {
            throw new RuntimeException("缺少申诉单参数");
        }
        PerfAppeal appeal = appealDao.findMineById(appealId, login);
        if (appeal == null) {
            throw new RuntimeException("申诉单不存在或无权查看");
        }
        //一次查询同时供建单人姓名与时间线使用（CREATE 日志的 cuserkey 即建单人）
        List<PerfAppealLog> logs = logDao.listByAppeal(appealId);
        Map<String, String> nameMap = resolveOperatorNames(logs);
        MineAppealView view = toView(appeal, true, nameMap);
        //证据明细：锚点自带元信息，不回查 files，注销归属后仍可展示提单时快照
        view.setEvidence(readAnchors(appeal.getEvidencejson()));
        view.setEvidenceCount(view.getEvidence().size());
        //进度时间线：仅白名单动作，按日志时间序
        List<MineAppealView.TimelineNode> timeline = new ArrayList<>();
        for (PerfAppealLog log : logs) {
            if (!MINE_VISIBLE_LOG_ACTIONS.contains(log.getAction())) {
                continue;
            }
            MineAppealView.TimelineNode node = new MineAppealView.TimelineNode();
            node.setAction(log.getAction());
            node.setActionName(actionName(log.getAction()));
            node.setCtime(log.getCtime());
            node.setOperatorName(displayName(nameMap, log.getCuserkey()));
            node.setReason(log.getReason());
            timeline.add(node);
        }
        view.setTimeline(timeline);
        return view;
    }

    /*--------------------------------- 端点 4：本人撤回 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void withdraw(String appealId, String loginname) {
        String login = requireLogin(loginname);
        if (StringUtils.isBlank(appealId)) {
            throw new RuntimeException("缺少申诉单参数");
        }
        PerfAppeal appeal = appealDao.findById(appealId);
        if (appeal == null || !PerfAppealConstants.STATE_ACTIVE.equals(appeal.getState())) {
            throw new RuntimeException("申诉单不存在或无权操作");
        }
        //锁周期重查：撤回不设受理截止闸，但仅公示中（CSTATE=6）合法（§20.2 第 4 条）
        PerfCycle cycle = lockPublicCycle(appeal.getCycleid());
        //三渠道终止共同内核（SELF 简路径：属主谓词在 withdrawSelf SQL 内兜底）
        cancelOne(appeal, PerfAppealConstants.CANCEL_SOURCE_SELF, null, login, cycle.getName());
    }

    /*--------------------------------- 端点 5：证据上传（临时文件，注册在提单事务内） ---------------------------------*/

    @Override
    public AttachmentView uploadEvidence(MultipartFile file) {
        //申诉证据无指标级扩展名白名单，exNamesCsv 传空=只走 files 全局白名单与大小校验
        return attachmentService.upload(file, null);
    }

    /*--------------------------------- 端点 6：受理总台分页 ---------------------------------*/

    @Override
    public ReceiptPageResult receipts(DataQuery query) {
        DataQuery dataQuery = query == null ? DataQuery.getInstance() : query;
        //骨架闸与默认排序由服务端单点保证，不信任前端规则
        dataQuery.addRule(new SqlRule(" and " + TABLE_ALIAS + ".STATE = ?", PerfAppealConstants.STATE_ACTIVE));
        dataQuery.addRule(new SqlRule(" and " + TABLE_ALIAS + ".CYCLEID IN "
                + "(SELECT ID FROM PERF_CYCLE WHERE STATE='1' AND ARCHSTATE='0')"));
        dataQuery.addSort(new DBSort(TABLE_ALIAS + ".CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.addSort(new DBSort(TABLE_ALIAS + ".ID", DBSort.SORT_TYPE.DESC));
        DataResult data = appealDao.queryData(dataQuery);

        List<Map<String, Object>> rows = data.getData() == null ? List.of() : data.getData();
        //周期名/方案名与建单人姓名批量预载，避免逐行点查
        Map<String, String> cycleNameMap = loadCycleNames(rows);
        Map<String, String> projectNameMap = loadProjectNames(collectCycleIds(rows));
        Map<String, String> userNameMap = loadUserNames(rows);

        List<ReceiptView> views = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            views.add(toReceiptView(row, cycleNameMap, projectNameMap, userNameMap));
        }
        int handlerCount = handlerResolver.handlerCount(PerfAppealConstants.ACTION_HANDLE);
        ReceiptPageResult page = new ReceiptPageResult();
        page.setRows(views);
        page.setTotalSize(data.getTotalSize());
        page.setTotalPage(data.getTotalPage());
        page.setPage(data.getPage());
        page.setPageSize(data.getPageSize());
        page.setHandlerCount(handlerCount);
        page.setZeroHandler(handlerCount == 0);
        return page;
    }

    /*--------------------------------- 端点 7：总台全过程详情 ---------------------------------*/

    @Override
    public ReceiptDetailView receiptView(String appealId) {
        if (StringUtils.isBlank(appealId)) {
            throw new RuntimeException("缺少申诉单参数");
        }
        PerfAppeal appeal = appealDao.findById(appealId.trim());
        if (appeal == null || !PerfAppealConstants.STATE_ACTIVE.equals(appeal.getState())) {
            throw new RuntimeException("申诉单不存在或无权查看");
        }
        ReceiptDetailView view = new ReceiptDetailView();
        view.setAppealId(appeal.getId());
        view.setCycleId(appeal.getCycleid());
        PerfCycle cycle = cycleDao.findById(appeal.getCycleid());
        if (cycle != null) {
            org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
            view.setCycleName(cycle.getName());
        }
        view.setSheetId(appeal.getSheetid());
        view.setObjname(appeal.getObjname());
        view.setAstate(appeal.getAstate());
        view.setAstateName(astateName(appeal.getAstate(), appeal.getCancelsource()));
        view.setSource(appeal.getSource());
        view.setSourceName(PerfAppealConstants.SOURCE_PROXY.equals(appeal.getSource())
                ? "受理台代登记" : "本人提交");
        view.setContactway(appeal.getContactway());
        view.setProxyreason(appeal.getProxyreason());
        view.setReason(appeal.getReason());
        view.setResolverName(PerfAppealConstants.NONE.equals(appeal.getResolverkey())
                ? null : appeal.getResolvername());
        view.setCreateByName(displayName(null, appeal.getCuserkey()));
        view.setDeadline(appeal.getDeadline());
        view.setCtime(appeal.getCtime());
        view.setFinishtime(appeal.getFinishtime());
        view.setCanceltime(appeal.getCanceltime());
        view.setCancelreason(appeal.getCancelreason());
        view.setCancelsource(appeal.getCancelsource());
        view.setCancelsourceName(PerfEventEmitter.cancelSourceName(appeal.getCancelsource()));
        view.setResult(appeal.getResult());
        if (PerfAppealConstants.ASTATE_PENDING.equals(appeal.getAstate())) {
            view.setQueuePosition(
                    appealDao.countPendingBefore(appeal.getSheetid(), appeal.getCtime(), appeal.getId()) + 1);
        }
        view.setStayText(stayText(appeal.getCtime(), receiptEndTime(appeal)));
        view.setSheetVersionCount(rversionDao.countBySheet(appeal.getSheetid()));
        view.setEvidence(readAnchors(appeal.getEvidencejson()));
        view.setNotifyRecords(readNotifyRecords(appeal.getNotifyjson()));
        view.setLogs(toReceiptLogs(logDao.listByAppeal(appeal.getId())));
        fillDraftSnapshot(appeal, view);
        return view;
    }

    /*--------------------------------- 端点 8：处理候选人 ---------------------------------*/

    @Override
    public List<HandlerCandidateView> handlerCandidates() {
        List<HandlerCandidateView> views = new ArrayList<>();
        for (NameRow row : handlerResolver.findCandidates(PerfAppealConstants.ACTION_HANDLE)) {
            HandlerCandidateView view = new HandlerCandidateView();
            view.setUserKey(row.getUserkey());
            view.setName(row.getName());
            views.add(view);
        }
        return views;
    }

    /*--------------------------------- 端点 9：分派/改派 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assign(String appealId, PerfAppealAssignRequest request, String operator) {
        String login = requireLogin(operator);
        if (request == null || StringUtils.isBlank(request.getResolverKey())) {
            throw new RuntimeException("请选择处理人");
        }
        String targetKey = request.getResolverKey().trim();
        PerfAppeal preRead = loadActiveAppeal(appealId);
        //入口早期闸（用预读）：终态单先拒，状态闸优先于候选人校验，避免已办结/已终止单报出无关权限错误
        if (!PerfAppealConstants.ASTATE_PENDING.equals(preRead.getAstate())
                && !PerfAppealConstants.WRITABLE_ASTATES.contains(preRead.getAstate())) {
            throw new RuntimeException(closedAppealMessage(preRead));
        }
        //锁序固定：周期 → 考核表 → 工单（L1 硬化：锁内 lockById 当前读，不信入口预读状态）
        PerfCycle cycle = lockPublicCycle(preRead.getCycleid());
        lockSheet(preRead.getSheetid());
        if (!handlerResolver.isEnabledHolder(targetKey, PerfAppealConstants.ACTION_HANDLE)) {
            throw new RuntimeException("处理人账号已停用或未持有申诉处理权限，请重新选择");
        }
        String targetName = displayName(null, targetKey);
        String now = FarmTimeTool.getTimeDate14();
        boolean reassigned;
        //等锁期间 saveDraft/returnAppeal 可能改了状态或草稿，分流一律以锁内现态为准
        PerfAppeal appeal = lockAppealRow(appealId);

        if (PerfAppealConstants.ASTATE_PENDING.equals(appeal.getAstate())) {
            reassigned = false;
            int rows;
            try {
                rows = appealDao.assignPending(appeal.getId(), targetKey, targetName, now, login);
            } catch (DuplicateKeyException e) {
                //uk_perf_appeal_work(SHEETID,WORKGUARD)：同 sheet 已有 2/3 态单占修改通道
                throw new RuntimeException("该考核表已有申诉进入处理通道，请先办结或作废当前处理单后再分派");
            }
            if (rows == 0) {
                throw new RuntimeException("申诉单状态已变化，分派失败，请刷新后重试");
            }
            writeLog(appeal.getId(), PerfAppealConstants.LOG_ASSIGN, login,
                    PerfAppealConstants.NONE, targetKey, null, "分派处理人：" + targetName);
        } else if (PerfAppealConstants.WRITABLE_ASTATES.contains(appeal.getAstate())) {
            reassigned = true;
            int rows = appealDao.reassignWritable(appeal.getId(), appeal.getResolverkey(),
                    targetKey, targetName, now, login);
            if (rows == 0) {
                throw new RuntimeException("申诉单状态或处理人已变化，改派失败，请刷新后重试");
            }
            if (StringUtils.isNotBlank(appeal.getDraftmetajson())) {
                //旧处理人草稿：先插日志并把快照块属主 APPEAL→LOG，再清草稿字段（3 态回落 2 态）
                archiveDraftToLog(appeal, PerfAppealConstants.LOG_REASSIGN, login,
                        appeal.getResolverkey(), targetKey, null,
                        "改派处理人：" + targetName + "，原处理人草稿留档");
                int cleared = appealDao.clearDraftForReassign(appeal.getId(), now, login);
                if (cleared == 0) {
                    throw new RuntimeException("申诉单状态已变化，草稿归档失败，请刷新后重试");
                }
            } else {
                writeLog(appeal.getId(), PerfAppealConstants.LOG_REASSIGN, login,
                        appeal.getResolverkey(), targetKey, null, "改派处理人：" + targetName);
            }
        } else {
            throw new RuntimeException(closedAppealMessage(appeal));
        }
        PerfAppeal refreshed = appealDao.findById(appeal.getId());
        eventEmitter.emitAppealAssign(refreshed, cycle.getName(), targetName, reassigned);
    }

    /*--------------------------------- 端点 10：受理台作废 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void voidAppeal(String appealId, PerfAppealVoidRequest request, String operator) {
        String login = requireLogin(operator);
        String reason = normalizeText(request == null ? null : request.getReason(),
                PerfAppealConstants.SHORT_REASON_MAX_LEN, "作废原因");
        //预读仅取不可变的 cycleId/sheetId 加锁，状态/草稿分支一律用锁内当前读（L1 硬化，对齐 finish/STOP）
        PerfAppeal preRead = loadActiveAppeal(appealId);
        PerfCycle cycle = lockPublicCycle(preRead.getCycleid());
        lockSheet(preRead.getSheetid());
        PerfAppeal appeal = lockAppealRow(appealId);

        boolean writable = PerfAppealConstants.WRITABLE_ASTATES.contains(appeal.getAstate());
        if (!PerfAppealConstants.ASTATE_PENDING.equals(appeal.getAstate()) && !writable) {
            throw new RuntimeException(closedAppealMessage(appeal));
        }
        //三渠道终止共同内核（DESK：1 态简路径/2/3 态草稿归档路径在内部按锁内当前态分流）
        cancelOne(appeal, PerfAppealConstants.CANCEL_SOURCE_DESK, reason, login, cycle.getName());
    }

    /*--------------------------------- 批量作废与物理删除 ---------------------------------*/

    @Override
    public PerfBatchResult<Void> batchVoid(PerfAppealBatchVoidRequest request, String operator) {
        String login = requireLogin(operator);
        //统一原因入口先校一次，避免逐条失败给出 N 条相同错误
        String reason = normalizeText(request == null ? null : request.getReason(),
                PerfAppealConstants.SHORT_REASON_MAX_LEN, "作废原因");
        PerfBatchResult<Void> result = new PerfBatchResult<>();
        LinkedHashSet<String> ids = distinctIds(request == null ? null : request.getIds());
        result.setTotal(ids.size());
        PerfAppealVoidRequest single = new PerfAppealVoidRequest();
        single.setReason(reason);
        for (String id : ids) {
            String name = id;
            try {
                PerfAppeal appeal = appealDao.findById(id);
                if (appeal != null) {
                    name = appeal.getObjname();
                }
                //经自代理调用：每条独立事务，一条失败不连坐已提交的其他单
                self.voidAppeal(id, single, login);
                result.addSuccess(id, name, null);
            } catch (RuntimeException ex) {
                result.addFailure(id, name, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void purgeOne(String appealId, String operator) {
        String login = requireLogin(operator);
        PerfAppeal appeal = loadActiveAppeal(appealId);
        if (!PerfAppealConstants.PURGE_ALLOWED_ASTATES.contains(appeal.getAstate())) {
            throw new RuntimeException("仅待受理或已终止的申诉单可物理删除，处理中/已办结单拒绝删除");
        }
        //与归档统一先锁周期；归档后禁止借物理删除口继续清理已留档数据。
        org.farm2.perf.archive.PerfCycleArchiveGuard.lockAndRequireNotArchived(cycleDao, appeal.getCycleid());
        //快照块：工单草稿属主（APPEAL）+ 每条日志留档属主（LOG），按属主双口径清
        chunkDao.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appeal.getId());
        List<PerfAppealLog> logs = logDao.listByAppeal(appeal.getId());
        for (PerfAppealLog logRow : logs) {
            chunkDao.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logRow.getId());
        }
        //附件只注销归属（文件本体走 files 自身生命周期），随后日志→工单顺序物理删
        resourceFileService.cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, appeal.getId());
        logDao.deleteByAppeal(appeal.getId());
        appealDao.physicalDelete(appeal.getId());
        log.info("申诉单物理删除 operator={} appealId={} objname={} astate={}",
                login, appeal.getId(), appeal.getObjname(), appeal.getAstate());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cascadeDeleteCycle(String cycleId) {
        List<PerfAppeal> appeals = appealDao.listByCycle(cycleId);
        if (appeals.isEmpty()) {
            return;
        }
        //收集全部块属主（工单 APPEAL＋日志 LOG），删完做零残留断言
        List<String> appealOwnerIds = new ArrayList<>(appeals.size());
        List<String> logOwnerIds = new ArrayList<>();
        //逐单清理顺序与 purgeOne 同构：工单草稿块→每条日志留档块→证据附件归属→日志行；
        //工单本体在循环外按周期一把物理删（少往返且兼防 STATE 脏行漏网）
        for (PerfAppeal appeal : appeals) {
            String appealId = appeal.getId();
            appealOwnerIds.add(appealId);
            chunkDao.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId);
            List<PerfAppealLog> logs = logDao.listByAppeal(appealId);
            for (PerfAppealLog logRow : logs) {
                logOwnerIds.add(logRow.getId());
                chunkDao.deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, logRow.getId());
            }
            //附件只注销归属（文件本体走 files 自身生命周期），与 purgeOne 同一通道
            resourceFileService.cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, appealId);
            logDao.deleteByAppeal(appealId);
        }
        int deleted = appealDao.deleteByCycleId(cycleId);
        //R3d 刀2 零残留断言：APPEAL/LOG 双属主块必须清空，有残留即抛异常整笔回滚
        List<String> allOwners = new ArrayList<>(appealOwnerIds.size() + logOwnerIds.size());
        allOwners.addAll(appealOwnerIds);
        allOwners.addAll(logOwnerIds);
        List<String> leftover = chunkDao.findOwnerIdsByKindsAndOwners(
                Set.of(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL,
                        PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG),
                allOwners);
        if (!leftover.isEmpty()) {
            throw new RuntimeException("删除周期失败：申诉草稿/日志快照块残留，属主ID=" + leftover);
        }
        log.info("删周期申诉级联 cycleId={} appealCount={} deletedRows={}", cycleId, appeals.size(), deleted);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelOpenByCycleStop(String cycleId, String cycleName, String reason, String operator) {
        //listByCycle 已按 ID 排序：多单加锁顺序全表统一，防并发对撞成跨单行死锁
        List<PerfAppeal> appeals = appealDao.listByCycle(cycleId);
        int canceled = 0;
        for (PerfAppeal row : appeals) {
            if (!PerfAppealConstants.OPEN_ASTATES.contains(row.getAstate())) {
                continue; //4 已办结/5 已终止不动（§7.8 第 4 条）
            }
            //逐单 FOR UPDATE 当前读：等锁后以锁内状态为准，防与办结/作废/改派对撞出僵尸工单
            PerfAppeal locked = appealDao.lockById(row.getId());
            if (locked == null || !PerfAppealConstants.OPEN_ASTATES.contains(locked.getAstate())) {
                continue; //等锁期间已被并发终止/办结，跳过
            }
            cancelOne(locked, PerfAppealConstants.CANCEL_SOURCE_STOP, reason, operator, cycleName);
            canceled++;
        }
        log.info("强停申诉取消 cycleId={} scanned={} canceled={}", cycleId, appeals.size(), canceled);
        return canceled;
    }

    @Override
    public org.farm2.perf.dto.publicity.PerfPublishGateView buildPublishGateView(String cycleId) {
        if (StringUtils.isBlank(cycleId)) {
            throw new RuntimeException("缺少周期参数");
        }
        PerfCycle cycle = cycleDao.findById(cycleId);
        if (cycle == null || !PerfAppealConstants.STATE_ACTIVE.equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        String now = FarmTimeTool.getTimeDate14();
        List<PerfAppeal> openAppeals = appealDao.listOpenByCycle(cycleId);

        org.farm2.perf.dto.publicity.PerfPublishGateView view =
                new org.farm2.perf.dto.publicity.PerfPublishGateView();
        view.setCycleId(cycleId);
        view.setCstate(cycle.getCstate());
        view.setPublishEnd(cycle.getPublishend());
        view.setAppealEnd(cycle.getAppealend());
        boolean publishExpired = org.farm2.perf.utils.PerfPublishGateRules
                .isExpired(cycle.getPublishend(), now);
        boolean appealExpired = org.farm2.perf.utils.PerfPublishGateRules
                .isExpired(cycle.getAppealend(), now);
        view.setPublishExpired(publishExpired);
        view.setAppealExpired(appealExpired);

        int pending = 0;
        int assigned = 0;
        int handling = 0;
        List<org.farm2.perf.dto.publicity.PerfPublishGateView.OpenAppealItem> items =
                new ArrayList<>(openAppeals.size());
        for (PerfAppeal a : openAppeals) {
            switch (a.getAstate()) {
                case PerfAppealConstants.ASTATE_PENDING -> pending++;
                case PerfAppealConstants.ASTATE_ASSIGNED -> assigned++;
                case PerfAppealConstants.ASTATE_HANDLING -> handling++;
                default -> { //OPEN_ASTATES 查询已保证只有 1/2/3，default 防御不入计数
                }
            }
            org.farm2.perf.dto.publicity.PerfPublishGateView.OpenAppealItem item =
                    new org.farm2.perf.dto.publicity.PerfPublishGateView.OpenAppealItem();
            item.setAppealId(a.getId());
            item.setObjname(a.getObjname());
            item.setAstate(a.getAstate());
            item.setAstateName(astateName(a.getAstate(), a.getCancelsource()));
            item.setCtime(a.getCtime());
            //未办结：停留时长=提交到当前时刻
            item.setStayText(stayText(a.getCtime(), now));
            items.add(item);
        }
        view.setItems(items);
        view.setOpenAppealCount(openAppeals.size());
        view.setPendingCount(pending);
        view.setAssignedCount(assigned);
        view.setHandlingCount(handling);
        view.setAppealGateOpen(org.farm2.perf.utils.PerfPublishGateRules
                .appealGateOpen(openAppeals.size()));
        view.setTimeAndAppealReady(org.farm2.perf.utils.PerfPublishGateRules
                .isTimeAndAppealReady(publishExpired, appealExpired, openAppeals.size()));

        //R4a 第④道结果完整性闸：复用下沉后的公共装配，只收集逐人错误不抛异常（视图要点名谁卡住）
        List<PerfResultCompleteness.SheetOutcome> outcomes = resultCompleteness.loadCycleOutcomes(cycleId);
        List<String> completenessErrors = resultCompleteness.collectErrors(outcomes);
        view.setCompletenessErrors(completenessErrors);
        view.setResultComplete(completenessErrors.isEmpty());
        view.setReadyToPublish(view.isTimeAndAppealReady() && completenessErrors.isEmpty());
        //R4a 补发标志：同项目存在考核期间更晚的已发布周期即 true（后端算好，前端不自行查历史）
        view.setLaterPublished(cycleDao.countLaterPublished(
                cycle.getProjectid(), cycle.getEnddate(), cycleId) > 0);
        return view;
    }

    /**
     * 申诉终止共同内核（详设 §20.5 第 1 条：一实现三调用方）。
     * 调用前置：调用方已持周期行锁，入口权限/属主/状态硬校已完成；STOP 调用方还须先
     * appealDao.lockById 持工单当前读锁。DESK/STOP 的条件 UPDATE 自身即行锁，不再重复锁定。
     *
     * <p>落库编排：1 态简路径只翻终止态；2/3 态有草稿先块属主转移 APPEAL→LOG 再清草稿三列、
     * WORKGUARD 置 NULL、DRAFTEDITREV+1。RESOLVERKEY 三渠道均保留作历史责任人；
     * 证据只注销归属不物理删；终态发 PERF_APPEAL.TERMINATE 事件（来源入参区分三渠道）。
     *
     * @param appeal   入口预读（SELF 冲突文案依赖）或锁内当前读工单
     * @param kind     {@link PerfAppealConstants#CANCEL_SOURCE_SELF} / DESK / STOP
     * @param reason   终止原因原文（SELF 传 null；STOP 为强停原因，落库前拼线下救济后缀）
     * @param operator 操作人 loginname
     * @param cycleName 事件参数用周期名
     */
    private void cancelOne(PerfAppeal appeal, String kind, String reason,
                           String operator, String cycleName) {
        String now = FarmTimeTool.getTimeDate14();
        if (PerfAppealConstants.CANCEL_SOURCE_SELF.equals(kind)) {
            //SELF 简路径：仅 1 态、SOURCE=1、本人三谓词在 SQL 内兜底；不碰草稿/通道/EDITREV
            int rows = appealDao.withdrawSelf(appeal.getId(), operator, now, operator);
            if (rows == 0) {
                throw new RuntimeException(withdrawConflictMessage(appeal, operator));
            }
            writeLog(appeal.getId(), PerfAppealConstants.LOG_WITHDRAW, operator,
                    PerfAppealConstants.NONE, PerfAppealConstants.NONE, null, "本人撤回申诉");
        } else {
            boolean stop = PerfAppealConstants.CANCEL_SOURCE_STOP.equals(kind);
            String logAction = stop
                    ? PerfAppealConstants.LOG_CANCEL : PerfAppealConstants.LOG_VOID;
            //CANCELREASON：STOP 拼线下救济提示并封顶 512；DESK 原文直存；日志 REASON 列存原文
            String dbReason = stop ? buildStopCancelReason(reason) : reason;
            int rows;
            if (PerfAppealConstants.ASTATE_PENDING.equals(appeal.getAstate())) {
                writeLog(appeal.getId(), logAction, operator,
                        PerfAppealConstants.NONE, PerfAppealConstants.NONE, reason,
                        stop ? "周期强停取消申诉" : "受理台作废");
                rows = appealDao.cancelPending(appeal.getId(), kind, dbReason, now, operator);
            } else {
                //2/3 态：有草稿先归档（块属主转 LOG 留档），专用 SQL 清草稿并释放 WORKGUARD
                if (StringUtils.isNotBlank(appeal.getDraftmetajson())) {
                    archiveDraftToLog(appeal, logAction, operator,
                            appeal.getResolverkey(), PerfAppealConstants.NONE, reason,
                            stop ? "周期强停取消申诉，处理中草稿留档" : "受理台作废，处理中草稿留档");
                } else {
                    writeLog(appeal.getId(), logAction, operator,
                            appeal.getResolverkey(), PerfAppealConstants.NONE, reason,
                            stop ? "周期强停取消申诉" : "受理台作废");
                }
                rows = appealDao.cancelWritable(appeal.getId(), kind, dbReason, now, operator);
            }
            if (rows == 0) {
                throw new RuntimeException(stop
                        ? "申诉单状态已变化，强停取消失败，请刷新后重试"
                        : "申诉单状态已变化，作废失败，请刷新后重试");
            }
        }
        //证据只注销归属不物理删（D4：随终止级联注销）
        resourceFileService.cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, appeal.getId());
        PerfAppeal refreshed = appealDao.findById(appeal.getId());
        eventEmitter.emitAppealTerminate(refreshed, cycleName, kind, reason);
    }

    /**
     * 强停终止原因装配（D9：强停取消原因带线下救济渠道）：强停原因原文＋固定救济提示，
     * 总长封 512，超长时截断原因正文、保住提示尾巴；完整原文另存处理日志 REASON 列。
     */
    static String buildStopCancelReason(String rawReason) {
        String reason = StringUtils.defaultString(rawReason);
        int maxBody = PerfAppealConstants.SHORT_REASON_MAX_LEN
                - PerfAppealConstants.STOP_RELIEF_SUFFIX.length();
        String body = reason.length() > maxBody ? reason.substring(0, maxBody) : reason;
        return body + PerfAppealConstants.STOP_RELIEF_SUFFIX;
    }

    @Override
    public PerfBatchResult<Void> batchPurge(PerfAppealBatchPurgeRequest request, String operator) {
        String login = requireLogin(operator);
        PerfBatchResult<Void> result = new PerfBatchResult<>();
        LinkedHashSet<String> ids = distinctIds(request == null ? null : request.getIds());
        result.setTotal(ids.size());
        for (String id : ids) {
            String name = id;
            try {
                PerfAppeal appeal = appealDao.findById(id);
                if (appeal != null) {
                    name = appeal.getObjname();
                }
                self.purgeOne(id, login);
                result.addSuccess(id, name, null);
            } catch (RuntimeException ex) {
                result.addFailure(id, name, ex.getMessage());
            }
        }
        return result;
    }

    /*--------------------------------- 端点 11：处理人任务列表（R3c） ---------------------------------*/

    @Override
    public HandlerTaskPageResult tasks(DataQuery query, String loginname) {
        String login = requireLogin(loginname);
        //硬校第 1/2 步：注解只挡第一道门，会话期间撤权/停用在此当前读再拒
        assertEnabledHolder(login);
        DataQuery dataQuery = query == null ? DataQuery.getInstance() : query;
        //安全硬条服务端单点补：骨架与属主（RESOLVERKEY）不信前端规则，状态/检索规则由 Controller 参数化注入
        dataQuery.addRule(new SqlRule(" and " + TABLE_ALIAS + ".STATE = ?",
                PerfAppealConstants.STATE_ACTIVE));
        dataQuery.addRule(new SqlRule(" and " + TABLE_ALIAS + ".RESOLVERKEY = ?", login));
        dataQuery.addRule(new SqlRule(" and " + TABLE_ALIAS + ".CYCLEID IN "
                + "(SELECT ID FROM PERF_CYCLE WHERE STATE='1' AND ARCHSTATE='0')"));
        dataQuery.addSort(new DBSort(TABLE_ALIAS + ".CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.addSort(new DBSort(TABLE_ALIAS + ".ID", DBSort.SORT_TYPE.DESC));
        DataResult data = appealDao.queryData(dataQuery);

        List<Map<String, Object>> rows = data.getData() == null ? List.of() : data.getData();
        //周期批量预载（writable 判定要用 CSTATE，不只是名称），免逐行点查
        LinkedHashSet<String> cycleIds = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            String cycleId = str(row, "CYCLEID");
            if (StringUtils.isNotBlank(cycleId)) {
                cycleIds.add(cycleId);
            }
        }
        Map<String, PerfCycle> cycleMap = new LinkedHashMap<>();
        if (!cycleIds.isEmpty()) {
            //三列窄查（含 CSTATE）：本方法下游 writable 派生与 taskBlockReason 都要读周期态，
            //误用两列 findByIds 会拿到 cstate=null，Set.of contains(null) 直接 NPE（真机 2026-11-24 实踩）
            for (PerfCycle cycle : cycleDao.findIdNameCstateByIds(new ArrayList<>(cycleIds))) {
                cycleMap.put(cycle.getId(), cycle);
            }
        }
        //门户处理台待办方案名富化：与受理台同范式两次窄查，软删项目落空为 null
        Map<String, String> projectNameMap = loadProjectNames(cycleIds);
        HandlerTaskPageResult page = new HandlerTaskPageResult();
        List<HandlerTaskView> views = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            views.add(toTaskView(row, cycleMap, projectNameMap));
        }
        page.setRows(views);
        page.setTotalSize(data.getTotalSize());
        page.setTotalPage(data.getTotalPage());
        page.setPage(data.getPage());
        page.setPageSize(data.getPageSize());
        return page;
    }

    /*--------------------------------- 端点 12：处理人办案视图（R3c） ---------------------------------*/

    @Override
    public HandlerAppealView handleView(String appealId, String loginname) {
        String login = requireLogin(loginname);
        assertEnabledHolder(login);
        PerfAppeal appeal = loadActiveAppeal(appealId);
        //硬校第 3 步属主硬条：NONE 哨兵与他人一律拒绝（1 态无处理人，自然被挡）
        if (PerfAppealConstants.NONE.equals(appeal.getResolverkey())
                || !login.equals(appeal.getResolverkey())) {
            throw new RuntimeException("该申诉处理任务不属于当前登录人，无权查看");
        }
        //硬校第 4 步状态闸（读口覆盖 2~5；1 态在上一条已挡，脏数据防御）
        if (!Set.of(PerfAppealConstants.ASTATE_ASSIGNED, PerfAppealConstants.ASTATE_HANDLING,
                PerfAppealConstants.ASTATE_FINISHED, PerfAppealConstants.ASTATE_TERMINATED)
                .contains(appeal.getAstate())) {
            throw new RuntimeException("申诉单尚未分派处理，无权查看处理视图");
        }
        PerfCycle cycle = cycleDao.findById(appeal.getCycleid());
        HandlerAppealView view = new HandlerAppealView();
        view.setAppealId(appeal.getId());
        view.setCycleId(appeal.getCycleid());
        if (cycle != null) {
            org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
            view.setCycleName(cycle.getName());
        }
        view.setSheetId(appeal.getSheetid());
        view.setObjname(appeal.getObjname());
        view.setAstate(appeal.getAstate());
        view.setAstateName(astateName(appeal.getAstate(), appeal.getCancelsource()));
        view.setSource(appeal.getSource());
        view.setSourceName(PerfAppealConstants.SOURCE_PROXY.equals(appeal.getSource())
                ? "受理台代登记" : "本人提交");
        view.setContactway(appeal.getContactway());
        view.setProxyreason(appeal.getProxyreason());
        view.setReason(appeal.getReason());
        view.setCreateByName(displayName(null, appeal.getCuserkey()));
        view.setDeadline(appeal.getDeadline());
        view.setCtime(appeal.getCtime());
        view.setFinishtime(appeal.getFinishtime());
        view.setCanceltime(appeal.getCanceltime());
        view.setCancelreason(appeal.getCancelreason());
        view.setCancelsource(appeal.getCancelsource());
        view.setCancelsourceName(PerfEventEmitter.cancelSourceName(appeal.getCancelsource()));
        view.setResult(appeal.getResult());
        view.setStayText(stayText(appeal.getCtime(), receiptEndTime(appeal)));
        view.setSheetVersionCount(rversionDao.countBySheet(appeal.getSheetid()));
        view.setEvidence(readAnchors(appeal.getEvidencejson()));
        view.setLogs(toReceiptLogs(logDao.listByAppeal(appeal.getId())));
        view.setNotifyRecords(readNotifyRecords(appeal.getNotifyjson()));
        //草稿授权面：handle 是两个可读草稿面之一（另一个是总台 receipt-view）
        DraftParts parts = readDraftParts(appeal);
        view.setDraftPresent(parts.isPresent());
        view.setDraftTime(parts.getDraftTime());
        view.setDraftRev(parts.getDraftRev());
        //无草稿也必须回传真实编辑版本（库列 NOT NULL DEFAULT 0）：退回/恢复窗拿它当乐观锁期望值，
        //下发 null 会被前端守卫静默拦截（真机"确认退回无反应"根因）；有草稿时 parts 本就取同列，值等价
        view.setDraftEditRev(parts.isPresent() ? parts.getDraftEditRev()
                : (appeal.getDrafteditrev() == null ? 0 : appeal.getDrafteditrev()));
        view.setDraftSnapshots(parts.getSnapshots());
        //写口闸预演：读口本身在 6/7/8 都开放，仅 writable 控制前端只读/可编辑
        boolean writable = isWritable(appeal, cycle, true);
        view.setWritable(writable);
        view.setWritableBlockReason(writable ? null : writableBlockReason(appeal, cycle));
        //工作台同构数据：复用校准装配（assertResultCycle 放行 5/6/7/8；匿名脱敏 fillView 单点）
        view.setWorkbench(calibrationService.sheet(appeal.getSheetid()));
        return view;
    }

    /*--------------------------------- 端点 13：保存处理草稿（R3c） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfAppealDraftView saveDraft(String appealId, PerfAppealDraftRequest request, String loginname) {
        if (request == null) {
            throw new RuntimeException("草稿内容不能为空");
        }
        if (request.getExpectedDraftEditRev() == null) {
            throw new RuntimeException("缺少草稿编辑版本参数 expectedDraftEditRev，请刷新办案窗后重试");
        }
        String login = requireLogin(loginname);
        PerfAppeal appeal = loadWritableAppeal(appealId, login);
        PerfCycle cycle = requirePublicityCycle(appeal);
        if (!appeal.getSheetid().equals(StringUtils.trimToNull(request.getSheetId()))) {
            throw new RuntimeException("草稿考核表与申诉工单不一致，拒绝保存");
        }
        PerfAppealDraftView view = persistDraft(appeal, request, login, cycle,
                request.getExpectedDraftEditRev(),
                PerfAppealConstants.LOG_SAVE_DRAFT, draftSummary(request));
        view.setHandling(true);
        return view;
    }

    /**
     * 草稿落库公共段（保存/恢复共用）：新块先插→条件 UPDATE（四谓词，0 行中文冲突）→
     * 成功后旧 SNAPID 作用域 GC→写日志。调用方负责写口硬校与请求组装。
     */
    private PerfAppealDraftView persistDraft(PerfAppeal appeal, PerfAppealDraftRequest request,
                                             String login, PerfCycle cycle, Integer expectedEditRev,
                                             String logAction, String logContent) {
        String now = FarmTimeTool.getTimeDate14();
        //GC 时序第一步预备：先记下旧 SNAPID（首存为空），新块落库、条件 UPDATE 成功后才按作用域删旧块
        List<String> oldSnapIds = collectSnapIds(appeal.getDraftmetajson());
        //新草稿单键 DRAFT 分块落库（同事务：后续条件 UPDATE 失败回滚时新块一并回滚，不留孤儿）
        String savedMeta = snapshotService.save(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL,
                appeal.getId(), Map.of(PerfAppealConstants.DRAFT_SNAPSHOT_KEY, request));
        JSONObject meta = JSON.parseObject(savedMeta);
        meta.put(PerfAppealConstants.DRAFT_META_VERSION_KEY,
                PerfAppealConstants.DRAFT_META_SCHEMA_VERSION);
        String metaJson = meta.toJSONString();

        //四谓词同句：本人＋2/3 态＋编辑版本匹配，0 行=被改派/作废/他人已保存/ABA 旧版本，统一中文冲突
        int rows = appealDao.saveDraft(appeal.getId(), login, expectedEditRev, metaJson,
                cycle.getResultrev(), now, login);
        if (rows == 0) {
            throw new RuntimeException("申诉单状态或草稿版本已变化（可能已被改派、作废或在他处保存），请刷新后重试");
        }
        //更新成功后才 GC：deleteBySnapIdScoped 双属主谓词，已转日志留档的块删不动
        for (String oldSnapId : oldSnapIds) {
            chunkDao.deleteBySnapIdScoped(oldSnapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appeal.getId());
        }
        writeLog(appeal.getId(), logAction, login,
                PerfAppealConstants.NONE, PerfAppealConstants.NONE, null, logContent);

        PerfAppealDraftView view = new PerfAppealDraftView();
        view.setAppealId(appeal.getId());
        view.setDraftEditRev(expectedEditRev + 1);
        view.setDraftRev(cycle.getResultrev());
        view.setDraftTime(now);
        return view;
    }

    /*--------------------------------- 端点 14：草稿试算预览（R3c） ---------------------------------*/

    @Override
    public PerfAppealPreviewView previewDraft(String appealId, PerfAppealDraftRequest request,
                                               String loginname) {
        if (request == null) {
            throw new RuntimeException("预览内容不能为空");
        }
        String login = requireLogin(loginname);
        PerfAppeal appeal = loadWritableAppeal(appealId, login);
        PerfCycle cycle = requirePublicityCycle(appeal);
        if (!appeal.getSheetid().equals(StringUtils.trimToNull(request.getSheetId()))) {
            throw new RuntimeException("预览考核表与申诉工单不一致，拒绝试算");
        }
        //转校准同构请求：coef 恒不设置（申诉 DTO 无此字段，系数归校准环节），试算链路零改动复用
        PerfCalibrationRequest calcRequest = new PerfCalibrationRequest();
        calcRequest.setSheetId(request.getSheetId());
        calcRequest.setResultRev(cycle.getResultrev());
        calcRequest.setScoreChanges(request.getScoreChanges() == null ? List.of() : request.getScoreChanges());
        calcRequest.setSharedChanges(request.getSharedChanges() == null ? List.of() : request.getSharedChanges());
        calcRequest.setDynOps(request.getDynOps() == null
                ? new PerfCalibrationRequest.DynOps() : request.getDynOps());
        calcRequest.setExpectedInputTimes(request.getExpectedInputTimes() == null
                ? Map.of() : request.getExpectedInputTimes());
        //strict=false：草稿允许半成品，必填不全进 validationErrors 显红不硬抛；withTrace=true 给目标人开留痕
        PerfCalibrationPreview preview = calibrationService.simulateDraft(calcRequest, false, true);

        boolean stale = appeal.getDraftrev() != null
                && !appeal.getDraftrev().equals(cycle.getResultrev());
        if (stale) {
            preview.getWarnings().add(0, "全场结果版本已由 v" + appeal.getDraftrev() + " 变化到 v"
                    + cycle.getResultrev() + "，本次预览按最新版本计算；保存草稿可同步基准版本");
        }
        PerfAppealPreviewView view = new PerfAppealPreviewView();
        view.setAppealId(appeal.getId());
        view.setDraftEditRev(appeal.getDrafteditrev());
        view.setResultRevStale(stale);
        view.setDraftRev(appeal.getDraftrev());
        view.setCurrentResultRev(cycle.getResultrev());
        view.setPreview(preview);
        return view;
    }

    /*--------------------------------- 端点 15：可恢复版本列表（R3c） ---------------------------------*/

    @Override
    public List<AppealVersionView> restoreVersions(String appealId, String loginname) {
        String login = requireLogin(loginname);
        PerfAppeal appeal = loadWritableAppeal(appealId, login);
        requirePublicityCycle(appeal);
        //只列本 sheet 主版本（MAIN）；LINK 是他人版本中的联动明细，不能作为恢复来源
        List<AppealVersionView> views = new ArrayList<>();
        for (PerfCalibrationVersionEntry entry : calibrationService.versions(appeal.getSheetid())) {
            if (!"MAIN".equals(entry.getRelation()) || entry.getVersion() == null) {
                continue;
            }
            PerfRversion version = entry.getVersion();
            if (!PerfAppealConstants.STATE_ACTIVE.equals(version.getState())) {
                continue;
            }
            AppealVersionView view = new AppealVersionView();
            view.setVersionId(version.getId());
            view.setVersionNo(version.getVersionno());
            view.setSource(version.getSource());
            view.setSourceName(versionSourceName(version.getSource()));
            view.setResultRev(version.getResultrev());
            view.setReason(version.getReason());
            view.setCtime(version.getCtime());
            view.setRelation(entry.getRelation());
            view.setChanged(versionChanged(version));
            views.add(view);
        }
        return views;
    }

    /**
     * 版本是否带来目标人实际结果变化：评价收口/校准版本恒 true；申诉办结版本（SOURCE=2）
     * 按影响明细目标行（impacttype=1）五组前后值比对，全等即零修改"维持原值"；查不到明细防御性按已变化处理。
     */
    private boolean versionChanged(PerfRversion version) {
        if (!"2".equals(version.getSource())) {
            return true;
        }
        return rversionItemDao.listByVersion(version.getId()).stream()
                .filter(item -> "1".equals(item.getImpacttype()))
                .findFirst()
                .map(PerfAppealServiceImpl::targetResultChanged)
                .orElse(true);
    }

    private static boolean targetResultChanged(PerfRversionItem item) {
        BigDecimal beforeScore = item.getBeforescore();
        BigDecimal afterScore = item.getAfterscore();
        boolean scoreChanged = beforeScore == null ? afterScore != null
                : afterScore == null || beforeScore.compareTo(afterScore) != 0;
        return scoreChanged
                || !Objects.equals(item.getBeforegrade(), item.getAftergrade())
                || !Objects.equals(item.getBeforeorigrade(), item.getAfterorigrade())
                || !Objects.equals(item.getBeforerank(), item.getAfterrank())
                || !Objects.equals(item.getBeforepending(), item.getAfterpending());
    }

    /*--------------------------------- 端点 16：历史版本恢复进草稿（R3c） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfAppealRestoreView restore(String appealId, PerfAppealRestoreRequest request, String loginname) {
        if (request == null || StringUtils.isBlank(request.getVersionId())) {
            throw new RuntimeException("请选择要恢复的历史版本");
        }
        if (request.getExpectedDraftEditRev() == null) {
            throw new RuntimeException("缺少草稿编辑版本参数 expectedDraftEditRev，请刷新办案窗后重试");
        }
        String login = requireLogin(loginname);
        PerfAppeal appeal = loadWritableAppeal(appealId, login);
        PerfCycle cycle = requirePublicityCycle(appeal);
        PerfRversion version = rversionDao.findById(request.getVersionId().trim());
        if (version == null || !PerfAppealConstants.STATE_ACTIVE.equals(version.getState())) {
            throw new RuntimeException("历史版本不存在或已失效，无法恢复");
        }
        if (!appeal.getSheetid().equals(version.getSheetid())) {
            throw new RuntimeException("该版本不属于本申诉考核表，拒绝恢复");
        }
        //AFTERINPUT=版本办结后的完整人工输入（快照块号/字节数/SHA-256 校验由 snapshotService 兜底）
        String rawInput = snapshotService.read(version.getSnapjson(), "AFTERINPUT");
        Map<String, Object> afterInput = JSON.parseObject(rawInput);
        PerfCalibrationSheetView current = calibrationService.sheet(appeal.getSheetid());
        PerfAppealDraftRequest draftRequest =
                PerfAppealRestoreAssembler.assemble(afterInput, current, appeal.getSheetid());
        draftRequest.setExpectedDraftEditRev(request.getExpectedDraftEditRev());

        PerfAppealDraftView saved = persistDraft(appeal, draftRequest, login, cycle,
                request.getExpectedDraftEditRev(), PerfAppealConstants.LOG_RESTORE,
                "恢复历史版本 v" + version.getVersionno()
                        + "（" + versionSourceName(version.getSource()) + "），不恢复人员系数");

        PerfAppealRestoreView view = new PerfAppealRestoreView();
        view.setAppealId(saved.getAppealId());
        view.setDraftEditRev(saved.getDraftEditRev());
        view.setDraftRev(saved.getDraftRev());
        view.setDraftTime(saved.getDraftTime());
        view.setHandling(true);
        view.setRestoredVersionId(version.getId());
        view.setRestoredVersionNo(version.getVersionno());
        return view;
    }

    /*--------------------------------- 端点 17：退回受理（R3c） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void returnAppeal(String appealId, PerfAppealReturnRequest request, String loginname) {
        if (request == null) {
            throw new RuntimeException("退回内容不能为空");
        }
        if (request.getExpectedDraftEditRev() == null) {
            throw new RuntimeException("缺少草稿编辑版本参数 expectedDraftEditRev，请刷新办案窗后重试");
        }
        String reason = normalizeText(request.getReason(),
                PerfAppealConstants.SHORT_REASON_MAX_LEN, "退回原因");
        String opinion = StringUtils.trimToNull(request.getOpinion());
        if (opinion != null && opinion.length() > PerfAppealConstants.SHORT_REASON_MAX_LEN) {
            throw new RuntimeException("处理意见最长 " + PerfAppealConstants.SHORT_REASON_MAX_LEN + " 字");
        }
        String login = requireLogin(loginname);
        PerfAppeal appeal = loadWritableAppeal(appealId, login);
        requirePublicityCycle(appeal);
        String content = "退回受理：" + reason + (opinion == null ? "" : "；处理意见：" + opinion);

        if (StringUtils.isNotBlank(appeal.getDraftmetajson())) {
            //有草稿：块属主先转日志留档（大草稿保留分块引用），再条件 UPDATE 清场
            archiveDraftToLog(appeal, PerfAppealConstants.LOG_RETURN, login,
                    login, PerfAppealConstants.NONE, reason, content);
        } else {
            writeLog(appeal.getId(), PerfAppealConstants.LOG_RETURN, login,
                    login, PerfAppealConstants.NONE, reason, content);
        }
        int rows = appealDao.returnToPending(appeal.getId(), login,
                request.getExpectedDraftEditRev(), FarmTimeTool.getTimeDate14(), login);
        if (rows == 0) {
            throw new RuntimeException("申诉单状态或草稿版本已变化，退回失败，请刷新后重试");
        }
    }

    /*--------------------------------- 端点 18：办结（R3c，最重一刀） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PerfAppealFinishView finish(String appealId, PerfAppealFinishRequest request, String loginname) {
        if (request == null) {
            throw new RuntimeException("办结内容不能为空");
        }
        if (request.getExpectedDraftEditRev() == null) {
            throw new RuntimeException("缺少草稿编辑版本参数 expectedDraftEditRev，请刷新办案窗后重试");
        }
        //处理意见必填（§7.5 第 4 条）：emoji 清洗后封顶 4000，全文存工单 RESULT
        String opinion = normalizeText(request.getResult(),
                PerfAppealConstants.RESULT_MAX_LEN, "处理意见");
        String login = requireLogin(loginname);
        assertEnabledHolder(login);
        PerfAppeal preloaded = loadActiveAppeal(appealId);

        //锁序固定（§7.9 第 1 条）：周期→目标 sheet→申诉单，等待后全部当前读，不使用预读状态
        PerfCycle lockedCycle = cycleDao.lockById(preloaded.getCycleid());
        String cycleBlock = cycleNotPublicityReason(lockedCycle);
        if (cycleBlock != null) {
            throw new RuntimeException(cycleBlock);
        }
        lockSheet(preloaded.getSheetid());
        PerfAppeal appeal = appealDao.lockById(appealId);
        if (appeal == null || !PerfAppealConstants.STATE_ACTIVE.equals(appeal.getState())) {
            throw new RuntimeException("申诉单不存在或无权操作");
        }
        //锁内硬校第 3/4 步：属主（NONE 同拒）与 2/3 态，不信页面打开时的旧状态
        if (PerfAppealConstants.NONE.equals(appeal.getResolverkey())
                || !login.equals(appeal.getResolverkey())) {
            throw new RuntimeException("该申诉处理任务不属于当前登录人，无权操作");
        }
        if (!PerfAppealConstants.WRITABLE_ASTATES.contains(appeal.getAstate())) {
            throw new RuntimeException(writableAstateBlockReason(appeal));
        }
        if (!appeal.getSheetid().equals(StringUtils.trimToNull(request.getSheetId()))) {
            throw new RuntimeException("办结考核表与申诉工单不一致，拒绝办结");
        }
        //EDITREV 提前友好报错（条件 UPDATE 五谓词最终兜底，ABA 0 行统一中文冲突）
        if (!request.getExpectedDraftEditRev().equals(appeal.getDrafteditrev())) {
            throw new RuntimeException("草稿版本已变化（可能已在他处保存或被改派），请重新预览、保存后再办结");
        }

        //转校准同构请求：coef 恒不设置（申诉 DTO 物理无此字段），办结重算零系数参与
        PerfCalibrationRequest calcRequest = new PerfCalibrationRequest();
        calcRequest.setSheetId(request.getSheetId());
        calcRequest.setResultRev(lockedCycle.getResultrev());
        calcRequest.setScoreChanges(request.getScoreChanges() == null ? List.of() : request.getScoreChanges());
        calcRequest.setSharedChanges(request.getSharedChanges() == null ? List.of() : request.getSharedChanges());
        calcRequest.setDynOps(request.getDynOps() == null
                ? new PerfCalibrationRequest.DynOps() : request.getDynOps());
        calcRequest.setExpectedInputTimes(request.getExpectedInputTimes() == null
                ? Map.of() : request.getExpectedInputTimes());

        //重算落账（同事务加入）：6 态写口/SOURCE=2/零修改也出版本/全场完整性内存闸，
        //任一步失败抛异常，正式输入、结果、工单与版本全部保持原样（§7.5 第 5 条）
        PerfAppealFinishResult outcome =
                calibrationService.applyAppealFinish(calcRequest, appeal.getId(), opinion);

        //草稿留档同改派/退回模式：有草稿块先转 FINISH 日志（属主 APPEAL→LOG），再由条件 UPDATE 清草稿列
        String content = (outcome.isChanged() ? "申诉办结：" : "申诉办结（维持原值）：") + opinion;
        if (StringUtils.isNotBlank(appeal.getDraftmetajson())) {
            archiveDraftToLog(appeal, PerfAppealConstants.LOG_FINISH, login,
                    login, PerfAppealConstants.NONE, null, content);
        } else {
            writeLog(appeal.getId(), PerfAppealConstants.LOG_FINISH, login,
                    login, PerfAppealConstants.NONE, null, content);
        }

        String now = FarmTimeTool.getTimeDate14();
        int rows = appealDao.finishAppeal(appeal.getId(), login, request.getExpectedDraftEditRev(),
                opinion, outcome.getVersionId(), now, login);
        if (rows == 0) {
            //内核已落账但工单收口失败：同事务整体回滚，不会留下"有版本无办结"的半状态
            throw new RuntimeException("申诉单状态或草稿版本已变化，办结失败，请重新预览、保存后再办结");
        }
        PerfAppeal refreshed = appealDao.findById(appeal.getId());
        //第五身份 FINISH：被考核人一条＋被动受影响人逐人一条，参数只带周期/工单号/时间
        eventEmitter.emitAppealFinish(refreshed, lockedCycle.getName(), now, outcome.getImpactedObjkeys());

        PerfAppealFinishView view = new PerfAppealFinishView();
        view.setAppealId(appeal.getId());
        view.setAstate(refreshed.getAstate());
        view.setAstateName(astateName(refreshed.getAstate(), refreshed.getCancelsource()));
        view.setVersionId(outcome.getVersionId());
        view.setVersionNo(outcome.getVersionNo());
        view.setResultRev(outcome.getNextResultRev());
        view.setFinishtime(now);
        view.setResult(opinion);
        view.setChanged(outcome.isChanged());
        view.setImpactCount(outcome.getImpactCount());
        return view;
    }

    /**
     * 周期是否已结束（7 已发布/8 已停止）。FINISHED_CSTATES 是 Set.of 不可变集合，
     * contains(null) 直接 NPE，故 cstate 缺失统一按"未结束"安全回落（真机 NPE 防御单点）。
     */
    private static boolean isFinishedCycle(PerfCycle cycle) {
        return cycle != null && cycle.getCstate() != null
                && PerfProcessConstants.FINISHED_CSTATES.contains(cycle.getCstate());
    }

    /** 周期公示闸白话文案（锁内当前读复用；null=仍在公示中可写）。 */
    private static String cycleNotPublicityReason(PerfCycle cycle) {
        if (cycle == null || !PerfAppealConstants.STATE_ACTIVE.equals(cycle.getState())) {
            return "考核周期不存在或已删除，处理通道已关闭";
        }
        if (PerfAppealConstants.CSTATE_PUBLICITY.equals(cycle.getCstate())) {
            return null;
        }
        if (isFinishedCycle(cycle)) {
            return "8".equals(cycle.getCstate())
                    ? "周期已停止，处理通道已关闭" : "周期已发布，处理通道已关闭";
        }
        return "当前周期不在公示申诉期，处理通道已关闭";
    }

    /** 工单离开 2/3 可写态的白话分流（锁内硬校与预读硬校单点共用）。 */
    private static String writableAstateBlockReason(PerfAppeal appeal) {
        if (PerfAppealConstants.ASTATE_FINISHED.equals(appeal.getAstate())) {
            return "申诉已办结，草稿与处理动作已关闭";
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(appeal.getAstate())) {
            return "申诉已终止，处理通道已关闭";
        }
        return "申诉单尚未分派处理或状态已变化，请刷新后重试";
    }

    private static String versionSourceName(String source) {
        return switch (StringUtils.defaultString(source)) {
            case "0" -> "评价收口";
            case "1" -> "校准";
            case "2" -> "申诉办结";
            default -> "未知来源";
        };
    }

    /**
     * 写口四步硬校（草稿/预览/恢复/退回/办结共用，§20.4 第 4 条顺序固定）：
     * 账号启用→持 perfAppeal.handle→RESOLVERKEY=本人→ASTATE∈2/3。周期公示态闸见
     * {@link #requirePublicityCycle}。注解只挡第一道门，属主与状态不信前端。
     */
    private PerfAppeal loadWritableAppeal(String appealId, String login) {
        assertEnabledHolder(login);
        PerfAppeal appeal = loadActiveAppeal(appealId);
        if (PerfAppealConstants.NONE.equals(appeal.getResolverkey())
                || !login.equals(appeal.getResolverkey())) {
            throw new RuntimeException("该申诉处理任务不属于当前登录人，无权操作");
        }
        if (!PerfAppealConstants.WRITABLE_ASTATES.contains(appeal.getAstate())) {
            throw new RuntimeException(writableAstateBlockReason(appeal));
        }
        return appeal;
    }

    /** 写口周期闸：仅公示中（CSTATE=6）可写；7 已发布/8 已停止/其他态一律拒绝。 */
    private PerfCycle requirePublicityCycle(PerfAppeal appeal) {
        PerfCycle cycle = cycleDao.findById(appeal.getCycleid());
        String blockReason = cycleNotPublicityReason(cycle);
        if (blockReason != null) {
            throw new RuntimeException(blockReason);
        }
        return cycle;
    }

    /** 收集 DRAFTMETAJSON 中全部快照 SNAPID（跳过根上的 schemaVersion 键），供保存时旧块 GC。 */
    private List<String> collectSnapIds(String draftMetaJson) {
        List<String> snapIds = new ArrayList<>();
        if (StringUtils.isBlank(draftMetaJson)) {
            return snapIds;
        }
        JSONObject metas = JSON.parseObject(draftMetaJson);
        for (String key : metas.keySet()) {
            if (PerfAppealConstants.DRAFT_META_VERSION_KEY.equals(key)) {
                continue;
            }
            JSONObject meta = metas.getJSONObject(key);
            String snapId = meta == null ? null : meta.getString("snapId");
            if (StringUtils.isNotBlank(snapId)) {
                snapIds.add(snapId);
            }
        }
        return snapIds;
    }

    /** SAVE_DRAFT 日志白话摘要（CONTENT 只存摘要，草稿全文在分块块）。包级静态供单测直调。 */
    static String draftSummary(PerfAppealDraftRequest request) {
        PerfCalibrationRequest.DynOps ops = request.getDynOps();
        int added = ops == null || ops.getAdded() == null ? 0 : ops.getAdded().size();
        int updated = ops == null || ops.getUpdated() == null ? 0 : ops.getUpdated().size();
        int deleted = ops == null || ops.getDeletedIds() == null ? 0 : ops.getDeletedIds().size();
        int scoreSize = request.getScoreChanges() == null ? 0 : request.getScoreChanges().size();
        int sharedSize = request.getSharedChanges() == null ? 0 : request.getSharedChanges().size();
        if (scoreSize + sharedSize + added + updated + deleted == 0) {
            return "保存草稿（内容无变化）";
        }
        return "保存草稿：环评值 " + scoreSize + " 行、共填值 " + sharedSize
                + " 行、动态行增 " + added + "/改 " + updated + "/删 " + deleted;
    }

    /** 写口四步硬校第 1/2 步合并：账号启用＋持 perfAppeal.handle，撤权/停用/TYPE=9 全拒。 */
    private void assertEnabledHolder(String login) {
        if (!handlerResolver.isEnabledHolder(login, PerfAppealConstants.ACTION_HANDLE)) {
            throw new RuntimeException("账号已停用或申诉处理权限已收回，请联系受理台改派后再处理");
        }
    }

    /** 可写判定：持权启用（入口已校）＋工单 2/3 态＋周期公示中，四条全满足。 */
    private static boolean isWritable(PerfAppeal appeal, PerfCycle cycle, boolean enabledHolder) {
        return enabledHolder
                && PerfAppealConstants.WRITABLE_ASTATES.contains(appeal.getAstate())
                && cycle != null
                && PerfAppealConstants.CSTATE_PUBLICITY.equals(cycle.getCstate());
    }

    /** 不可写白话原因（writable=false 时装配，逐条件分流，前端置灰提示直出）。 */
    private static String writableBlockReason(PerfAppeal appeal, PerfCycle cycle) {
        if (PerfAppealConstants.ASTATE_FINISHED.equals(appeal.getAstate())) {
            return "申诉已办结，当前为只读视图";
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(appeal.getAstate())) {
            return "申诉已终止，当前为只读视图";
        }
        if (cycle == null) {
            return "考核周期不存在或已删除，处理通道已关闭";
        }
        if (isFinishedCycle(cycle)) {
            return "8".equals(cycle.getCstate()) ? "周期已停止，处理通道已关闭" : "周期已发布，处理通道已关闭";
        }
        return "当前周期不在公示申诉期，处理通道已关闭";
    }

    /**
     * 分页 DataResult 大写列行 → 处理人任务白名单视图（与受理台 toReceiptView 同范式取物理列）。
     * enabledHolder 已在 tasks 入口统一校验，本方法按工单 2/3 态＋周期公示中派生 writable。
     */
    private HandlerTaskView toTaskView(Map<String, Object> row, Map<String, PerfCycle> cycleMap,
                                       Map<String, String> projectNameMap) {
        String astate = str(row, "ASTATE");
        String cancelsource = str(row, "CANCELSOURCE");
        String cycleId = str(row, "CYCLEID");
        PerfCycle cycle = cycleMap.get(cycleId);
        HandlerTaskView view = new HandlerTaskView();
        view.setAppealId(str(row, "ID"));
        view.setCycleId(cycleId);
        if (cycle != null) {
            org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
            view.setCycleName(cycle.getName());
        }
        view.setProjectName(projectNameMap.get(cycleId));
        view.setSheetId(str(row, "SHEETID"));
        view.setObjname(str(row, "OBJNAME"));
        view.setAstate(astate);
        view.setAstateName(astateName(astate, cancelsource));
        String source = str(row, "SOURCE");
        view.setSource(source);
        view.setSourceName(PerfAppealConstants.SOURCE_PROXY.equals(source)
                ? "受理台代登记" : "本人提交");
        view.setContactway(str(row, "CONTACTWAY"));
        view.setProxyreason(str(row, "PROXYREASON"));
        view.setReason(str(row, "REASON"));
        view.setDeadline(str(row, "DEADLINE"));
        String ctime = str(row, "CTIME");
        view.setCtime(ctime);
        view.setFinishtime(str(row, "FINISHTIME"));
        view.setCanceltime(str(row, "CANCELTIME"));
        view.setCancelreason(str(row, "CANCELREASON"));
        view.setCancelsource(cancelsource);
        view.setCancelsourceName(PerfEventEmitter.cancelSourceName(cancelsource));
        view.setResult(str(row, "RESULT"));
        view.setStayText(stayText(ctime,
                receiptEndTime(astate, str(row, "FINISHTIME"), str(row, "CANCELTIME"))));
        view.setEvidenceCount(countAnchors(str(row, "EVIDENCEJSON")));
        view.setDraftPresent(StringUtils.isNotBlank(str(row, "DRAFTMETAJSON")));
        boolean writable = PerfAppealConstants.WRITABLE_ASTATES.contains(astate)
                && cycle != null
                && PerfAppealConstants.CSTATE_PUBLICITY.equals(cycle.getCstate());
        view.setWritable(writable);
        view.setWritableBlockReason(writable ? null : taskBlockReason(astate, cycle));
        return view;
    }

    /** 任务列表只读白话原因（Map 行版，与实体版 writableBlockReason 同文案口径）。 */
    private static String taskBlockReason(String astate, PerfCycle cycle) {
        if (PerfAppealConstants.ASTATE_FINISHED.equals(astate)) {
            return "申诉已办结，当前为只读视图";
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(astate)) {
            return "申诉已终止，当前为只读视图";
        }
        if (cycle == null) {
            return "考核周期不存在或已删除，处理通道已关闭";
        }
        if (isFinishedCycle(cycle)) {
            return "8".equals(cycle.getCstate())
                    ? "周期已停止，处理通道已关闭" : "周期已发布，处理通道已关闭";
        }
        return "当前周期不在公示申诉期，处理通道已关闭";
    }

    /** 入参 ID 去空白、去重保序；空集合给明确异常而非静默成功。 */
    private LinkedHashSet<String> distinctIds(List<String> ids) {
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (StringUtils.isNotBlank(id)) {
                    distinct.add(id.trim());
                }
            }
        }
        if (distinct.isEmpty()) {
            throw new RuntimeException("请先勾选要操作的申诉单");
        }
        return distinct;
    }

    /*--------------------------------- 总台装配与草稿归档 ---------------------------------*/

    private PerfAppeal loadActiveAppeal(String appealId) {
        if (StringUtils.isBlank(appealId)) {
            throw new RuntimeException("缺少申诉单参数");
        }
        PerfAppeal appeal = appealDao.findById(appealId.trim());
        if (appeal == null || !PerfAppealConstants.STATE_ACTIVE.equals(appeal.getState())) {
            throw new RuntimeException("申诉单不存在或无权操作");
        }
        return appeal;
    }

    private void lockSheet(String sheetId) {
        PerfSheet sheet = sheetDao.lockById(sheetId);
        if (sheet == null) {
            throw new RuntimeException("考核表不存在或已删除");
        }
    }

    /**
     * 锁内当前读申诉行（调用前置：已按 周期→sheet 顺序持锁，与 finish 同锁序）。
     * 分派/作废在等锁期间工单可能被 saveDraft/returnAppeal 等不持周期锁的写口改动，
     * 故分支判断与草稿归档必须以本方法返回的锁内现态为准，不用入口预读对象；
     * 骨架外/已删给友好异常，终态（4/5）判断交调用方现有分支。
     */
    private PerfAppeal lockAppealRow(String appealId) {
        PerfAppeal locked = appealDao.lockById(appealId);
        if (locked == null || !PerfAppealConstants.STATE_ACTIVE.equals(locked.getState())) {
            throw new RuntimeException("申诉单不存在或无权操作");
        }
        return locked;
    }

    /**
     * 改派/作废草稿归档：先插日志（DETAILJSON 存草稿定位），再把该草稿全部快照块的属主
     * 从 APPEAL+工单 转给 LOG+日志（带旧属主谓词防误转）。调用方随后执行清草稿字段的条件 UPDATE。
     */
    private void archiveDraftToLog(PerfAppeal appeal, String action, String operator,
                                   String fromKey, String toKey, String reason, String content) {
        String metaJson = appeal.getDraftmetajson();
        PerfAppealLog log = new PerfAppealLog();
        FarmDbFields.initInsertBean(log, FarmUserContextLoader.getCurrentUser());
        log.setId(FarmUUID.getUUID32());
        log.setAppealid(appeal.getId());
        log.setAction(action);
        log.setFromkey(StringUtils.defaultIfBlank(fromKey, PerfAppealConstants.NONE));
        log.setTokey(StringUtils.defaultIfBlank(toKey, PerfAppealConstants.NONE));
        log.setReason(reason);
        log.setContent(content);
        log.setDetailjson(metaJson);
        if (StringUtils.isBlank(log.getCuserkey())) {
            log.setCuserkey(operator);
            log.setEuserkey(operator);
        }
        logDao.insert(log);
        if (StringUtils.isBlank(metaJson)) {
            return;
        }
        JSONObject metas = JSON.parseObject(metaJson);
        String now = FarmTimeTool.getTimeDate14();
        for (String key : metas.keySet()) {
            JSONObject meta = metas.getJSONObject(key);
            String snapId = meta == null ? null : meta.getString("snapId");
            if (StringUtils.isNotBlank(snapId)) {
                chunkDao.reassignOwnerBySnapId(snapId,
                        PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appeal.getId(),
                        PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, log.getId(), now);
            }
        }
    }

    private ReceiptView toReceiptView(Map<String, Object> row,
                                      Map<String, String> cycleNameMap,
                                      Map<String, String> projectNameMap,
                                      Map<String, String> userNameMap) {
        ReceiptView view = new ReceiptView();
        String id = str(row, "ID");
        String astate = str(row, "ASTATE");
        String cancelsource = str(row, "CANCELSOURCE");
        view.setAppealId(id);
        view.setCycleId(str(row, "CYCLEID"));
        view.setCycleName(cycleNameMap.get(str(row, "CYCLEID")));
        view.setProjectName(projectNameMap.get(str(row, "CYCLEID")));
        view.setSheetId(str(row, "SHEETID"));
        view.setObjname(str(row, "OBJNAME"));
        view.setAstate(astate);
        view.setAstateName(astateName(astate, cancelsource));
        String source = str(row, "SOURCE");
        view.setSource(source);
        view.setSourceName(PerfAppealConstants.SOURCE_PROXY.equals(source) ? "受理台代登记" : "本人提交");
        view.setContactway(str(row, "CONTACTWAY"));
        view.setProxyreason(str(row, "PROXYREASON"));
        view.setReason(str(row, "REASON"));
        String resolverKey = str(row, "RESOLVERKEY");
        view.setResolverName(PerfAppealConstants.NONE.equals(resolverKey) ? null : str(row, "RESOLVERNAME"));
        view.setCreateByName(userNameMap.get(str(row, "CUSERKEY")));
        view.setDeadline(str(row, "DEADLINE"));
        String ctime = str(row, "CTIME");
        view.setCtime(ctime);
        view.setFinishtime(str(row, "FINISHTIME"));
        view.setCanceltime(str(row, "CANCELTIME"));
        view.setCancelreason(str(row, "CANCELREASON"));
        view.setCancelsource(cancelsource);
        view.setCancelsourceName(PerfEventEmitter.cancelSourceName(cancelsource));
        view.setResult(str(row, "RESULT"));
        if (PerfAppealConstants.ASTATE_PENDING.equals(astate)) {
            view.setQueuePosition(
                    appealDao.countPendingBefore(view.getSheetId(), ctime, id) + 1);
        }
        view.setStayText(stayText(ctime, receiptEndTime(astate, str(row, "FINISHTIME"),
                str(row, "CANCELTIME"))));
        view.setEvidenceCount(countAnchors(str(row, "EVIDENCEJSON")));
        view.setNotifyRecorded(PerfAppealConstants.SOURCE_PROXY.equals(source)
                && StringUtils.isNotBlank(str(row, "NOTIFYJSON")));
        return view;
    }

    private List<ReceiptLogNode> toReceiptLogs(List<PerfAppealLog> logs) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (PerfAppealLog log : logs) {
            collectNameKey(keys, log.getCuserkey());
            collectNameKey(keys, log.getFromkey());
            collectNameKey(keys, log.getTokey());
        }
        Map<String, String> nameMap = new LinkedHashMap<>();
        if (!keys.isEmpty()) {
            for (NameRow nr : scopeMapper.findNameRows(new ArrayList<>(keys))) {
                nameMap.put(nr.getUserkey(), nr.getName());
            }
        }
        List<ReceiptLogNode> nodes = new ArrayList<>(logs.size());
        for (PerfAppealLog log : logs) {
            ReceiptLogNode node = new ReceiptLogNode();
            node.setAction(log.getAction());
            node.setActionName(actionName(log.getAction()));
            node.setCtime(log.getCtime());
            node.setOperatorName(displayName(nameMap, log.getCuserkey()));
            node.setFromName(PerfAppealConstants.NONE.equals(log.getFromkey())
                    ? null : displayName(nameMap, log.getFromkey()));
            node.setToName(PerfAppealConstants.NONE.equals(log.getTokey())
                    ? null : displayName(nameMap, log.getTokey()));
            node.setReason(log.getReason());
            node.setContent(log.getContent());
            nodes.add(node);
        }
        return nodes;
    }

    private void fillDraftSnapshot(PerfAppeal appeal, ReceiptDetailView view) {
        DraftParts parts = readDraftParts(appeal);
        if (!parts.isPresent()) {
            return;
        }
        view.setDraftPresent(true);
        view.setDraftTime(parts.getDraftTime());
        view.setDraftRev(parts.getDraftRev());
        view.setDraftEditRev(parts.getDraftEditRev());
        view.setDraftSnapshots(parts.getSnapshots());
    }

    /**
     * 草稿授权面通用读取（总台 receipt-view 与处理人 handle-view 两面共用，§20.5 第 6 条）。
     * PerfResultSnapshotService 内部做块号/字节数/SHA-256 校验，坏快照直接报错不静默。
     */
    private DraftParts readDraftParts(PerfAppeal appeal) {
        DraftParts parts = new DraftParts();
        if (StringUtils.isBlank(appeal.getDraftmetajson())) {
            return parts;
        }
        parts.setPresent(true);
        parts.setDraftTime(appeal.getDrafttime());
        parts.setDraftRev(appeal.getDraftrev());
        parts.setDraftEditRev(appeal.getDrafteditrev());
        JSONObject metas = JSON.parseObject(appeal.getDraftmetajson());
        Integer schemaVersion = metas.getInteger(PerfAppealConstants.DRAFT_META_VERSION_KEY);
        if (schemaVersion == null || schemaVersion != PerfAppealConstants.DRAFT_META_SCHEMA_VERSION) {
            //旧形状/缺版本键显式报错重建，不静默容忍（§20.3）
            throw new RuntimeException("草稿结构版本过旧或已损坏，请放弃旧草稿后重新编辑");
        }
        Map<String, String> snapshots = new LinkedHashMap<>();
        for (String key : metas.keySet()) {
            //schemaVersion 与快照逻辑键平级，不是快照键
            if (PerfAppealConstants.DRAFT_META_VERSION_KEY.equals(key)) {
                continue;
            }
            snapshots.put(key, snapshotService.read(appeal.getDraftmetajson(), key));
        }
        parts.setSnapshots(snapshots);
        return parts;
    }

    private List<NotifyRecord> readNotifyRecords(String notifyJson) {
        if (StringUtils.isBlank(notifyJson)) {
            return new ArrayList<>();
        }
        return JSON.parseArray(notifyJson, NotifyRecord.class);
    }

    /** 代登记线下告知校验与清洗：每条三字段必填，时间 14 位数字，最多 10 条，文本统一去 emoji。 */
    private List<NotifyRecord> normalizeNotifyRecords(List<NotifyRecord> raw) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        if (raw.size() > PerfAppealConstants.NOTIFY_RECORDS_MAX) {
            throw new RuntimeException("线下告知最多 " + PerfAppealConstants.NOTIFY_RECORDS_MAX + " 条，当前 "
                    + raw.size() + " 条");
        }
        List<NotifyRecord> out = new ArrayList<>(raw.size());
        for (NotifyRecord record : raw) {
            if (record == null) {
                continue;
            }
            String way = normalizeText(record.getWay(),
                    PerfAppealConstants.NOTIFY_WAY_MAX_LEN, "告知方式");
            String operatorName = normalizeText(record.getOperator(),
                    PerfAppealConstants.NOTIFY_OPERATOR_MAX_LEN, "经办人");
            String notifyTime = StringUtils.trimToEmpty(record.getNotifyTime());
            if (notifyTime.length() != 14 || !notifyTime.chars().allMatch(Character::isDigit)) {
                throw new RuntimeException("告知时间格式不正确，应为 yyyyMMddHHmmss 14 位数字");
            }
            NotifyRecord clean = new NotifyRecord();
            clean.setWay(way);
            clean.setNotifyTime(notifyTime);
            clean.setOperator(operatorName);
            out.add(clean);
        }
        return out;
    }

    private Map<String, String> loadCycleNames(List<Map<String, Object>> rows) {
        LinkedHashSet<String> cycleIds = collectCycleIds(rows);
        Map<String, String> map = new LinkedHashMap<>();
        if (!cycleIds.isEmpty()) {
            for (PerfCycle cycle : cycleDao.findByIds(new ArrayList<>(cycleIds))) {
                map.put(cycle.getId(), cycle.getName());
            }
        }
        return map;
    }

    /** 从申诉分页行收集非空周期 ID（保序去重），供周期名/方案名批量预载复用，避免逐行点查 */
    private LinkedHashSet<String> collectCycleIds(List<Map<String, Object>> rows) {
        LinkedHashSet<String> cycleIds = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            String cycleId = str(row, "CYCLEID");
            if (StringUtils.isNotBlank(cycleId)) {
                cycleIds.add(cycleId);
            }
        }
        return cycleIds;
    }

    /**
     * 门户申诉待办方案名富化：cycleId → projectId 一次周期窄查，再批量取项目名。
     * 周期名跨方案易重名，门户待办以方案名为首标题；软删项目/项目缺失落空为 null，前端回退周期名。
     */
    private Map<String, String> loadProjectNames(LinkedHashSet<String> cycleIds) {
        Map<String, String> cycleProjectMap = new LinkedHashMap<>();
        if (cycleIds == null || cycleIds.isEmpty()) {
            return cycleProjectMap;
        }
        List<PerfCycle> cycles = cycleDao.findProjectIdByIds(new ArrayList<>(cycleIds));
        LinkedHashSet<String> projectIds = new LinkedHashSet<>();
        for (PerfCycle cycle : cycles) {
            if (StringUtils.isNotBlank(cycle.getProjectid())) {
                projectIds.add(cycle.getProjectid());
            }
        }
        Map<String, String> projectNameMap = new LinkedHashMap<>();
        if (!projectIds.isEmpty()) {
            for (PerfProject project : perfProjectDao.findBriefByIds(new ArrayList<>(projectIds))) {
                projectNameMap.put(project.getId(), project.getName());
            }
        }
        for (PerfCycle cycle : cycles) {
            cycleProjectMap.put(cycle.getId(), projectNameMap.get(cycle.getProjectid()));
        }
        return cycleProjectMap;
    }

    private Map<String, String> loadUserNames(List<Map<String, Object>> rows) {
        LinkedHashSet<String> userKeys = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            collectNameKey(userKeys, str(row, "CUSERKEY"));
        }
        Map<String, String> map = new LinkedHashMap<>();
        if (!userKeys.isEmpty()) {
            for (NameRow nr : scopeMapper.findNameRows(new ArrayList<>(userKeys))) {
                map.put(nr.getUserkey(), nr.getName());
            }
        }
        return map;
    }

    private void collectNameKey(Set<String> keys, String key) {
        if (StringUtils.isNotBlank(key) && !PerfAppealConstants.NONE.equals(key)) {
            keys.add(key);
        }
    }

    private static String str(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String receiptEndTime(PerfAppeal appeal) {
        return receiptEndTime(appeal.getAstate(), appeal.getFinishtime(), appeal.getCanceltime());
    }

    /** 停留时长终点：办结取办结时间、终止取终止时间，未办结取当前时刻。 */
    private static String receiptEndTime(String astate, String finishtime, String canceltime) {
        if (PerfAppealConstants.ASTATE_FINISHED.equals(astate)) {
            return finishtime;
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(astate)) {
            return canceltime;
        }
        return FarmTimeTool.getTimeDate14();
    }

    /** 停留时长白话文本：N天N小时 / N小时N分 / N分钟；异常时间回落「—」。 */
    static String stayText(String ctime, String endTime) {
        LocalDateTime start = parse14(ctime);
        LocalDateTime end = parse14(endTime);
        if (start == null || end == null) {
            return "—";
        }
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes < 0) {
            minutes = 0;
        }
        long days = minutes / (24 * 60);
        long hours = (minutes % (24 * 60)) / 60;
        long mins = minutes % 60;
        if (days > 0) {
            return days + "天" + hours + "小时";
        }
        if (hours > 0) {
            return hours + "小时" + mins + "分";
        }
        return mins + "分钟";
    }

    private static LocalDateTime parse14(String value) {
        if (value == null || value.length() != 14) {
            return null;
        }
        try {
            return LocalDateTime.parse(value, FMT_14);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String closedAppealMessage(PerfAppeal appeal) {
        if (PerfAppealConstants.ASTATE_FINISHED.equals(appeal.getAstate())) {
            return "申诉已办结，不能再分派或作废";
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(appeal.getAstate())) {
            return "申诉已终止，不能再分派或作废";
        }
        return "申诉单状态已变化，操作失败，请刷新后重试";
    }

    /*--------------------------------- 资格与周期闸（D3，代登记同尺） ---------------------------------*/

    /**
     * 申诉资格三判（读 RESULTJSON 冻结快照，不查实时 HR）：
     * 特殊处理（EXEMPT）/冻结离职（RESIGNED）→ expectedResult=false 禁提；
     * 纯记录无总分项目禁提；其余必须已有总分（不定档合法）。
     */
    private void assertAppealable(PerfSheet sheet) {
        if (StringUtils.isBlank(sheet.getResultjson())) {
            throw new RuntimeException("「" + sheet.getObjname() + "」缺少评价收口结果，暂不能申诉");
        }
        PerfSheetResultSnapshot snapshot;
        try {
            snapshot = JSON.parseObject(sheet.getResultjson(), PerfSheetResultSnapshot.class);
        } catch (RuntimeException e) {
            throw new RuntimeException("「" + sheet.getObjname() + "」考核结果数据异常，暂不能申诉");
        }
        if (snapshot == null || !snapshot.isExpectedResult()) {
            throw new RuntimeException("特殊处理或冻结离职人员不参与申诉");
        }
        if (snapshot.isPureRecordProject()) {
            throw new RuntimeException("纯记录项目无考核总分，不能申诉");
        }
        if (snapshot.getOutput() == null || snapshot.getOutput().getTotalScore() == null) {
            throw new RuntimeException("考核结果尚未出分，暂不能申诉");
        }
    }

    /** 锁周期并断言处于公示中（CSTATE=6）；强停 8/已发布 7/校准中 5 等一律拒绝。 */
    private PerfCycle lockPublicCycle(String cycleId) {
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !PerfAppealConstants.STATE_ACTIVE.equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if ("8".equals(cycle.getCstate())) {
            throw new RuntimeException("周期已停止，申诉通道关闭");
        }
        if (!"6".equals(cycle.getCstate())) {
            throw new RuntimeException("当前不在公示申诉期，不能提交申诉");
        }
        return cycle;
    }

    /** 受理期闸：now ≤ APPEALEND（边界相等可提；APPEALEND 为当日 23:59:59 时刻）。 */
    private void assertWithinAppealDeadline(PerfCycle cycle) {
        String now = FarmTimeTool.getTimeDate14();
        if (cycle.getAppealend() == null || now.compareTo(cycle.getAppealend()) > 0) {
            throw new RuntimeException("申诉受理已截止（截止时刻：" + cycle.getAppealend() + "）");
        }
    }

    /*--------------------------------- 证据装配 ---------------------------------*/

    /**
     * 证据文件校验与锚点装配：去重去空白、限 20 个；强制读库核实存在且未逻辑删。
     * 此处只装配锚点，注册归属在工单 insert 后由 {@link #submitEvidence} 完成
     * （appid 必须是已生成的申诉单 ID）。
     */
    private List<EvidenceAnchor> registerEvidence(List<String> fileIds, String appealId) {
        if (fileIds == null || fileIds.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (String fid : fileIds) {
            if (StringUtils.isNotBlank(fid)) {
                distinct.add(fid.trim());
            }
        }
        if (distinct.size() > EVIDENCE_MAX) {
            throw new RuntimeException("证据附件最多 " + EVIDENCE_MAX + " 个，当前 " + distinct.size() + " 个");
        }
        List<EvidenceAnchor> anchors = new ArrayList<>(distinct.size());
        for (String fid : distinct) {
            ResourceFile rf = resourceFileService.getResourceFileById(fid, false);
            if (rf == null || "9".equals(rf.getState())) {
                throw new RuntimeException("证据附件不存在或已删除：" + fid);
            }
            EvidenceAnchor anchor = new EvidenceAnchor();
            anchor.setFileId(rf.getId());
            anchor.setTitle(rf.getTitle());
            anchor.setFilename(rf.getFilename());
            anchor.setExname(rf.getExname());
            anchor.setFilesize(rf.getFilesize());
            anchors.add(anchor);
        }
        return anchors;
    }

    private void submitEvidence(List<EvidenceAnchor> anchors, String appealId) {
        for (EvidenceAnchor anchor : anchors) {
            resourceFileService.submit(anchor.getFileId(),
                    Farm2RegisteTypeEnum.PERF_APPEAL, appealId);
        }
    }

    private List<AttachmentView> readAnchors(String evidenceJson) {
        List<AttachmentView> views = new ArrayList<>();
        if (StringUtils.isBlank(evidenceJson)) {
            return views;
        }
        List<EvidenceAnchor> anchors = JSON.parseArray(evidenceJson, EvidenceAnchor.class);
        for (EvidenceAnchor anchor : anchors) {
            AttachmentView view = new AttachmentView();
            view.setId(anchor.getFileId());
            view.setTitle(anchor.getTitle());
            view.setFilename(anchor.getFilename());
            view.setExname(anchor.getExname());
            view.setFilesize(anchor.getFilesize());
            views.add(view);
        }
        return views;
    }

    /*--------------------------------- 视图装配 ---------------------------------*/

    private MineAppealView toView(PerfAppeal appeal, boolean detail, Map<String, String> nameMap) {
        MineAppealView view = new MineAppealView();
        view.setAppealId(appeal.getId());
        view.setCycleId(appeal.getCycleid());
        PerfCycle cycle = cycleDao.findById(appeal.getCycleid());
        if (cycle != null) {
            org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
            view.setCycleName(cycle.getName());
        }
        view.setSheetId(appeal.getSheetid());
        view.setObjname(appeal.getObjname());
        view.setAstate(appeal.getAstate());
        view.setAstateName(astateName(appeal));
        view.setSource(appeal.getSource());
        view.setSourceName(PerfAppealConstants.SOURCE_PROXY.equals(appeal.getSource())
                ? "受理台代登记" : "本人提交");
        view.setContactway(appeal.getContactway());
        view.setProxyreason(appeal.getProxyreason());
        view.setCreateByName(displayName(nameMap, appeal.getCuserkey()));
        view.setReason(appeal.getReason());
        view.setDeadline(appeal.getDeadline());
        view.setCtime(appeal.getCtime());
        view.setFinishtime(appeal.getFinishtime());
        view.setCanceltime(appeal.getCanceltime());
        view.setCancelreason(appeal.getCancelreason());
        view.setCancelsource(appeal.getCancelsource());
        view.setCancelsourceName(PerfEventEmitter.cancelSourceName(appeal.getCancelsource()));
        view.setResult(appeal.getResult());
        view.setEvidenceCount(countAnchors(appeal.getEvidencejson()));
        if (PerfAppealConstants.ASTATE_PENDING.equals(appeal.getAstate())) {
            //排队第 N 位：同 sheet 待受理队列中提交时间不晚于本单的计数 +1
            view.setQueuePosition(
                    appealDao.countPendingBefore(appeal.getSheetid(), appeal.getCtime(), appeal.getId()) + 1);
        }
        if (detail) {
            //详情模式下由 mineDetail 继续装配 evidence/timeline
            return view;
        }
        //列表不带明细，白名单兜底为空集合
        view.setEvidence(new ArrayList<>());
        view.setTimeline(new ArrayList<>());
        return view;
    }

    private int countAnchors(String evidenceJson) {
        if (StringUtils.isBlank(evidenceJson)) {
            return 0;
        }
        try {
            return JSON.parseArray(evidenceJson).size();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /*--------------------------------- 日志与命名 ---------------------------------*/

    private void writeLog(String appealId, String action, String operator,
                          String fromKey, String toKey, String reason, String content) {
        PerfAppealLog log = new PerfAppealLog();
        FarmDbFields.initInsertBean(log, FarmUserContextLoader.getCurrentUser());
        log.setId(FarmUUID.getUUID32());
        log.setAppealid(appealId);
        log.setAction(action);
        log.setFromkey(fromKey);
        log.setTokey(toKey);
        log.setReason(reason);
        log.setContent(content);
        //骨架 CUSERKEY 在无登录上下文（系统动作）时可能落空，显式补操作人
        if (StringUtils.isBlank(log.getCuserkey())) {
            log.setCuserkey(operator);
            log.setEuserkey(operator);
        }
        logDao.insert(log);
    }

    private Map<String, String> resolveOperatorNames(List<PerfAppealLog> logs) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (PerfAppealLog log : logs) {
            if (StringUtils.isNotBlank(log.getCuserkey())
                    && !PerfAppealConstants.NONE.equals(log.getCuserkey())) {
                keys.add(log.getCuserkey());
            }
        }
        Map<String, String> nameMap = new LinkedHashMap<>();
        if (!keys.isEmpty()) {
            for (NameRow row : scopeMapper.findNameRows(keys)) {
                nameMap.put(row.getUserkey(), row.getName());
            }
        }
        return nameMap;
    }

    private String displayName(Map<String, String> nameMap, String loginname) {
        if (StringUtils.isBlank(loginname) || PerfAppealConstants.NONE.equals(loginname)) {
            return "系统";
        }
        if (nameMap != null && nameMap.containsKey(loginname)) {
            return nameMap.get(loginname);
        }
        //列表视图未批量预载姓名时单点解析；查不到（停用/离职）回落登录名
        List<NameRow> rows = scopeMapper.findNameRows(List.of(loginname));
        return rows.isEmpty() ? loginname : rows.get(0).getName();
    }

    private String currentDisplayName(String login) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user != null && StringUtils.isNotBlank(user.getName())) {
            return user.getName();
        }
        return login;
    }

    private static String requireLogin(String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return loginname.trim();
    }

    private static String normalizeText(String text, int maxLen, String fieldName) {
        String cleaned = FarmEmojiUtils.removeEmoji(StringUtils.trimToEmpty(text));
        if (cleaned.isEmpty()) {
            throw new RuntimeException(fieldName + "不能为空");
        }
        if (cleaned.length() > maxLen) {
            throw new RuntimeException(fieldName + "最长 " + maxLen + " 字，当前 " + cleaned.length() + " 字");
        }
        return cleaned;
    }

    private static PerfAppeal newAppeal(PerfSheet sheet, PerfCycle cycle, String reason,
                                        String source, String contactway, String proxyreason) {
        PerfAppeal appeal = new PerfAppeal();
        FarmDbFields.initInsertBean(appeal, FarmUserContextLoader.getCurrentUser());
        appeal.setId(FarmUUID.getUUID32());
        appeal.setCycleid(sheet.getCycleid());
        appeal.setSheetid(sheet.getId());
        appeal.setReason(reason);
        appeal.setSource(source);
        appeal.setContactway(contactway);
        appeal.setProxyreason(proxyreason);
        appeal.setAstate(PerfAppealConstants.ASTATE_PENDING);
        appeal.setResolverkey(PerfAppealConstants.NONE);
        appeal.setDeadline(cycle.getAppealend());
        appeal.setDrafteditrev(0);
        appeal.setVersionid(PerfAppealConstants.NONE);
        return appeal;
    }

    /** 撤回条件 UPDATE 返 0 行的中文分流（代登记单/已受理/已终态/非本人）。 */
    private static String withdrawConflictMessage(PerfAppeal current, String login) {
        if (!login.equals(current.getObjkey())) {
            return "申诉单不属于本人，无权撤回";
        }
        if (PerfAppealConstants.SOURCE_PROXY.equals(current.getSource())) {
            return "受理台代登记的申诉单不可由本人撤回，请联系受理台处理";
        }
        if (PerfAppealConstants.ASTATE_TERMINATED.equals(current.getAstate())) {
            return "申诉已终止，无需重复撤回";
        }
        if (PerfAppealConstants.ASTATE_FINISHED.equals(current.getAstate())) {
            return "申诉已办结，不可撤回";
        }
        if (PerfAppealConstants.WRITABLE_ASTATES.contains(current.getAstate())) {
            return "申诉已受理分派，不可撤回";
        }
        return "申诉单状态已变化，撤回失败，请刷新后重试";
    }

    private static String astateName(PerfAppeal appeal) {
        return astateName(appeal.getAstate(), appeal.getCancelsource());
    }

    /** 状态中文名（5 态终止单随 CANCELSOURCE 区分已撤回/已作废/已取消）。 */
    static String astateName(String astate, String cancelsource) {
        return switch (astate) {
            case PerfAppealConstants.ASTATE_PENDING -> "待受理";
            case PerfAppealConstants.ASTATE_ASSIGNED -> "待处理";
            case PerfAppealConstants.ASTATE_HANDLING -> "处理中";
            case PerfAppealConstants.ASTATE_FINISHED -> "已办结";
            case PerfAppealConstants.ASTATE_TERMINATED -> {
                String sourceName = PerfEventEmitter.cancelSourceName(cancelsource);
                yield sourceName.isEmpty() ? "已终止" : sourceName;
            }
            default -> "未知状态";
        };
    }

    private static String actionName(String action) {
        return switch (action) {
            case PerfAppealConstants.LOG_CREATE -> "提交申诉";
            case PerfAppealConstants.LOG_ASSIGN -> "分派处理";
            case PerfAppealConstants.LOG_REASSIGN -> "改派处理";
            case PerfAppealConstants.LOG_SAVE_DRAFT -> "保存草稿";
            case PerfAppealConstants.LOG_RESTORE -> "恢复历史版本";
            case PerfAppealConstants.LOG_RETURN -> "退回重派";
            case PerfAppealConstants.LOG_FINISH -> "办结";
            case PerfAppealConstants.LOG_WITHDRAW -> "本人撤回";
            case PerfAppealConstants.LOG_VOID -> "受理台作废";
            case PerfAppealConstants.LOG_CANCEL -> "周期强停取消";
            default -> action;
        };
    }

    /** 草稿授权面读取载体（总台/处理人两面装配共用，不对外暴露）。 */
    @lombok.Data
    private static class DraftParts {
        private boolean present;
        private String draftTime;
        private Integer draftRev;
        private Integer draftEditRev;
        private Map<String, String> snapshots = new LinkedHashMap<>();
    }
}
