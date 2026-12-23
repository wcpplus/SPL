package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfCalibrationInputServiceTest {

    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfSharedScoreDao sharedScoreDao;
    @Mock PerfDynitemMapper dynitemMapper;
    @Mock PerfEunitDao eunitDao;
    @Mock SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock TicketValueValidator valueValidator;
    @Mock PerfAttachmentService attachmentService;

    private PerfCalibrationInputService service;
    private PerfCycle cycle;
    private PerfSheet sheet;
    private Scheme scheme;
    private List<PerfScore> scores;
    private List<PerfSharedScore> shared;
    private List<PerfDynitem> dynitems;

    @BeforeEach
    void setUp() {
        service = new PerfCalibrationInputService(scoreMapper, sharedScoreDao, dynitemMapper,
                eunitDao, schemeSnapshotLoader, valueValidator, attachmentService);
        cycle = new PerfCycle();
        cycle.setId("c1");
        sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setObjkey("user001");
        sheet.setCoef(new BigDecimal("1.0000"));

        scheme = new Scheme();
        Scheme.Group normal = group("g1", "2");
        Scheme.Group common = group("g2", "4");
        scheme.setGroups(List.of(normal, common));
        Scheme.Unit manual = unit("u-manual", "g1", "1");
        Scheme.Unit extraction = unit("u-extract", "g1", "7");
        scheme.setUnits(List.of(manual, extraction));
        Scheme.Gitem normalItem = gitem("gi-normal", "g1", "ind-normal", "1");
        Scheme.Gitem commonItem = gitem("gi-common", "g2", "ind-common", "1");
        scheme.setGitems(List.of(normalItem, commonItem));
        scheme.ensureIndexes();

        scores = new ArrayList<>(List.of(
                score("sc-manual", "u-manual", "rater-a", "g1", "ind-normal", "d1", "old-score"),
                score("sc-system", "u-extract", "NONE", "g1", "ind-normal", "NONE", "system-score"),
                score("sc-common-unit", "u-manual", "rater-a", "g2", "ind-common", "NONE", "wrong-channel")));
        shared = new ArrayList<>(List.of(
                shared("sh-manual", "g2", "ind-common", "NONE", "1", "old-shared"),
                shared("sh-system", "g2", "ind-common", "NONE", "2", "system-shared")));
        dynitems = new ArrayList<>(List.of(
                dyn("d1", "g1", "ind-normal", 1, "old-dyn", "20260101000001"),
                dyn("d2", "g1", "ind-normal", 2, "other-dyn", "20260101000002"),
                dyn("d3", "g2", "ind-common", 1, "common-dyn", "20260101000003")));
        when(scoreMapper.listSubmittedBySheet("s1")).thenAnswer(invocation -> copyScores(scores));
        when(sharedScoreDao.listBySheet("s1")).thenAnswer(invocation -> copyShared(shared));
        when(dynitemMapper.listByScope("c1", "s1", "g1", "ind-normal"))
                .thenAnswer(invocation -> copyDyn(dynitems.stream()
                        .filter(r -> "g1".equals(r.getGroupid())).toList()));
        when(dynitemMapper.listByScope("c1", "s1", "g2", "ind-common"))
                .thenAnswer(invocation -> copyDyn(dynitems.stream()
                        .filter(r -> "g2".equals(r.getGroupid())).toList()));
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(Map.of());
        when(schemeSnapshotLoader.buildSharedUniverse(any(), anyMap())).thenReturn(Map.of());
        lenient().when(valueValidator.validateResultDraft(any(), anyMap(), anyString(), anyList())).thenReturn(List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.0000", "1", "99999.9999", "1000.00000", "0.00000"})
    void coef_acceptsInclusiveBoundsAndTrailingZeroScale(String raw) {
        PerfCalibrationRequest request = request();
        request.setCoef(new BigDecimal(raw));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        assertEquals(0, request.getCoef().compareTo(draft.getRequest().getCoef()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.0001", "100000", "99999.99991", "1.23456"})
    void coef_rejectsOutOfRangeOrMoreThanFourSignificantDecimals(String raw) {
        PerfCalibrationRequest request = request();
        request.setCoef(new BigDecimal(raw));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));

        assertTrue(error.getMessage().contains("人员系数"));
    }

    @Test
    void prepare_rejectsRequestForAnotherSheet() {
        PerfCalibrationRequest request = request();
        request.setSheetId("other-sheet");

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, false));

        assertTrue(error.getMessage().contains("考核表不一致"));
    }

    @Test
    void prepare_rejectsUnknownOrCrossSheetScoreAndSharedRows() {
        PerfCalibrationRequest badScore = request();
        badScore.setScoreChanges(List.of(change("score-from-other-sheet", "x")));
        RuntimeException scoreError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, badScore, false));
        assertTrue(scoreError.getMessage().contains("环评值行不存在或不属于本考核表"));

        PerfCalibrationRequest badShared = request();
        badShared.setSharedChanges(List.of(change("shared-from-other-sheet", "x")));
        RuntimeException sharedError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, badShared, false));
        assertTrue(sharedError.getMessage().contains("共填值行不存在或不属于本考核表"));

        PerfCalibrationRequest badDyn = request();
        badDyn.getDynOps().setDeletedIds(List.of("dyn-from-other-sheet"));
        RuntimeException dynError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, badDyn, false));
        assertTrue(dynError.getMessage().contains("待删除动态行不存在或不属于本考核表"));
    }

    @Test
    void prepare_rejectsTypeSevenSystemScoreAsReadOnly() {
        PerfCalibrationRequest request = request();
        request.setScoreChanges(List.of(change("sc-system", "changed")));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, false));

        assertTrue(error.getMessage().contains("数据提取系统票只读"));
    }

    @Test
    void prepare_rejectsSharedSystemRowAndScoreRowInSharedGroupAsReadOnlyOrWrongChannel() {
        PerfCalibrationRequest systemShared = request();
        systemShared.setSharedChanges(List.of(change("sh-system", "changed")));
        RuntimeException sharedError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, systemShared, false));
        assertTrue(sharedError.getMessage().contains("只读数据提取"));

        PerfCalibrationRequest wrongScoreChannel = request();
        wrongScoreChannel.setScoreChanges(List.of(change("sc-common-unit", "changed")));
        RuntimeException scoreError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, wrongScoreChannel, false));
        assertTrue(scoreError.getMessage().contains("必须走共填值修改清单"));
    }

    @Test
    void prepare_addsNormalDynOnlyForExplicitTaskAndDoesNotCloneOtherRaters() {
        PerfCalibrationRequest.DynAdd add = add("row-normal", "g1", "ind-normal");
        add.setValues(Map.of("label", "new dynamic row"));
        add.setSortcode(7);
        PerfCalibrationRequest.ChannelValue channel = new PerfCalibrationRequest.ChannelValue();
        channel.setTemplateId("sc-manual");
        channel.setValues(Map.of("score", 88));
        add.setChannelValues(List.of(channel));
        // 同指标另一位评价人已有自己的动态行；自评加行不得给他复制空行。
        scores.add(score("sc-manual-b", "u-manual", "rater-b", "g1", "ind-normal", "d2", "other-score"));
        PerfCalibrationRequest request = request();
        request.getDynOps().setAdded(List.of(add));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        PerfDynitem added = draft.getAfterDynitems().stream()
                .filter(r -> !dynitems.stream().map(PerfDynitem::getId).toList().contains(r.getId()))
                .findFirst().orElseThrow();
        assertEquals("NONE", added.getRaterkey());
        assertEquals("2", added.getRowstate());
        assertEquals(7, added.getSortcode());
        assertEquals("row-normal", draft.getRowKeyByTempId().get(added.getId()));

        PerfScore cloned = draft.getAfterScores().stream()
                .filter(r -> added.getId().equals(r.getDynid())).findFirst().orElseThrow();
        assertEquals("u-manual", cloned.getUnitid());
        assertEquals("rater-a", cloned.getRaterkey());
        assertEquals("88", value(cloned.getValuesjson(), "score"));
        assertEquals("1", cloned.getSubmitted());
        assertEquals("1", cloned.getFrozen());
        assertNotNull(cloned.getFreezetime());
        assertEquals(1, draft.getAfterScores().stream().filter(r -> added.getId().equals(r.getDynid())).count());
        assertTrue(draft.isChanged());
    }

    @Test
    void prepare_restoreDynIdRebuildsDynitemWithHistoricalRealId() {
        //申诉恢复：restoreDynId 非空时用历史真实 DYNID 落 dynitem，不分配新 UUID
        PerfCalibrationRequest.DynAdd add = add("row-restore", "g1", "ind-normal");
        add.setRestoreDynId("dyn-historical");
        add.setValues(Map.of("label", "rebuilt row"));
        PerfCalibrationRequest.ChannelValue channel = new PerfCalibrationRequest.ChannelValue();
        channel.setTemplateId("sc-manual");
        channel.setValues(Map.of("score", 71));
        add.setChannelValues(List.of(channel));
        PerfCalibrationRequest request = request();
        request.getDynOps().setAdded(List.of(add));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, false);

        PerfDynitem rebuilt = draft.getAfterDynitems().stream()
                .filter(r -> "dyn-historical".equals(r.getId())).findFirst().orElseThrow();
        assertEquals("dyn-historical", rebuilt.getId(), "恢复行保持历史真实 DYNID");
        assertEquals("row-restore", draft.getRowKeyByTempId().get("dyn-historical"));
        PerfScore cloned = draft.getAfterScores().stream()
                .filter(r -> "dyn-historical".equals(r.getDynid())).findFirst().orElseThrow();
        assertEquals("71", value(cloned.getValuesjson(), "score"));
    }

    @Test
    void prepare_rejectsNormalDynWithoutExplicitTargetTask() {
        PerfCalibrationRequest.DynAdd add = add("row-missing-channel", "g1", "ind-normal");
        PerfCalibrationRequest request = request();
        request.getDynOps().setAdded(List.of(add));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));
        assertTrue(error.getMessage().contains("至少指定一个目标任务通道"));
    }

    @Test
    void prepare_addsSharedDynWithSharedIdentityAndSingleFrozenCurrentValue() {
        PerfCalibrationRequest.DynAdd add = add("row-shared", "g2", "ind-common");
        add.setSharedValue(Map.of("score", 66));
        add.setSortcode(9);
        PerfCalibrationRequest request = request();
        request.getDynOps().setAdded(List.of(add));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        PerfDynitem added = draft.getAfterDynitems().stream()
                .filter(r -> "SHARED".equals(r.getRaterkey()) && !"d3".equals(r.getId()))
                .findFirst().orElseThrow();
        assertEquals("row-shared", draft.getRowKeyByTempId().get(added.getId()));
        PerfSharedScore current = draft.getAfterShared().stream()
                .filter(r -> added.getId().equals(r.getDynid())).findFirst().orElseThrow();
        assertEquals("66", value(current.getValuesjson(), "score"));
        assertEquals("1", current.getSrctype());
        assertEquals("1", current.getFrozen());
        assertNotNull(current.getFreezetime());
        assertTrue(draft.getAfterScores().stream().noneMatch(r -> added.getId().equals(r.getDynid())));
    }

    @Test
    void prepare_rejectsChannelTemplateFromAnotherIndicatorOrExtractionChannel() {
        PerfCalibrationRequest.DynAdd wrongItem = add("row-1", "g1", "ind-normal");
        PerfCalibrationRequest.ChannelValue wrong = new PerfCalibrationRequest.ChannelValue();
        wrong.setTemplateId("sc-common-unit");
        wrongItem.setChannelValues(List.of(wrong));
        PerfCalibrationRequest request = request();
        request.getDynOps().setAdded(List.of(wrongItem));
        RuntimeException wrongError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));
        assertTrue(wrongError.getMessage().contains("通道模板不属于该指标"));

        PerfCalibrationRequest.DynAdd extraction = add("row-2", "g1", "ind-normal");
        PerfCalibrationRequest.ChannelValue system = new PerfCalibrationRequest.ChannelValue();
        system.setTemplateId("sc-system");
        extraction.setChannelValues(List.of(system));
        request.getDynOps().setAdded(List.of(extraction));
        RuntimeException systemError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));
        assertTrue(systemError.getMessage().contains("只读数据提取通道"));
    }

    @Test
    void prepare_deleteRemovesDynAndAllLinkedValuesAndExplainsWarnings() {
        PerfCalibrationRequest request = request();
        request.getDynOps().setDeletedIds(List.of("d1"));
        request.getExpectedInputTimes().put("d1", "20260101000001");

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        assertTrue(draft.getAfterDynitems().stream().noneMatch(r -> "d1".equals(r.getId())));
        assertTrue(draft.getAfterScores().stream().noneMatch(r -> "d1".equals(r.getDynid())));
        assertTrue(draft.getAfterShared().stream().noneMatch(r -> "d1".equals(r.getDynid())));
        assertEquals(2, draft.getDeletionWarnings().size());
        assertTrue(draft.getDeletionWarnings().get(1).contains("1 条环评通道值"));
        assertTrue(draft.isChanged());
    }

    @Test
    void prepare_updatesDynValuesAndSortcodeOnly() {
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d1");
        update.setValues(Map.of("label", "reordered-and-edited"));
        update.setSortcode(20);
        PerfCalibrationRequest request = request();
        request.getDynOps().setUpdated(List.of(update));
        request.getExpectedInputTimes().put("d1", "20260101000001");

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        PerfDynitem changed = draft.getAfterDynitems().stream().filter(r -> "d1".equals(r.getId()))
                .findFirst().orElseThrow();
        assertEquals(20, changed.getSortcode());
        assertEquals("reordered-and-edited", value(changed.getValuesjson(), "label"));
        assertEquals("NONE", changed.getRaterkey());
        assertEquals("2", changed.getRowstate());
        PerfDynitem original = draft.getBeforeDynitems().stream().filter(r -> "d1".equals(r.getId()))
                .findFirst().orElseThrow();
        assertEquals(1, original.getSortcode());
        assertEquals("old-dyn", value(original.getValuesjson(), "label"));
    }

    @Test
    void prepare_strictRequiresExpectedEtimeForEveryTouchedExistingRow() {
        PerfCalibrationRequest request = request();
        request.setScoreChanges(List.of(change("sc-manual", "new")));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));

        assertTrue(error.getMessage().contains("缺少版本锚"));
        assertTrue(error.getMessage().contains("sc-manual"));
    }

    @Test
    void prepare_rejectsMismatchedExpectedEtimeEvenWithoutStrictMode() {
        PerfCalibrationRequest request = request();
        request.setSharedChanges(List.of(change("sh-manual", "new")));
        request.getExpectedInputTimes().put("sh-manual", "stale-etime");

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, false));

        assertTrue(error.getMessage().contains("原始输入已在他处修改"));
        assertTrue(error.getMessage().contains("sh-manual"));
    }

    @Test
    void prepare_propagatesIllegalScoreSharedAndDynValues() {
        when(valueValidator.validateResultDraft(any(), anyMap(), anyString(), anyList())).thenReturn(List.of("bad value"));

        PerfCalibrationRequest scoreRequest = request();
        scoreRequest.setScoreChanges(List.of(change("sc-manual", "illegal")));
        RuntimeException scoreError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, scoreRequest, false));
        assertTrue(scoreError.getMessage().contains("环评内容校验未通过：bad value"));

        PerfCalibrationRequest sharedRequest = request();
        sharedRequest.setSharedChanges(List.of(change("sh-manual", "illegal")));
        RuntimeException sharedError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, sharedRequest, false));
        assertTrue(sharedError.getMessage().contains("共填内容校验未通过：bad value"));

        PerfCalibrationRequest dynRequest = request();
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d1");
        update.setValues(Map.of("label", "illegal"));
        update.setSortcode(1);
        dynRequest.getDynOps().setUpdated(List.of(update));
        RuntimeException dynError = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, dynRequest, false));
        assertTrue(dynError.getMessage().contains("动态行内容校验未通过：bad value"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void prepare_sharedChangeWithWildcardGroup_passesNonNullUniverseAdapter() {
        //整组全可评时 buildSharedUniverse 不含该组键（默认桩返空 Map）；共填适配器不得塞入显式 null，
        //否则真实校验器 getOrDefault 取到 null 再 .get 会 NPE（真机回归：改共填值预览空指针）
        when(schemeSnapshotLoader.buildSharedUniverse(any(), anyMap())).thenReturn(Map.of());
        PerfCalibrationRequest request = request();
        request.setSharedChanges(List.of(change("sh-manual", "new")));

        service.prepare(cycle, sheet, scheme, request, false);

        ArgumentCaptor<Map<String, Map<String, Set<String>>>> cap = ArgumentCaptor.forClass(Map.class);
        verify(valueValidator).validateResultDraft(eq(scheme), cap.capture(), eq("g2"), anyList());
        //适配器允许缺键（校验器按全值可评处理），但任何值都不能是 null
        assertFalse(cap.getValue().containsValue(null));
    }

    @Test
    void prepare_marksSemanticallyEmptyRequestAsUnchanged() {
        PerfCalibrationRequest request = request();
        request.setCoef(new BigDecimal("1"));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, true);

        assertFalse(draft.isChanged());
    }

    @Test
    void prepare_incompleteChangedRowIsPreviewErrorAndStrictSubmitRejects() {
        when(valueValidator.validateRequired(any(), anyMap(), anyString(), anyList()))
                .thenReturn(List.of("score 必填值缺失"));
        PerfCalibrationRequest request = request();
        request.setScoreChanges(List.of(change("sc-manual", "")));
        request.getExpectedInputTimes().put("sc-manual", "etime-sc-manual");

        PerfCalibrationDraft preview = service.prepare(cycle, sheet, scheme, request, false);
        assertEquals(List.of("score 必填值缺失"), preview.getCompletenessErrors());
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, scheme, request, true));
        assertTrue(error.getMessage().contains("校准内容未填齐"));
    }

    @Test
    void prepare_incompleteDynCustomValuesAlsoRejectStrictSubmit() {
        when(valueValidator.validateRequired(any(), anyMap(), anyString(), anyList()))
                .thenReturn(List.of("行动态附件必填"));
        PerfCalibrationRequest request = request();
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d1");
        update.setValues(Map.of());
        update.setSortcode(1);
        request.getDynOps().setUpdated(List.of(update));
        request.getExpectedInputTimes().put("d1", "20260101000001");

        PerfCalibrationDraft preview = service.prepare(cycle, sheet, scheme, request, false);
        assertEquals(List.of("行动态附件必填"), preview.getCompletenessErrors());
        assertThrows(RuntimeException.class, () -> service.prepare(cycle, sheet, scheme, request, true));
    }

    @Test
    void prepare_duplicatedRequiredErrorFromScoreAndDynPaths_deduplicated() {
        //同一缺失被票级与动态行本体两条防线各产出逐字相同文案：完整性错误按文案去重只留一条
        when(valueValidator.validateRequired(any(), anyMap(), anyString(), anyList()))
                .thenReturn(List.of("指标[i]第3行必填字段缺失：评分"));
        PerfCalibrationRequest request = request();
        request.setScoreChanges(List.of(change("sc-manual", "")));
        request.getExpectedInputTimes().put("sc-manual", "etime-sc-manual");
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d1");
        update.setValues(Map.of());
        update.setSortcode(1);
        request.getDynOps().setUpdated(List.of(update));
        request.getExpectedInputTimes().put("d1", "20260101000001");

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, false);

        assertEquals(List.of("指标[i]第3行必填字段缺失：评分"), draft.getCompletenessErrors());
    }

    @Test
    @SuppressWarnings("unchecked")
    void prepare_dynamicRowNoBudgetBySortcodeAcrossScorePaths() {
        //同单元同指标两张票引用 d1(SORTCODE=1)/d2(SORTCODE=2)：票级校验入参 RowInput.rowNo 分别为 1/2
        scores.add(score("sc-manual-2", "u-manual", "rater-a", "g1", "ind-normal", "d2", "old-score-2"));
        when(valueValidator.validateRequired(any(), anyMap(), anyString(), anyList()))
                .thenReturn(List.of());
        PerfCalibrationRequest request = request();
        request.setScoreChanges(List.of(change("sc-manual", "x"), change("sc-manual-2", "y")));
        request.getExpectedInputTimes().put("sc-manual", "etime-sc-manual");
        request.getExpectedInputTimes().put("sc-manual-2", "etime-sc-manual-2");

        service.prepare(cycle, sheet, scheme, request, false);

        ArgumentCaptor<List<DraftSaveDto.ItemInput>> cap = ArgumentCaptor.forClass(List.class);
        verify(valueValidator, atLeastOnce()).validateRequired(eq(scheme), anyMap(), anyString(), cap.capture());
        Map<String, Integer> rowNoByDyn = cap.getAllValues().stream()
                .flatMap(List::stream)
                .flatMap(it -> it.getRows().stream())
                .filter(r -> "d1".equals(r.getDynId()) || "d2".equals(r.getDynId()))
                .collect(Collectors.toMap(DraftSaveDto.RowInput::getDynId, DraftSaveDto.RowInput::getRowNo));
        assertEquals(1, rowNoByDyn.get("d1"));
        assertEquals(2, rowNoByDyn.get("d2"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void prepare_dynRequiredValidation_usesOwnerUnitNarrowUniverse() {
        // d1 被 u-manual 的环评票 sc-manual 引用：动态行本体必填必须按属主单元窄宇宙传递，
        // 不能再传空宇宙把全字段当必填（主管只评 score 时不再被要求补前排单元字段）
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(
                Map.of("u-manual", Map.of("gi-normal", Set.of("score"))));
        PerfCalibrationRequest request = request();
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d1");
        update.setValues(Map.of("score", "changed"));
        update.setSortcode(1);
        request.getDynOps().setUpdated(List.of(update));

        service.prepare(cycle, sheet, scheme, request, false);

        ArgumentCaptor<Map<String, Map<String, Set<String>>>> cap = ArgumentCaptor.forClass(Map.class);
        verify(valueValidator).validateRequired(eq(scheme), cap.capture(), anyString(), anyList());
        Map<String, Set<String>> inner = cap.getValue().values().iterator().next();
        assertEquals(Set.of("score"), inner.get("gi-normal"));
    }

    @Test
    void prepare_dynWithoutOwnerTicket_skipsRequiredValidation() {
        // d3 是共填组动态行、afterScores 中无任何环评票以 DYNID 引用它：
        // 无属主单元可负必填义务，本层跳过 validateRequired（共填另有 shared 校验闸），类型校验仍保留
        PerfCalibrationRequest request = request();
        PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
        update.setDynId("d3");
        update.setValues(Map.of("label", "changed"));
        update.setSortcode(1);
        request.getDynOps().setUpdated(List.of(update));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, scheme, request, false);

        verify(valueValidator, never()).validateRequired(any(), anyMap(), anyString(), anyList());
        assertTrue(draft.getCompletenessErrors().isEmpty());
    }

    /** 锁行镜像场景独立 Scheme：本人 uk-self + 主管 uk-boss（showRowLock 回显本人），动态指标 gi1 */
    private Scheme mirrorScheme() {
        Scheme s = new Scheme();
        s.setGroups(List.of(group("g1", "2")));
        Scheme.Unit self = unit("u-self", "g1", "1");
        self.setUnitkey("uk-self");
        self.setName("本人");
        Scheme.Unit boss = unit("u-boss", "g1", "2");
        boss.setUnitkey("uk-boss");
        boss.setName("主管评价");
        boss.setShowRowLock(true);
        boss.setShowUnits(List.of("uk-self"));
        s.setUnits(List.of(self, boss));
        Scheme.Gitem gi = gitem("gi1", "g1", "ind1", "1");
        gi.setIndname("工作完成评价");
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        s.ensureIndexes();
        return s;
    }

    @Test
    void prepare_lockMirrorRowCountMismatch_reportedAsCompletenessError() {
        Scheme mirrorScheme = mirrorScheme();
        //本人 3 行、主管锁行镜像只有 2 行：残票必填发现不了（主管两行评分都在），必须由镜像契约拦住
        when(scoreMapper.listSubmittedBySheet("s1")).thenReturn(List.of(
                score("s1", "u-self", "r-self", "g1", "ind1", "d1", "100"),
                score("s2", "u-self", "r-self", "g1", "ind1", "d2", "100"),
                score("s3", "u-self", "r-self", "g1", "ind1", "d3", "100"),
                score("b1", "u-boss", "r-boss", "g1", "ind1", "e1", "100"),
                score("b2", "u-boss", "r-boss", "g1", "ind1", "e2", "100")));

        PerfCalibrationDraft preview = service.prepare(cycle, sheet, mirrorScheme, request(), false);

        assertTrue(preview.getCompletenessErrors().stream()
                .anyMatch(e -> e.contains("主管评价") && e.contains("动态行数")),
                "实际错误=" + preview.getCompletenessErrors());
        //提交态硬拦
        assertThrows(RuntimeException.class,
                () -> service.prepare(cycle, sheet, mirrorScheme, request(), true));
    }

    @Test
    void prepare_lockMirrorRowCountAligned_noMirrorError() {
        Scheme mirrorScheme = mirrorScheme();
        when(scoreMapper.listSubmittedBySheet("s1")).thenReturn(List.of(
                score("s1", "u-self", "r-self", "g1", "ind1", "d1", "100"),
                score("s2", "u-self", "r-self", "g1", "ind1", "d2", "100"),
                score("b1", "u-boss", "r-boss", "g1", "ind1", "e1", "100"),
                score("b2", "u-boss", "r-boss", "g1", "ind1", "e2", "100")));

        PerfCalibrationDraft draft = service.prepare(cycle, sheet, mirrorScheme, request(), false);

        assertFalse(draft.getCompletenessErrors().stream().anyMatch(e -> e.contains("动态行数")),
                "行数一致时不应报镜像错误，实际=" + draft.getCompletenessErrors());
    }

    @Test
    void fillView_anonymousChannelAndDynRowKindNeverLeakRealRater() {
        scheme.getUnits().get(0).setAnonymous("1");
        dynitems.get(0).setRaterkey("real-person-login");
        org.farm2.perf.dto.cycle.PerfCalibrationSheetView view =
                new org.farm2.perf.dto.cycle.PerfCalibrationSheetView();

        service.fillView(view, cycle, sheet, scheme);

        var manual = view.getScoreRows().stream().filter(r -> "sc-manual".equals(r.getId())).findFirst().orElseThrow();
        assertEquals(null, manual.getRaterKey());
        assertTrue(manual.getChannelKey().contains("ANON_"));
        assertTrue(view.getDynRows().stream().allMatch(r -> "NONE".equals(r.getRowKind())
                || "SHARED".equals(r.getRowKind())));
        assertFalse(view.getDynRows().stream().anyMatch(r -> "real-person-login".equals(r.getRowKind())));
    }

    @Test
    void fillView_sharedChannelsMirrorEvaluationWindowUniverseAndFirstFlag() {
        //共评组 g2 两个评价人通道，严格对齐评价期共填窗：活表位次、宇宙三态、展示槽、首位动态行权
        Scheme.Group sharedGroup = new Scheme.Group();
        sharedGroup.setId("g2");
        sharedGroup.setName("协同工作");
        sharedGroup.setGrouptype("4");
        Scheme.Unit self = new Scheme.Unit();
        self.setId("u-self");
        self.setGroupId("g2");
        self.setName("本人");
        self.setShowValues(Map.of("gi-shared", Set.of("v006")));
        Scheme.Unit leader = new Scheme.Unit();
        leader.setId("u-leader");
        leader.setGroupId("g2");
        leader.setName("主管评价");
        scheme.setGroups(List.of(group("g1", "2"), sharedGroup));
        scheme.setUnits(List.of(self, leader));

        PerfEunit first = new PerfEunit();
        first.setId("u-self");
        first.setName("本人");
        PerfEunit second = new PerfEunit();
        second.setId("u-leader");
        second.setName("主管评价");
        when(eunitDao.findByGroup("g2")).thenReturn(List.of(first, second));
        //self 通道显式收窄宇宙；leader 通道未配 RATABLEJSON，buildUniverse 不含其键=整通道全可评
        when(schemeSnapshotLoader.buildUniverse(scheme))
                .thenReturn(Map.of("u-self", Map.of("gi-shared", Set.of("v001", "v002"))));

        org.farm2.perf.dto.cycle.PerfCalibrationSheetView view =
                new org.farm2.perf.dto.cycle.PerfCalibrationSheetView();
        service.fillView(view, cycle, sheet, scheme);

        assertEquals(2, view.getSharedChannels().size());
        var chSelf = view.getSharedChannels().get(0);
        var chLeader = view.getSharedChannels().get(1);
        assertEquals("g2", chSelf.getGroupId());
        assertEquals("本人", chSelf.getUnitName());
        assertTrue(chSelf.isFirstChannel());
        assertEquals(Set.of("v001", "v002"), chSelf.getUniverse().get("gi-shared"));
        assertEquals(Set.of("v006"), chSelf.getShowValues().get("gi-shared"));
        assertEquals("主管评价", chLeader.getUnitName());
        assertFalse(chLeader.isFirstChannel());
        assertNull(chLeader.getUniverse(), "未配 RATABLEJSON 的通道宇宙必须为 null 表达全可评三态");
    }

    private PerfCalibrationRequest request() {
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        request.setResultRev(1);
        return request;
    }

    private static PerfCalibrationRequest.ValueChange change(String id, String value) {
        PerfCalibrationRequest.ValueChange change = new PerfCalibrationRequest.ValueChange();
        change.setId(id);
        change.setValues(Map.of("score", value));
        return change;
    }

    private static PerfCalibrationRequest.DynAdd add(String rowKey, String groupId, String indkey) {
        PerfCalibrationRequest.DynAdd add = new PerfCalibrationRequest.DynAdd();
        add.setRowKey(rowKey);
        add.setGroupId(groupId);
        add.setIndkey(indkey);
        return add;
    }

    private static Scheme.Group group(String id, String type) {
        Scheme.Group group = new Scheme.Group();
        group.setId(id);
        group.setGrouptype(type);
        return group;
    }

    private static Scheme.Unit unit(String id, String groupId, String evaltype) {
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId(id);
        unit.setGroupId(groupId);
        unit.setEvaltype(evaltype);
        return unit;
    }

    private static Scheme.Gitem gitem(String id, String groupId, String indkey, String dynamicadd) {
        Scheme.Gitem item = new Scheme.Gitem();
        item.setId(id);
        item.setGroupId(groupId);
        item.setIndkey(indkey);
        item.setIndid("def-" + indkey);
        item.setDynamicadd(dynamicadd);
        return item;
    }

    private static PerfScore score(String id, String unitId, String raterkey, String groupId,
                                   String indkey, String dynid, String value) {
        PerfScore row = new PerfScore();
        row.setId(id);
        row.setSheetid("s1");
        row.setCycleid("c1");
        row.setUnitid(unitId);
        row.setRaterkey(raterkey);
        row.setGroupid(groupId);
        row.setIndkey(indkey);
        row.setDynid(dynid);
        row.setValuesjson("{\"score\":\"" + value + "\"}");
        row.setEtime("etime-" + id);
        row.setSubmitted("1");
        row.setFrozen("1");
        return row;
    }

    private static PerfSharedScore shared(String id, String groupId, String indkey, String dynid,
                                          String srctype, String value) {
        PerfSharedScore row = new PerfSharedScore();
        row.setId(id);
        row.setSheetid("s1");
        row.setCycleid("c1");
        row.setGroupid(groupId);
        row.setIndkey(indkey);
        row.setDynid(dynid);
        row.setSrctype(srctype);
        row.setValuesjson("{\"score\":\"" + value + "\"}");
        row.setEtime("etime-" + id);
        row.setFrozen("1");
        return row;
    }

    private static PerfDynitem dyn(String id, String groupId, String indkey, Integer sortcode,
                                   String value, String etime) {
        PerfDynitem row = new PerfDynitem();
        row.setId(id);
        row.setSheetid("s1");
        row.setCycleid("c1");
        row.setGroupid(groupId);
        row.setIndkey(indkey);
        row.setSortcode(sortcode);
        row.setValuesjson("{\"label\":\"" + value + "\"}");
        row.setEtime(etime);
        row.setCtime("20260101000000");
        row.setRaterkey("g2".equals(groupId) ? "SHARED" : "NONE");
        row.setRowstate("2");
        return row;
    }

    private static String value(String json, String key) {
        return String.valueOf(PerfScoreValues.parse(json).get(key));
    }

    private static List<PerfScore> copyScores(List<PerfScore> source) {
        return source.stream().map(r -> com.alibaba.fastjson2.JSON.parseObject(
                com.alibaba.fastjson2.JSON.toJSONString(r), PerfScore.class)).toList();
    }

    private static List<PerfSharedScore> copyShared(List<PerfSharedScore> source) {
        return source.stream().map(r -> com.alibaba.fastjson2.JSON.parseObject(
                com.alibaba.fastjson2.JSON.toJSONString(r), PerfSharedScore.class)).toList();
    }

    private static List<PerfDynitem> copyDyn(List<PerfDynitem> source) {
        return source.stream().map(r -> com.alibaba.fastjson2.JSON.parseObject(
                com.alibaba.fastjson2.JSON.toJSONString(r), PerfDynitem.class)).toList();
    }
}
