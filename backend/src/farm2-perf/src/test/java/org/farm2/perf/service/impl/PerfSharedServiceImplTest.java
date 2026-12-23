package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.SharedSaveDto;
import org.farm2.perf.dto.SharedViewDto;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.engine.SharedTicketNormalizer;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F7-S3 刀3/刀4 共填服务单测：入口防御/共同锁顺序/宇宙三态/槽合并与清槽/附件差额平衡全链/
 * 动态行 N21 权限与级联（含删行先注销附件）/提交闸 3/11 口径/状态翻转/视图 fileMetas 回显。
 * SQL 文本与真机并发归冒烟清单。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfSharedServiceImplTest {

    private static final String LOGIN = "user001";
    private static final String OTHER = "rater-other";
    private static final String ETASK = "etask1";
    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String UNIT = "u1";
    private static final String OTHER_UNIT = "u2";
    private static final String GROUP = "g1";
    private static final String GROUP2 = "g2";
    private static final String GI1 = "gi1";
    private static final String GI3 = "gi3";
    private static final String IND1 = "ind1";
    private static final String GI2 = "gi2";
    private static final String IND2 = "ind2";
    private static final String DYN1 = "dyn1";

    @Mock private PerfEtaskDao etaskDao;
    @Mock private PerfEtaskMapper etaskMapper;
    @Mock private PerfGroupDao groupDao;
    @Mock private PerfEunitDao eunitDao;
    @Mock private PerfCycleDao cycleDao;
    @Mock private PerfCycleWindowDao windowDao;
    @Mock private PerfCycleWindowMapper windowMapper;
    @Mock private PerfSheetMapper sheetMapper;
    @Mock private PerfSharedScoreDao sharedScoreDao;
    @Mock private PerfDynitemMapper dynitemMapper;
    @Mock private CycleSchemeAssembler schemeAssembler;
    @Mock private SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock private TicketValueValidator valueValidator;
    @Mock private PerfAttachmentService attachmentService;
    @Mock private PerfAuditServiceInter auditService;
    @Mock private PerfRecalcService recalcService;

    private PerfSharedServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfSharedServiceImpl(etaskDao, etaskMapper, groupDao, eunitDao, cycleDao,
                windowDao, windowMapper, sheetMapper, sharedScoreDao, dynitemMapper,
                schemeAssembler, schemeSnapshotLoader, valueValidator, attachmentService,
                auditService, recalcService);

        lenient().when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        lenient().when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        lenient().when(groupDao.findById(GROUP)).thenReturn(group("4"));
        lenient().when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList()))
                .thenReturn(List.of(window("2")));
        lenient().when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("2"));
        lenient().when(sheetMapper.lockById(SHEET)).thenReturn(new PerfSheet());
        lenient().when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of());
        lenient().when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of());
        lenient().when(sharedScoreDao.updateValuesIfNotFrozen(any())).thenReturn(1);
        lenient().when(sharedScoreDao.deleteDynamicRow(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);
        PerfCycle activeCycle = new PerfCycle();
        activeCycle.setState("1");
        activeCycle.setCstate("4");
        lenient().when(cycleDao.findById(CYCLE)).thenReturn(activeCycle);
        lenient().when(cycleDao.lockById(CYCLE))
                .thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
        lenient().when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        lenient().when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(Map.of());
        lenient().when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        lenient().when(dynitemMapper.listByScope(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        lenient().when(eunitDao.findByGroup(GROUP)).thenReturn(List.of(unit(UNIT)));
        lenient().when(valueValidator.validateDraft(any(), any(), anyString(), any())).thenReturn(List.of());
        lenient().when(etaskMapper.claimSubmit(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(etaskMapper.clearSubmitFlags(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("v_file"));
        lenient().when(attachmentService.resolveSharedRowMetas(anyList(), any()))
                .thenReturn(Map.of());
    }

    /*--------------------------------- A. 入口防御与锁顺序 ---------------------------------*/

    @Test
    void view_nonSharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(group("2"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.view(ETASK, LOGIN));
        assertTrue(ex.getMessage().contains("共评"));
    }

    @Test
    void view_notOwner_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(OTHER, "1"));
        assertThrows(RuntimeException.class, () -> service.view(ETASK, LOGIN));
    }

    @Test
    void adminView_skipsOwnerCheck() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(OTHER, "1"));
        SharedViewDto view = service.adminView(ETASK);
        assertEquals(ETASK, view.getEtaskId());
    }

    @Test
    void view_objkey_enrichedFromSheet() {
        when(sheetMapper.findObjkeyById(SHEET)).thenReturn("linghuchong");
        SharedViewDto view = service.view(ETASK, LOGIN);
        assertEquals("linghuchong", view.getObjkey());
    }

    @Test
    void view_sheetMissing_objkeyStaysNull() {
        //窄查询落空（未打桩默认 null）不拖垮视图装配，前端回退姓名首字头像
        SharedViewDto view = service.view(ETASK, LOGIN);
        assertEquals(null, view.getObjkey());
    }

    @Test
    void save_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), " "));
        verify(sharedScoreDao, never()).insertRow(any());
    }

    @Test
    void save_nonSharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(group("2"));
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
        verify(sharedScoreDao, never()).insertRow(any());
    }

    @Test
    void save_notOwner_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(OTHER, "1"));
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    @Test
    void save_lockedTaskNotDraft_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, simpleDto(), LOGIN));
        assertTrue(ex.getMessage().contains("任务状态"));
        verify(sharedScoreDao, never()).insertRow(any());
    }

    @Test
    void save_noWindowRow_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    @Test
    void save_waitingWindow_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("1"));
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    @Test
    void save_closedWindowWithoutReopenFlag_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    @Test
    void save_closedWindowWithReopenFlag_passes() {
        PerfEtask reopened = etask(LOGIN, "1");
        reopened.setReopenflag("1");
        when(etaskDao.findById(ETASK)).thenReturn(reopened);
        when(etaskDao.lockById(ETASK)).thenReturn(reopened);
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        service.save(ETASK, simpleDto(), LOGIN);

        verify(sharedScoreDao).insertRow(any());
    }

    @Test
    void save_sheetMissing_rejected() {
        when(sheetMapper.lockById(SHEET)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    @Test
    void write_lockOrder_windowBeforeTaskBeforeSheetBeforeSharedRows() {
        service.save(ETASK, simpleDto(), LOGIN);
        InOrder inOrder = inOrder(windowMapper, etaskDao, sheetMapper, sharedScoreDao, dynitemMapper);
        inOrder.verify(windowMapper).lockOpenUnitWindows(eq(CYCLE), anyList());
        inOrder.verify(etaskDao).lockById(ETASK);
        inOrder.verify(sheetMapper).lockById(SHEET);
        inOrder.verify(sharedScoreDao).lockBySheet(SHEET);
    }

    /*--------------------------------- B. 槽合并/宇宙三态/清槽 ---------------------------------*/

    @Test
    void save_wildcardUniverse_newRowInsertedWithAudit() {
        service.save(ETASK, simpleDto(), LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(captor.capture());
        PerfSharedScore row = captor.getValue();
        assertEquals(GROUP, row.getGroupid());
        assertEquals(IND1, row.getIndkey());
        assertEquals("NONE", row.getDynid());
        assertEquals("0", row.getFrozen());
        assertEquals("1", row.getSrctype());
        assertTrue(row.getValuesjson().contains("v_score"));
        verify(auditService).append(eq("SCORE"), eq(SHEET), eq("SHARED_SCORE_EDIT"),
                any(), any(), any());
    }

    @Test
    void save_whitelistUniverse_writableSlotAccepted() {
        when(schemeSnapshotLoader.buildUniverse(any()))
                .thenReturn(Map.of(UNIT, Map.of(GI1, Set.of("v_score"))));
        service.save(ETASK, simpleDto(), LOGIN);
        verify(sharedScoreDao).insertRow(any());
    }

    @Test
    void save_whitelistUniverse_outOfScopeSlotRejected() {
        when(schemeSnapshotLoader.buildUniverse(any()))
                .thenReturn(Map.of(UNIT, Map.of(GI1, Set.of("v_opt"))));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, simpleDto(), LOGIN));
        assertTrue(ex.getMessage().contains("不在本通道可填范围"));
        verify(sharedScoreDao, never()).insertRow(any());
    }

    @Test
    void save_readonlyEmptySetUniverse_rejected() {
        when(schemeSnapshotLoader.buildUniverse(any()))
                .thenReturn(Map.of(UNIT, Map.of(GI1, Set.of())));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, simpleDto(), LOGIN));
    }

    /*--------------------------------- E. 附件全链（刀4） ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void save_attachment_newRow_registeredToRealRowId() {
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f1", "f2")));

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<PerfSharedScore> rowCaptor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(rowCaptor.capture());
        String rowId = rowCaptor.getValue().getId();
        ArgumentCaptor<Collection<String>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(attachmentService).submitSharedRow(eq(rowId), idsCaptor.capture());
        assertEquals(Set.of("f1", "f2"), Set.copyOf(idsCaptor.getValue()));
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void save_attachment_secondSave_diffBalanceKeepsStableRowId() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\"]}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f1", "f2")));

        service.save(ETASK, dto, LOGIN);

        //行 ID 稳定：走更新不走新插
        verify(sharedScoreDao, never()).insertRow(any());
        ArgumentCaptor<Collection<String>> submitCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(attachmentService).submitSharedRow(eq("row-" + IND1 + "-NONE"), submitCaptor.capture());
        assertEquals(Set.of("f2"), Set.copyOf(submitCaptor.getValue()));
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void save_attachment_removedFile_cancelledByDiff() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\",\"f2\"]}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f2")));

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<Collection<String>> cancelCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(attachmentService).cancelSharedRow(eq("row-" + IND1 + "-NONE"), cancelCaptor.capture());
        assertEquals(Set.of("f1"), Set.copyOf(cancelCaptor.getValue()));
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void save_attachment_clearNull_cancelsAllAndRemovesKey() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\"]}", "0")));
        Map<String, Object> clearing = new LinkedHashMap<>();
        clearing.put("v_file", null);
        SharedSaveDto dto = dtoWithValues(clearing);

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<Collection<String>> cancelCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(attachmentService).cancelSharedRow(eq("row-" + IND1 + "-NONE"), cancelCaptor.capture());
        assertEquals(Set.of("f1"), Set.copyOf(cancelCaptor.getValue()));
        ArgumentCaptor<PerfSharedScore> rowCaptor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(rowCaptor.capture());
        assertFalse(rowCaptor.getValue().getValuesjson().contains("v_file"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void save_attachment_emptyArray_treatedAsClearing() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\"]}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of()));

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<Collection<String>> cancelCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(attachmentService).cancelSharedRow(eq("row-" + IND1 + "-NONE"), cancelCaptor.capture());
        assertEquals(Set.of("f1"), Set.copyOf(cancelCaptor.getValue()));
        ArgumentCaptor<PerfSharedScore> rowCaptor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(rowCaptor.capture());
        assertFalse(rowCaptor.getValue().getValuesjson().contains("v_file"));
    }

    @Test
    void save_attachment_unchanged_zeroBalanceAndNoRowWrite() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\"]}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f1")));

        service.save(ETASK, dto, LOGIN);

        verify(sharedScoreDao, never()).updateValuesIfNotFrozen(any());
        verify(sharedScoreDao, never()).insertRow(any());
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    void save_attachment_orderOnlyDifference_noBalanceNoWrite() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_file\":[\"f1\",\"f2\"]}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f2", "f1")));

        service.save(ETASK, dto, LOGIN);

        verify(sharedScoreDao, never()).updateValuesIfNotFrozen(any());
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    void save_attachment_outOfUniverse_rejectedBeforeBalance() {
        when(schemeSnapshotLoader.buildUniverse(any()))
                .thenReturn(Map.of(UNIT, Map.of(GI1, Set.of("v_score"))));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", List.of("f1")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("不在本通道可填范围"));
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    void save_attachment_validatorGateRejects_malformedValueNoWriteNoBalance() {
        when(valueValidator.validateDraft(any(), any(), anyString(), any()))
                .thenReturn(List.of("指标[ind1]字段[附件]附件型指标的值必须是文件 ID 数组"));
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", "not-a-list"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("共填内容校验未通过"));
        verify(sharedScoreDao, never()).insertRow(any());
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
    }

    @Test
    void dynOps_delete_cancelsAttachmentsBeforeRowDelete() {
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(dynRow(DYN1, IND2, SharedTicketNormalizer.SHARED_RATER_KEY)));
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(
                sharedRow(IND2, DYN1, "{\"v_num\":5,\"v_file\":[\"fa\"]}", "0")));
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(null, List.of(DYN1)));

        service.save(ETASK, dto, LOGIN);

        String rowId = "row-" + IND2 + "-" + DYN1;
        InOrder inOrder = inOrder(attachmentService, sharedScoreDao, dynitemMapper);
        inOrder.verify(attachmentService).cancelSharedRowAll(rowId);
        inOrder.verify(sharedScoreDao).deleteDynamicRow(SHEET, GROUP, IND2, DYN1);
        inOrder.verify(dynitemMapper).deleteSharedByIds(List.of(DYN1));
    }

    /*--------------------------------- F. 独立审查修复（M1/L1/L3/L4） ---------------------------------*/

    @Test
    void save_assistAttachmentSlot_nonArrayValue_rejectedLocally() {
        //M1：佐证+附件槽在校验器处整体免检，本地硬闸必须独立拦住裸字符串，
        //防旧附件被静默注销、畸形 JSON 入库
        Scheme custom = scheme();
        custom.getGitems().get(0).getValues().stream()
                .filter(v -> "v_file".equals(v.getValuekey())).findFirst()
                .ifPresent(v -> v.setAssist(true));
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(custom);
        SharedSaveDto dto = dtoWithValues(Map.of("v_file", "not-a-list"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("文件 ID 数组"));
        verify(sharedScoreDao, never()).insertRow(any());
        verify(attachmentService, never()).submitSharedRow(anyString(), any());
        verify(attachmentService, never()).cancelSharedRow(anyString(), any());
    }

    @Test
    void save_closedWindow_reopenFlagVanishedInsideLock_rejected() {
        //L1：锁前快照还有重开特许，任务行锁内特许已被重关流程清掉，必须拒
        PerfEtask preRead = etask(LOGIN, "1");
        preRead.setReopenflag("1");
        PerfEtask locked = etask(LOGIN, "1");
        locked.setReopenflag("0");
        when(etaskDao.findById(ETASK)).thenReturn(preRead);
        when(etaskDao.lockById(ETASK)).thenReturn(locked);
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, simpleDto(), LOGIN));
        assertTrue(ex.getMessage().contains("重开特许已失效"));
        verify(sharedScoreDao, never()).insertRow(any());
    }

    @Test
    void dynOps_added_rowKeyWithSpaces_trimmedAndMapped() {
        //L3：操作单 rowKey 带空格，引用行键干净，trim 归一后正常建行动态行与共评行
        SharedSaveDto dto = dynamicDto("rk1", null, Map.of("v_num", 5));
        dto.getDynOps().setAdded(List.of(" rk1 "));

        service.save(ETASK, dto, LOGIN);

        verify(dynitemMapper).insertSharedRow(any());
        verify(sharedScoreDao).insertRow(any());
    }

    @Test
    void save_duplicateStaticRowsInOneRequest_rejected() {
        //L4：同一静态行（DYNID=NONE）请求内出现两次，直接拒绝，防幻影审计与静默覆盖
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI1);
        SharedSaveDto.Row r1 = new SharedSaveDto.Row();
        r1.setDynId("NONE");
        r1.setValues(Map.of("v_score", 1));
        SharedSaveDto.Row r2 = new SharedSaveDto.Row();
        r2.setDynId("NONE");
        r2.setValues(Map.of("v_score", 2));
        item.setRows(List.of(r1, r2));
        dto.setItems(List.of(item));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("重复出现"));
        //首行在检测点之前落库、次行触发拒绝；真实链路由 @Transactional 整体回滚，
        //单测无事务，改断言"最多写入一次、请求被拒"
        verify(sharedScoreDao, org.mockito.Mockito.times(1)).insertRow(any());
    }

    @Test
    void dynOps_added_sameRowKeyReferencedByTwoRows_rejected() {
        //L4：同一新行键被同指标两行引用，合并期拒绝；dynitem 插入与共评写入同事务，异常整体回滚
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI2);
        SharedSaveDto.Row r1 = new SharedSaveDto.Row();
        r1.setRowKey("rk1");
        r1.setValues(Map.of("v_num", 1));
        SharedSaveDto.Row r2 = new SharedSaveDto.Row();
        r2.setRowKey("rk1");
        r2.setValues(Map.of("v_num", 2));
        item.setRows(List.of(r1, r2));
        dto.setItems(List.of(item));
        dto.setDynOps(ops(List.of("rk1"), null));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("重复出现"));
        //同静态用例：首行先落库、次行拒绝，整体事务回滚；单测断言共评行只写一次
        verify(sharedScoreDao, org.mockito.Mockito.times(1)).insertRow(any());
    }

    @Test
    void view_fileMetas_populatedFromAttachmentService() {
        PerfSharedScore row = sharedRow(IND1, "NONE", "{\"v_score\":90,\"v_file\":[\"f1\"]}", "0");
        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of(row));
        AttachmentView meta = new AttachmentView();
        meta.setId("f1");
        meta.setFilename("报告.pdf");
        when(attachmentService.resolveSharedRowMetas(anyList(), any()))
                .thenReturn(Map.of(row.getId(), Map.of("v_file", List.of(meta))));

        SharedViewDto view = service.view(ETASK, LOGIN);

        SharedViewDto.RowView rowView = view.getItems().get(0).getRows().get(0);
        assertEquals("f1", rowView.getFileMetas().get("v_file").get(0).getId());
        verify(attachmentService).collectFileValueKeys(any());
    }

    @Test
    void view_noAttachments_fileMetasNull() {
        when(sharedScoreDao.listBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "0")));

        SharedViewDto view = service.view(ETASK, LOGIN);

        //resolveSharedRowMetas 空桩返回空 Map，无附件行 fileMetas 为 null 而非空对象
        assertEquals(null, view.getItems().get(0).getRows().get(0).getFileMetas());
    }

    @Test
    void save_undefinedField_rejected() {
        SharedSaveDto dto = dtoWithValues(Map.of("v_unknown", "x"));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
    }

    @Test
    void save_clearingNull_removesKeyAndAuditsOldValue() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "0")));
        Map<String, Object> clearing = new LinkedHashMap<>();
        clearing.put("v_score", null);//Map.of 不允许 null 值，显式 put
        SharedSaveDto dto = dtoWithValues(clearing);

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(captor.capture());
        assertFalse(captor.getValue().getValuesjson().contains("v_score"));
        ArgumentCaptor<Map> beforeCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SCORE"), eq(SHEET), eq("SHARED_SCORE_EDIT"),
                beforeCaptor.capture(), any(), any());
        assertTrue(beforeCaptor.getValue().containsKey("old"));
    }

    @Test
    void save_blankString_treatedAsClearing() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_score", "  "));

        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(captor.capture());
        assertFalse(captor.getValue().getValuesjson().contains("v_score"));
    }

    /** F7-S4：构造带系统痕迹的现存共评行（SRCTYPE=2，v_score 为系统槽） */
    private PerfSharedScore systemMarkedRow() {
        PerfSharedScore row = sharedRow(IND1, "NONE", "{\"v_score\":80}", "0");
        row.setSrctype("2");
        row.setSrcids("pv1,pv2");
        row.setModjson("{\"v_score\":{\"unitId\":\"u7\",\"loginname\":\"SYSTEM\",\"name\":\"系统采集\","
                + "\"time\":\"20261204100000\",\"source\":\"system\",\"srcIds\":[\"pv1\",\"pv2\"]}}");
        return row;
    }

    @Test
    void save_manualOverwrite_systemSlotBecomesManualAndRowDowngraded() {
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(systemMarkedRow()));
        when(sharedScoreDao.updateValuesIfNotFrozen(any())).thenReturn(1);

        service.save(ETASK, dtoWithValues(Map.of("v_score", 90)), LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(captor.capture());
        PerfSharedScore updated = captor.getValue();
        com.alibaba.fastjson2.JSONObject mod =
                com.alibaba.fastjson2.JSON.parseObject(updated.getModjson());
        //系统槽被人工覆盖：痕迹转 manual，系统来源信息清除（单测无登录上下文，loginname 落 null 属既有行为）
        assertEquals("manual", mod.getJSONObject("v_score").getString("source"));
        assertFalse(mod.getJSONObject("v_score").containsKey("srcIds"));
        //行级来源按痕迹重算：系统槽改尽→降级纯人工
        assertEquals("1", updated.getSrctype());
        assertTrue(updated.getSrcids() == null || updated.getSrcids().isBlank());
    }

    @Test
    void save_clearingSystemSlot_removesModMarkForReExtract() {
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(systemMarkedRow()));
        when(sharedScoreDao.updateValuesIfNotFrozen(any())).thenReturn(1);
        Map<String, Object> clearing = new LinkedHashMap<>();
        clearing.put("v_score", null);

        service.save(ETASK, dtoWithValues(clearing), LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).updateValuesIfNotFrozen(captor.capture());
        PerfSharedScore updated = captor.getValue();
        //值与痕迹一并移除，槽回归无主，下轮系统自动取数可写回
        assertFalse(updated.getValuesjson().contains("v_score"));
        assertFalse(updated.getModjson().contains("v_score"));
        assertEquals("1", updated.getSrctype());
    }

    @Test
    void save_unchangedValue_noAuditNoUpdate() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_score", 90));

        service.save(ETASK, dto, LOGIN);

        verify(sharedScoreDao, never()).updateValuesIfNotFrozen(any());
        verify(auditService, never()).append(anyString(), anyString(), eq("SHARED_SCORE_EDIT"),
                any(), any(), any());
    }

    @Test
    void save_bigDecimalCompareTo_sameValueNoAudit() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90.0}", "0")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_score", 90));

        service.save(ETASK, dto, LOGIN);

        verify(auditService, never()).append(anyString(), anyString(), eq("SHARED_SCORE_EDIT"),
                any(), any(), any());
    }

    @Test
    void save_frozenExistingRow_rejected() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "1")));
        SharedSaveDto dto = dtoWithValues(Map.of("v_score", 91));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("定格"));
    }

    @Test
    void save_frozenGuardZeroRow_rejectedAsConflict() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{\"v_score\":90}", "0")));
        when(sharedScoreDao.updateValuesIfNotFrozen(any())).thenReturn(0);
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dtoWithValues(Map.of("v_score", 91)), LOGIN));
    }

    /*--------------------------------- C. 动态行 N21 ---------------------------------*/

    @Test
    void dynOps_nonFirstUnit_hardRejected() {
        when(eunitDao.findByGroup(GROUP)).thenReturn(List.of(unit(OTHER_UNIT), unit(UNIT)));
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(List.of("rk1"), null));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("第一位"));
        verify(dynitemMapper, never()).insertSharedRow(any());
    }

    @Test
    void dynOps_addedRowKeyNotReferenced_rejected() {
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(List.of("rk-lonely"), null));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        verify(dynitemMapper, never()).insertSharedRow(any());
    }

    @Test
    void dynOps_duplicateRowKey_rejected() {
        SharedSaveDto dto = dynamicDto("rk1", null, Map.of("v_num", 5));
        dto.getDynOps().setAdded(List.of("rk1", "rk1"));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
    }

    @Test
    void dynOps_added_successWithAuditAndMappedDynId() {
        SharedSaveDto dto = dynamicDto("rk1", null, Map.of("v_num", 5));
        service.save(ETASK, dto, LOGIN);

        ArgumentCaptor<PerfDynitem> dynCaptor = ArgumentCaptor.forClass(PerfDynitem.class);
        verify(dynitemMapper).insertSharedRow(dynCaptor.capture());
        assertEquals(IND2, dynCaptor.getValue().getIndkey());
        verify(auditService).append(eq("SCORE"), eq(SHEET), eq("SHARED_ROW_ADD"), any(), any(), any());
        //rowKey 映射后的新共评行落库
        ArgumentCaptor<PerfSharedScore> scoreCaptor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(scoreCaptor.capture());
        assertEquals(IND2, scoreCaptor.getValue().getIndkey());
        assertFalse("NONE".equals(scoreCaptor.getValue().getDynid()));
    }

    @Test
    void dynOps_deleteUnknownId_rejected() {
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(null, List.of("ghost")));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        verify(sharedScoreDao, never()).deleteDynamicRow(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void dynOps_deleteNonSharedOwner_rejected() {
        PerfDynitem owned = dynRow(DYN1, IND2, LOGIN);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(owned));
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(null, List.of(DYN1)));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("共评共享行"));
    }

    @Test
    void dynOps_delete_cascadesValuesAndAuditsOldValues() {
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(dynRow(DYN1, IND2, SharedTicketNormalizer.SHARED_RATER_KEY)));
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(
                sharedRow(IND2, DYN1, "{\"v_num\":5}", "0")));
        SharedSaveDto dto = simpleDto();
        dto.setDynOps(ops(null, List.of(DYN1)));

        service.save(ETASK, dto, LOGIN);

        verify(sharedScoreDao).deleteDynamicRow(SHEET, GROUP, IND2, DYN1);
        verify(dynitemMapper).deleteSharedByIds(List.of(DYN1));
        ArgumentCaptor<Map> beforeCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SCORE"), eq(SHEET), eq("SHARED_ROW_DEL"),
                beforeCaptor.capture(), any(), any());
        Map<?, ?> oldValues = (Map<?, ?>) beforeCaptor.getValue().get("oldValues");
        assertTrue(oldValues.containsKey("v_num"));
    }

    @Test
    void dynamicGitem_staticNoneRow_rejected() {
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI2);
        SharedSaveDto.Row row = new SharedSaveDto.Row();
        row.setDynId("NONE");
        row.setValues(Map.of("v_num", 1));
        item.setRows(List.of(row));
        dto.setItems(List.of(item));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
    }

    @Test
    void staticGitem_realDynId_rejected() {
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI1);
        SharedSaveDto.Row row = new SharedSaveDto.Row();
        row.setDynId(DYN1);
        row.setValues(Map.of("v_score", 1));
        item.setRows(List.of(row));
        dto.setItems(List.of(item));
        assertThrows(RuntimeException.class,
                () -> service.save(ETASK, dto, LOGIN));
    }

    /*--------------------------------- D. 提交闸与状态翻转 ---------------------------------*/

    @Test
    void submit_emptyItemsWithObligation_rejectedAndNoClaim() {
        SharedSaveDto empty = new SharedSaveDto();
        empty.setItems(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.submit(ETASK, empty, LOGIN));
        assertTrue(ex.getMessage().contains("提交校验"));
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_requiredScoreMissing_rejected() {
        //只回显文本槽（非必需），数字槽缺失
        SharedSaveDto dto = dtoWithValues(Map.of("v_text", "评语"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.submit(ETASK, dto, LOGIN));
        assertTrue(ex.getMessage().contains("必填字段缺失"));
    }

    @Test
    void submit_textSlotMissing_doesNotBlock() {
        //3/11 型必需槽填齐（v_score/v_opt），文本槽 v_text 留空不拦提交
        service.submit(ETASK, dtoWithValues(Map.of("v_score", 88, "v_opt", "A")), LOGIN);
        verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
    }

    @Test
    void submit_readonlyGitemHasNoObligation_passesWithEmptyItems() {
        when(schemeSnapshotLoader.buildUniverse(any()))
                .thenReturn(Map.of(UNIT, Map.of(GI1, Set.of())));
        SharedSaveDto empty = new SharedSaveDto();
        empty.setItems(List.of());
        service.submit(ETASK, empty, LOGIN);
        verify(etaskMapper).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_claimZeroRow_rejected() {
        when(etaskMapper.claimSubmit(anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class,
                () -> service.submit(ETASK, dtoWithValues(Map.of("v_score", 88)), LOGIN));
    }

    @Test
    void submit_success_fullStateFlipAndAudit() {
        service.submit(ETASK, dtoWithValues(Map.of("v_score", 88, "v_opt", "A")), LOGIN);

        InOrder inOrder = inOrder(etaskMapper, sheetMapper, auditService, recalcService);
        inOrder.verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
        inOrder.verify(etaskMapper).clearSubmitFlags(eq(ETASK), anyString(), eq(LOGIN));
        inOrder.verify(sheetMapper).advanceToEvalInProgress(eq(SHEET), anyString());
        inOrder.verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_SUBMIT"),
                any(), any(), any());
        //无事务上下文时 afterCommit 注册走直调兜底
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void save_alsoTriggersRecalc() {
        service.save(ETASK, simpleDto(), LOGIN);
        verify(recalcService).recalc(SHEET);
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    @Test
    void save_afterBaseline_rejectedBeforeWindowTaskOrSharedRowWrite() {
        PerfCycle closed = new PerfCycle();
        closed.setState("1");
        closed.setCstate("5");
        when(cycleDao.lockById(CYCLE)).thenReturn(closed);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(ETASK, simpleDto(), LOGIN));

        assertTrue(error.getMessage().contains("评价已收口"));
        verify(etaskDao, never()).lockById(anyString());
        verify(sharedScoreDao, never()).lockBySheet(anyString());
    }

    private SharedSaveDto simpleDto() {
        return dtoWithValues(Map.of("v_score", 90));
    }

    private SharedSaveDto dtoWithValues(Map<String, Object> values) {
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI1);
        item.setIndkey(IND1);
        SharedSaveDto.Row row = new SharedSaveDto.Row();
        row.setDynId("NONE");
        row.setValues(values);
        item.setRows(List.of(row));
        dto.setItems(List.of(item));
        return dto;
    }

    private SharedSaveDto dynamicDto(String rowKey, String dynId, Map<String, Object> values) {
        SharedSaveDto dto = new SharedSaveDto();
        SharedSaveDto.Item item = new SharedSaveDto.Item();
        item.setGitemId(GI2);
        item.setIndkey(IND2);
        SharedSaveDto.Row row = new SharedSaveDto.Row();
        row.setDynId(dynId);
        row.setRowKey(rowKey);
        row.setValues(values);
        item.setRows(List.of(row));
        dto.setItems(List.of(item));
        dto.setDynOps(ops(List.of(rowKey), null));
        return dto;
    }

    private SharedSaveDto.DynOps ops(List<String> added, List<String> deletedIds) {
        SharedSaveDto.DynOps ops = new SharedSaveDto.DynOps();
        ops.setAdded(added);
        ops.setDeletedIds(deletedIds);
        return ops;
    }

    private PerfEtask etask(String raterKey, String tstate) {
        PerfEtask e = new PerfEtask();
        e.setId(ETASK);
        e.setState("1");
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(raterKey);
        e.setTstate(tstate);
        e.setReopenflag("0");
        return e;
    }

    private PerfGroup group(String type) {
        PerfGroup g = new PerfGroup();
        g.setId(GROUP);
        g.setGrouptype(type);
        return g;
    }

    private PerfCycleWindow window(String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setWstate(wstate);
        return w;
    }

    private PerfEunit unit(String id) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        return u;
    }

    private PerfSharedScore sharedRow(String indkey, String dynId, String valuesJson, String frozen) {
        //保留历史 ID 形状：既有附件用例按此锚定行 ID，勿改
        PerfSharedScore r = new PerfSharedScore();
        r.setId("row-" + indkey + "-" + dynId);
        r.setSheetid(SHEET);
        r.setGroupid(GROUP);
        r.setIndkey(indkey);
        r.setDynid(dynId);
        r.setValuesjson(valuesJson);
        r.setModjson(null);
        r.setFrozen(frozen);
        return r;
    }

    /** 显式指定所属组：跨组同名指标场景用它造"别的组已存"的行 */
    private PerfSharedScore sharedRow(String groupId, String indkey, String dynId,
                                      String valuesJson, String frozen) {
        PerfSharedScore r = new PerfSharedScore();
        r.setId("row-" + groupId + "-" + indkey + "-" + dynId);
        r.setSheetid(SHEET);
        r.setGroupid(groupId);
        r.setIndkey(indkey);
        r.setDynid(dynId);
        r.setValuesjson(valuesJson);
        r.setModjson(null);
        r.setFrozen(frozen);
        return r;
    }

    private PerfDynitem dynRow(String id, String indkey, String raterKey) {
        PerfDynitem d = new PerfDynitem();
        d.setId(id);
        d.setCycleid(CYCLE);
        d.setSheetid(SHEET);
        d.setGroupid(GROUP);
        d.setIndkey(indkey);
        d.setRaterkey(raterKey);
        d.setRowstate("2");
        return d;
    }

    /** 静态 gitem：数字 v_score（必需）/文本 v_text（非必需）/单选 v_opt/佐证 v_assist/附件 v_file；动态 gitem：v_num */
    private Scheme scheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId(GROUP);
        g.setGrouptype("4");
        scheme.setGroups(List.of(g));

        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setName("主管评价");
        scheme.setUnits(List.of(u));

        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId(GI1);
        gi1.setGroupId(GROUP);
        gi1.setIndkey(IND1);
        gi1.setDynamicadd("0");
        gi1.setValues(List.of(
                valueDef("v_score", "分数", "3", false),
                valueDef("v_text", "评语", "1", false),
                valueDef("v_opt", "档位", "11", false),
                valueDef("v_assist", "佐证", "3", true),
                valueDef("v_file", "附件", "7", false)));

        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId(GI2);
        gi2.setGroupId(GROUP);
        gi2.setIndkey(IND2);
        gi2.setDynamicadd("1");
        gi2.setValues(List.of(valueDef("v_num", "动态数值", "3", false)));

        scheme.setGitems(List.of(gi1, gi2));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /**
     * 双共评组挂同名指标（ind1 同时挂 g1/g2）：复现真机"同表多共评组重名指标"结构。
     * etask 属 g1，g2 的同名现存行经 lockBySheet 全表锁进入内存——旧裸键在此撞车，
     * 复合键（组+指标+行）应将两组彻底隔离。
     */
    private Scheme twoGroupScheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g1 = new Scheme.Group();
        g1.setId(GROUP);
        g1.setGrouptype("4");
        Scheme.Group g2 = new Scheme.Group();
        g2.setId(GROUP2);
        g2.setGrouptype("4");
        scheme.setGroups(List.of(g1, g2));

        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setName("自评");
        scheme.setUnits(List.of(u));

        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId(GI1);
        gi1.setGroupId(GROUP);
        gi1.setIndkey(IND1);
        gi1.setDynamicadd("0");
        gi1.setValues(List.of(valueDef("v_score", "分数", "3", false)));

        Scheme.Gitem gi3 = new Scheme.Gitem();
        gi3.setId(GI3);
        gi3.setGroupId(GROUP2);
        gi3.setIndkey(IND1);
        gi3.setDynamicadd("0");
        gi3.setValues(List.of(valueDef("v_score", "分数", "3", false)));

        scheme.setGitems(List.of(gi1, gi3));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private Scheme.ValueDef valueDef(String key, String name, String type, boolean assist) {
        Scheme.ValueDef vd = new Scheme.ValueDef();
        vd.setValuekey(key);
        vd.setName(name);
        vd.setValuetype(type);
        vd.setAssist(assist);
        return vd;
    }

    /*--------------------------------- G 组：刀5a 定格旁路 ---------------------------------*/

    @Test
    void freezeOnWindowClose_stillOpenWindow_returnsZeroNoFreeze() {
        //同组仍有开窗（WSTATE=2）通道：末窗条件不成立，零冻结零审计，连锁都不取
        when(windowMapper.lockByCycleGroup(CYCLE, GROUP))
                .thenReturn(List.of(window("3"), window("2")));

        int n = service.freezeOnWindowClose(CYCLE, GROUP, null);

        assertEquals(0, n);
        //M1：先锁窗口行判定，末窗不成立不进 sheet/共评行锁
        verify(windowMapper).lockByCycleGroup(CYCLE, GROUP);
        verify(sharedScoreDao, never()).freezeByCycleGroup(anyString(), anyString(), anyString());
        verify(sheetMapper, never()).lockById(anyString());
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_FREEZE"), any(), any(), any());
    }

    @Test
    void freezeOnWindowClose_waitingWindow_returnsZeroNoFreeze() {
        //审查 N2 补测：同组存在待开窗（WSTATE=1）同样不满足末窗条件
        when(windowMapper.lockByCycleGroup(CYCLE, GROUP))
                .thenReturn(List.of(window("3"), window("1")));

        assertEquals(0, service.freezeOnWindowClose(CYCLE, GROUP, null));
        verify(sharedScoreDao, never()).freezeByCycleGroup(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_FREEZE"), any(), any(), any());
    }

    @Test
    void freezeOnWindowClose_allWindowsClosed_locksInOrderAndAudits() {
        //M1：同组窗口行先 FOR UPDATE（SQL 内按 UNITID 固定序），全关后锁序=sheet 升序，
        //每张先锁表再锁共评行；SQL 已按 group 过滤，他组窗口不进结果集
        when(windowMapper.lockByCycleGroup(CYCLE, GROUP))
                .thenReturn(List.of(window("3"), window("3")));
        when(sharedScoreDao.listSheetIdsByCycleGroup(CYCLE, GROUP)).thenReturn(List.of("s1", "s2"));
        when(sharedScoreDao.freezeByCycleGroup(eq(CYCLE), eq(GROUP), anyString())).thenReturn(3);

        int n = service.freezeOnWindowClose(CYCLE, GROUP, null);

        assertEquals(3, n);
        verify(windowMapper).lockByCycleGroup(CYCLE, GROUP);
        InOrder inOrder = inOrder(sheetMapper, sharedScoreDao);
        inOrder.verify(sheetMapper).lockById("s1");
        inOrder.verify(sharedScoreDao).lockBySheet("s1");
        inOrder.verify(sheetMapper).lockById("s2");
        inOrder.verify(sharedScoreDao).lockBySheet("s2");
        verify(sharedScoreDao).freezeByCycleGroup(eq(CYCLE), eq(GROUP), anyString());
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("SHARED_FREEZE"),
                any(), any(), any());
    }

    @Test
    void freezeOnWindowClose_zeroFrozenRows_noAudit() {
        //末窗条件成立但该组从没写过共评行：0 行不留审计
        when(windowMapper.lockByCycleGroup(CYCLE, GROUP)).thenReturn(List.of());
        when(sharedScoreDao.listSheetIdsByCycleGroup(CYCLE, GROUP)).thenReturn(List.of());
        when(sharedScoreDao.freezeByCycleGroup(eq(CYCLE), eq(GROUP), anyString())).thenReturn(0);

        assertEquals(0, service.freezeOnWindowClose(CYCLE, GROUP, null));
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_FREEZE"), any(), any(), any());
    }

    @Test
    void freezeOnCycleStop_multipleGroups_eachFrozenAndAuditedWithReason() {
        when(sharedScoreDao.listGroupIdsByCycle(CYCLE)).thenReturn(List.of("g1", "g2"));
        when(sharedScoreDao.listSheetIdsByCycle(CYCLE)).thenReturn(List.of(SHEET));
        when(sharedScoreDao.freezeByCycleGroup(eq(CYCLE), eq("g1"), anyString())).thenReturn(2);
        when(sharedScoreDao.freezeByCycleGroup(eq(CYCLE), eq("g2"), anyString())).thenReturn(1);

        int total = service.freezeOnCycleStop(CYCLE, "组织调整");

        assertEquals(3, total);
        //锁集合只取一次，两组共用
        verify(sharedScoreDao).listSheetIdsByCycle(CYCLE);
        verify(sheetMapper).lockById(SHEET);
        verify(sharedScoreDao).lockBySheet(SHEET);
        //每组一条 SHARED_FREEZE 审计，原因透传
        verify(auditService, org.mockito.Mockito.times(2)).append(eq("CYCLE"), eq(CYCLE),
                eq("SHARED_FREEZE"), any(), any(), eq("组织调整"));
    }

    @Test
    void freezeOnCycleStop_noRows_zeroAndNoAudit() {
        when(sharedScoreDao.listGroupIdsByCycle(CYCLE)).thenReturn(List.of());

        assertEquals(0, service.freezeOnCycleStop(CYCLE, "x"));
        verify(sharedScoreDao, never()).freezeByCycleGroup(anyString(), anyString(), anyString());
        verify(sheetMapper, never()).lockById(anyString());
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_FREEZE"), any(), any(), any());
    }

    @Test
    void freezeOnSheetReclose_rowsExist_freezesAndAudits() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{}", "0")));
        when(sharedScoreDao.freezeBySheet(eq(SHEET), anyString())).thenReturn(1);

        int n = service.freezeOnSheetReclose(SHEET, CYCLE, null);

        assertEquals(1, n);
        verify(sharedScoreDao).freezeBySheet(eq(SHEET), anyString());
        //L1：SHARED_FREEZE 统一锚 CYCLE/cycleId，sheet_id 在 after 内
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("SHARED_FREEZE"),
                any(), any(), any());
    }

    @Test
    void freezeOnSheetReclose_noRows_zeroAndNoAudit() {
        //setUp 的 lenient 桩 lockBySheet 返空 list：无共评行零操作
        assertEquals(0, service.freezeOnSheetReclose(SHEET, CYCLE, null));
        verify(sharedScoreDao, never()).freezeBySheet(anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_FREEZE"), any(), any(), any());
    }

    @Test
    void freezeOnSheetReclose_sheetMissing_throwsBeforeLockingRows() {
        when(sheetMapper.lockById(SHEET)).thenReturn(null);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.freezeOnSheetReclose(SHEET, CYCLE, null));
        assertTrue(ex.getMessage().contains("考核表不存在"));
        verify(sharedScoreDao, never()).lockBySheet(anyString());
        verify(sharedScoreDao, never()).freezeBySheet(anyString(), anyString());
    }

    /*--------------------------------- H 组：刀5b 重开解冻 ---------------------------------*/

    @Test
    void unfreezeOnReopen_rowsExist_unfreezesGroupAndAudits() {
        when(sharedScoreDao.lockBySheet(SHEET))
                .thenReturn(List.of(sharedRow(IND1, "NONE", "{}", "1")));
        when(sharedScoreDao.unfreezeBySheetGroup(eq(SHEET), eq(GROUP), anyString())).thenReturn(2);

        int n = service.unfreezeOnReopen(ETASK, SHEET, GROUP, "请补评");

        assertEquals(2, n);
        //锁序与保存路径同向：sheet → 共评行
        InOrder inOrder = inOrder(sheetMapper, sharedScoreDao);
        inOrder.verify(sheetMapper).lockById(SHEET);
        inOrder.verify(sharedScoreDao).lockBySheet(SHEET);
        verify(sharedScoreDao).unfreezeBySheetGroup(eq(SHEET), eq(GROUP), anyString());
        //L1：SHARED_REOPEN 锚 ETASK/etaskId
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("SHARED_REOPEN"),
                any(), any(), eq("请补评"));
    }

    @Test
    void unfreezeOnReopen_noRows_zeroAndNoAudit() {
        //setUp 的 lenient 桩 lockBySheet 返空 list：无共评行零操作
        assertEquals(0, service.unfreezeOnReopen(ETASK, SHEET, GROUP, null));
        verify(sharedScoreDao, never()).unfreezeBySheetGroup(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(),
                eq("SHARED_REOPEN"), any(), any(), any());
    }

    @Test
    void unfreezeOnReopen_sheetMissing_throws() {
        when(sheetMapper.lockById(SHEET)).thenReturn(null);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.unfreezeOnReopen(ETASK, SHEET, GROUP, null));
        assertTrue(ex.getMessage().contains("考核表不存在"));
        verify(sharedScoreDao, never()).unfreezeBySheetGroup(anyString(), anyString(), anyString());
    }

    /*--------------------------------- I 组：刀5c 级联清理（附件先销后删行） ---------------------------------*/

    @Test
    void cascadeDeleteCycle_rowsExist_cancelsAttachmentsThenDeletes() {
        when(sharedScoreDao.listIdsByCycle(CYCLE)).thenReturn(List.of("r1", "r2", "r3"));

        service.cascadeDeleteCycle(CYCLE);

        //逐行整销附件归属，先销后删顺序固定
        verify(attachmentService).cancelSharedRowAll("r1");
        verify(attachmentService).cancelSharedRowAll("r2");
        verify(attachmentService).cancelSharedRowAll("r3");
        verify(sharedScoreDao).deleteByCycleId(CYCLE);
    }

    @Test
    void cascadeDeleteCycle_noRows_zeroInteraction() {
        when(sharedScoreDao.listIdsByCycle(CYCLE)).thenReturn(List.of());

        service.cascadeDeleteCycle(CYCLE);

        verify(attachmentService, never()).cancelSharedRowAll(anyString());
        verify(sharedScoreDao, never()).deleteByCycleId(anyString());
    }

    @Test
    void cascadeDeleteSheet_rowsExist_cancelsAttachmentsThenDeletes() {
        when(sharedScoreDao.listIdsBySheet(SHEET)).thenReturn(List.of("r1", "r2"));

        service.cascadeDeleteSheet(SHEET);

        verify(attachmentService).cancelSharedRowAll("r1");
        verify(attachmentService).cancelSharedRowAll("r2");
        verify(sharedScoreDao).deleteBySheetId(SHEET);
    }

    @Test
    void cascadeDeleteSheet_noRows_zeroInteraction() {
        when(sharedScoreDao.listIdsBySheet(SHEET)).thenReturn(List.of());

        service.cascadeDeleteSheet(SHEET);

        verify(attachmentService, never()).cancelSharedRowAll(anyString());
        verify(sharedScoreDao, never()).deleteBySheetId(anyString());
    }

    /*--------------------------------- J 组：跨组同名指标复合键隔离（回归） ---------------------------------*/

    /**
     * 核心回归：别组已存同名指标的同值行时，本组提交同值不得误报“必填字段缺失”。
     * 旧裸键 indkey|dynId 让两组撞同一 Map 键，同值被判“无变化”跳过，本组合并态缺项而提交失败
     * （真机 zzdz 场景：g007 已存 6，g006 自评提交 6 被拦）。
     */
    @Test
    void submit_sameIndkeyAcrossGroups_sameValue_notMissingAndNoCrossGroupUpdate() {
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(
                sharedRow(GROUP2, IND1, "NONE", "{\"v_score\":6}", "0")));
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(twoGroupScheme());

        service.submit(ETASK, dtoWithValues(Map.of("v_score", 6)), LOGIN);

        //本组（g1）正常插入自己的新行，不被别组同值行干扰
        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(captor.capture());
        assertEquals(GROUP, captor.getValue().getGroupid());
        assertEquals(IND1, captor.getValue().getIndkey());
        //别组（g2）现存行绝不被更新——防串组
        verify(sharedScoreDao, never()).updateValuesIfNotFrozen(any());
        //提交正常推进到任务认领
        verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
    }

    /**
     * 异值也必须落到本组新行，不得借撞键更新到别组现存行（旧实现的静默数据串组）。
     */
    @Test
    void save_sameIndkeyAcrossGroups_distinctValue_insertsOwnRowWithoutTouchingOtherGroup() {
        when(sharedScoreDao.lockBySheet(SHEET)).thenReturn(List.of(
                sharedRow(GROUP2, IND1, "NONE", "{\"v_score\":6}", "0")));
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(twoGroupScheme());

        service.save(ETASK, dtoWithValues(Map.of("v_score", 8)), LOGIN);

        ArgumentCaptor<PerfSharedScore> captor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreDao).insertRow(captor.capture());
        assertEquals(GROUP, captor.getValue().getGroupid());
        verify(sharedScoreDao, never()).updateValuesIfNotFrozen(any());
    }

    /** 读侧视图只回本组行，别组同名指标不得混入（组过滤 + 复合键双保险）。 */
    @Test
    void view_sameIndkeyAcrossGroups_onlyReturnsCurrentGroupRow() {
        when(sharedScoreDao.listBySheet(SHEET)).thenReturn(List.of(
                sharedRow(GROUP, IND1, "NONE", "{\"v_score\":90}", "0"),
                sharedRow(GROUP2, IND1, "NONE", "{\"v_score\":6}", "0")));
        when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(twoGroupScheme());

        SharedViewDto view = service.view(ETASK, LOGIN);

        assertEquals(1, view.getItems().size());
        assertEquals(1, view.getItems().get(0).getRows().size());
    }
}
