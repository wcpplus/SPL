package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-1 PerfDraftWriter 单测（代码审查 S4 补网）。
 * 全 Mockito 锁写路径分支：全量覆盖删除、三验、引用硬拦、正式行保护、属主隔离。
 */
@ExtendWith(MockitoExtension.class)
class PerfDraftWriterTest {

    private static final String RATER = "user001";
    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String GROUP = "g1";
    private static final String UNIT = "u1";

    @Mock private PerfScoreMapper scoreMapper;
    @Mock private PerfDynitemMapper dynitemMapper;
    @Mock private PerfAttachmentService attachmentService;

    private PerfDraftWriter writer;

    @BeforeEach
    void setUp() {
        writer = new PerfDraftWriter(scoreMapper, dynitemMapper, attachmentService);
        //默认无附件型值槽：附件平衡整体短路（mock 不打桩默认返 null 会 NPE，显式给空集）；
        //lenient：附件专项用例会覆盖为非空集，严格模式下避免默认桩被判多余
        org.mockito.Mockito.lenient().when(attachmentService.collectFileValueKeys(any()))
                .thenReturn(Set.of());
    }

    @Test
    void write_nullItems_clearsDraftWithoutUpsert() {
        PerfEtask etask = etask();
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(null);
        dto.setDynRows(List.of());

        writer.write(etask, scheme(false), dto, null);

        verify(scoreMapper).deleteDraftByTask(SHEET, UNIT, RATER);
        verify(scoreMapper, never()).upsertDraftRow(any());
    }

    @Test
    void write_unknownGitem_rejected() {
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of(item("gi-unknown", "indX", "NONE", Map.of())));
        assertThrows(RuntimeException.class, () -> writer.write(etask(), scheme(false), dto, null));
        verify(scoreMapper, never()).upsertDraftRow(any());
    }

    @Test
    void write_crossGroupGitem_rejected() {
        //gi2 属于 g2，任务在 g1
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of(item("gi2", "ind2", "NONE", Map.of())));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), scheme(false), dto, null));
        assertTrue(ex.getMessage().contains("不属于本任务所在评价组"));
    }

    @Test
    void write_illegalDynId_rejected() {
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        DraftSaveDto dto = new DraftSaveDto();
        //gi1 是动态指标，但 dynId=幽灵 ID 不在可见白名单
        dto.setItems(List.of(item("gi1", "ind1", "ghost-id", Map.of())));
        assertThrows(RuntimeException.class, () -> writer.write(etask(), scheme(true), dto, null));
    }

    @Test
    void write_dynitemReferencedByOtherUnits_deleteBlocked() {
        //库里本人旧行 d-old，入参不含它→进入删除集合；他单元已交引用→硬拦
        PerfDynitem oldRow = dyn("d-old", "1", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(oldRow));
        when(scoreMapper.countDynIdRefFromOtherUnits(SHEET, "d-old", UNIT)).thenReturn(2);

        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of());//空，触发删除 d-old

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), scheme(true), dto, null));
        assertTrue(ex.getMessage().contains("已被其他单元评分引用"));
        verify(dynitemMapper, never()).deleteByIds(anyList(), anyString());
    }

    @Test
    void write_ownerFormalDynitem_updatedAndDowngradedToDraft() {
        //组级共享行：本人正式行（他单元已交翻转）在本单元待评任务的草稿口可改，
        //走 updateFormalRowToDraft 更新内容并降回 ROWSTATE=1（D-29 删除硬拦仍在，本行不删）
        PerfDynitem formal = dyn("d-formal", "2", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(formal));
        when(dynitemMapper.updateFormalRowToDraft(any())).thenReturn(1);

        DraftSaveDto.DynRowInput rowInput = new DraftSaveDto.DynRowInput();
        rowInput.setId("d-formal");
        rowInput.setIndkey("ind1");
        rowInput.setValuesjson("{\"x\":1}");
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of(rowInput));

        writer.write(etask(), scheme(true), dto, null);

        //走正式行降草稿通道，不走草稿更新；降草稿 SQL 返回 1 视为成功
        verify(dynitemMapper).updateFormalRowToDraft(any());
        verify(dynitemMapper, never()).updateRow(any());
        verify(dynitemMapper, never()).deleteByIds(anyList(), anyString());
    }

    @Test
    void write_ownerDraftDynitem_updatedViaDraftChannel() {
        //对照：本人草稿行仍走原 updateRow，不触达正式行通道
        PerfDynitem draft = dyn("d-draft", "1", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(draft));

        DraftSaveDto.DynRowInput rowInput = new DraftSaveDto.DynRowInput();
        rowInput.setId("d-draft");
        rowInput.setIndkey("ind1");
        rowInput.setValuesjson("{\"x\":2}");
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of(rowInput));

        writer.write(etask(), scheme(true), dto, null);

        verify(dynitemMapper).updateRow(any());
        verify(dynitemMapper, never()).updateFormalRowToDraft(any());
    }

    @Test
    void write_otherOwnerDynitem_isolatedFromDeleteAndUpdate() {
        //他人草稿行：本人全量覆盖不应触碰（不属本人，不进删除集）
        PerfDynitem otherDraft = dyn("d-other", "1", "rater-other");
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(otherDraft));

        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of());//本人无行，他人草稿不应被删

        writer.write(etask(), scheme(true), dto, null);

        //deleteByIds 不应收到 d-other（属主隔离）；无本人删除时不调用
        verify(dynitemMapper, never()).deleteByIds(anyList(), anyString());
    }

    @Test
    void write_normalFlow_insertsNewAndUpdatesOwnDraft() {
        PerfDynitem ownDraft = dyn("d-own", "1", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(ownDraft));

        //静态票行 + 动态票行（dynId 用可见白名单内的 d-own）
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of(
                item("gi1", "ind1", "NONE", java.util.Map.of("score", 80)),
                item("gi1", "ind1", "d-own", java.util.Map.of("score", 70))));
        DraftSaveDto.DynRowInput updateInput = new DraftSaveDto.DynRowInput();
        updateInput.setId("d-own");
        updateInput.setIndkey("ind1");
        updateInput.setValuesjson("{\"k\":\"v\"}");
        updateInput.setSortcode(2);
        DraftSaveDto.DynRowInput newInput = new DraftSaveDto.DynRowInput();
        newInput.setRowKey("rk-new");
        newInput.setIndkey("ind1");
        newInput.setValuesjson("{\"k\":\"v2\"}");
        dto.setDynRows(List.of(updateInput, newInput));

        writer.write(etask(), scheme(true), dto, null);

        //两条 score upsert，indkey 强制取快照值
        ArgumentCaptor<PerfScore> scoreCap = ArgumentCaptor.forClass(PerfScore.class);
        verify(scoreMapper, org.mockito.Mockito.times(2)).upsertDraftRow(scoreCap.capture());
        assertEquals("ind1", scoreCap.getAllValues().get(0).getIndkey());
        assertEquals(GROUP, scoreCap.getAllValues().get(0).getGroupid());
        //一更新一新增动态行；新增行断言草稿态+属主（S1 正向守护）
        ArgumentCaptor<PerfDynitem> dynCap = ArgumentCaptor.forClass(PerfDynitem.class);
        verify(dynitemMapper).insertDraftRow(dynCap.capture());
        assertEquals("1", dynCap.getValue().getRowstate());
        assertEquals(RATER, dynCap.getValue().getRaterkey());
        assertEquals("ind1", dynCap.getValue().getIndkey());
        verify(dynitemMapper).updateRow(any());
    }

    @Test
    void write_dynIdFromOtherIndkey_rejected() {
        //d-other 属于 ind3 作用域，挂到 ind1 票行必须被按 indkey 白名单拦下（二轮中1）
        PerfDynitem otherScopeRow = dyn("d-other", "2", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(inv -> "ind3".equals(inv.getArgument(3)) ? List.of(otherScopeRow) : List.of());

        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of(item("gi1", "ind1", "d-other", java.util.Map.of("score", 70))));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), twoDynamicScheme(), dto, null));
        assertTrue(ex.getMessage().contains("不属于指标"));
        verify(scoreMapper, never()).upsertDraftRow(any());
    }

    @Test
    void write_deleteOwnDraft_passesExactIdsAndOwnerToMapper() {
        //本人旧草稿 d-old 不在入参→删除；断言 deleteByIds 收到精确 id 与属主（S1 正向守护）
        PerfDynitem oldRow = dyn("d-old", "1", RATER);
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of(oldRow));
        when(scoreMapper.countDynIdRefFromOtherUnits(SHEET, "d-old", UNIT)).thenReturn(0);

        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of());
        writer.write(etask(), scheme(true), dto, null);

        verify(dynitemMapper).deleteByIds(List.of("d-old"), RATER);
    }

    @Test
    void write_unknownDynRowIndkey_rejected() {
        DraftSaveDto.DynRowInput bad = new DraftSaveDto.DynRowInput();
        bad.setIndkey("ind-not-exist");
        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(List.of());
        dto.setDynRows(List.of(bad));
        assertThrows(RuntimeException.class, () -> writer.write(etask(), scheme(true), dto, null));
        verify(dynitemMapper, never()).insertDraftRow(any());
    }

    /*--------------------------------- rowKey 一次提交含新行（F3-2b） ---------------------------------*/

    @Test
    void write_newDynRowWithRowKey_scoreResolvesToGeneratedId() {
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        //新动态行：dynRows 注册（id 空+rowKey），票值行 dynId 空+同 rowKey
        DraftSaveDto.DynRowInput newRow = new DraftSaveDto.DynRowInput();
        newRow.setRowKey("rk-1");
        newRow.setIndkey("ind1");
        newRow.setValuesjson("{\"score\":70}");
        newRow.setSortcode(1);
        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of(newRow));
        dto.setItems(List.of(itemWithRowKey("gi1", "ind1", null, "rk-1", Map.of("score", 70))));

        writer.write(etask(), scheme(true), dto, null);

        //注册表新建一行，捕获其生成 ID
        ArgumentCaptor<PerfDynitem> dynCap = ArgumentCaptor.forClass(PerfDynitem.class);
        verify(dynitemMapper).insertDraftRow(dynCap.capture());
        String generatedId = dynCap.getValue().getId();
        //票值行挂的 dynId 必须等于同事务生成的真实 ID
        ArgumentCaptor<PerfScore> scoreCap = ArgumentCaptor.forClass(PerfScore.class);
        verify(scoreMapper).upsertDraftRow(scoreCap.capture());
        assertEquals(generatedId, scoreCap.getValue().getDynid());
        assertEquals("ind1", scoreCap.getValue().getIndkey());
    }

    @Test
    void write_orphanRowKey_rejected() {
        when(dynitemMapper.listByScopeForUpdate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
        //票值行引用未在 dynRows 注册的 rowKey
        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of());
        dto.setItems(List.of(itemWithRowKey("gi1", "ind1", null, "rk-ghost", Map.of("score", 70))));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), scheme(true), dto, null));
        assertTrue(ex.getMessage().contains("动态行未注册"));
        verify(scoreMapper, never()).upsertDraftRow(any());
    }

    @Test
    void write_duplicateRowKey_rejected() {
        DraftSaveDto.DynRowInput a = newDynRow("rk-dup", "ind1");
        DraftSaveDto.DynRowInput b = newDynRow("rk-dup", "ind1");
        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of(a, b));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), scheme(true), dto, null));
        assertTrue(ex.getMessage().contains("rowKey 重复"));
        verify(dynitemMapper, never()).insertDraftRow(any());
    }

    @Test
    void write_newDynRowWithoutRowKey_rejected() {
        DraftSaveDto.DynRowInput noKey = new DraftSaveDto.DynRowInput();
        noKey.setIndkey("ind1");
        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of(noKey));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> writer.write(etask(), scheme(true), dto, null));
        assertTrue(ex.getMessage().contains("缺少行标识 rowKey"));
        verify(dynitemMapper, never()).insertDraftRow(any());
    }

    /*--------------------------------- F3-3 附件平衡 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void write_withFileValueKeys_cancelsOldDraftsThenSubmitsNewRows() {
        //附件型值槽 fk1：删旧草稿前先注销旧行归属，新行 upsert 后按新行 ID 注册
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("fk1"));
        PerfScore oldRow = new PerfScore();
        oldRow.setId("old-1");
        oldRow.setValuesjson("{\"fk1\":[\"fa\",\"fb\"]}");
        when(scoreMapper.listDraftByTask(SHEET, UNIT, RATER)).thenReturn(List.of(oldRow));

        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of());
        dto.setItems(List.of(item("gi1", "ind1", "NONE", Map.of("fk1", List.of("fc")))));

        writer.write(etask(), scheme(false), dto, null);

        verify(scoreMapper).listDraftByTask(SHEET, UNIT, RATER);
        verify(attachmentService).cancelByRows(eq(List.of(oldRow)), eq(Set.of("fk1")));
        ArgumentCaptor<List<PerfScore>> writtenCap = ArgumentCaptor.forClass(List.class);
        verify(attachmentService).submitByRows(writtenCap.capture(), eq(Set.of("fk1")));
        assertEquals(1, writtenCap.getValue().size());
        assertTrue(writtenCap.getValue().get(0).getValuesjson().contains("fc"));
        //原删除流程不跳过
        verify(scoreMapper).deleteDraftByTask(SHEET, UNIT, RATER);
    }

    @Test
    void write_noFileValueKeys_skipsAttachmentBalanceQueries() {
        //无附件指标：不查旧草稿、不注销；submit 调用由服务内部空集短路
        DraftSaveDto dto = new DraftSaveDto();
        dto.setDynRows(List.of());
        dto.setItems(List.of(item("gi1", "ind1", "NONE", Map.of("score", 80))));

        writer.write(etask(), scheme(false), dto, null);

        verify(scoreMapper, never()).listDraftByTask(anyString(), anyString(), anyString());
        verify(attachmentService, never()).cancelByRows(anyList(), any());
    }

    @Test
    void write_nullItems_stillCancelsOldDraftsAndSubmitsNothing() {
        //全量清空（items=null）：旧行附件仍须注销；无新票行则注册动作不触发（return 在 submit 之前）
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("fk1"));
        PerfScore oldRow = new PerfScore();
        oldRow.setId("old-2");
        oldRow.setValuesjson("{\"fk1\":[\"fa\"]}");
        when(scoreMapper.listDraftByTask(SHEET, UNIT, RATER)).thenReturn(List.of(oldRow));

        DraftSaveDto dto = new DraftSaveDto();
        dto.setItems(null);
        dto.setDynRows(List.of());

        writer.write(etask(), scheme(false), dto, null);

        verify(attachmentService).cancelByRows(eq(List.of(oldRow)), eq(Set.of("fk1")));
        verify(attachmentService, never()).submitByRows(anyList(), any());
        verify(scoreMapper, never()).upsertDraftRow(any());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private PerfEtask etask() {
        PerfEtask e = new PerfEtask();
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(RATER);
        e.setTstate("1");
        return e;
    }

    private DraftSaveDto.ItemInput item(String gitemId, String indkey, String dynId,
                                        java.util.Map<String, Object> values) {
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId(dynId);
        row.setValues(values);
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId(gitemId);
        item.setIndkey(indkey);
        item.setRows(List.of(row));
        return item;
    }

    /** 带 rowKey 的票行（dynId 空=同请求新建动态行） */
    private DraftSaveDto.ItemInput itemWithRowKey(String gitemId, String indkey, String dynId,
                                                  String rowKey, Map<String, Object> values) {
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId(dynId);
        row.setRowKey(rowKey);
        row.setValues(values);
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId(gitemId);
        item.setIndkey(indkey);
        item.setRows(List.of(row));
        return item;
    }

    /** 新建动态行注册输入（id 空，带 rowKey） */
    private DraftSaveDto.DynRowInput newDynRow(String rowKey, String indkey) {
        DraftSaveDto.DynRowInput d = new DraftSaveDto.DynRowInput();
        d.setRowKey(rowKey);
        d.setIndkey(indkey);
        d.setValuesjson("{}");
        return d;
    }

    private PerfDynitem dyn(String id, String rowstate, String raterKey) {
        PerfDynitem d = new PerfDynitem();
        d.setId(id);
        d.setCycleid(CYCLE);
        d.setSheetid(SHEET);
        d.setGroupid(GROUP);
        d.setIndkey("ind1");
        d.setRowstate(rowstate);
        d.setRaterkey(raterKey);
        d.setSortcode(1);
        return d;
    }

    /** dynamic=true 时 gi1 为动态加行指标；另含跨组 gi2 */
    private Scheme scheme(boolean dynamic) {
        Scheme scheme = new Scheme();
        Scheme.Group g1 = new Scheme.Group();
        g1.setId(GROUP);
        Scheme.Group g2 = new Scheme.Group();
        g2.setId("g2");
        scheme.setGroups(List.of(g1, g2));

        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId("gi1");
        gi1.setGroupId(GROUP);
        gi1.setIndkey("ind1");
        gi1.setDynamicadd(dynamic ? "1" : "0");
        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setGroupId("g2");
        gi2.setIndkey("ind2");
        gi2.setDynamicadd("0");
        scheme.setGitems(List.of(gi1, gi2));

        Scheme.Unit unit = new Scheme.Unit();
        unit.setId(UNIT);
        unit.setGroupId(GROUP);
        scheme.setUnits(List.of(unit));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /** 同组两个动态指标 ind1/ind3，用于跨 indkey 白名单测试（二轮中1） */
    private Scheme twoDynamicScheme() {
        Scheme scheme = scheme(true);
        //scheme() 内是 List.of 不可变集合，重建可变列表
        scheme.setGitems(new java.util.ArrayList<>(scheme.getGitems()));
        Scheme.Gitem gi3 = new Scheme.Gitem();
        gi3.setId("gi3");
        gi3.setGroupId(GROUP);
        gi3.setIndkey("ind3");
        gi3.setDynamicadd("1");
        scheme.getGitems().add(gi3);
        return scheme;
    }
}
