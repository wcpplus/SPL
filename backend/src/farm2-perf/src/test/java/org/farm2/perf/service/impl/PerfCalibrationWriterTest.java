package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreMapper;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfCalibrationWriterTest {

    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfSharedScoreMapper sharedScoreMapper;
    @Mock PerfDynitemMapper dynitemMapper;
    @Mock PerfAttachmentService attachmentService;

    private PerfCalibrationWriter writer;
    private Scheme scheme;
    private Set<String> fileKeys;

    @BeforeEach
    void setUp() {
        writer = new PerfCalibrationWriter(scoreMapper, sharedScoreMapper, dynitemMapper, attachmentService);
        scheme = new Scheme();
        fileKeys = Set.of("file");
        when(attachmentService.collectFileValueKeys(scheme)).thenReturn(fileKeys);
        lenient().when(dynitemMapper.insertCalibrationRow(any())).thenReturn(1);
        lenient().when(scoreMapper.insertCalibrationRow(any())).thenReturn(1);
        lenient().when(sharedScoreMapper.insertRow(any())).thenReturn(1);
        lenient().when(dynitemMapper.updateCalibrationRow(any(), anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(scoreMapper.updateCalibrationValues(any(), anyString(), anyString(), anyString(), any())).thenReturn(1);
        lenient().when(sharedScoreMapper.updateCalibrationValues(any(), anyString(), anyString(), anyString(), any())).thenReturn(1);
        lenient().when(scoreMapper.deleteCalibrationById(anyString(), anyString())).thenReturn(1);
        lenient().when(sharedScoreMapper.deleteCalibrationById(anyString(), anyString())).thenReturn(1);
        lenient().when(dynitemMapper.deleteCalibrationById(anyString(), anyString())).thenReturn(1);
    }

    @Test
    void write_mapsEveryTempDynReferenceToRealIdAndInsertsAlreadyFrozenRows() {
        PerfDynitem addedDyn = dyn("temp-dyn", "d1");
        addedDyn.setRaterkey("NONE");
        addedDyn.setRowstate("2");
        PerfScore addedScore = score("new-score", "temp-dyn", "old-score");
        addedScore.setSubmitted("1");
        addedScore.setFrozen("1");
        addedScore.setFreezetime("20261122010101");
        PerfSharedScore addedShared = shared("new-shared", "temp-dyn", "old-shared");
        addedShared.setFrozen("1");
        addedShared.setFreezetime("20261122010101");
        PerfCalibrationDraft draft = draft();
        draft.setScheme(scheme);
        draft.getAfterDynitems().add(addedDyn);
        draft.getAfterScores().add(addedScore);
        draft.getAfterShared().add(addedShared);

        Map<String, String> realIds = writer.write(draft);

        assertEquals(1, realIds.size());
        String realDynId = realIds.get("temp-dyn");
        assertNotNull(realDynId);
        assertNotEquals("temp-dyn", realDynId);
        assertEquals(realDynId, addedDyn.getId());
        assertEquals(realDynId, addedScore.getDynid());
        assertEquals(realDynId, addedShared.getDynid());

        ArgumentCaptor<PerfDynitem> dynCaptor = ArgumentCaptor.forClass(PerfDynitem.class);
        verify(dynitemMapper).insertCalibrationRow(dynCaptor.capture());
        assertEquals(realDynId, dynCaptor.getValue().getId());
        assertEquals("NONE", dynCaptor.getValue().getRaterkey());
        assertEquals("2", dynCaptor.getValue().getRowstate());

        ArgumentCaptor<PerfScore> scoreCaptor = ArgumentCaptor.forClass(PerfScore.class);
        verify(scoreMapper).insertCalibrationRow(scoreCaptor.capture());
        assertEquals("1", scoreCaptor.getValue().getSubmitted());
        assertEquals("1", scoreCaptor.getValue().getFrozen());
        assertNotNull(scoreCaptor.getValue().getFreezetime());
        assertEquals(realDynId, scoreCaptor.getValue().getDynid());

        ArgumentCaptor<PerfSharedScore> sharedCaptor = ArgumentCaptor.forClass(PerfSharedScore.class);
        verify(sharedScoreMapper).insertRow(sharedCaptor.capture());
        assertEquals("1", sharedCaptor.getValue().getFrozen());
        assertNotNull(sharedCaptor.getValue().getFreezetime());
        assertEquals(realDynId, sharedCaptor.getValue().getDynid());

        verify(attachmentService).rebalanceScoreRow(isNull(), eq(addedScore), eq(fileKeys));
        verify(attachmentService).rebalanceSharedRow(isNull(), eq(addedShared), eq(fileKeys));
    }

    @Test
    void write_restoreDynIdKeepsOriginalIdInsteadOfAllocatingNewOne() {
        //申诉恢复：DynAdd 带 restoreDynId 时，办结落库保持历史真实 DYNID（详设 §7 第 7 条）
        PerfCalibrationRequest request = request();
        PerfCalibrationRequest.DynAdd add = new PerfCalibrationRequest.DynAdd();
        add.setRowKey("restore-dyn-old");
        add.setGroupId("g1");
        add.setIndkey("ind1");
        add.setRestoreDynId("dyn-old");
        request.getDynOps().setAdded(List.of(add));

        PerfDynitem restoredDyn = dyn("dyn-old", "d1");
        PerfScore restoredScore = score("new-score", "dyn-old", "hist");
        restoredScore.setSubmitted("1");
        restoredScore.setFrozen("1");
        restoredScore.setFreezetime("20261122010101");
        PerfCalibrationDraft draft = draft();
        draft.setScheme(scheme);
        draft.setRequest(request);
        draft.getAfterDynitems().add(restoredDyn);
        draft.getAfterScores().add(restoredScore);

        Map<String, String> realIds = writer.write(draft);

        assertTrue(realIds.isEmpty(), "恢复行不分配新 ID，realIds 必须为空");
        ArgumentCaptor<PerfDynitem> dynCaptor = ArgumentCaptor.forClass(PerfDynitem.class);
        verify(dynitemMapper).insertCalibrationRow(dynCaptor.capture());
        assertEquals("dyn-old", dynCaptor.getValue().getId());
        ArgumentCaptor<PerfScore> scoreCaptor = ArgumentCaptor.forClass(PerfScore.class);
        verify(scoreMapper).insertCalibrationRow(scoreCaptor.capture());
        assertEquals("dyn-old", scoreCaptor.getValue().getDynid(), "关联票引用原 DYNID 不被改写");
    }

    @Test
    void write_updatesOnlyRequestedFrozenRowsWithOriginalEtimeAndRebalancesAttachmentDifferences() {
        PerfScore beforeScore = score("score-1", "d1", "before");
        PerfScore afterScore = score("score-1", "d1", "after");
        PerfSharedScore beforeShared = shared("shared-1", "d1", "before");
        PerfSharedScore afterShared = shared("shared-1", "d1", "after");
        PerfDynitem beforeDyn = dyn("d1", "d1");
        PerfDynitem afterDyn = dyn("d1", "d1");
        afterDyn.setSortcode(99);
        afterDyn.setValuesjson("{\"label\":\"after-dyn\"}");
        PerfScore untouched = score("score-untouched", "d2", "same");

        PerfCalibrationRequest request = request();
        request.getScoreChanges().add(change("score-1"));
        request.getSharedChanges().add(change("shared-1"));
        PerfCalibrationRequest.DynUpdate dynUpdate = new PerfCalibrationRequest.DynUpdate();
        dynUpdate.setDynId("d1");
        request.getDynOps().setUpdated(List.of(dynUpdate));

        PerfCalibrationDraft draft = draft();
        draft.setScheme(scheme);
        draft.setRequest(request);
        draft.getBeforeScores().addAll(List.of(beforeScore, untouched));
        draft.getAfterScores().addAll(List.of(afterScore, untouched));
        draft.getBeforeShared().add(beforeShared);
        draft.getAfterShared().add(afterShared);
        draft.getBeforeDynitems().add(beforeDyn);
        draft.getAfterDynitems().add(afterDyn);

        Map<String, String> realIds = writer.write(draft);

        assertTrue(realIds.isEmpty());
        verify(scoreMapper).updateCalibrationValues(eq(afterScore), eq("etime-score-1"),
                anyString(), eq("NONE"), isNull());
        verify(sharedScoreMapper).updateCalibrationValues(eq(afterShared), eq("etime-shared-1"),
                anyString(), eq("NONE"), isNull());
        verify(dynitemMapper).updateCalibrationRow(eq(afterDyn), eq("etime-d1"), anyString(), eq("NONE"));
        verify(scoreMapper, org.mockito.Mockito.never()).updateCalibrationValues(
                eq(untouched), anyString(), anyString(), anyString(), any());
        verify(attachmentService).rebalanceScoreRow(beforeScore, afterScore, fileKeys);
        verify(attachmentService).rebalanceSharedRow(beforeShared, afterShared, fileKeys);
        verify(scoreMapper, org.mockito.Mockito.never()).insertCalibrationRow(any());
        verify(sharedScoreMapper, org.mockito.Mockito.never()).insertRow(any());
        verify(dynitemMapper, org.mockito.Mockito.never()).insertCalibrationRow(any());
    }

    @Test
    void write_cancelsAttachmentsAndDeletesChildrenBeforeDynamicRow() {
        PerfScore score = score("score-delete", "d-delete", "old");
        PerfSharedScore shared = shared("shared-delete", "d-delete", "old");
        PerfDynitem dyn = dyn("d-delete", "d-delete");
        PerfCalibrationDraft draft = draft();
        draft.setScheme(scheme);
        draft.getBeforeScores().add(score);
        draft.getBeforeShared().add(shared);
        draft.getBeforeDynitems().add(dyn);

        writer.write(draft);

        InOrder order = inOrder(attachmentService, scoreMapper, sharedScoreMapper, dynitemMapper);
        order.verify(attachmentService).cancelByRows(List.of(score), fileKeys);
        order.verify(scoreMapper).deleteCalibrationById("score-delete", "s1");
        order.verify(attachmentService).cancelSharedRowAll("shared-delete");
        order.verify(sharedScoreMapper).deleteCalibrationById("shared-delete", "s1");
        order.verify(dynitemMapper).deleteCalibrationById("d-delete", "s1");
        verify(attachmentService, org.mockito.Mockito.never()).rebalanceScoreRow(any(), any(), anySet());
        verify(attachmentService, org.mockito.Mockito.never()).rebalanceSharedRow(any(), any(), anySet());
    }

    private static PerfCalibrationDraft draft() {
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        PerfSheet sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setObjkey("user001");
        draft.setSheet(sheet);
        draft.setRequest(request());
        return draft;
    }

    private static PerfCalibrationRequest request() {
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        return request;
    }

    private static PerfCalibrationRequest.ValueChange change(String id) {
        PerfCalibrationRequest.ValueChange change = new PerfCalibrationRequest.ValueChange();
        change.setId(id);
        return change;
    }

    private static PerfScore score(String id, String dynid, String value) {
        PerfScore row = new PerfScore();
        row.setId(id);
        row.setSheetid("s1");
        row.setDynid(dynid);
        row.setEtime("etime-" + id);
        row.setValuesjson("{\"score\":\"" + value + "\"}");
        return row;
    }

    private static PerfSharedScore shared(String id, String dynid, String value) {
        PerfSharedScore row = new PerfSharedScore();
        row.setId(id);
        row.setSheetid("s1");
        row.setDynid(dynid);
        row.setEtime("etime-" + id);
        row.setValuesjson("{\"score\":\"" + value + "\"}");
        return row;
    }

    private static PerfDynitem dyn(String id, String ignored) {
        PerfDynitem row = new PerfDynitem();
        row.setId(id);
        row.setSheetid("s1");
        row.setGroupid("g1");
        row.setIndkey("ind1");
        row.setSortcode(1);
        row.setEtime("etime-" + id);
        row.setValuesjson("{\"label\":\"before-dyn\"}");
        row.setRaterkey("NONE");
        row.setRowstate("2");
        return row;
    }
}
