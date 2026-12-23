package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfAppealLogDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfAppealLog;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.appeal.EvidenceAnchor;
import org.farm2.perf.dto.appeal.HandlerAppealView;
import org.farm2.perf.dto.appeal.HandlerCandidateView;
import org.farm2.perf.dto.appeal.HandlerTaskPageResult;
import org.farm2.perf.dto.appeal.HandlerTaskView;
import org.farm2.perf.dto.appeal.AppealVersionView;
import org.farm2.perf.dto.appeal.MineAppealView;
import org.farm2.perf.dto.appeal.NotifyRecord;
import org.farm2.perf.dto.appeal.PerfAppealAssignRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchPurgeRequest;
import org.farm2.perf.dto.appeal.PerfAppealBatchVoidRequest;
import org.farm2.perf.dto.appeal.PerfAppealCreateRequest;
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
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.dto.publicity.PerfPublishGateView;
import org.farm2.perf.event.PerfEventEmitter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.time.FarmTimeTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 申诉服务 R3a 单测矩阵（施工方案 §3.2）：资格三判/受理期边界/撤回四态分流/
 * 代登记校验/emoji 与超长收口/证据校验/白名单字段断言。SQL 对撞在 Failsafe IT。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfAppealServiceImplTest {

    private static final String LOGIN = "emp1";
    private static final String SHEET_ID = "s1";
    private static final String CYCLE_ID = "c1";
    private static final String APPEAL_ID = "a1";
    private static final String FIXED_NOW = "20261123103000";

    @Mock PerfAppealDao appealDao;
    @Mock PerfAppealLogDao logDao;
    @Mock PerfCycleDao cycleDao;
    @Mock org.farm2.perf.dao.PerfProjectDao perfProjectDao;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfScopeMapper scopeMapper;
    @Mock ResourceFileServiceInter resourceFileService;
    @Mock PerfAttachmentService attachmentService;
    @Mock PerfEventEmitter eventEmitter;
    @Mock org.farm2.perf.service.resolve.PerfAppealHandlerResolver handlerResolver;
    @Mock org.farm2.perf.dao.PerfRsnapshotChunkDao chunkDao;
    @Mock org.farm2.perf.dao.PerfRversionDao rversionDao;
    @Mock org.farm2.perf.dao.PerfRversionItemDao rversionItemDao;
    @Mock PerfResultSnapshotService snapshotService;
    @Mock org.farm2.perf.service.PerfCalibrationServiceInter calibrationService;

    private PerfAppealServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfAppealServiceImpl(appealDao, logDao, cycleDao, sheetDao,
                scopeMapper, resourceFileService, attachmentService, eventEmitter,
                handlerResolver, chunkDao, rversionDao, rversionItemDao, snapshotService, calibrationService);
        //R3c：处理人持权硬校默认放行，撤权/停用用例单独覆盖
        when(handlerResolver.isEnabledHolder(eq(LOGIN), eq(PerfAppealConstants.ACTION_HANDLE)))
                .thenReturn(true);
        //批量编排自代理：单测直接注入自身，mock 下无事务包装，行为等价（范式同 PerfConfirmServiceImplTest）
        org.springframework.test.util.ReflectionTestUtils.setField(service, "self", service);
        //R4a 发布闸第④道：注入带 mock sheetDao 的真实判定组件（字段注入依赖，默认空 list=全场完整）
        PerfResultCompleteness resultCompleteness = new PerfResultCompleteness();
        org.springframework.test.util.ReflectionTestUtils.setField(resultCompleteness, "sheetDao", sheetDao);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "resultCompleteness", resultCompleteness);
        //门户申诉待办方案名富化：字段注入依赖，默认空 list=项目名落空为 null，专项用例单独打桩
        org.springframework.test.util.ReflectionTestUtils.setField(service, "perfProjectDao", perfProjectDao);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(LOGIN);
        user.setName("员工甲");
        user.setType("1");
        FarmUserContextLoader.put(user);

        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(true, false, true));
        when(sheetDao.lockById(SHEET_ID)).thenReturn(sheet(true, false, true));
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6", "20991231235959"));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("6", "20991231235959"));
        when(scopeMapper.findNameRows(anyList())).thenAnswer(inv ->
                inv.<List<String>>getArgument(0).stream().map(k -> {
                    NameRow row = new NameRow();
                    row.setUserkey(k);
                    row.setName("名-" + k);
                    return row;
                }).toList());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /*--------------------------------- 提单成功与字段装配 ---------------------------------*/

    @Test
    void createMine_persistsAppealWithFrozenFieldsAndRegistersEvidence() {
        PerfAppealCreateRequest req = new PerfAppealCreateRequest();
        req.setSheetId(SHEET_ID);
        req.setReason("考核分数偏低，请复核");
        req.setEvidenceFileIds(List.of("f1", "f2"));
        when(resourceFileService.getResourceFileById(anyString(), eq(false)))
                .thenAnswer(inv -> resourceFile(inv.getArgument(0)));

        IdResult result = service.createMine(req, LOGIN);

        ArgumentCaptor<PerfAppeal> cap = ArgumentCaptor.forClass(PerfAppeal.class);
        verify(appealDao).insert(cap.capture());
        PerfAppeal saved = cap.getValue();
        assertNotNull(result.getId());
        assertEquals(CYCLE_ID, saved.getCycleid());
        assertEquals(SHEET_ID, saved.getSheetid());
        assertEquals(LOGIN, saved.getObjkey());
        assertEquals("韦小宝", saved.getObjname());
        assertEquals(PerfAppealConstants.SOURCE_SELF, saved.getSource());
        assertEquals(PerfAppealConstants.CONTACT_SELF, saved.getContactway());
        assertEquals(PerfAppealConstants.ASTATE_PENDING, saved.getAstate());
        assertEquals(PerfAppealConstants.NONE, saved.getResolverkey());
        assertEquals("20991231235959", saved.getDeadline());
        assertEquals(0, saved.getDrafteditrev());
        assertEquals(PerfAppealConstants.NONE, saved.getVersionid());
        assertNull(saved.getWorkguard());
        //证据锚点落 EVIDENCEJSON 且按 PERF_APPEAL 注册归属
        List<EvidenceAnchor> anchors = JSON.parseArray(saved.getEvidencejson(), EvidenceAnchor.class);
        assertEquals(2, anchors.size());
        verify(resourceFileService).submit("f1", Farm2RegisteTypeEnum.PERF_APPEAL, saved.getId());
        verify(resourceFileService).submit("f2", Farm2RegisteTypeEnum.PERF_APPEAL, saved.getId());
        verify(logDao).insert(any(PerfAppealLog.class));
        verify(eventEmitter).emitAppealSubmit(any(PerfAppeal.class), eq("2026年Q4考核"));
    }

    @Test
    void createMine_noEvidenceIsLegal() {
        PerfAppealCreateRequest req = new PerfAppealCreateRequest();
        req.setSheetId(SHEET_ID);
        req.setReason("无证据申诉");

        IdResult result = service.createMine(req, LOGIN);
        assertNotNull(result.getId());
        verify(appealDao).insert(any(PerfAppeal.class));
        verify(resourceFileService, never()).submit(anyString(), any(), anyString());
    }

    /*--------------------------------- D3 资格三判（含不定档可提） ---------------------------------*/

    @Test
    void createMine_rejectsExemptOrResignedSheet() {
        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(false, false, true));
        PerfAppealCreateRequest req = request("理由");

        RuntimeException err = assertThrows(RuntimeException.class, () -> service.createMine(req, LOGIN));
        assertTrue(err.getMessage().contains("不参与申诉"));
        verify(appealDao, never()).insert(any());
    }

    @Test
    void createMine_rejectsPureRecordProject() {
        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(true, true, true));
        PerfAppealCreateRequest req = request("理由");

        RuntimeException err = assertThrows(RuntimeException.class, () -> service.createMine(req, LOGIN));
        assertTrue(err.getMessage().contains("纯记录项目"));
    }

    @Test
    void createMine_rejectsWhenTotalScoreMissing() {
        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(true, false, false));
        PerfAppealCreateRequest req = request("理由");

        RuntimeException err = assertThrows(RuntimeException.class, () -> service.createMine(req, LOGIN));
        assertTrue(err.getMessage().contains("尚未出分"));
    }

    @Test
    void createMine_acceptsNoGradeProjectAsLongAsTotalScoreExists() {
        //不定档（gradeRequired=false）但有总分：D3 拍板可提
        PerfSheet noGradeSheet = sheet(true, false, true);
        PerfSheetResultSnapshot snap = JSON.parseObject(noGradeSheet.getResultjson(), PerfSheetResultSnapshot.class);
        snap.setGradeRequired(false);
        noGradeSheet.setResultjson(JSON.toJSONString(snap));
        when(sheetDao.findById(SHEET_ID)).thenReturn(noGradeSheet);

        IdResult result = service.createMine(request("不定档也能申诉"), LOGIN);
        assertNotNull(result.getId());
    }

    /*--------------------------------- 受理期与周期态 ---------------------------------*/

    @Test
    void createMine_rejectsAfterAppealDeadline() {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6", "20260101235959"));
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.createMine(request("理由"), LOGIN));
        assertTrue(err.getMessage().contains("受理已截止"));
        verify(appealDao, never()).insert(any());
    }

    @Test
    void createMine_deadlineBoundaryEqualIsAllowed() {
        try (MockedStatic<FarmTimeTool> mocked = mockStatic(FarmTimeTool.class)) {
            mocked.when(FarmTimeTool::getTimeDate14).thenReturn(FIXED_NOW);
            when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("6", FIXED_NOW));
            //now=APPEALEND 边界：compareTo=0 必须放行
            IdResult result = service.createMine(request("边界时刻提单"), LOGIN);
            assertNotNull(result.getId());
        }
    }

    @Test
    void createMine_rejectsNonPublicityCycleStates() {
        for (String cstate : List.of("5", "7", "8")) {
            when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle(cstate, "20991231235959"));
            RuntimeException err = assertThrows(RuntimeException.class,
                    () -> service.createMine(request("理由"), LOGIN));
            assertTrue(err.getMessage().contains("申诉") || err.getMessage().contains("公示")
                    || err.getMessage().contains("停止"), "cstate=" + cstate + " 文案=" + err.getMessage());
        }
        verify(appealDao, never()).insert(any());
    }

    @Test
    void createMine_rejectsSheetNotOwnedByLogin() {
        PerfSheet other = sheet(true, false, true);
        other.setObjkey("someone-else");
        when(sheetDao.findById(SHEET_ID)).thenReturn(other);
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.createMine(request("理由"), LOGIN));
        assertTrue(err.getMessage().contains("不属于本人"));
    }

    /*--------------------------------- 文本收口 ---------------------------------*/

    @Test
    void createMine_rejectsBlankReasonAndOverlongReason() {
        assertThrows(RuntimeException.class, () -> service.createMine(request("   "), LOGIN));
        String overlong = "x".repeat(PerfAppealConstants.REASON_MAX_LEN + 1);
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.createMine(request(overlong), LOGIN));
        assertTrue(err.getMessage().contains("4000"));
        verify(appealDao, never()).insert(any());
    }

    @Test
    void createMine_stripsEmojiBeforePersist() {
        IdResult result = service.createMine(request("理由带emoji😀收个尾"), LOGIN);
        assertNotNull(result.getId());
        ArgumentCaptor<PerfAppeal> cap = ArgumentCaptor.forClass(PerfAppeal.class);
        verify(appealDao).insert(cap.capture());
        assertEquals("理由带emoji收个尾", cap.getValue().getReason());
    }

    /*--------------------------------- 证据校验 ---------------------------------*/

    @Test
    void createMine_rejectsMissingEvidenceFile() {
        PerfAppealCreateRequest req = request("理由");
        req.setEvidenceFileIds(List.of("gone"));
        when(resourceFileService.getResourceFileById("gone", false)).thenReturn(null);
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.createMine(req, LOGIN));
        assertTrue(err.getMessage().contains("证据附件不存在"));
        verify(appealDao, never()).insert(any());
    }

    @Test
    void createMine_rejectsMoreThanTwentyEvidenceFiles() {
        PerfAppealCreateRequest req = request("理由");
        req.setEvidenceFileIds(java.util.stream.Stream.generate(() -> "f")
                .limit(21).map(i -> i + System.nanoTime()).toList());
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.createMine(req, LOGIN));
        assertTrue(err.getMessage().contains("最多 20"));
    }

    /*--------------------------------- 撤回 ---------------------------------*/

    @Test
    void withdraw_successCancelsEvidenceAndEmitsTerminate() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        pending.setSource(PerfAppealConstants.SOURCE_SELF);
        pending.setObjkey(LOGIN);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.withdrawSelf(eq(APPEAL_ID), eq(LOGIN), anyString(), anyString())).thenReturn(1);
        PerfAppeal terminated = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        terminated.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_SELF);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending, terminated);

        service.withdraw(APPEAL_ID, LOGIN);

        verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, APPEAL_ID);
        ArgumentCaptor<PerfAppealLog> logCap = ArgumentCaptor.forClass(PerfAppealLog.class);
        verify(logDao).insert(logCap.capture());
        assertEquals(PerfAppealConstants.LOG_WITHDRAW, logCap.getValue().getAction());
        verify(eventEmitter).emitAppealTerminate(eq(terminated), anyString(),
                eq(PerfAppealConstants.CANCEL_SOURCE_SELF), any());
    }

    @Test
    void withdraw_conflictBranchesGiveChineseReasons() {
        //代登记单拒撤
        PerfAppeal proxy = appeal(PerfAppealConstants.ASTATE_PENDING);
        proxy.setSource(PerfAppealConstants.SOURCE_PROXY);
        proxy.setObjkey(LOGIN);
        when(appealDao.findById(APPEAL_ID)).thenReturn(proxy);
        when(appealDao.withdrawSelf(anyString(), anyString(), anyString(), anyString())).thenReturn(0);
        assertTrue(assertThrows(RuntimeException.class, () -> service.withdraw(APPEAL_ID, LOGIN))
                .getMessage().contains("代登记"));

        //已分派 2 态拒撤
        PerfAppeal assigned = appeal(PerfAppealConstants.ASTATE_ASSIGNED);
        assigned.setSource(PerfAppealConstants.SOURCE_SELF);
        assigned.setObjkey(LOGIN);
        when(appealDao.findById(APPEAL_ID)).thenReturn(assigned);
        assertTrue(assertThrows(RuntimeException.class, () -> service.withdraw(APPEAL_ID, LOGIN))
                .getMessage().contains("已受理分派"));

        //已办结拒撤
        PerfAppeal finished = appeal(PerfAppealConstants.ASTATE_FINISHED);
        finished.setSource(PerfAppealConstants.SOURCE_SELF);
        finished.setObjkey(LOGIN);
        when(appealDao.findById(APPEAL_ID)).thenReturn(finished);
        assertTrue(assertThrows(RuntimeException.class, () -> service.withdraw(APPEAL_ID, LOGIN))
                .getMessage().contains("已办结"));

        //已终止拒撤
        PerfAppeal terminated = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        terminated.setSource(PerfAppealConstants.SOURCE_SELF);
        terminated.setObjkey(LOGIN);
        when(appealDao.findById(APPEAL_ID)).thenReturn(terminated);
        assertTrue(assertThrows(RuntimeException.class, () -> service.withdraw(APPEAL_ID, LOGIN))
                .getMessage().contains("已终止"));
        verify(resourceFileService, never()).cancelByApp(any(), anyString());
    }

    /*--------------------------------- 代登记 ---------------------------------*/

    @Test
    void proxy_rejectsIllegalContactWayAndBlankProxyReason() {
        PerfAppealProxyRequest req = new PerfAppealProxyRequest();
        req.setSheetId(SHEET_ID);
        req.setReason("代员工申诉");
        req.setContactway(PerfAppealConstants.CONTACT_SELF);
        req.setProxyreason("线下沟通");
        assertTrue(assertThrows(RuntimeException.class, () -> service.proxy(req, LOGIN))
                .getMessage().contains("联系渠道"));

        req.setContactway(PerfAppealConstants.CONTACT_PHONE);
        req.setProxyreason("  ");
        assertTrue(assertThrows(RuntimeException.class, () -> service.proxy(req, LOGIN))
                .getMessage().contains("代登记原因"));
        verify(appealDao, never()).insert(any());
    }

    @Test
    void proxy_persistsSourceTwoAndEmitsProxyEvent() {
        PerfAppealProxyRequest req = new PerfAppealProxyRequest();
        req.setSheetId(SHEET_ID);
        req.setReason("代员工申诉");
        req.setContactway(PerfAppealConstants.CONTACT_PHONE);
        req.setProxyreason("员工来电诉求");
        when(resourceFileService.getResourceFileById(anyString(), eq(false))).thenReturn(resourceFile("f9"));
        req.setEvidenceFileIds(List.of("f9"));

        IdResult result = service.proxy(req, LOGIN);
        assertNotNull(result.getId());
        ArgumentCaptor<PerfAppeal> cap = ArgumentCaptor.forClass(PerfAppeal.class);
        verify(appealDao).insert(cap.capture());
        assertEquals(PerfAppealConstants.SOURCE_PROXY, cap.getValue().getSource());
        assertEquals(PerfAppealConstants.CONTACT_PHONE, cap.getValue().getContactway());
        assertEquals("员工来电诉求", cap.getValue().getProxyreason());
        //代登记单 OBJKEY 仍是被考核人而非代录人
        assertEquals(LOGIN, cap.getValue().getObjkey());
        verify(eventEmitter).emitAppealProxy(any(PerfAppeal.class), anyString(), eq("员工甲"));
    }

    /*--------------------------------- 本人视图与白名单 ---------------------------------*/

    @Test
    void mineDetail_assemblesTimelineAndFiltersInternalActions() {
        PerfAppeal appeal = appeal(PerfAppealConstants.ASTATE_PENDING);
        appeal.setObjkey(LOGIN);
        appeal.setEvidencejson(JSON.toJSONString(List.of(anchor("f1"))));
        when(appealDao.findMineById(APPEAL_ID, LOGIN)).thenReturn(appeal);
        when(logDao.listByAppeal(APPEAL_ID)).thenReturn(List.of(
                log(PerfAppealConstants.LOG_CREATE, "20261123100000"),
                log(PerfAppealConstants.LOG_SAVE_DRAFT, "20261123110000"),
                log(PerfAppealConstants.LOG_WITHDRAW, "20261123120000")));

        MineAppealView view = service.mineDetail(APPEAL_ID, LOGIN);

        assertEquals(APPEAL_ID, view.getAppealId());
        assertEquals(2, view.getTimeline().size());
        assertEquals(Set.of(PerfAppealConstants.LOG_CREATE, PerfAppealConstants.LOG_WITHDRAW),
                view.getTimeline().stream().map(MineAppealView.TimelineNode::getAction).collect(Collectors.toSet()));
        assertEquals(1, view.getEvidence().size());
        assertEquals("f1", view.getEvidence().get(0).getId());
        assertEquals(1, view.getEvidenceCount());
    }

    @Test
    void mineList_mapsQueuePositionForPendingOnly() {
        PerfAppeal first = appeal(PerfAppealConstants.ASTATE_PENDING);
        first.setObjkey(LOGIN);
        PerfAppeal done = appeal(PerfAppealConstants.ASTATE_FINISHED);
        done.setObjkey(LOGIN);
        when(appealDao.listMine(eq(LOGIN), any())).thenReturn(List.of(first, done));
        when(appealDao.countPendingBefore(anyString(), anyString(), anyString())).thenReturn(1);

        List<MineAppealView> views = service.mineList(LOGIN, null);
        assertEquals(2, views.size());
        assertEquals(2, views.get(0).getQueuePosition());
        assertNull(views.get(1).getQueuePosition());
        //列表视图不带明细
        assertEquals(0, views.get(0).getTimeline().size());
        assertEquals(0, views.get(0).getEvidence().size());
    }

    @Test
    void mineViewWhitelist_hasNoInternalColumns() {
        //字段级白名单断言：敏感列（OBJKEY/RESOLVERKEY/WORKGUARD/DRAFT*/内部日志）永不出现
        Set<String> allowed = Set.of("appealId", "cycleId", "cycleName", "sheetId", "objname",
                "astate", "astateName", "source", "sourceName", "contactway", "proxyreason",
                "createByName", "reason", "deadline", "ctime", "finishtime", "canceltime",
                "cancelreason", "cancelsource", "cancelsourceName", "result", "queuePosition",
                "evidenceCount", "evidence", "timeline");
        Set<String> actual = Arrays.stream(MineAppealView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowed, actual);

        Set<String> allowedNode = Set.of("action", "actionName", "ctime", "operatorName", "reason");
        Set<String> actualNode = Arrays.stream(MineAppealView.TimelineNode.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowedNode, actualNode);
    }

    /*--------------------------------- R3b 总台列表与候选人 ---------------------------------*/

    @Test
    void receipts_enrichesRowsAndReportsZeroHandler() {
        Map<String, Object> pendingRow = new HashMap<>();
        pendingRow.put("ID", APPEAL_ID);
        pendingRow.put("CYCLEID", CYCLE_ID);
        pendingRow.put("SHEETID", SHEET_ID);
        pendingRow.put("OBJNAME", "韦小宝");
        pendingRow.put("ASTATE", "1");
        pendingRow.put("SOURCE", "1");
        pendingRow.put("CONTACTWAY", "SELF");
        pendingRow.put("RESOLVERKEY", "NONE");
        pendingRow.put("CUSERKEY", LOGIN);
        pendingRow.put("CTIME", FIXED_NOW);
        pendingRow.put("DEADLINE", "20991231235959");
        pendingRow.put("EVIDENCEJSON", null);
        DataResult data = new DataResult(List.of(pendingRow), 1, 10, 1);
        when(appealDao.queryData(any(org.farm2.tools.db.DataQuery.class))).thenReturn(data);
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycle("6", "20991231235959")));
        when(appealDao.countPendingBefore(anyString(), anyString(), anyString())).thenReturn(0);
        when(handlerResolver.handlerCount(PerfAppealConstants.ACTION_HANDLE)).thenReturn(0);

        ReceiptPageResult page = service.receipts(org.farm2.tools.db.DataQuery.getInstance());

        assertEquals(1, page.getRows().size());
        ReceiptView row = page.getRows().get(0);
        assertEquals(APPEAL_ID, row.getAppealId());
        assertEquals("2026年Q4考核", row.getCycleName());
        assertEquals("待受理", row.getAstateName());
        assertEquals(1, row.getQueuePosition());
        assertNull(row.getResolverName(), "NONE 哨兵处理人不得下发姓名");
        assertNotNull(row.getStayText());
        assertFalse(row.isNotifyRecorded());
        assertTrue(page.isZeroHandler());
        assertEquals(0, page.getHandlerCount());
    }

    @Test
    void receipts_proxyAppealWithoutNotifyJsonFlagsNotRecorded() {
        Map<String, Object> proxyRow = new HashMap<>();
        proxyRow.put("ID", APPEAL_ID);
        proxyRow.put("CYCLEID", CYCLE_ID);
        proxyRow.put("SHEETID", SHEET_ID);
        proxyRow.put("ASTATE", "2");
        proxyRow.put("SOURCE", "2");
        proxyRow.put("CONTACTWAY", "PHONE");
        proxyRow.put("RESOLVERKEY", "h1");
        proxyRow.put("RESOLVERNAME", "处理人甲");
        proxyRow.put("CUSERKEY", "desk1");
        proxyRow.put("CTIME", FIXED_NOW);
        proxyRow.put("DEADLINE", "20991231235959");
        proxyRow.put("NOTIFYJSON", null);
        DataResult data = new DataResult(List.of(proxyRow), 1, 10, 1);
        when(appealDao.queryData(any(org.farm2.tools.db.DataQuery.class))).thenReturn(data);
        when(cycleDao.findByIds(anyList())).thenReturn(List.of());
        when(handlerResolver.handlerCount(PerfAppealConstants.ACTION_HANDLE)).thenReturn(2);

        ReceiptPageResult page = service.receipts(org.farm2.tools.db.DataQuery.getInstance());

        assertFalse(page.getRows().get(0).isNotifyRecorded());
        assertEquals("处理人甲", page.getRows().get(0).getResolverName());
        assertFalse(page.isZeroHandler());
        assertNull(page.getRows().get(0).getQueuePosition(), "非 1 态不装配排队位次");
    }

    @Test
    void receipts_enrichesProjectNameViaCycleProjectTranslation() {
        //门户待办首标题=方案名：周期→项目 ID→项目名两次批量窄查；软删项目落空由 mock 空表表达为 null
        Map<String, Object> pendingRow = new HashMap<>();
        pendingRow.put("ID", APPEAL_ID);
        pendingRow.put("CYCLEID", CYCLE_ID);
        pendingRow.put("SHEETID", SHEET_ID);
        pendingRow.put("OBJNAME", "韦小宝");
        pendingRow.put("ASTATE", "1");
        pendingRow.put("SOURCE", "1");
        pendingRow.put("CONTACTWAY", "SELF");
        pendingRow.put("RESOLVERKEY", "NONE");
        pendingRow.put("CUSERKEY", LOGIN);
        pendingRow.put("CTIME", FIXED_NOW);
        pendingRow.put("DEADLINE", "20991231235959");
        pendingRow.put("EVIDENCEJSON", null);
        when(appealDao.queryData(any(org.farm2.tools.db.DataQuery.class)))
                .thenReturn(new DataResult(List.of(pendingRow), 1, 10, 1));
        when(cycleDao.findByIds(anyList())).thenReturn(List.of(cycle("6", "20991231235959")));
        PerfCycle withProject = cycle("6", "20991231235959");
        withProject.setProjectid("p1");
        when(cycleDao.findProjectIdByIds(anyList())).thenReturn(List.of(withProject));
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setName("2026销售线年度考核方案");
        when(perfProjectDao.findBriefByIds(anyList())).thenReturn(List.of(project));
        when(appealDao.countPendingBefore(anyString(), anyString(), anyString())).thenReturn(0);
        when(handlerResolver.handlerCount(PerfAppealConstants.ACTION_HANDLE)).thenReturn(0);

        ReceiptView row = service.receipts(org.farm2.tools.db.DataQuery.getInstance()).getRows().get(0);

        assertEquals("2026销售线年度考核方案", row.getProjectName());
    }

    @Test
    void handlerCandidates_mapsNameRows() {
        NameRow nr = new NameRow();
        nr.setUserkey("h1");
        nr.setName("处理人甲");
        when(handlerResolver.findCandidates(PerfAppealConstants.ACTION_HANDLE)).thenReturn(List.of(nr));

        List<HandlerCandidateView> candidates = service.handlerCandidates();

        assertEquals(1, candidates.size());
        assertEquals("h1", candidates.get(0).getUserKey());
        assertEquals("处理人甲", candidates.get(0).getName());
    }

    /*--------------------------------- R3b 分派/改派 ---------------------------------*/

    @Test
    void assign_pendingSuccessOccupiesWorkguardAndEmitsAssign() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending, pending);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(pending);
        when(handlerResolver.isEnabledHolder("h1", PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.assignPending(eq(APPEAL_ID), eq("h1"), anyString(), anyString(), anyString()))
                .thenReturn(1);

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("h1");
        service.assign(APPEAL_ID, req, LOGIN);

        verify(appealDao).assignPending(eq(APPEAL_ID), eq("h1"), anyString(), anyString(), anyString());
        ArgumentCaptor<PerfAppealLog> logCap = ArgumentCaptor.forClass(PerfAppealLog.class);
        verify(logDao).insert(logCap.capture());
        assertEquals(PerfAppealConstants.LOG_ASSIGN, logCap.getValue().getAction());
        assertEquals("h1", logCap.getValue().getTokey());
        verify(eventEmitter).emitAppealAssign(any(), eq("2026年Q4考核"), anyString(), eq(false));
    }

    @Test
    void assign_rejectsWhenCandidateDisabledOrPermissionRevoked() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending);
        when(handlerResolver.isEnabledHolder("gone", PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("gone");
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.assign(APPEAL_ID, req, LOGIN));
        assertTrue(err.getMessage().contains("停用或未持有"));
        verify(appealDao, never()).assignPending(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(eventEmitter, never()).emitAppealAssign(any(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void assign_workguardDuplicateKeyGivesChineseHint() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(pending);
        when(handlerResolver.isEnabledHolder("h1", PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.assignPending(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("uk_perf_appeal_work"));

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("h1");
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.assign(APPEAL_ID, req, LOGIN));
        assertTrue(err.getMessage().contains("处理通道"));
    }

    @Test
    void assign_reassignWithDraftArchivesBlocksThenClearsDraft() {
        PerfAppeal handling = appeal(PerfAppealConstants.ASTATE_HANDLING);
        handling.setResolverkey("old-h");
        //R3c 新形状：根上带 schemaVersion，归档遍历必须 null 安全跳过该键，只转移 DRAFT 快照块
        handling.setDraftmetajson(
                "{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-1\",\"chunkCount\":1}}");
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling, handling);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(handling);
        when(handlerResolver.isEnabledHolder("new-h", PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.reassignWritable(eq(APPEAL_ID), eq("old-h"), eq("new-h"), anyString(),
                anyString(), anyString())).thenReturn(1);
        when(appealDao.clearDraftForReassign(eq(APPEAL_ID), anyString(), anyString())).thenReturn(1);

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("new-h");
        service.assign(APPEAL_ID, req, LOGIN);

        //块属主带旧属主谓词从工单项转给日志项；schemaVersion 非快照键，恰好一次转移
        verify(chunkDao, times(1)).reassignOwnerBySnapId(eq("snap-1"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).clearDraftForReassign(eq(APPEAL_ID), anyString(), anyString());
        ArgumentCaptor<PerfAppealLog> logCap = ArgumentCaptor.forClass(PerfAppealLog.class);
        verify(logDao).insert(logCap.capture());
        PerfAppealLog log = logCap.getValue();
        assertEquals(PerfAppealConstants.LOG_REASSIGN, log.getAction());
        assertEquals("old-h", log.getFromkey());
        assertEquals("new-h", log.getTokey());
        assertNotNull(log.getDetailjson(), "草稿定位须随日志留档");
        verify(eventEmitter).emitAppealAssign(any(), eq("2026年Q4考核"), anyString(), eq(true));
    }

    @Test
    void assign_reassignZeroRowsMeansConflict() {
        PerfAppeal assigned = appeal(PerfAppealConstants.ASTATE_ASSIGNED);
        assigned.setResolverkey("old-h");
        when(appealDao.findById(APPEAL_ID)).thenReturn(assigned);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(assigned);
        when(handlerResolver.isEnabledHolder("new-h", PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.reassignWritable(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(0);

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("new-h");
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.assign(APPEAL_ID, req, LOGIN));
        assertTrue(err.getMessage().contains("改派失败"));
        verify(chunkDao, never()).reassignOwnerBySnapId(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void assign_closedAppealRejected() {
        PerfAppeal finished = appeal(PerfAppealConstants.ASTATE_FINISHED);
        when(appealDao.findById(APPEAL_ID)).thenReturn(finished);
        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("h1");
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.assign(APPEAL_ID, req, LOGIN));
        assertTrue(err.getMessage().contains("已办结"));
        verify(handlerResolver, never()).isEnabledHolder(anyString(), anyString());
    }

    /*--------------------------------- R3b 作废 ---------------------------------*/

    @Test
    void void_pendingSimplePathCancelsEvidenceAndEmitsDeskTerminate() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending, pending);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.cancelPending(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                eq("无需受理"), anyString(), anyString())).thenReturn(1);

        PerfAppealVoidRequest req = new PerfAppealVoidRequest();
        req.setReason("无需受理");
        service.voidAppeal(APPEAL_ID, req, LOGIN);

        verify(appealDao).cancelPending(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                eq("无需受理"), anyString(), anyString());
        verify(appealDao, never()).cancelWritable(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, APPEAL_ID);
        ArgumentCaptor<PerfAppealLog> logCap = ArgumentCaptor.forClass(PerfAppealLog.class);
        verify(logDao).insert(logCap.capture());
        assertEquals(PerfAppealConstants.LOG_VOID, logCap.getValue().getAction());
        assertEquals("无需受理", logCap.getValue().getReason());
        verify(eventEmitter).emitAppealTerminate(any(), eq("2026年Q4考核"),
                eq(PerfAppealConstants.CANCEL_SOURCE_DESK), eq("无需受理"));
    }

    @Test
    void void_writableWithDraftArchivesBeforeClearing() {
        PerfAppeal handling = appeal(PerfAppealConstants.ASTATE_HANDLING);
        handling.setResolverkey("h1");
        handling.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-9\"}}");
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling, handling);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(handling);
        when(appealDao.cancelWritable(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString())).thenReturn(1);

        PerfAppealVoidRequest req = new PerfAppealVoidRequest();
        req.setReason("员工撤诉");
        service.voidAppeal(APPEAL_ID, req, LOGIN);

        verify(chunkDao).reassignOwnerBySnapId(eq("snap-9"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).cancelWritable(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                eq("员工撤诉"), anyString(), anyString());
        verify(appealDao, never()).cancelPending(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void void_blankReasonRejectedAndZeroRowsConflict() {
        PerfAppealVoidRequest blank = new PerfAppealVoidRequest();
        blank.setReason("  ");
        assertThrows(RuntimeException.class, () -> service.voidAppeal(APPEAL_ID, blank, LOGIN));

        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.cancelPending(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString())).thenReturn(0);
        PerfAppealVoidRequest req = new PerfAppealVoidRequest();
        req.setReason("重复提单");
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.voidAppeal(APPEAL_ID, req, LOGIN));
        assertTrue(err.getMessage().contains("作废失败"));
        verify(resourceFileService, never()).cancelByApp(any(), anyString());
    }

    /*--------------------------------- R3b 代登记线下告知 ---------------------------------*/

    @Test
    void proxy_persistsNotifyRecordsAndRejectsBadTime() {
        PerfAppealProxyRequest req = new PerfAppealProxyRequest();
        req.setSheetId(SHEET_ID);
        req.setReason("代员工申诉");
        req.setContactway(PerfAppealConstants.CONTACT_PHONE);
        req.setProxyreason("员工来电诉求");
        NotifyRecord record = new NotifyRecord();
        record.setWay("电话");
        record.setNotifyTime("20261123103000");
        record.setOperator("前台小王");
        req.setNotifyRecords(List.of(record));

        IdResult result = service.proxy(req, LOGIN);
        assertNotNull(result.getId());
        ArgumentCaptor<PerfAppeal> cap = ArgumentCaptor.forClass(PerfAppeal.class);
        verify(appealDao).insert(cap.capture());
        List<NotifyRecord> saved = JSON.parseArray(cap.getValue().getNotifyjson(), NotifyRecord.class);
        assertEquals(1, saved.size());
        assertEquals("前台小王", saved.get(0).getOperator());

        NotifyRecord bad = new NotifyRecord();
        bad.setWay("电话");
        bad.setNotifyTime("2026-11-23");
        bad.setOperator("前台小王");
        req.setNotifyRecords(List.of(bad));
        RuntimeException err = assertThrows(RuntimeException.class, () -> service.proxy(req, LOGIN));
        assertTrue(err.getMessage().contains("告知时间"));
    }

    /*--------------------------------- R3b 总台详情 ---------------------------------*/

    @Test
    void receiptView_includesAllLogsDraftAndVersionCount() {
        PerfAppeal handling = appeal(PerfAppealConstants.ASTATE_HANDLING);
        handling.setResolverkey("h1");
        handling.setResolvername("处理人甲");
        handling.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-2\"}}");
        handling.setDrafttime(FIXED_NOW);
        handling.setDrafteditrev(2);
        handling.setNotifyjson(JSON.toJSONString(List.of()));
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling);
        when(logDao.listByAppeal(APPEAL_ID)).thenReturn(List.of(
                log(PerfAppealConstants.LOG_CREATE, "20261123100000"),
                log(PerfAppealConstants.LOG_SAVE_DRAFT, "20261123110000")));
        when(snapshotService.read(handling.getDraftmetajson(), "DRAFT")).thenReturn("{\"k\":1}");
        when(rversionDao.countBySheet(SHEET_ID)).thenReturn(3);

        ReceiptDetailView view = service.receiptView(APPEAL_ID);

        assertEquals(2, view.getLogs().size(), "总台面不过滤内部动作");
        assertEquals("保存草稿", view.getLogs().get(1).getActionName());
        assertTrue(view.isDraftPresent());
        assertEquals(2, view.getDraftEditRev());
        assertEquals("{\"k\":1}", view.getDraftSnapshots().get("DRAFT"));
        assertEquals(3, view.getSheetVersionCount());
        assertEquals("处理人甲", view.getResolverName());
    }

    @Test
    void receiptView_unknownIdThrows() {
        when(appealDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.receiptView("gone"));
    }

    @Test
    void receiptWhitelist_hasNoInternalColumns() {
        Set<String> allowedReceipt = Set.of("appealId", "cycleId", "cycleName", "projectName", "sheetId", "objname",
                "astate", "astateName", "source", "sourceName", "contactway", "proxyreason", "reason",
                "resolverName", "createByName", "deadline", "ctime", "finishtime", "canceltime",
                "cancelreason", "cancelsource", "cancelsourceName", "result", "queuePosition",
                "stayText", "evidenceCount", "notifyRecorded");
        Set<String> actualReceipt = Arrays.stream(ReceiptView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowedReceipt, actualReceipt);

        Set<String> allowedDetail = Set.of("appealId", "cycleId", "cycleName", "sheetId", "objname",
                "astate", "astateName", "source", "sourceName", "contactway", "proxyreason", "reason",
                "resolverName", "createByName", "deadline", "ctime", "finishtime", "canceltime",
                "cancelreason", "cancelsource", "cancelsourceName", "result", "queuePosition",
                "stayText", "sheetVersionCount", "evidence", "logs", "notifyRecords",
                "draftPresent", "draftTime", "draftRev", "draftEditRev", "draftSnapshots");
        Set<String> actualDetail = Arrays.stream(ReceiptDetailView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowedDetail, actualDetail);

        Set<String> allowedLog = Set.of("action", "actionName", "ctime", "operatorName",
                "fromName", "toName", "reason", "content");
        assertEquals(allowedLog, Arrays.stream(ReceiptLogNode.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));

        assertEquals(Set.of("userKey", "name"), Arrays.stream(HandlerCandidateView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));
        assertEquals(Set.of("way", "notifyTime", "operator"),
                Arrays.stream(NotifyRecord.class.getDeclaredFields())
                        .map(Field::getName).collect(Collectors.toSet()));
    }

    @Test
    void stayText_formatsDurationByLargestUnit() {
        assertEquals("0分钟", PerfAppealServiceImpl.stayText("20261123100000", "20261123100000"));
        assertEquals("1小时30分", PerfAppealServiceImpl.stayText("20261123100000", "20261123113000"));
        assertEquals("2天3小时", PerfAppealServiceImpl.stayText("20261123100000", "20261125130000"));
        assertEquals("—", PerfAppealServiceImpl.stayText("bad", "20261123100000"));
    }

    /*--------------------------------- R3b 批量作废与物理删除 ---------------------------------*/

    @Test
    void batchVoid_runsEachInIndependentResultAndCollectsFailures() {
        PerfAppeal p1 = appeal(PerfAppealConstants.ASTATE_PENDING);
        p1.setId("a-bv1");
        PerfAppeal p2 = appeal(PerfAppealConstants.ASTATE_ASSIGNED);
        p2.setId("a-bv2");
        PerfAppeal p3 = appeal(PerfAppealConstants.ASTATE_FINISHED);
        p3.setId("a-bv3");
        when(appealDao.findById("a-bv1")).thenReturn(p1);
        when(appealDao.findById("a-bv2")).thenReturn(p2);
        when(appealDao.findById("a-bv3")).thenReturn(p3);
        //L1 硬化：批量逐条走 lockAppealRow，锁内对象与预读一致（4 态单锁内仍由状态闸拒绝）
        when(appealDao.lockById("a-bv1")).thenReturn(p1);
        when(appealDao.lockById("a-bv2")).thenReturn(p2);
        when(appealDao.lockById("a-bv3")).thenReturn(p3);
        //第三条 4 态在服务层抛错，前两条走终止通道（来源均为 DESK）
        when(appealDao.cancelPending(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString())).thenReturn(1);
        when(appealDao.cancelWritable(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString())).thenReturn(1);

        PerfAppealBatchVoidRequest req = new PerfAppealBatchVoidRequest();
        req.setIds(List.of("a-bv1", "a-bv2", "a-bv3", " "));
        req.setReason("批量清理重复单");
        PerfBatchResult<Void> result = service.batchVoid(req, LOGIN);

        assertEquals(3, result.getTotal(), "空白 ID 不计入，去重后 3 条");
        assertEquals(2, result.getSucceeded());
        assertEquals(1, result.getItems().stream().filter(i -> !i.isSuccess()).count());
        verify(appealDao).cancelPending(eq("a-bv1"), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                eq("批量清理重复单"), anyString(), anyString());
        verify(appealDao).cancelWritable(eq("a-bv2"), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                eq("批量清理重复单"), anyString(), anyString());
    }

    @Test
    void batchVoid_blankReasonRejectedUpfront() {
        PerfAppealBatchVoidRequest req = new PerfAppealBatchVoidRequest();
        req.setIds(List.of(APPEAL_ID));
        req.setReason("  ");
        assertThrows(RuntimeException.class, () -> service.batchVoid(req, LOGIN));
    }

    @Test
    void purgeOne_pendingCascadesChunksLogsEvidenceAndRow() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        PerfAppealLog log1 = log(PerfAppealConstants.LOG_CREATE, "20261123100000");
        log1.setId("log-1");
        when(appealDao.findById(APPEAL_ID)).thenReturn(pending);
        when(logDao.listByAppeal(APPEAL_ID)).thenReturn(List.of(log1));

        service.purgeOne(APPEAL_ID, LOGIN);

        //工单草稿块与日志留档块双口径清理
        verify(chunkDao).deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, APPEAL_ID);
        verify(chunkDao).deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, "log-1");
        verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, APPEAL_ID);
        verify(logDao).deleteByAppeal(APPEAL_ID);
        verify(appealDao).physicalDelete(APPEAL_ID);
    }

    @Test
    void purgeOne_rejectsWritableAndFinishedStates() {
        for (String astate : List.of(PerfAppealConstants.ASTATE_ASSIGNED,
                PerfAppealConstants.ASTATE_HANDLING, PerfAppealConstants.ASTATE_FINISHED)) {
            PerfAppeal blocked = appeal(astate);
            when(appealDao.findById(APPEAL_ID)).thenReturn(blocked);
            RuntimeException err = assertThrows(RuntimeException.class,
                    () -> service.purgeOne(APPEAL_ID, LOGIN));
            assertTrue(err.getMessage().contains("物理删除"));
        }
        verify(appealDao, never()).physicalDelete(anyString());
        verify(logDao, never()).deleteByAppeal(anyString());
    }

    @Test
    void purgeOne_terminatedStateAllowed() {
        PerfAppeal terminated = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        terminated.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_DESK);
        when(appealDao.findById(APPEAL_ID)).thenReturn(terminated);
        when(logDao.listByAppeal(APPEAL_ID)).thenReturn(List.of());

        service.purgeOne(APPEAL_ID, LOGIN);

        verify(appealDao).physicalDelete(APPEAL_ID);
    }

    @Test
    void cascadeDeleteCycle_noAppeals_zeroOp() {
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of());

        service.cascadeDeleteCycle(CYCLE_ID);

        verify(chunkDao, never()).deleteByOwner(anyString(), anyString());
        verify(resourceFileService, never()).cancelByApp(any(), anyString());
        verify(logDao, never()).deleteByAppeal(anyString());
        verify(appealDao, never()).deleteByCycleId(anyString());
    }

    @Test
    void cascadeDeleteCycle_cleansEachAppealThenBulkDeletes() {
        PerfAppeal first = appeal(PerfAppealConstants.ASTATE_ASSIGNED);
        first.setId("a-1");
        PerfAppeal second = appeal(PerfAppealConstants.ASTATE_FINISHED);
        second.setId("a-2");
        PerfAppealLog log1 = log(PerfAppealConstants.LOG_ASSIGN, "20261123100000");
        log1.setId("log-1");
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(first, second));
        when(logDao.listByAppeal("a-1")).thenReturn(List.of(log1));
        when(logDao.listByAppeal("a-2")).thenReturn(List.of());

        service.cascadeDeleteCycle(CYCLE_ID);

        //每张单：草稿块→日志块→附件归属→日志行，与 purgeOne 同序；工单本体循环外一把删
        InOrder inOrder = org.mockito.Mockito.inOrder(chunkDao, resourceFileService, logDao, appealDao);
        inOrder.verify(chunkDao).deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, "a-1");
        inOrder.verify(chunkDao).deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG, "log-1");
        inOrder.verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, "a-1");
        inOrder.verify(logDao).deleteByAppeal("a-1");
        inOrder.verify(chunkDao).deleteByOwner(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, "a-2");
        inOrder.verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, "a-2");
        inOrder.verify(logDao).deleteByAppeal("a-2");
        inOrder.verify(appealDao).deleteByCycleId(CYCLE_ID);
        //日志块只对实际存在的日志调用
        verify(chunkDao, never()).deleteByOwner(eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), eq("a-2"));
    }

    @Test
    void cascadeDeleteCycle_chunkLeftover_throwsAndSignalsRollback() {
        PerfAppeal first = appeal(PerfAppealConstants.ASTATE_ASSIGNED);
        first.setId("a-1");
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(first));
        when(logDao.listByAppeal("a-1")).thenReturn(List.of());
        //块属主零残留断言发现残留（模拟 deleteByOwner 未删净）
        when(chunkDao.findOwnerIdsByKindsAndOwners(any(), any())).thenReturn(List.of("a-1"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.cascadeDeleteCycle(CYCLE_ID));
        assertTrue(ex.getMessage().contains("快照块残留"));
        verify(chunkDao).findOwnerIdsByKindsAndOwners(
                eq(Set.of(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL,
                        PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG)),
                any());
    }

    /*--------------------------------- R3d 收尾 L1：分派/作废锁内当前读，不信入口预读 ---------------------------------*/

    @Test
    void voidAppeal_archivesDraftByLockedStateWhenPreReadIsStale() {
        //等锁期间处理人 saveDraft 提交：预读是 2 态无草稿，锁内当前读已变 3 态带草稿
        PerfAppeal preRead = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "h1");
        PerfAppeal locked = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "h1");
        locked.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-l1\"}}");
        PerfAppeal refreshed = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        when(appealDao.findById(APPEAL_ID)).thenReturn(preRead, refreshed);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(locked); //具体 stub 优先于 setUp 的 any 桥接
        when(appealDao.cancelWritable(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString())).thenReturn(1);

        PerfAppealVoidRequest req = new PerfAppealVoidRequest();
        req.setReason("并发作废");
        service.voidAppeal(APPEAL_ID, req, LOGIN);

        //必须按锁内 3 态有草稿走块属主转移归档，不被预读 2 态无草稿误导成简分支
        verify(chunkDao).reassignOwnerBySnapId(eq("snap-l1"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).cancelWritable(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_DESK),
                anyString(), anyString(), anyString());
        verify(appealDao, never()).cancelPending(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assign_archivesDraftByLockedStateWhenPreReadIsStale() {
        //预读 2 态无草稿，等锁期间草稿落库变 3 态；改派必须按锁内现态归档旧处理人草稿
        PerfAppeal preRead = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "h1");
        PerfAppeal locked = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "h1");
        locked.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-l2\"}}");
        PerfAppeal refreshed = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "h2");
        when(appealDao.findById(APPEAL_ID)).thenReturn(preRead, refreshed);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(locked);
        when(handlerResolver.isEnabledHolder("h2", PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.reassignWritable(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(1);
        when(appealDao.clearDraftForReassign(anyString(), anyString(), anyString())).thenReturn(1);

        PerfAppealAssignRequest req = new PerfAppealAssignRequest();
        req.setResolverKey("h2");
        service.assign(APPEAL_ID, req, LOGIN);

        verify(chunkDao).reassignOwnerBySnapId(eq("snap-l2"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).reassignWritable(eq(APPEAL_ID), eq("h1"), eq("h2"),
                anyString(), anyString(), anyString());
        verify(appealDao, never()).assignPending(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    /*--------------------------------- R3d 强停取消（cancelOne·STOP 渠道） ---------------------------------*/

    @Test
    void cancelStop_noAppeals_zeroOp() {
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of());

        int canceled = service.cancelOpenByCycleStop(CYCLE_ID, "2026年Q4考核", "组织调整", LOGIN);

        assertEquals(0, canceled);
        verify(appealDao, never()).lockById(anyString());
        verify(appealDao, never()).cancelPending(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(eventEmitter, never()).emitAppealTerminate(any(), anyString(), anyString(), any());
    }

    @Test
    void cancelStop_onlyOpenStatesLockedAndTerminated_keepOrderAndCount() {
        //1/2/3 态终止；4 已办结、5 已终止跳过；listByCycle 已按 ID 序返回，锁定必须同序
        PerfAppeal p1 = appeal(PerfAppealConstants.ASTATE_PENDING);
        p1.setId("a-s1");
        PerfAppeal p2 = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "h1");
        p2.setId("a-s2");
        PerfAppeal p3 = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "h2");
        p3.setId("a-s3");
        PerfAppeal finished = appeal(PerfAppealConstants.ASTATE_FINISHED);
        finished.setId("a-s4");
        PerfAppeal terminated = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        terminated.setId("a-s5");
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(p1, p2, p3, finished, terminated));
        //锁内当前读与预读同态（无并发变化）
        when(appealDao.lockById("a-s1")).thenReturn(p1);
        when(appealDao.lockById("a-s2")).thenReturn(p2);
        when(appealDao.lockById("a-s3")).thenReturn(p3);
        when(appealDao.cancelPending(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString())).thenReturn(1);
        when(appealDao.cancelWritable(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString())).thenReturn(1);
        when(appealDao.findById(anyString())).thenAnswer(inv -> {
            PerfAppeal done = appeal(PerfAppealConstants.ASTATE_TERMINATED);
            done.setId(inv.getArgument(0));
            done.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_STOP);
            return done;
        });

        int canceled = service.cancelOpenByCycleStop(CYCLE_ID, "2026年Q4考核", "组织调整本期终止", LOGIN);

        assertEquals(3, canceled);
        //锁定顺序固定为 ID 序，防跨单死锁；4/5 态不锁定
        InOrder lockOrder = org.mockito.Mockito.inOrder(appealDao);
        lockOrder.verify(appealDao).lockById("a-s1");
        lockOrder.verify(appealDao).lockById("a-s2");
        lockOrder.verify(appealDao).lockById("a-s3");
        verify(appealDao, never()).lockById("a-s4");
        verify(appealDao, never()).lockById("a-s5");
        verify(appealDao).cancelPending(eq("a-s1"), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString());
        verify(appealDao).cancelWritable(eq("a-s2"), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString());
        verify(appealDao).cancelWritable(eq("a-s3"), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString());
        //每单证据注销＋STOP 终止事件（matcher 必须全参对齐，裸枚举补 eq）
        verify(resourceFileService, times(3)).cancelByApp(
                eq(Farm2RegisteTypeEnum.PERF_APPEAL), anyString());
        verify(eventEmitter, times(3)).emitAppealTerminate(any(), eq("2026年Q4考核"),
                eq(PerfAppealConstants.CANCEL_SOURCE_STOP), eq("组织调整本期终止"));
    }

    @Test
    void cancelStop_skipsAppealFinishedWhileWaitingLock() {
        //等锁期间工单被办结：lockById 当前读回 4 态，跳过不终止
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        PerfAppeal nowFinished = appeal(PerfAppealConstants.ASTATE_FINISHED);
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(pending));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(nowFinished);

        int canceled = service.cancelOpenByCycleStop(CYCLE_ID, "2026年Q4考核", "组织调整", LOGIN);

        assertEquals(0, canceled);
        verify(appealDao, never()).cancelPending(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(eventEmitter, never()).emitAppealTerminate(any(), anyString(), anyString(), any());
    }

    @Test
    void cancelStop_pendingReasonCarriesReliefSuffixAndCancelLog() {
        PerfAppeal pending = appeal(PerfAppealConstants.ASTATE_PENDING);
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(pending));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(pending);
        when(appealDao.cancelPending(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString())).thenReturn(1);
        PerfAppeal done = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        done.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_STOP);
        when(appealDao.findById(APPEAL_ID)).thenReturn(done);

        service.cancelOpenByCycleStop(CYCLE_ID, "2026年Q4考核", "组织调整本期终止", LOGIN);

        //CANCELREASON 带线下救济后缀；日志 REASON 仍存原文
        verify(appealDao).cancelPending(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                eq("组织调整本期终止" + PerfAppealConstants.STOP_RELIEF_SUFFIX),
                anyString(), anyString());
        ArgumentCaptor<PerfAppealLog> logCap = ArgumentCaptor.forClass(PerfAppealLog.class);
        verify(logDao).insert(logCap.capture());
        assertEquals(PerfAppealConstants.LOG_CANCEL, logCap.getValue().getAction());
        assertEquals("组织调整本期终止", logCap.getValue().getReason());
        assertEquals("周期强停取消申诉", logCap.getValue().getContent());
    }

    @Test
    void cancelStop_writableWithDraftArchivesThenClearsGuard() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "h1");
        handling.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-s1\"}}");
        when(appealDao.listByCycle(CYCLE_ID)).thenReturn(List.of(handling));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(handling);
        when(appealDao.cancelWritable(anyString(), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString())).thenReturn(1);
        PerfAppeal done = appeal(PerfAppealConstants.ASTATE_TERMINATED);
        done.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_STOP);
        when(appealDao.findById(APPEAL_ID)).thenReturn(done);

        service.cancelOpenByCycleStop(CYCLE_ID, "2026年Q4考核", "组织调整", LOGIN);

        //草稿块先属主转移 APPEAL→LOG，再走清草稿/释放通道 SQL
        verify(chunkDao).reassignOwnerBySnapId(eq("snap-s1"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).cancelWritable(eq(APPEAL_ID), eq(PerfAppealConstants.CANCEL_SOURCE_STOP),
                anyString(), anyString(), anyString());
        verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_APPEAL, APPEAL_ID);
    }

    @Test
    void buildStopCancelReason_appendsSuffixAndTruncatesBodyKeepingTail() {
        String suffix = PerfAppealConstants.STOP_RELIEF_SUFFIX;
        String reason = "组织调整本期终止";
        String withSuffix = PerfAppealServiceImpl.buildStopCancelReason(reason);
        assertTrue(withSuffix.endsWith(suffix));
        assertTrue(withSuffix.startsWith(reason));
        //短原因不补齐、不截断，长度=原文+固定后缀
        assertEquals(reason.length() + suffix.length(), withSuffix.length());

        //超长原因：总长封 512，正文截断、提示尾巴必须保住
        String longReason = "x".repeat(600);
        String truncated = PerfAppealServiceImpl.buildStopCancelReason(longReason);
        assertEquals(PerfAppealConstants.SHORT_REASON_MAX_LEN, truncated.length());
        assertTrue(truncated.endsWith(suffix));
        assertEquals(PerfAppealConstants.SHORT_REASON_MAX_LEN - suffix.length(),
                truncated.substring(0, truncated.length() - suffix.length()).length());

        //空原因也只落后缀，不出现 null 字样
        assertEquals(suffix, PerfAppealServiceImpl.buildStopCancelReason(null));
    }

    /*--------------------------------- R3d 刀3 发布闸只读视图 ---------------------------------*/

    @Test
    void publishGate_assemblesDeadlinesCountsAndItems() {
        PerfCycle cycle = cycle("6", "20200101000000"); //申诉受理期限已过
        cycle.setPublishend("20200101000000"); //公示期限已过
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        PerfAppeal p1 = appeal(PerfAppealConstants.ASTATE_PENDING);
        p1.setId("a-g1");
        PerfAppeal p2 = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "h1");
        p2.setId("a-g2");
        PerfAppeal p3 = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "h2");
        p3.setId("a-g3");
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of(p1, p2, p3));

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertEquals(CYCLE_ID, view.getCycleId());
        assertEquals("6", view.getCstate());
        assertEquals("20200101000000", view.getPublishEnd());
        assertEquals("20200101000000", view.getAppealEnd());
        assertTrue(view.isPublishExpired());
        assertTrue(view.isAppealExpired());
        assertEquals(3, view.getOpenAppealCount());
        assertEquals(1, view.getPendingCount());
        assertEquals(1, view.getAssignedCount());
        assertEquals(1, view.getHandlingCount());
        assertFalse(view.isAppealGateOpen());
        assertFalse(view.isTimeAndAppealReady(), "有未办结申诉，即使双期限到期也不放行");
        assertEquals(3, view.getItems().size());
        PerfPublishGateView.OpenAppealItem first = view.getItems().get(0);
        assertEquals("a-g1", first.getAppealId());
        assertEquals("韦小宝", first.getObjname());
        assertEquals(PerfAppealConstants.ASTATE_PENDING, first.getAstate());
        assertEquals("待受理", first.getAstateName());
        assertEquals(FIXED_NOW, first.getCtime());
        assertNotNull(first.getStayText());
    }

    @Test
    void publishGate_allFinishedAndDeadlinesPassed_readyAndEmptyItems() {
        PerfCycle cycle = cycle("6", "20200101000000");
        cycle.setPublishend("20200101000000");
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertTrue(view.isPublishExpired());
        assertTrue(view.isAppealExpired());
        assertEquals(0, view.getOpenAppealCount());
        assertTrue(view.isAppealGateOpen());
        assertTrue(view.isTimeAndAppealReady(), "双期限到期且零未办结=前三道闸放行");
        assertTrue(view.getItems().isEmpty());
    }

    @Test
    void publishGate_deadlinesNotPassed_notReadyEvenWithoutOpenAppeal() {
        PerfCycle cycle = cycle("6", "20991231235959");
        cycle.setPublishend("20991231235959");
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertFalse(view.isPublishExpired());
        assertFalse(view.isAppealExpired());
        assertTrue(view.isAppealGateOpen(), "申诉闸只看未办结数，与期限无关");
        assertFalse(view.isTimeAndAppealReady(), "期限未到不放行");
    }

    @Test
    void publishGate_nullDeadlinesTreatedAsNotExpired() {
        PerfCycle cycle = cycle("5", null); //校准中，双期限尚未冻结
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertFalse(view.isPublishExpired());
        assertFalse(view.isAppealExpired());
        assertFalse(view.isTimeAndAppealReady());
    }

    @Test
    void publishGate_missingCycleThrows() {
        when(cycleDao.findById("gone")).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.buildPublishGateView("gone"));
        assertTrue(ex.getMessage().contains("考核周期不存在"));
        verify(appealDao, never()).listOpenByCycle(anyString());
    }

    @Test
    void publishGate_fourthGateListsIncompleteMembersAndBlocksReady() {
        PerfCycle cycle = cycle("6", "20200101000000");
        cycle.setPublishend("20200101000000"); //双期限已过
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());
        //expectedResult=true 但无输出 → 第④闸逐人点名"韦小宝：无计算结果"
        when(sheetDao.listByCycle(CYCLE_ID)).thenReturn(List.of(sheet(true, false, false)));

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertFalse(view.isResultComplete());
        assertEquals(1, view.getCompletenessErrors().size());
        assertTrue(view.getCompletenessErrors().get(0).contains("韦小宝"));
        assertFalse(view.isReadyToPublish(), "第④闸不过，即使前三闸放行也不能发布");
        assertTrue(view.isTimeAndAppealReady(), "前三闸本身仍是放行态，两闸口径独立");
    }

    @Test
    void publishGate_allFourGatesPass_readyToPublish() {
        PerfCycle cycle = cycle("6", "20200101000000");
        cycle.setPublishend("20200101000000");
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());
        //手工补一个带最终等次的完整 output（helper 默认不设 grade）
        PerfSheet ok = sheet(true, false, true);
        PerfSheetResultSnapshot snap = JSON.parseObject(ok.getResultjson(), PerfSheetResultSnapshot.class);
        org.farm2.perf.engine.model.EngineOutput.GradeResult grade =
                new org.farm2.perf.engine.model.EngineOutput.GradeResult();
        grade.setFinalGrade("A");
        grade.setNotEntered(false);
        snap.getOutput().setGrade(grade);
        ok.setResultjson(JSON.toJSONString(snap));
        when(sheetDao.listByCycle(CYCLE_ID)).thenReturn(List.of(ok));

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertTrue(view.isResultComplete());
        assertTrue(view.getCompletenessErrors().isEmpty());
        assertTrue(view.isReadyToPublish());
        assertFalse(view.isLaterPublished(), "无更晚已发布周期时补发标志默认 false");
    }

    @Test
    void publishGate_laterPublishedFlagFromLaterCycleCount() {
        PerfCycle cycle = cycle("6", "20200101000000");
        cycle.setPublishend("20200101000000");
        cycle.setProjectid("p1");
        cycle.setEnddate("20260131");
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle);
        when(appealDao.listOpenByCycle(CYCLE_ID)).thenReturn(List.of());
        when(cycleDao.countLaterPublished("p1", "20260131", CYCLE_ID)).thenReturn(1);

        PerfPublishGateView view = service.buildPublishGateView(CYCLE_ID);

        assertTrue(view.isLaterPublished(), "同项目存在更晚已发布周期=补发旧周期，前端须警告不追溯");
    }

    @Test
    void publishGateView_whitelistFields() {
        Set<String> allowed = Set.of("cycleId", "cstate", "publishEnd", "appealEnd",
                "publishExpired", "appealExpired", "openAppealCount", "pendingCount",
                "assignedCount", "handlingCount", "appealGateOpen", "timeAndAppealReady",
                "resultComplete", "completenessErrors", "readyToPublish", "laterPublished", "items");
        Set<String> actual = Arrays.stream(PerfPublishGateView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowed, actual);

        Set<String> allowedItem = Set.of("appealId", "objname", "astate",
                "astateName", "ctime", "stayText");
        Set<String> actualItem = Arrays.stream(PerfPublishGateView.OpenAppealItem.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet());
        assertEquals(allowedItem, actualItem);
    }

    @Test
    void batchPurge_collectsPerItemResultsAndRejectsEmpty() {
        assertThrows(RuntimeException.class,
                () -> service.batchPurge(new PerfAppealBatchPurgeRequest(), LOGIN));
        PerfAppealBatchPurgeRequest empty = new PerfAppealBatchPurgeRequest();
        empty.setIds(List.of());
        assertThrows(RuntimeException.class, () -> service.batchPurge(empty, LOGIN));

        PerfAppeal ok = appeal(PerfAppealConstants.ASTATE_PENDING);
        ok.setId("a-p1");
        PerfAppeal handling = appeal(PerfAppealConstants.ASTATE_HANDLING);
        handling.setId("a-p2");
        when(appealDao.findById("a-p1")).thenReturn(ok);
        when(appealDao.findById("a-p2")).thenReturn(handling);
        when(logDao.listByAppeal("a-p1")).thenReturn(List.of());

        PerfAppealBatchPurgeRequest req = new PerfAppealBatchPurgeRequest();
        req.setIds(List.of("a-p1", "a-p2"));
        PerfBatchResult<Void> result = service.batchPurge(req, LOGIN);

        assertEquals(2, result.getTotal());
        assertEquals(1, result.getSucceeded());
        verify(appealDao).physicalDelete("a-p1");
        verify(appealDao, never()).physicalDelete("a-p2");
    }

    /*--------------------------------- R3c 端点 11：处理人任务列表 ---------------------------------*/

    @Test
    void taskScopeAstates_mapsTwoScopesAndRejectsIllegal() {
        assertEquals(Set.of("2", "3"), PerfAppealConstants.taskScopeAstates("todo"));
        //done 档已办结（4）＋已终止（5）合并展示，不再有副滑块控制
        assertEquals(Set.of("4", "5"), PerfAppealConstants.taskScopeAstates("done"));
        //null 回落默认 todo，非法值抛异常不静默
        assertEquals(Set.of("2", "3"), PerfAppealConstants.taskScopeAstates(null));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAppealConstants.taskScopeAstates("bogus"));
        //已拆除的预留档位不静默回落，老调用方直接报错暴露
        assertThrows(IllegalArgumentException.class,
                () -> PerfAppealConstants.taskScopeAstates("all"));
        assertThrows(IllegalArgumentException.class,
                () -> PerfAppealConstants.taskScopeAstates("cancelled"));
    }

    /** 分页 DataResult 大写列行夹具（与受理台 receipts 测试同范式） */
    private Map<String, Object> taskRow(String astate, String ctime) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", APPEAL_ID);
        row.put("CYCLEID", CYCLE_ID);
        row.put("SHEETID", SHEET_ID);
        row.put("OBJNAME", "韦小宝");
        row.put("ASTATE", astate);
        row.put("CANCELSOURCE", null);
        row.put("SOURCE", "1");
        row.put("CONTACTWAY", "SELF");
        row.put("PROXYREASON", null);
        row.put("REASON", "评分有误");
        row.put("DEADLINE", "20991231235959");
        row.put("CTIME", ctime);
        row.put("FINISHTIME", null);
        row.put("CANCELTIME", null);
        row.put("CANCELREASON", null);
        row.put("RESULT", null);
        row.put("EVIDENCEJSON", null);
        row.put("DRAFTMETAJSON", null);
        return row;
    }

    @Test
    void tasks_paginatesAndAssemblesRowsWithServerSideOwnerGuard() {
        Map<String, Object> assigned = taskRow("2", FIXED_NOW);
        Map<String, Object> handling = taskRow("3", FIXED_NOW);
        handling.put("DRAFTMETAJSON", "{\"k1\":{}}");
        DataResult data = new DataResult(List.of(assigned, handling), 1, 20, 2);
        when(appealDao.queryData(any(DataQuery.class))).thenReturn(data);
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of(cycle("6", "20991231235959")));

        HandlerTaskPageResult page = service.tasks(DataQuery.getInstance(), LOGIN);

        assertEquals(2, page.getTotalSize());
        assertEquals(1, page.getPage());
        assertEquals(20, page.getPageSize());
        assertEquals(2, page.getRows().size());
        HandlerTaskView first = page.getRows().get(0);
        assertEquals("2026年Q4考核", first.getCycleName());
        assertEquals("韦小宝", first.getObjname());
        assertTrue(first.isWritable());
        assertNull(first.getWritableBlockReason());
        assertFalse(first.isDraftPresent());
        assertTrue(page.getRows().get(1).isDraftPresent());

        //服务端硬条：骨架＋属主 RESOLVERKEY＋默认排序，不信前端规则
        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(appealDao).queryData(captor.capture());
        String rules = captor.getValue().getRules().toString();
        assertTrue(rules.contains("STATE"));
        assertTrue(rules.contains("RESOLVERKEY"));
        assertEquals(2, captor.getValue().getSorts().size());
    }

    @Test
    void tasks_enrichesProjectNameViaCycleProjectTranslation() {
        //处理台与受理台同范式：周期→项目 ID→项目名两次窄查，方案名进首标题，周期名降副行
        Map<String, Object> assigned = taskRow("2", FIXED_NOW);
        when(appealDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(assigned), 1, 20, 1));
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of(cycle("6", "20991231235959")));
        PerfCycle withProject = cycle("6", "20991231235959");
        withProject.setProjectid("p1");
        when(cycleDao.findProjectIdByIds(anyList())).thenReturn(List.of(withProject));
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setName("2026销售线年度考核方案");
        when(perfProjectDao.findBriefByIds(anyList())).thenReturn(List.of(project));

        HandlerTaskView view = service.tasks(DataQuery.getInstance(), LOGIN).getRows().get(0);

        assertEquals("2026销售线年度考核方案", view.getProjectName());
    }

    @Test
    void tasks_keepsControllerRulesAndAppendsOwnerGuard() {
        //Controller 翻译的 ASTATE IN 规则必须保留，服务端只追加不覆盖
        DataQuery query = DataQuery.getInstance();
        query.addRule(new org.farm2.tools.db.commons.SqlRule(
                " and A.ASTATE in (?,?)", List.of("2", "3")));
        when(appealDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(), 1, 10, 0));
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of());

        service.tasks(query, LOGIN);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(appealDao).queryData(captor.capture());
        String rules = captor.getValue().getRules().toString();
        assertTrue(rules.contains("ASTATE"));
        assertTrue(rules.contains("RESOLVERKEY"));
    }

    @Test
    void tasks_revokedHolderRejectedAndNoDaoCall() {
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.tasks(DataQuery.getInstance(), LOGIN));
        assertTrue(err.getMessage().contains("权限已收回"));
        verify(appealDao, never()).queryData(any(DataQuery.class));
    }

    @Test
    void tasks_blankLoginRejected() {
        assertThrows(RuntimeException.class,
                () -> service.tasks(DataQuery.getInstance(), " "));
    }

    @Test
    void tasks_finishedRowInPublishedCycleReadonlyWithFinishedReason() {
        Map<String, Object> finished = taskRow("4", FIXED_NOW);
        when(appealDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(finished), 1, 10, 1));
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of(cycle("7", "20991231235959")));

        HandlerTaskView view = service.tasks(DataQuery.getInstance(), LOGIN).getRows().get(0);

        assertFalse(view.isWritable());
        assertTrue(view.getWritableBlockReason().contains("已办结"));
    }

    @Test
    void tasks_handlingRowInStoppedCycleReadonlyWithStoppedReason() {
        Map<String, Object> handling = taskRow("3", FIXED_NOW);
        when(appealDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(handling), 1, 10, 1));
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of(cycle("8", "20991231235959")));

        HandlerTaskView view = service.tasks(DataQuery.getInstance(), LOGIN).getRows().get(0);

        assertFalse(view.isWritable());
        assertTrue(view.getWritableBlockReason().contains("已停止"));
    }

    @Test
    void tasks_nullCycleCstateDoesNotThrowAndClosesChannel() {
        //真机回归（2026-11-24 NPE）：周期缺 CSTATE（窄查漏列/脏数据）时 Set.of contains(null) 曾直接 500；
        //现三列窄查保证带状态，且 isFinishedCycle 对 null 安全回落，最差给白话原因不炸接口
        Map<String, Object> handling = taskRow("3", FIXED_NOW);
        PerfCycle broken = cycle("6", "20991231235959");
        broken.setCstate(null);
        when(appealDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(List.of(handling), 1, 10, 1));
        when(cycleDao.findIdNameCstateByIds(anyList())).thenReturn(List.of(broken));

        HandlerTaskView view = service.tasks(DataQuery.getInstance(), LOGIN).getRows().get(0);

        assertFalse(view.isWritable());
        assertNotNull(view.getWritableBlockReason());
        assertTrue(view.getWritableBlockReason().contains("处理通道已关闭"));
    }

    /*--------------------------------- R3c 端点 12：处理人办案视图 ---------------------------------*/

    @Test
    void handleView_assemblesContextLogsEvidenceAndWorkbench() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN);
        appeal.setEvidencejson(JSON.toJSONString(List.of(anchor("f1"))));
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(logDao.listByAppeal(APPEAL_ID)).thenReturn(
                List.of(log(PerfAppealConstants.LOG_ASSIGN, "20261123110000")));
        PerfCalibrationSheetView workbench = new PerfCalibrationSheetView();
        when(calibrationService.sheet(SHEET_ID)).thenReturn(workbench);

        HandlerAppealView view = service.handleView(APPEAL_ID, LOGIN);

        assertEquals(APPEAL_ID, view.getAppealId());
        assertEquals("韦小宝", view.getObjname());
        assertTrue(view.isWritable());
        assertNull(view.getWritableBlockReason());
        assertSame(workbench, view.getWorkbench());
        assertEquals(1, view.getEvidence().size());
        assertEquals(1, view.getLogs().size());
        //处理人数据只经同模块 bean 复用，不产生 HTTP 概念；校准装配恰好一次
        verify(calibrationService).sheet(SHEET_ID);
    }

    @Test
    void handleView_notCurrentResolverRejected() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "other-user"));
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.handleView(APPEAL_ID, LOGIN));
        assertTrue(err.getMessage().contains("不属于当前登录人"));
        verify(calibrationService, never()).sheet(anyString());
    }

    @Test
    void handleView_noneResolverRejected() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_PENDING, PerfAppealConstants.NONE));
        assertThrows(RuntimeException.class, () -> service.handleView(APPEAL_ID, LOGIN));
        verify(calibrationService, never()).sheet(anyString());
    }

    @Test
    void handleView_revokedHolderRejectedBeforeLoadingAppeal() {
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        assertThrows(RuntimeException.class, () -> service.handleView(APPEAL_ID, LOGIN));
        verify(appealDao, never()).findById(anyString());
    }

    @Test
    void handleView_unknownIdRejected() {
        when(appealDao.findById(APPEAL_ID)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.handleView(APPEAL_ID, LOGIN));
    }

    @Test
    void handleView_terminatedInStoppedCycleReadonlyButWorkbenchLoaded() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_TERMINATED, LOGIN);
        appeal.setCancelsource(PerfAppealConstants.CANCEL_SOURCE_STOP);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("8", "20991231235959"));
        when(calibrationService.sheet(SHEET_ID)).thenReturn(new PerfCalibrationSheetView());

        HandlerAppealView view = service.handleView(APPEAL_ID, LOGIN);

        assertFalse(view.isWritable());
        assertTrue(view.getWritableBlockReason().contains("已终止"));
        assertNotNull(view.getWorkbench());
    }

    @Test
    void handleView_finishedInPublishedCycleReadonly() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_FINISHED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("7", "20991231235959"));
        when(calibrationService.sheet(SHEET_ID)).thenReturn(new PerfCalibrationSheetView());

        HandlerAppealView view = service.handleView(APPEAL_ID, LOGIN);

        assertFalse(view.isWritable());
        assertTrue(view.getWritableBlockReason().contains("已办结"));
    }

    @Test
    void handleView_fillsDraftPartsViaSnapshotService() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        appeal.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-1\"}}");
        appeal.setDrafttime("20261123120000");
        appeal.setDraftrev(3);
        appeal.setDrafteditrev(2);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(snapshotService.read(anyString(), eq("DRAFT"))).thenReturn("{\"a\":1}");
        when(calibrationService.sheet(SHEET_ID)).thenReturn(new PerfCalibrationSheetView());

        HandlerAppealView view = service.handleView(APPEAL_ID, LOGIN);

        assertTrue(view.isDraftPresent());
        assertEquals("20261123120000", view.getDraftTime());
        assertEquals(3, view.getDraftRev());
        assertEquals(2, view.getDraftEditRev());
        assertEquals("{\"a\":1}", view.getDraftSnapshots().get("DRAFT"));
    }

    @Test
    void handleView_rejectsLegacyDraftMetaWithoutSchemaVersion() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        //旧形状（R3c 草稿端点上线前的任何数据）缺 schemaVersion，显式报错重建不静默容忍
        appeal.setDraftmetajson("{\"DRAFT\":{\"snapId\":\"legacy-snap\"}}");
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(calibrationService.sheet(SHEET_ID)).thenReturn(new PerfCalibrationSheetView());

        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.handleView(APPEAL_ID, LOGIN));
        assertTrue(err.getMessage().contains("草稿结构版本"));
    }

    @Test
    void handleView_withoutDraftKeepsEmptySnapshotFace() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(calibrationService.sheet(SHEET_ID)).thenReturn(new PerfCalibrationSheetView());

        HandlerAppealView view = service.handleView(APPEAL_ID, LOGIN);

        assertFalse(view.isDraftPresent());
        assertTrue(view.getDraftSnapshots().isEmpty());
        //无草稿也必须下发编辑版本基线 0（库列 NOT NULL DEFAULT 0），退回/恢复窗据此组乐观锁报文，
        //曾因下发 null 被前端守卫静默拦截，真机出现"确认退回无反应"
        assertNotNull(view.getDraftEditRev());
        assertEquals(0, view.getDraftEditRev());
        verify(snapshotService, never()).read(anyString(), anyString());
    }

    /*--------------------------------- R3c 端点 13：保存草稿 ---------------------------------*/

    private static final String NEW_DRAFT_META =
            "{\"DRAFT\":{\"snapId\":\"new-snap\",\"byteSize\":10,\"chunkCount\":1,\"sha256\":\"abc\"}}";

    private PerfCycle publicityCycleWithRev(int resultRev) {
        PerfCycle c = cycle("6", "20991231235959");
        c.setResultrev(resultRev);
        return c;
    }

    private PerfAppealDraftRequest draftRequest(Integer editRev) {
        PerfAppealDraftRequest req = new PerfAppealDraftRequest();
        req.setSheetId(SHEET_ID);
        req.setExpectedDraftEditRev(editRev);
        PerfCalibrationRequest.ValueChange change = new PerfCalibrationRequest.ValueChange();
        change.setId("score-1");
        req.setScoreChanges(List.of(change));
        return req;
    }

    @Test
    void saveDraft_firstSaveWritesChunksFlipsStateAndSkipsGc() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN);
        appeal.setDrafteditrev(0);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(snapshotService.save(eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL),
                eq(APPEAL_ID), anyMap())).thenReturn(NEW_DRAFT_META);
        when(appealDao.saveDraft(eq(APPEAL_ID), eq(LOGIN), eq(0), anyString(), eq(3),
                anyString(), eq(LOGIN))).thenReturn(1);

        PerfAppealDraftView view = service.saveDraft(APPEAL_ID, draftRequest(0), LOGIN);

        assertEquals(1, view.getDraftEditRev());
        assertEquals(3, view.getDraftRev());
        assertTrue(view.isHandling());
        assertNotNull(view.getDraftTime());
        //落库 meta 必须带 schemaVersion，且保留 DRAFT 快照定位
        ArgumentCaptor<String> metaCap = ArgumentCaptor.forClass(String.class);
        verify(appealDao).saveDraft(eq(APPEAL_ID), eq(LOGIN), eq(0), metaCap.capture(),
                eq(3), anyString(), eq(LOGIN));
        com.alibaba.fastjson2.JSONObject stored = JSON.parseObject(metaCap.getValue());
        assertEquals(PerfAppealConstants.DRAFT_META_SCHEMA_VERSION,
                stored.getIntValue(PerfAppealConstants.DRAFT_META_VERSION_KEY));
        assertEquals("new-snap",
                stored.getJSONObject(PerfAppealConstants.DRAFT_SNAPSHOT_KEY).getString("snapId"));
        //首存无旧块，不触发 GC；写一条 SAVE_DRAFT 日志
        verify(chunkDao, never()).deleteBySnapIdScoped(anyString(), anyString(), anyString());
        verify(logDao).insert(any(PerfAppealLog.class));
    }

    @Test
    void saveDraft_secondSaveGcsOldSnapshotsByScope() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        appeal.setDrafteditrev(1);
        appeal.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"old-snap\"}}");
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(4));
        when(snapshotService.save(anyString(), anyString(), anyMap())).thenReturn(NEW_DRAFT_META);
        when(appealDao.saveDraft(anyString(), anyString(), eq(1), anyString(), eq(4),
                anyString(), anyString())).thenReturn(1);

        PerfAppealDraftView view = service.saveDraft(APPEAL_ID, draftRequest(1), LOGIN);

        assertEquals(2, view.getDraftEditRev());
        assertEquals(4, view.getDraftRev(), "每次保存重盖 DRAFTREV 为当前全场版本（续命）");
        //时序：新块先插（save 已调用）→更新成功→旧块按 APPEAL+工单双属主谓词 GC
        verify(chunkDao).deleteBySnapIdScoped("old-snap",
                PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, APPEAL_ID);
    }

    @Test
    void saveDraft_conflictZeroRowsThrowsAndSkipsGcAndLog() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        appeal.setDrafteditrev(2);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(snapshotService.save(anyString(), anyString(), anyMap())).thenReturn(NEW_DRAFT_META);
        //ABA：客户端拿旧 editRev=1，库里已到 2，条件 UPDATE 0 行
        when(appealDao.saveDraft(anyString(), anyString(), eq(1), anyString(), anyInt(),
                anyString(), anyString())).thenReturn(0);

        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.saveDraft(APPEAL_ID, draftRequest(1), LOGIN));
        assertTrue(err.getMessage().contains("草稿版本已变化"));
        verify(chunkDao, never()).deleteBySnapIdScoped(anyString(), anyString(), anyString());
        verify(logDao, never()).insert(any(PerfAppealLog.class));
    }

    @Test
    void saveDraft_rejectsWhenWritableGateFails() {
        //撤权
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        assertThrows(RuntimeException.class, () -> service.saveDraft(APPEAL_ID, draftRequest(0), LOGIN));
        verify(appealDao, never()).saveDraft(anyString(), anyString(), any(), anyString(),
                any(), anyString(), anyString());

        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        //非属主
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, "intruder"));
        assertThrows(RuntimeException.class, () -> service.saveDraft(APPEAL_ID, draftRequest(0), LOGIN));
        //终态 4/5、待受理 1
        for (String closed : List.of(PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.ASTATE_FINISHED, PerfAppealConstants.ASTATE_TERMINATED)) {
            when(appealDao.findById(APPEAL_ID))
                    .thenReturn(handlerAppeal(closed, LOGIN));
            assertThrows(RuntimeException.class, () -> service.saveDraft(APPEAL_ID, draftRequest(0), LOGIN));
        }
        verify(appealDao, never()).saveDraft(anyString(), anyString(), any(), anyString(),
                any(), anyString(), anyString());
    }

    @Test
    void saveDraft_rejectsWhenCycleNotInPublicity() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        for (String cstate : List.of("5", "7", "8")) {
            when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle(cstate, "20991231235959"));
            RuntimeException err = assertThrows(RuntimeException.class,
                    () -> service.saveDraft(APPEAL_ID, draftRequest(0), LOGIN));
            assertTrue(err.getMessage().contains("处理通道已关闭"));
        }
        verify(appealDao, never()).saveDraft(anyString(), anyString(), any(), anyString(),
                any(), anyString(), anyString());
    }

    @Test
    void saveDraft_rejectsMissingEditRevMismatchedSheetAndEmptyBody() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));

        PerfAppealDraftRequest noRev = draftRequest(null);
        RuntimeException e1 = assertThrows(RuntimeException.class,
                () -> service.saveDraft(APPEAL_ID, noRev, LOGIN));
        assertTrue(e1.getMessage().contains("expectedDraftEditRev"));

        PerfAppealDraftRequest wrongSheet = draftRequest(0);
        wrongSheet.setSheetId("other-sheet");
        RuntimeException e2 = assertThrows(RuntimeException.class,
                () -> service.saveDraft(APPEAL_ID, wrongSheet, LOGIN));
        assertTrue(e2.getMessage().contains("不一致"));

        assertThrows(RuntimeException.class, () -> service.saveDraft(APPEAL_ID, null, LOGIN));
        verify(appealDao, never()).saveDraft(anyString(), anyString(), any(), anyString(),
                any(), anyString(), anyString());
    }

    @Test
    void draftSummary_coversEmptyAndStats() {
        PerfAppealDraftRequest empty = draftRequest(0);
        empty.setScoreChanges(List.of());
        assertEquals("保存草稿（内容无变化）", PerfAppealServiceImpl.draftSummary(empty));
        PerfAppealDraftRequest full = draftRequest(0);
        full.setSharedChanges(List.of(new PerfCalibrationRequest.ValueChange()));
        PerfCalibrationRequest.DynOps ops = new PerfCalibrationRequest.DynOps();
        ops.setAdded(List.of(new PerfCalibrationRequest.DynAdd()));
        ops.setUpdated(List.of(new PerfCalibrationRequest.DynUpdate()));
        ops.setDeletedIds(List.of("dyn-1"));
        full.setDynOps(ops);
        String summary = PerfAppealServiceImpl.draftSummary(full);
        assertTrue(summary.contains("环评值 1 行"));
        assertTrue(summary.contains("共填值 1 行"));
        assertTrue(summary.contains("增 1/改 1/删 1"));
    }

    /*--------------------------------- R3c 端点 14：草稿预览 ---------------------------------*/

    @Test
    void previewDraft_delegatesSimulateWithNullCoefAndReturnsWrapper() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        PerfCalibrationPreview calcPreview = new PerfCalibrationPreview();
        when(calibrationService.simulateDraft(any(), eq(false), eq(true))).thenReturn(calcPreview);

        PerfAppealPreviewView view = service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN);

        assertSame(calcPreview, view.getPreview());
        assertEquals(3, view.getCurrentResultRev());
        assertFalse(view.isResultRevStale());
        ArgumentCaptor<PerfCalibrationRequest> cap = ArgumentCaptor.forClass(PerfCalibrationRequest.class);
        verify(calibrationService).simulateDraft(cap.capture(), eq(false), eq(true));
        PerfCalibrationRequest sent = cap.getValue();
        assertNull(sent.getCoef(), "申诉 DTO 无 coef，转校准请求必须恒 null（白名单隔离）");
        assertEquals(3, sent.getResultRev());
        assertEquals(SHEET_ID, sent.getSheetId());
        assertEquals(1, sent.getScoreChanges().size());
    }

    @Test
    void previewDraft_staleResultRevAddsWarningAtFirstPosition() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        appeal.setDraftrev(2);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(4));
        PerfCalibrationPreview calcPreview = new PerfCalibrationPreview();
        when(calibrationService.simulateDraft(any(), eq(false), eq(true))).thenReturn(calcPreview);

        PerfAppealPreviewView view = service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN);

        assertTrue(view.isResultRevStale());
        assertEquals(2, view.getDraftRev());
        assertEquals(4, view.getCurrentResultRev());
        assertEquals(1, view.getPreview().getWarnings().size());
        assertTrue(view.getPreview().getWarnings().get(0).contains("v2"));
        assertTrue(view.getPreview().getWarnings().get(0).contains("v4"));
    }

    @Test
    void previewDraft_freshRevAndNoDraftAreNotStale() {
        PerfAppeal appeal = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        appeal.setDraftrev(4);
        when(appealDao.findById(APPEAL_ID)).thenReturn(appeal);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(4));
        when(calibrationService.simulateDraft(any(), eq(false), eq(true)))
                .thenReturn(new PerfCalibrationPreview());
        PerfAppealPreviewView fresh = service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN);
        assertFalse(fresh.isResultRevStale());
        assertTrue(fresh.getPreview().getWarnings().isEmpty());

        appeal.setDraftrev(null);
        PerfAppealPreviewView noDraft = service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN);
        assertFalse(noDraft.isResultRevStale());
    }

    @Test
    void previewDraft_rejectsWhenWritableGateFails() {
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        assertThrows(RuntimeException.class,
                () -> service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN));
        verify(calibrationService, never()).simulateDraft(any(), anyBoolean(), anyBoolean());

        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_FINISHED, LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.previewDraft(APPEAL_ID, draftRequest(null), LOGIN));
        verify(calibrationService, never()).simulateDraft(any(), anyBoolean(), anyBoolean());
    }

    @Test
    void previewDraft_rejectsMismatchedSheet() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        PerfAppealDraftRequest wrong = draftRequest(null);
        wrong.setSheetId("other-sheet");
        assertThrows(RuntimeException.class, () -> service.previewDraft(APPEAL_ID, wrong, LOGIN));
        verify(calibrationService, never()).simulateDraft(any(), anyBoolean(), anyBoolean());
    }

    /*--------------------------------- R3c 端点 15/16/17：版本/恢复/退回 ---------------------------------*/

    private PerfRversion rversion(String id, String source, int versionNo) {
        PerfRversion v = new PerfRversion();
        v.setId(id);
        v.setState("1");
        v.setSheetid(SHEET_ID);
        v.setCycleid(CYCLE_ID);
        v.setSource(source);
        v.setVersionno(versionNo);
        v.setResultrev(versionNo);
        v.setReason("r-" + versionNo);
        v.setCtime("20261123100000");
        v.setSnapjson("{\"AFTERINPUT\":{}}");
        return v;
    }

    private PerfCalibrationVersionEntry entry(PerfRversion version, String relation) {
        PerfCalibrationVersionEntry e = new PerfCalibrationVersionEntry();
        e.setVersion(version);
        e.setRelation(relation);
        e.setSourceSheetId(version.getSheetid());
        return e;
    }

    @Test
    void restoreVersions_listsOnlyMainVersionsWithWhitelistFields() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("6", "20991231235959"));
        PerfRversion main = rversion("v1", "1", 2);
        PerfRversion linked = rversion("v-link", "1", 3);
        linked.setSheetid("other-sheet");
        when(calibrationService.versions(SHEET_ID)).thenReturn(List.of(entry(main, "MAIN"), entry(linked, "LINK")));

        List<AppealVersionView> views = service.restoreVersions(APPEAL_ID, LOGIN);

        assertEquals(1, views.size());
        AppealVersionView view = views.get(0);
        assertEquals("v1", view.getVersionId());
        assertEquals(2, view.getVersionNo());
        assertEquals("1", view.getSource());
        assertEquals("校准", view.getSourceName());
        assertEquals("MAIN", view.getRelation());
        //非申诉办结版本恒按已变化处理，不查版本明细
        assertTrue(view.isChanged());
        verify(rversionItemDao, never()).listByVersion(anyString());
    }

    @Test
    void restoreVersions_marksZeroChangeAppealVersionAsKeepOriginal() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("6", "20991231235959"));
        PerfRversion changed = rversion("v3", "2", 3);
        PerfRversion kept = rversion("v4", "2", 4);
        when(calibrationService.versions(SHEET_ID)).thenReturn(
                List.of(entry(changed, "MAIN"), entry(kept, "MAIN")));
        org.farm2.perf.domain.PerfRversionItem changedItem = new org.farm2.perf.domain.PerfRversionItem();
        changedItem.setImpacttype("1");
        changedItem.setBeforescore(new BigDecimal("80"));
        changedItem.setAfterscore(new BigDecimal("91"));
        org.farm2.perf.domain.PerfRversionItem keptItem = new org.farm2.perf.domain.PerfRversionItem();
        keptItem.setImpacttype("1");
        keptItem.setBeforescore(new BigDecimal("80"));
        keptItem.setAfterscore(new BigDecimal("80"));
        keptItem.setBeforegrade("B");
        keptItem.setAftergrade("B");
        when(rversionItemDao.listByVersion("v3")).thenReturn(List.of(changedItem));
        when(rversionItemDao.listByVersion("v4")).thenReturn(List.of(keptItem));

        List<AppealVersionView> views = service.restoreVersions(APPEAL_ID, LOGIN);

        assertEquals(2, views.size());
        assertTrue(views.get(0).isChanged(), "分数变化版本 changed=true");
        assertFalse(views.get(1).isChanged(), "五组前后值全等=零修改维持原值");
    }

    @Test
    void restoreVersions_rejectsWhenNotWritable() {
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        assertThrows(RuntimeException.class, () -> service.restoreVersions(APPEAL_ID, LOGIN));
        verify(calibrationService, never()).versions(anyString());
    }

    @Test
    void restore_assemblesDraftFromSnapshotAndPersistsAsRestoreLog() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        PerfRversion version = rversion("v2", "1", 2);
        when(rversionDao.findById("v2")).thenReturn(version);
        //历史 AFTERINPUT：一条静态环评票
        Map<String, Object> historyScore = new LinkedHashMap<>();
        historyScore.put("id", "sc-1");
        historyScore.put("groupId", "g1");
        historyScore.put("indkey", "i1");
        historyScore.put("dynId", "NONE");
        historyScore.put("unitId", "u1");
        historyScore.put("values", Map.of("v001", "91"));
        historyScore.put("etime", "old-etime");
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("scoreRows", List.of(historyScore));
        afterInput.put("sharedRows", List.of());
        afterInput.put("dynItems", List.of());
        when(snapshotService.read(anyString(), eq("AFTERINPUT")))
                .thenReturn(JSON.toJSONString(afterInput));
        //当前工作台：同票仍在，etime 为当前值
        PerfCalibrationSheetView current = new PerfCalibrationSheetView();
        PerfCalibrationSheetView.ScoreRow currentRow = new PerfCalibrationSheetView.ScoreRow();
        currentRow.setId("sc-1");
        currentRow.setGroupId("g1");
        currentRow.setIndkey("i1");
        currentRow.setUnitId("u1");
        currentRow.setDynId("NONE");
        currentRow.setEtime("current-etime");
        current.setScoreRows(List.of(currentRow));
        when(calibrationService.sheet(SHEET_ID)).thenReturn(current);
        when(snapshotService.save(anyString(), anyString(), anyMap())).thenReturn(NEW_DRAFT_META);
        when(appealDao.saveDraft(anyString(), anyString(), eq(0), anyString(), anyInt(),
                anyString(), anyString())).thenReturn(1);

        PerfAppealRestoreRequest req = new PerfAppealRestoreRequest();
        req.setVersionId("v2");
        req.setExpectedDraftEditRev(0);
        PerfAppealRestoreView view = service.restore(APPEAL_ID, req, LOGIN);

        assertEquals("v2", view.getRestoredVersionId());
        assertEquals(2, view.getRestoredVersionNo());
        assertEquals(1, view.getDraftEditRev());
        assertTrue(view.isHandling());
        //落库的草稿块里确实是恢复出的变更清单（91 分），日志动作=RESTORE
        ArgumentCaptor<Map<String, ?>> snapshots = ArgumentCaptor.forClass(Map.class);
        verify(snapshotService).save(eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL),
                eq(APPEAL_ID), snapshots.capture());
        PerfAppealDraftRequest stored =
                (PerfAppealDraftRequest) snapshots.getValue().get(PerfAppealConstants.DRAFT_SNAPSHOT_KEY);
        assertEquals("91", stored.getScoreChanges().get(0).getValues().get("v001"));
        assertEquals("current-etime", stored.getExpectedInputTimes().get("sc-1"));
        verify(logDao).insert(argThat(l -> PerfAppealConstants.LOG_RESTORE.equals(l.getAction())));
    }

    @Test
    void restore_rejectsForeignVersionAndInvalidVersion() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN));
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));

        PerfRversion foreign = rversion("v-x", "1", 1);
        foreign.setSheetid("other-sheet");
        when(rversionDao.findById("v-x")).thenReturn(foreign);
        PerfAppealRestoreRequest req1 = new PerfAppealRestoreRequest();
        req1.setVersionId("v-x");
        req1.setExpectedDraftEditRev(0);
        RuntimeException e1 = assertThrows(RuntimeException.class,
                () -> service.restore(APPEAL_ID, req1, LOGIN));
        assertTrue(e1.getMessage().contains("不属于本申诉考核表"));

        when(rversionDao.findById("v-missing")).thenReturn(null);
        PerfAppealRestoreRequest req2 = new PerfAppealRestoreRequest();
        req2.setVersionId("v-missing");
        req2.setExpectedDraftEditRev(0);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.restore(APPEAL_ID, req2, LOGIN)).getMessage().contains("历史版本不存在"));

        PerfAppealRestoreRequest noRev = new PerfAppealRestoreRequest();
        noRev.setVersionId("v2");
        assertThrows(RuntimeException.class, () -> service.restore(APPEAL_ID, noRev, LOGIN));
        verify(appealDao, never()).saveDraft(anyString(), anyString(), any(), anyString(),
                any(), anyString(), anyString());
    }

    @Test
    void returnAppeal_withDraftArchivesBlocksThenReturnsToPending() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        handling.setDrafteditrev(2);
        handling.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-9\"}}");
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.returnToPending(eq(APPEAL_ID), eq(LOGIN), eq(2), anyString(), eq(LOGIN)))
                .thenReturn(1);

        PerfAppealReturnRequest req = new PerfAppealReturnRequest();
        req.setReason("需补充证明材料");
        req.setOpinion("请受理台联系员工");
        req.setExpectedDraftEditRev(2);
        service.returnAppeal(APPEAL_ID, req, LOGIN);

        //有草稿：块先转日志留档，再条件 UPDATE 回 1 态
        verify(chunkDao).reassignOwnerBySnapId(eq("snap-9"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(appealDao).returnToPending(eq(APPEAL_ID), eq(LOGIN), eq(2), anyString(), eq(LOGIN));
        verify(logDao).insert(argThat(l -> PerfAppealConstants.LOG_RETURN.equals(l.getAction())
                && "需补充证明材料".equals(l.getReason())));
    }

    @Test
    void returnAppeal_withoutDraftWritesLogOnlyAndConflictZeroRowsThrows() {
        PerfAppeal assigned = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN);
        assigned.setDrafteditrev(0);
        when(appealDao.findById(APPEAL_ID)).thenReturn(assigned);
        when(cycleDao.findById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.returnToPending(anyString(), anyString(), eq(0), anyString(), anyString()))
                .thenReturn(1);

        PerfAppealReturnRequest req = new PerfAppealReturnRequest();
        req.setReason("材料不足");
        req.setExpectedDraftEditRev(0);
        service.returnAppeal(APPEAL_ID, req, LOGIN);

        verify(chunkDao, never()).reassignOwnerBySnapId(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verify(logDao).insert(argThat(l -> PerfAppealConstants.LOG_RETURN.equals(l.getAction())));

        //ABA：旧 editRev 迟到请求 0 行
        when(appealDao.returnToPending(anyString(), anyString(), eq(9), anyString(), anyString()))
                .thenReturn(0);
        PerfAppealReturnRequest stale = new PerfAppealReturnRequest();
        stale.setReason("材料不足");
        stale.setExpectedDraftEditRev(9);
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.returnAppeal(APPEAL_ID, stale, LOGIN));
        assertTrue(err.getMessage().contains("退回失败"));
    }

    @Test
    void returnAppeal_rejectsBlankReasonAndRevokedHolder() {
        PerfAppealReturnRequest blank = new PerfAppealReturnRequest();
        blank.setReason("  ");
        blank.setExpectedDraftEditRev(0);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.returnAppeal(APPEAL_ID, blank, LOGIN)).getMessage().contains("退回原因"));

        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        PerfAppealReturnRequest ok = new PerfAppealReturnRequest();
        ok.setReason("原因");
        ok.setExpectedDraftEditRev(0);
        assertThrows(RuntimeException.class, () -> service.returnAppeal(APPEAL_ID, ok, LOGIN));
        verify(appealDao, never()).returnToPending(anyString(), anyString(), any(),
                anyString(), anyString());
    }

    /*--------------------------------- R3c 端点 18：办结 ---------------------------------*/

    private PerfAppealFinishRequest finishRequest(Integer editRev) {
        PerfAppealFinishRequest req = new PerfAppealFinishRequest();
        req.setSheetId(SHEET_ID);
        req.setExpectedDraftEditRev(editRev);
        req.setResult("经核查调整环评得分，重新定档");
        PerfCalibrationRequest.ValueChange change = new PerfCalibrationRequest.ValueChange();
        change.setId("score-1");
        req.setScoreChanges(List.of(change));
        return req;
    }

    private PerfAppealFinishResult finishResult(boolean changed) {
        return PerfAppealFinishResult.builder()
                .versionId("ver-1").versionNo(3).nextResultRev(4)
                .changed(changed).impactCount(1).impactedObjkeys(List.of("user002"))
                .build();
    }

    private void stubFinishLocks(PerfAppeal appeal) {
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(appeal);
        when(appealDao.finishAppeal(eq(APPEAL_ID), eq(LOGIN), eq(appeal.getDrafteditrev()),
                anyString(), eq("ver-1"), anyString(), eq(LOGIN))).thenReturn(1);
        PerfAppeal closed = handlerAppeal(PerfAppealConstants.ASTATE_FINISHED, LOGIN);
        closed.setVersionid("ver-1");
        when(appealDao.findById(APPEAL_ID)).thenReturn(closed);
        when(calibrationService.applyAppealFinish(any(), eq(APPEAL_ID), anyString()))
                .thenReturn(finishResult(true));
    }

    @Test
    void finish_withDraftArchivesBlocksClosesAppealAndEmitsFinishEvent() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        handling.setDrafteditrev(2);
        handling.setDraftmetajson("{\"schemaVersion\":1,\"DRAFT\":{\"snapId\":\"snap-finish\"}}");
        stubFinishLocks(handling);

        PerfAppealFinishView view = service.finish(APPEAL_ID, finishRequest(2), LOGIN);

        //锁序：周期→sheet→appeal→内核落账→工单收口→事件（§7.9 第 1 条）
        InOrder inOrder = org.mockito.Mockito.inOrder(cycleDao, sheetDao, appealDao,
                calibrationService, eventEmitter);
        inOrder.verify(cycleDao).lockById(CYCLE_ID);
        inOrder.verify(sheetDao).lockById(SHEET_ID);
        inOrder.verify(appealDao).lockById(APPEAL_ID);
        inOrder.verify(calibrationService).applyAppealFinish(any(), eq(APPEAL_ID), anyString());
        inOrder.verify(appealDao).finishAppeal(eq(APPEAL_ID), eq(LOGIN), eq(2),
                anyString(), eq("ver-1"), anyString(), eq(LOGIN));
        inOrder.verify(eventEmitter).emitAppealFinish(any(), eq("2026年Q4考核"),
                anyString(), eq(List.of("user002")));
        //有草稿：块属主先转 FINISH 日志留档，再清草稿列
        verify(chunkDao).reassignOwnerBySnapId(eq("snap-finish"),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL), eq(APPEAL_ID),
                eq(PerfAppealConstants.SNAPSHOT_OWNER_KIND_LOG), anyString(), anyString());
        verify(logDao).insert(argThat(l -> PerfAppealConstants.LOG_FINISH.equals(l.getAction())
                && l.getContent() != null && l.getContent().startsWith("申诉办结：")));
        //委托内核的校准请求物理无 coef（系数不参与申诉办结）
        ArgumentCaptor<PerfCalibrationRequest> calcCaptor = ArgumentCaptor.forClass(PerfCalibrationRequest.class);
        verify(calibrationService).applyAppealFinish(calcCaptor.capture(), eq(APPEAL_ID), anyString());
        assertNull(calcCaptor.getValue().getCoef());
        assertEquals(Integer.valueOf(3), calcCaptor.getValue().getResultRev());
        //响应白名单装配
        assertEquals("4", view.getAstate());
        assertEquals("已办结", view.getAstateName());
        assertEquals("ver-1", view.getVersionId());
        assertEquals(Integer.valueOf(3), view.getVersionNo());
        assertEquals(Integer.valueOf(4), view.getResultRev());
        assertTrue(view.isChanged());
        assertEquals(1, view.getImpactCount());
        assertEquals("经核查调整环评得分，重新定档", view.getResult());
        assertNotNull(view.getFinishtime());
    }

    @Test
    void finish_withoutDraftAndZeroChangeMarksKeepOriginalAndSkipsBlockTransfer() {
        PerfAppeal assigned = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, LOGIN);
        assigned.setDrafteditrev(0);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(assigned);
        when(appealDao.finishAppeal(eq(APPEAL_ID), eq(LOGIN), eq(0),
                anyString(), eq("ver-1"), anyString(), eq(LOGIN))).thenReturn(1);
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_FINISHED, LOGIN));
        when(calibrationService.applyAppealFinish(any(), eq(APPEAL_ID), anyString()))
                .thenReturn(finishResult(false));

        PerfAppealFinishView view = service.finish(APPEAL_ID, finishRequest(0), LOGIN);

        //无草稿不转块，只写 FINISH 日志；零修改标"维持原值"
        verify(chunkDao, never()).reassignOwnerBySnapId(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verify(logDao).insert(argThat(l -> PerfAppealConstants.LOG_FINISH.equals(l.getAction())
                && l.getContent().startsWith("申诉办结（维持原值）：")));
        assertFalse(view.isChanged());
        verify(eventEmitter).emitAppealFinish(any(), anyString(), anyString(), eq(List.of("user002")));
    }

    @Test
    void finish_zeroRowConflictSkipsEventAndRaisesChineseHint() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        handling.setDrafteditrev(2);
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(handling);
        when(calibrationService.applyAppealFinish(any(), eq(APPEAL_ID), anyString()))
                .thenReturn(finishResult(true));
        when(appealDao.finishAppeal(anyString(), anyString(), eq(2), anyString(), anyString(),
                anyString(), anyString())).thenReturn(0);

        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(2), LOGIN));
        assertTrue(err.getMessage().contains("办结失败"));
        //工单收口 0 行：事件不得发射（真实事务里前面的日志/内核写入随回滚撤销，mock 下只验事件边界）
        verify(eventEmitter, never()).emitAppealFinish(any(), anyString(), anyString(), anyList());
    }

    @Test
    void finish_rejectsWhenCycleLeftPublicity() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(cycle("7", "20991231235959"));
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling);

        RuntimeException err = assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN));
        assertTrue(err.getMessage().contains("周期已发布"));
        verify(appealDao, never()).lockById(anyString());
        verify(calibrationService, never()).applyAppealFinish(any(), anyString(), anyString());
    }

    @Test
    void finish_rejectsNonOwnerNoneOwnerAndTerminalStates() {
        when(appealDao.findById(APPEAL_ID))
                .thenReturn(handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN));
        //非属主
        PerfAppeal intruders = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, "other-user");
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(intruders);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN)).getMessage().contains("不属于当前登录人"));

        //NONE 哨兵
        PerfAppeal none = handlerAppeal(PerfAppealConstants.ASTATE_ASSIGNED, PerfAppealConstants.NONE);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(none);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN)).getMessage().contains("不属于当前登录人"));

        //4/5 终态
        PerfAppeal finished = handlerAppeal(PerfAppealConstants.ASTATE_FINISHED, LOGIN);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(finished);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN)).getMessage().contains("申诉已办结"));
        PerfAppeal terminated = handlerAppeal(PerfAppealConstants.ASTATE_TERMINATED, LOGIN);
        when(appealDao.lockById(APPEAL_ID)).thenReturn(terminated);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN)).getMessage().contains("申诉已终止"));
        verify(calibrationService, never()).applyAppealFinish(any(), anyString(), anyString());
    }

    @Test
    void finish_rejectsRevokedHolderBlankOpinionAndMissingEditRev() {
        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(false);
        assertThrows(RuntimeException.class, () -> service.finish(APPEAL_ID, finishRequest(0), LOGIN));
        verify(cycleDao, never()).lockById(anyString());

        when(handlerResolver.isEnabledHolder(LOGIN, PerfAppealConstants.ACTION_HANDLE)).thenReturn(true);
        PerfAppealFinishRequest blank = finishRequest(0);
        blank.setResult("  ");
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, blank, LOGIN)).getMessage().contains("处理意见"));

        PerfAppealFinishRequest noRev = finishRequest(null);
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, noRev, LOGIN)).getMessage().contains("expectedDraftEditRev"));
    }

    @Test
    void finish_rejectsMismatchedSheetAndStaleEditRev() {
        PerfAppeal handling = handlerAppeal(PerfAppealConstants.ASTATE_HANDLING, LOGIN);
        handling.setDrafteditrev(5);
        when(appealDao.findById(APPEAL_ID)).thenReturn(handling);
        when(cycleDao.lockById(CYCLE_ID)).thenReturn(publicityCycleWithRev(3));
        when(appealDao.lockById(APPEAL_ID)).thenReturn(handling);

        PerfAppealFinishRequest wrongSheet = finishRequest(5);
        wrongSheet.setSheetId("other-sheet");
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, wrongSheet, LOGIN)).getMessage().contains("考核表与申诉工单不一致"));

        //ABA：页面持旧编辑版本，锁内当前读已到 5
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.finish(APPEAL_ID, finishRequest(4), LOGIN)).getMessage().contains("草稿版本已变化"));
        verify(calibrationService, never()).applyAppealFinish(any(), anyString(), anyString());
    }

    @Test
    void finishWhitelist_hasNoInternalColumns() {
        Set<String> allowedRequest = Set.of("sheetId", "expectedDraftEditRev", "scoreChanges",
                "sharedChanges", "dynOps", "expectedInputTimes", "result");
        assertEquals(allowedRequest, Arrays.stream(PerfAppealFinishRequest.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));
        Set<String> allowedView = Set.of("appealId", "astate", "astateName", "versionId", "versionNo",
                "resultRev", "finishtime", "result", "changed", "impactCount");
        assertEquals(allowedView, Arrays.stream(PerfAppealFinishView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));
    }

    @Test
    void handlerViewWhitelist_hasNoInternalColumns() {
        //字段级白名单断言：OBJKEY/RESOLVERKEY/WORKGUARD/DRAFTMETAJSON 等内部列永不出现
        Set<String> allowedTask = Set.of("appealId", "cycleId", "cycleName", "projectName", "sheetId", "objname",
                "astate", "astateName", "source", "sourceName", "contactway", "proxyreason", "reason",
                "deadline", "ctime", "finishtime", "canceltime", "cancelreason", "cancelsource",
                "cancelsourceName", "result", "stayText", "evidenceCount", "draftPresent",
                "writable", "writableBlockReason");
        assertEquals(allowedTask, Arrays.stream(HandlerTaskView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));

        Set<String> allowedDetail = Set.of("appealId", "cycleId", "cycleName", "sheetId", "objname",
                "astate", "astateName", "source", "sourceName", "contactway", "proxyreason", "reason",
                "createByName", "deadline", "ctime", "finishtime", "canceltime", "cancelreason",
                "cancelsource", "cancelsourceName", "result", "stayText", "sheetVersionCount",
                "evidence", "logs", "notifyRecords", "draftPresent", "draftTime", "draftRev",
                "draftEditRev", "draftSnapshots", "writable", "writableBlockReason", "workbench");
        assertEquals(allowedDetail, Arrays.stream(HandlerAppealView.class.getDeclaredFields())
                .map(Field::getName).collect(Collectors.toSet()));

        //R3c 草稿两件套白名单：响应里不得出现 coef/RESOLVERKEY 等内部列
        assertEquals(Set.of("appealId", "draftEditRev", "draftRev", "draftTime", "handling"),
                Arrays.stream(PerfAppealDraftView.class.getDeclaredFields())
                        .map(Field::getName).collect(Collectors.toSet()));
        assertEquals(Set.of("appealId", "draftEditRev", "resultRevStale", "draftRev",
                "currentResultRev", "preview"),
                Arrays.stream(PerfAppealPreviewView.class.getDeclaredFields())
                        .map(Field::getName).collect(Collectors.toSet()));
        //R3c 版本/恢复白名单：不含 snapjson/confhash 等内部定位列
        assertEquals(Set.of("versionId", "versionNo", "source", "sourceName", "resultRev",
                "reason", "ctime", "relation", "changed"),
                Arrays.stream(AppealVersionView.class.getDeclaredFields())
                        .map(Field::getName).collect(Collectors.toSet()));
        assertEquals(Set.of("appealId", "draftEditRev", "draftRev", "draftTime", "handling",
                "restoredVersionId", "restoredVersionNo"),
                Arrays.stream(PerfAppealRestoreView.class.getDeclaredFields())
                        .map(Field::getName).collect(Collectors.toSet()));
    }

    /*--------------------------------- 上传委托 ---------------------------------*/

    @Test
    void uploadEvidence_delegatesWithNoIndicatorWhitelist() {
        MultipartFile file = org.mockito.Mockito.mock(MultipartFile.class);
        AttachmentView view = new AttachmentView();
        view.setId("f1");
        when(attachmentService.upload(file, null)).thenReturn(view);

        assertSameView(view, service.uploadEvidence(file));
        verify(attachmentService).upload(file, null);
    }

    private void assertSameView(AttachmentView expected, AttachmentView actual) {
        assertEquals(expected.getId(), actual.getId());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfAppealCreateRequest request(String reason) {
        PerfAppealCreateRequest req = new PerfAppealCreateRequest();
        req.setSheetId(SHEET_ID);
        req.setReason(reason);
        return req;
    }

    private PerfCycle cycle(String cstate, String appealEnd) {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate(cstate);
        c.setName("2026年Q4考核");
        c.setAppealend(appealEnd);
        return c;
    }

    /**
     * @param expectedResult 特殊处理/冻结离职=false
     * @param pureRecord     纯记录无总分项目
     * @param hasScore       是否有总分
     */
    private PerfSheet sheet(boolean expectedResult, boolean pureRecord, boolean hasScore) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(SHEET_ID);
        sheet.setState("1");
        sheet.setCycleid(CYCLE_ID);
        sheet.setObjkey(LOGIN);
        sheet.setObjname("韦小宝");
        PerfSheetResultSnapshot snap = new PerfSheetResultSnapshot();
        snap.setExpectedResult(expectedResult);
        snap.setPureRecordProject(pureRecord);
        snap.setGradeRequired(true);
        if (hasScore) {
            org.farm2.perf.engine.model.EngineOutput output = new org.farm2.perf.engine.model.EngineOutput();
            output.setTotalScore(new BigDecimal("87.5000"));
            snap.setOutput(output);
        }
        sheet.setResultjson(JSON.toJSONString(snap));
        return sheet;
    }

    private ResourceFile resourceFile(String id) {
        ResourceFile rf = new ResourceFile();
        rf.setId(id);
        rf.setState("1");
        rf.setTitle("证据-" + id);
        rf.setFilename("evidence-" + id + ".png");
        rf.setExname("png");
        rf.setFilesize(1024L);
        return rf;
    }

    private PerfAppeal appeal(String astate) {
        PerfAppeal a = new PerfAppeal();
        a.setId(APPEAL_ID);
        a.setState("1");
        a.setCycleid(CYCLE_ID);
        a.setSheetid(SHEET_ID);
        a.setObjkey(LOGIN);
        a.setObjname("韦小宝");
        a.setAstate(astate);
        a.setSource(PerfAppealConstants.SOURCE_SELF);
        a.setCtime(FIXED_NOW);
        a.setDeadline("20991231235959");
        a.setResolverkey(PerfAppealConstants.NONE);
        return a;
    }

    /** 处理人视角工单：在通用夹具上指定当前处理人（通用夹具默认 RESOLVERKEY=NONE）。 */
    private PerfAppeal handlerAppeal(String astate, String resolverKey) {
        PerfAppeal a = appeal(astate);
        a.setResolverkey(resolverKey);
        return a;
    }

    private PerfAppealLog log(String action, String ctime) {
        PerfAppealLog l = new PerfAppealLog();
        l.setAction(action);
        l.setCtime(ctime);
        l.setCuserkey(LOGIN);
        l.setReason(action.equals(PerfAppealConstants.LOG_WITHDRAW) ? "个人原因" : null);
        return l;
    }

    private EvidenceAnchor anchor(String fileId) {
        EvidenceAnchor a = new EvidenceAnchor();
        a.setFileId(fileId);
        a.setTitle("t");
        a.setFilename("f.png");
        a.setExname("png");
        a.setFilesize(1L);
        return a;
    }
}
