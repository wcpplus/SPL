package org.farm2.perf.service.impl;

import org.farm2.perf.dto.appeal.PerfAppealDraftRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 历史恢复组装器单测：版本 AFTERINPUT 快照与当前票行 diff 的全分支
 * （静态值恢复/动态更新/按原 ID 重建/后加行删除/缺行报错/系数不进草稿）。
 */
class PerfAppealRestoreAssemblerTest {

    private static final String SHEET_ID = "s1";

    private Map<String, Object> row(String id, String groupId, String indkey, String dynId,
                                   String unitId, Map<String, Object> values) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("groupId", groupId);
        row.put("indkey", indkey);
        row.put("dynId", dynId);
        if (unitId != null) {
            row.put("unitId", unitId);
        }
        row.put("values", values);
        row.put("etime", "20261120100000");
        return row;
    }

    private Map<String, Object> dynRow(String id, String groupId, String indkey,
                                       Map<String, Object> values, Integer sortcode) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("dynId", id);
        row.put("groupId", groupId);
        row.put("indkey", indkey);
        row.put("values", values);
        row.put("sortcode", sortcode);
        row.put("rowstate", "2");
        return row;
    }

    private PerfCalibrationSheetView.ScoreRow currentScore(String id, String groupId, String indkey,
                                                            String unitId, String dynId, String etime) {
        PerfCalibrationSheetView.ScoreRow row = new PerfCalibrationSheetView.ScoreRow();
        row.setId(id);
        row.setGroupId(groupId);
        row.setIndkey(indkey);
        row.setUnitId(unitId);
        row.setDynId(dynId);
        row.setEtime(etime);
        row.setValues(new LinkedHashMap<>(Map.of("v001", "1")));
        return row;
    }

    private PerfCalibrationSheetView.SharedRow currentShared(String id, String groupId, String indkey,
                                                             String dynId, String etime) {
        PerfCalibrationSheetView.SharedRow row = new PerfCalibrationSheetView.SharedRow();
        row.setId(id);
        row.setGroupId(groupId);
        row.setIndkey(indkey);
        row.setDynId(dynId);
        row.setEtime(etime);
        row.setValues(new LinkedHashMap<>(Map.of("v002", "2")));
        return row;
    }

    private PerfCalibrationSheetView.DynRow currentDyn(String id, String groupId, String indkey) {
        PerfCalibrationSheetView.DynRow row = new PerfCalibrationSheetView.DynRow();
        row.setId(id);
        row.setGroupId(groupId);
        row.setIndkey(indkey);
        row.setEtime("20261121100000");
        row.setValues(new LinkedHashMap<>());
        return row;
    }

    private PerfCalibrationSheetView currentView(List<PerfCalibrationSheetView.ScoreRow> scores,
                                                  List<PerfCalibrationSheetView.SharedRow> shared,
                                                  List<PerfCalibrationSheetView.DynRow> dyn) {
        PerfCalibrationSheetView view = new PerfCalibrationSheetView();
        view.setScoreRows(scores);
        view.setSharedRows(shared);
        view.setDynRows(dyn);
        return view;
    }

    @Test
    void assemble_staticScoreAndSharedBecomeValueChangesWithCurrentEtime() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("scoreRows", List.of(
                row("sc-1", "g1", "i1", "NONE", "u1", Map.of("v001", "90")),
                row("sc-2", "g1", "i2", null, "u1", Map.of("v001", "80"))));
        afterInput.put("sharedRows", List.of(
                row("sh-1", "g4", "i9", "NONE", null, Map.of("v002", "A"))));
        afterInput.put("dynItems", List.of());

        PerfCalibrationSheetView current = currentView(
                List.of(currentScore("sc-1", "g1", "i1", "u1", "NONE", "et-1"),
                        currentScore("sc-2", "g1", "i2", "u1", null, "et-2")),
                List.of(currentShared("sh-1", "g4", "i9", "NONE", "et-3")),
                List.of());

        PerfAppealDraftRequest draft = PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID);

        assertEquals(SHEET_ID, draft.getSheetId());
        assertEquals(2, draft.getScoreChanges().size());
        assertEquals("90", draft.getScoreChanges().get(0).getValues().get("v001"));
        assertEquals(1, draft.getSharedChanges().size());
        //etime 取当前行而非历史行，供办结 strict 校验
        assertEquals("et-1", draft.getExpectedInputTimes().get("sc-1"));
        assertEquals("et-2", draft.getExpectedInputTimes().get("sc-2"));
        assertEquals("et-3", draft.getExpectedInputTimes().get("sh-1"));
        assertTrue(draft.getDynOps().getAdded().isEmpty());
        assertTrue(draft.getDynOps().getUpdated().isEmpty());
        assertTrue(draft.getDynOps().getDeletedIds().isEmpty());
    }

    @Test
    void assemble_existingDynamicRowBecomesUpdateAndItsTicketsValueChanges() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("dynItems", List.of(dynRow("dyn-1", "g1", "i8", Map.of("v003", "备注"), 5)));
        afterInput.put("scoreRows", List.of(
                row("sc-9", "g1", "i8", "dyn-1", "u1", Map.of("v001", "77"))));
        afterInput.put("sharedRows", List.of());

        PerfCalibrationSheetView current = currentView(
                List.of(currentScore("sc-9", "g1", "i8", "u1", "dyn-1", "et-9")),
                List.of(), List.of(currentDyn("dyn-1", "g1", "i8")));

        PerfAppealDraftRequest draft = PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID);

        assertEquals(1, draft.getDynOps().getUpdated().size());
        PerfCalibrationRequest.DynUpdate update = draft.getDynOps().getUpdated().get(0);
        assertEquals("dyn-1", update.getDynId());
        assertEquals(5, update.getSortcode());
        assertEquals("备注", update.getValues().get("v003"));
        assertEquals(1, draft.getScoreChanges().size());
        assertEquals("sc-9", draft.getScoreChanges().get(0).getId());
        assertTrue(draft.getDynOps().getAdded().isEmpty());
    }

    @Test
    void assemble_deletedDynamicRowRebuildsWithOriginalDynIdAndChannelTemplates() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("dynItems", List.of(dynRow("dyn-old", "g1", "i8", Map.of("v003", "历史行"), 3)));
        afterInput.put("scoreRows", List.of(
                row("sc-hist", "g1", "i8", "dyn-old", "u1", Map.of("v001", "77")),
                row("sc-hist2", "g1", "i8", "dyn-old", "u2", Map.of("v001", "88"))));
        afterInput.put("sharedRows", List.of());

        //当前 dyn-old 已删；同组同指标同单元的模板票仍在
        PerfCalibrationSheetView current = currentView(
                List.of(currentScore("tpl-1", "g1", "i8", "u1", "NONE", "et-a"),
                        currentScore("tpl-2", "g1", "i8", "u2", "NONE", "et-b")),
                List.of(), List.of());

        PerfAppealDraftRequest draft = PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID);

        assertEquals(1, draft.getDynOps().getAdded().size());
        PerfCalibrationRequest.DynAdd add = draft.getDynOps().getAdded().get(0);
        assertEquals("dyn-old", add.getRestoreDynId(), "必须按原真实 DYNID 重建，不分配新 ID");
        assertEquals("restore-dyn-old", add.getRowKey());
        assertEquals(2, add.getChannelValues().size());
        assertEquals("tpl-1", add.getChannelValues().get(0).getTemplateId());
        assertEquals("77", add.getChannelValues().get(0).getValues().get("v001"));
        //重建票不进 scoreChanges（通道值已由 DynAdd 承载）
        assertTrue(draft.getScoreChanges().isEmpty());
    }

    @Test
    void assemble_rebuildSharedDynamicRowCarriesSharedValue() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("dynItems", List.of(dynRow("dyn-s", "g4", "i9", Map.of("v003", "x"), 1)));
        afterInput.put("scoreRows", List.of());
        afterInput.put("sharedRows", List.of(
                row("sh-old", "g4", "i9", "dyn-s", null, Map.of("v002", "共填历史"))));

        PerfCalibrationSheetView current = currentView(List.of(), List.of(), List.of());

        PerfAppealDraftRequest draft = PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID);

        PerfCalibrationRequest.DynAdd add = draft.getDynOps().getAdded().get(0);
        assertEquals("dyn-s", add.getRestoreDynId());
        assertEquals("共填历史", add.getSharedValue().get("v002"));
        assertTrue(draft.getSharedChanges().isEmpty());
    }

    @Test
    void assemble_currentOnlyDynRowGoesToDeletedIds() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("dynItems", List.of());
        afterInput.put("scoreRows", List.of());
        afterInput.put("sharedRows", List.of());

        PerfCalibrationSheetView current = currentView(List.of(), List.of(),
                List.of(currentDyn("dyn-new", "g1", "i8")));

        PerfAppealDraftRequest draft = PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID);

        assertEquals(List.of("dyn-new"), draft.getDynOps().getDeletedIds());
    }

    @Test
    void assemble_missingCurrentStaticRowThrows() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("scoreRows", List.of(row("sc-gone", "g1", "i1", "NONE", "u1", Map.of("v001", "1"))));
        afterInput.put("sharedRows", List.of());
        afterInput.put("dynItems", List.of());

        PerfCalibrationSheetView current = currentView(List.of(), List.of(), List.of());
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID));
        assertTrue(err.getMessage().contains("无法恢复"));
    }

    @Test
    void assemble_rebuildWithoutTemplateTicketThrows() {
        Map<String, Object> afterInput = new LinkedHashMap<>();
        afterInput.put("dynItems", List.of(dynRow("dyn-old", "g1", "i8", Map.of(), 1)));
        afterInput.put("scoreRows", List.of(
                row("sc-hist", "g1", "i8", "dyn-old", "u9", Map.of("v001", "1"))));
        afterInput.put("sharedRows", List.of());

        //当前没有 u9 单元的模板票
        PerfCalibrationSheetView current = currentView(
                List.of(currentScore("tpl-x", "g1", "i8", "u1", "NONE", "et")), List.of(), List.of());
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> PerfAppealRestoreAssembler.assemble(afterInput, current, SHEET_ID));
        assertTrue(err.getMessage().contains("模板票"));
    }

    @Test
    void assemble_nullSnapshotThrowsAndEmptyCollectionsAreLegal() {
        PerfCalibrationSheetView current = currentView(List.of(), List.of(), List.of());
        assertThrows(RuntimeException.class,
                () -> PerfAppealRestoreAssembler.assemble(null, current, SHEET_ID));

        PerfAppealDraftRequest empty = PerfAppealRestoreAssembler.assemble(
                Map.of("scoreRows", List.of(), "sharedRows", List.of(), "dynItems", List.of()),
                current, SHEET_ID);
        assertTrue(empty.getScoreChanges().isEmpty());
        assertTrue(empty.getDynOps().getDeletedIds().isEmpty());
        assertTrue(empty.getDynOps().getAdded().isEmpty());
    }

    @Test
    void assemble_legacyBaselineSnapshotMissingRowKeysThrowsWithGuidance() {
        //旧形状（修复前的收口基线 v1）只有引擎输入键，放行会静默生成全删动态行的草稿，必须显式拒绝
        PerfCalibrationSheetView current = currentView(List.of(), List.of(), List.of());
        RuntimeException err = assertThrows(RuntimeException.class,
                () -> PerfAppealRestoreAssembler.assemble(
                        Map.of("votes", List.of(), "sharedVotes", List.of()), current, SHEET_ID));
        assertTrue(err.getMessage().contains("收口基线"));
        assertTrue(err.getMessage().contains("v2"));
    }
}
