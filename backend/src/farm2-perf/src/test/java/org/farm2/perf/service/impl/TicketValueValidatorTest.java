package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-1 人工票录入值校验单测（宇宙/越界/选项/必填）；F3-3 增附件型（7）四查与空数组必填判定。
 */
class TicketValueValidatorTest {

    private final PerfAttachmentService attachmentService = org.mockito.Mockito.mock(PerfAttachmentService.class);
    private final PerfIvalueDao ivalueDao = org.mockito.Mockito.mock(PerfIvalueDao.class);
    private final TicketValueValidator validator = new TicketValueValidator(attachmentService, ivalueDao);

    @Test
    void valueOutsideUniverse_rejected() {
        Scheme scheme = scheme(false);
        //单元 u1 对 gi1 只允许 score；level 是已定义字段但不在宇宙，命中"不在可评范围"
        Map<String, Map<String, Set<String>>> universe = Map.of(
                "u1", Map.of("gi1", Set.of("score")));
        DraftSaveDto.ItemInput item = item("gi1", "ind1", "level", "A");
        List<String> errors = validator.validateDraft(scheme, universe, "u1", List.of(item));
        assertTrue(errors.get(0).contains("不在本单元可评范围"));
    }

    @Test
    void emptyUniverseMeansReadOnly_anyValueRejected() {
        Scheme scheme = scheme(false);
        Map<String, Map<String, Set<String>>> universe = Map.of(
                "u1", Map.of("gi1", Set.of()));
        DraftSaveDto.ItemInput item = item("gi1", "ind1", "score", new BigDecimal("90"));
        List<String> errors = validator.validateDraft(scheme, universe, "u1", List.of(item));
        assertEquals(1, errors.size());
    }

    @Test
    void numericOutOfRange_rejected() {
        Scheme scheme = scheme(false);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        DraftSaveDto.ItemInput tooHigh = item("gi1", "ind1", "score", new BigDecimal("120"));
        List<String> errors = validator.validateDraft(scheme, universe, "u1", List.of(tooHigh));
        assertTrue(errors.stream().anyMatch(e -> e.contains("超过上限")));
    }

    @Test
    void illegalOption_rejected() {
        Scheme scheme = scheme(false);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        DraftSaveDto.ItemInput bad = item("gi1", "ind1", "level", "X");
        List<String> errors = validator.validateDraft(scheme, universe, "u1", List.of(bad));
        assertTrue(errors.stream().anyMatch(e -> e.contains("选项值非法")));
    }

    @Test
    void assistValueSkipsRangeCheck() {
        Scheme scheme = scheme(true);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        //佐证值即使越界也不做范围硬校
        DraftSaveDto.ItemInput proofOnly = item("gi1", "ind1", "proof", new BigDecimal("9999"));
        assertTrue(validator.validateDraft(scheme, universe, "u1", List.of(proofOnly)).isEmpty());
    }

    @Test
    void assistFieldNotTreatedAsRequired() {
        Scheme scheme = scheme(true);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        //同时给必填 score 与佐证 proof：必填满足，佐证不产生额外缺失项
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId("NONE");
        row.setValues(Map.of("score", new BigDecimal("80"), "proof", new BigDecimal("9999")));
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId("gi1");
        item.setIndkey("ind1");
        item.setRows(List.of(row));
        List<String> errors = validator.validateRequired(scheme, universe, "u1", List.of(item));
        //只有 score 是必填且已给，不应出现 proof 缺失
        assertTrue(errors.stream().noneMatch(e -> e.contains("佐证")));
    }

    @Test
    void requiredMissingReported() {
        Scheme scheme = scheme(false);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        //空 values：score 必填缺失
        DraftSaveDto.ItemInput item = item("gi1", "ind1", "other", null);
        List<String> errors = validator.validateRequired(scheme, universe, "u1", List.of(item));
        assertTrue(errors.stream().anyMatch(e -> e.contains("必填字段缺失")));
    }

    @Test
    void validDraft_noErrors() {
        Scheme scheme = scheme(false);
        Map<String, Map<String, Set<String>>> universe = Map.of();
        DraftSaveDto.ItemInput item = item("gi1", "ind1", "score", new BigDecimal("88"));
        assertTrue(validator.validateDraft(scheme, universe, "u1", List.of(item)).isEmpty());
    }

    @Test
    void explicitNullUniverseEntryMeansFullyWritable_noNpe() {
        Scheme scheme = scheme(false);
        //共填适配器对"整组全可评"的组会塞入显式 null 内层 Map（键在、值 null，Map.of 不允许 null 故用 HashMap）；
        //校验器必须把它与键缺失同视为全值可评，不得 NPE（真机回归：改共填值预览空指针 TicketValueValidator:66）
        Map<String, Map<String, Set<String>>> nullEntry = new HashMap<>();
        nullEntry.put("u1", null);
        Map<String, Map<String, Set<String>>> absentKey = new HashMap<>();
        //补齐 gi1 全部非佐证必填字段（score/level/proof），使必填口径也能走绿
        DraftSaveDto.ItemInput full = itemWithRows("gi1", "ind1",
                row("NONE", Map.of("score", new BigDecimal("88"), "level", "A", "proof", new BigDecimal("1"))));
        //显式 null 与键缺失同语义：两入口结果完全一致、均不抛异常且为空
        assertEquals(validator.validateDraft(scheme, absentKey, "u1", List.of(full)),
                validator.validateDraft(scheme, nullEntry, "u1", List.of(full)));
        assertEquals(validator.validateRequired(scheme, absentKey, "u1", List.of(full)),
                validator.validateRequired(scheme, nullEntry, "u1", List.of(full)));
        assertTrue(validator.validateDraft(scheme, nullEntry, "u1", List.of(full)).isEmpty());
        assertTrue(validator.validateRequired(scheme, nullEntry, "u1", List.of(full)).isEmpty());
    }

    /*--------------------------------- 提交覆盖性核对（M1/M5） ---------------------------------*/

    @Test
    void coverage_missingRatableGitem_reported() {
        Scheme scheme = coverageScheme();
        //universe 空：g1 内 gi1/gi2 全值可评、gi3 纯佐证免覆盖、g2 的 gi4 跨组不参与
        DraftSaveDto.ItemInput onlyGi1 = item("gi1", "ind1", "score", new BigDecimal("80"));
        List<String> errors = validator.validateCoverage(scheme, Map.of(), "u1", "g1", List.of(onlyGi1));
        assertTrue(errors.stream().anyMatch(e -> e.contains("ind2") && e.contains("未提交")));
        assertTrue(errors.stream().noneMatch(e -> e.contains("ind3")));
        assertTrue(errors.stream().noneMatch(e -> e.contains("ind4")));
    }

    @Test
    void coverage_emptyItems_directApiBypassBlocked() {
        Scheme scheme = coverageScheme();
        List<String> errors = validator.validateCoverage(scheme, Map.of(), "u1", "g1", List.of());
        //gi1/gi2 两个应评指标缺失（gi3 佐证/gi4 跨组不计）
        assertEquals(2, errors.size());
    }

    @Test
    void coverage_viewOnlyAndAssistOnlyGitems_exempt() {
        Scheme scheme = coverageScheme();
        //gi2 只看不填（空集）、gi3 纯佐证（universe 缺键=可评但无计分值），均无覆盖义务
        Map<String, Map<String, Set<String>>> universe = Map.of("u1", Map.of("gi2", Set.of()));
        DraftSaveDto.ItemInput onlyGi1 = item("gi1", "ind1", "score", new BigDecimal("80"));
        List<String> errors = validator.validateCoverage(scheme, universe, "u1", "g1", List.of(onlyGi1));
        assertTrue(errors.isEmpty());
    }

    @Test
    void coverage_allRatableGitemsPresent_noErrors() {
        Scheme scheme = coverageScheme();
        List<DraftSaveDto.ItemInput> items = List.of(
                item("gi1", "ind1", "score", new BigDecimal("80")),
                item("gi2", "ind2", "score", new BigDecimal("90")));
        assertTrue(validator.validateCoverage(scheme, Map.of(), "u1", "g1", items).isEmpty());
    }

    /*--------------------------------- 动态加行指标行级必填（M3c-5 真机缺陷修复） ---------------------------------*/

    @Test
    void required_dynamicRowMissingValue_rejectedWithRowNo() {
        Scheme scheme = dynamicScheme();
        //动态行存在但值为空：行级完整度拦截，文案带行号与字段名
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD", row("dyn1", Map.of()));
        List<String> errors = validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("第1行必填字段缺失"));
        assertTrue(errors.get(0).contains("分数"));
    }

    @Test
    void required_secondDynamicRowMissingValue_rejectedWithCorrectRowNo() {
        Scheme scheme = dynamicScheme();
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD",
                row("dyn1", Map.of("score", new BigDecimal("90"))),
                row("dyn2", Map.of()));
        List<String> errors = validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("第2行必填字段缺失"));
    }

    @Test
    void required_explicitRowNoOverridesInternalCounter() {
        //校准链路每个 item 只含单行、内部计数恒为 1：显式 rowNo（按 SORTCODE 预算的真实位次）必须生效
        Scheme scheme = dynamicScheme();
        DraftSaveDto.RowInput thirdRow = row("dyn3", Map.of());
        thirdRow.setRowNo(3);
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD", thirdRow);
        List<String> errors = validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("第3行必填字段缺失"));
    }

    @Test
    void required_allDynamicRowsComplete_noErrors() {
        Scheme scheme = dynamicScheme();
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD",
                row("dyn1", Map.of("score", new BigDecimal("90"))),
                row("dyn2", Map.of("score", new BigDecimal("80"))));
        assertTrue(validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item)).isEmpty());
    }

    @Test
    void required_zeroDynamicRows_notBlocked() {
        //空动态行不拦（指标项出现义务由 validateCoverage 兜底）
        Scheme scheme = dynamicScheme();
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD");
        assertTrue(validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item)).isEmpty());
    }

    @Test
    void required_newDynamicRowViaRowKey_missingValue_rejectedWithRowNo() {
        //一次提交含新建动态行（dynId 空、rowKey 关联）：与已存行同尺子做行级完整度校验
        Scheme scheme = dynamicScheme();
        DraftSaveDto.RowInput newRow = new DraftSaveDto.RowInput();
        newRow.setRowKey("rk-1");
        newRow.setValues(Map.of());
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD", newRow);
        List<String> errors = validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("第1行必填字段缺失"));
    }

    @Test
    void required_newDynamicRowViaRowKey_complete_noErrors() {
        Scheme scheme = dynamicScheme();
        DraftSaveDto.RowInput newRow = new DraftSaveDto.RowInput();
        newRow.setRowKey("rk-1");
        newRow.setValues(Map.of("score", new BigDecimal("85")));
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD", newRow);
        assertTrue(validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item)).isEmpty());
    }

    @Test
    void required_mixedSavedAndNewRows_rowNoContinuous() {
        //已存行（真实 dynId）+新建行（rowKey）混合：行号连续，新行缺值报第 2 行
        Scheme scheme = dynamicScheme();
        DraftSaveDto.ItemInput item = itemWithRows("dg1", "indD",
                row("dyn1", Map.of("score", new BigDecimal("90"))),
                rowWithKey(null, "rk-2", Map.of()));
        List<String> errors = validator.validateRequired(scheme, dynamicUniverse(), "u1", List.of(item));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("第2行必填字段缺失"));
    }

    @Test
    void required_staticGitemRegression_stillChecksStaticRowsOnly() {
        //静态指标：动态行带值不顶替静态必填，沿用旧文案（无行号）
        Scheme scheme = scheme(false);
        DraftSaveDto.ItemInput item = itemWithRows("gi1", "ind1",
                row("dynX", Map.of("score", new BigDecimal("90"))));
        List<String> errors = validator.validateRequired(scheme, Map.of(), "u1", List.of(item));
        assertTrue(errors.stream().anyMatch(e -> e.contains("必填字段缺失") && !e.contains("第")));
    }

    @Test
    void required_dynamicRowNarrowUniverse_outerNonAssistFieldsNotRequired() {
        // 校准场景：主管单元窄宇宙只评 score，工作内容等非佐证字段归前排单元。
        // 动态行本体按属主单元宇宙校验时，宇宙外字段既不产生必填义务、也不出现在缺失文案里
        Scheme scheme = dynamicScheme();
        Scheme.Gitem g = scheme.getGitems().get(0);
        g.setValues(new ArrayList<>(g.getValues()));
        Scheme.ValueDef content = new Scheme.ValueDef();
        content.setValuekey("content");
        content.setName("工作内容");
        content.setValuetype("1");
        content.setAssist(false);
        g.getValues().add(content);
        Map<String, Map<String, Set<String>>> narrow = Map.of("u1", Map.of("dg1", Set.of("score")));

        // 只填宇宙内 score：宇宙外的工作内容缺失不报错
        DraftSaveDto.ItemInput complete = itemWithRows("dg1", "indD",
                row("dyn1", Map.of("score", new BigDecimal("88"))));
        assertTrue(validator.validateRequired(scheme, narrow, "u1", List.of(complete)).isEmpty());

        // 一个字段都没填：只报宇宙内的“分数”，不报归前排单元的“工作内容”
        DraftSaveDto.ItemInput missingScore = itemWithRows("dg1", "indD", row("dyn1", Map.of()));
        List<String> errors = validator.validateRequired(scheme, narrow, "u1", List.of(missingScore));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("分数"));
        assertTrue(errors.stream().noneMatch(e -> e.contains("工作内容")));
    }

    /*--------------------------------- F3-3 附件型（7）校验 ---------------------------------*/

    @Test
    void file_nonArrayValue_rejected() {
        //附件值必须是 ID 数组：服务层 fail-closed 抛错，校验器收口为本指标字段文案
        doThrow(new RuntimeException("附件型指标的值必须是文件 ID 数组"))
                .when(attachmentService).validateFileValue(any(), any());
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", "not-a-list");
        List<String> errors = validator.validateDraft(fileScheme(), Map.of(), "u1", List.of(item));
        assertTrue(errors.stream().anyMatch(e -> e.contains("文件 ID 数组")));
    }

    @Test
    void file_emptyArray_passesDraftButFailsRequired() {
        //草稿口：空数组合法（草稿允许不完整）；提交口：附件必填，空数组视同缺失
        DraftSaveDto.ItemInput draftItem = item("fg1", "indF", "attach", List.of());
        assertTrue(validator.validateDraft(fileScheme(), Map.of(), "u1", List.of(draftItem)).isEmpty());
        List<String> errors = validator.validateRequired(fileScheme(), Map.of(), "u1", List.of(draftItem));
        assertTrue(errors.stream().anyMatch(e -> e.contains("必填字段缺失")));
    }

    @Test
    void file_filledArray_passesRequired() {
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", List.of("fid-1"));
        assertTrue(validator.validateRequired(fileScheme(), Map.of(), "u1", List.of(item)).isEmpty());
    }

    @Test
    void file_exnamesLoadedFromLiveTable_andPassedToService() {
        //附件白名单来自活表 perf_ivalue.EXNAMES（快照无此列），按 indid|valuekey 建 map 后下传服务校验
        PerfIvalue iv = new PerfIvalue();
        iv.setIndid("ind-f-1");
        iv.setValuekey("attach");
        iv.setExnames("pdf,doc");
        when(ivalueDao.findByIndids(List.of("ind-f-1"))).thenReturn(List.of(iv));
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", List.of("fid-1"));

        validator.validateDraft(fileScheme(), Map.of(), "u1", List.of(item));

        verify(attachmentService).validateFileValue(any(), eq("pdf,doc"));
    }

    @Test
    void resultStage_oldSnapshotWithoutFrozenAttachmentMetaRejectedWithoutLiveRead() {
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", List.of("fid-1"));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> validator.validateResultDraft(fileScheme(), Map.of(), "u1", List.of(item)));

        assertTrue(error.getMessage().contains("缺少冻结附件规则"));
        verify(ivalueDao, never()).findByIndids(anyList());
    }

    @Test
    void resultStage_frozenExnamesUsedWithoutLiveRead() {
        Scheme scheme = fileScheme();
        Scheme.ValueDef def = scheme.getGitems().get(0).getValues().get(0);
        def.setMetaFrozen(true);
        def.setExnames("pdf");
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", List.of("fid-1"));

        assertTrue(validator.validateResultDraft(scheme, Map.of(), "u1", List.of(item)).isEmpty());

        verify(attachmentService).validateFileValue(any(), eq("pdf"));
        verify(ivalueDao, never()).findByIndids(anyList());
    }

    @Test
    void resultStage_frozenOptionalValueSkipsRequired() {
        Scheme scheme = scheme(false);
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            for (Scheme.ValueDef def : gitem.getValues()) {
                def.setMetaFrozen(true);
                def.setIsrequired("0");
            }
        }
        DraftSaveDto.ItemInput item = item("gi1", "ind1", "score", null);

        assertTrue(validator.validateRequired(scheme, Map.of(), "u1", List.of(item)).isEmpty());
    }

    @Test
    void resultStage_frozenTextLengthEnforced() {
        Scheme scheme = fileScheme();
        Scheme.ValueDef def = scheme.getGitems().get(0).getValues().get(0);
        def.setValuetype("2");
        def.setMetaFrozen(true);
        def.setIsrequired("1");
        def.setValidlen(3);
        DraftSaveDto.ItemInput item = item("fg1", "indF", "attach", "abcd");

        List<String> errors = validator.validateResultDraft(scheme, Map.of(), "u1", List.of(item));

        assertTrue(errors.stream().anyMatch(e -> e.contains("超过长度上限3")));
    }

    @Test
    void file_noFileIndicator_zeroDaoCall() {
        //无附件指标时不查活表（零查询短路）
        validator.validateDraft(scheme(false), Map.of(), "u1",
                List.of(item("gi1", "ind1", "score", new BigDecimal("80"))));
        verify(ivalueDao, never()).findByIndids(anyList());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private DraftSaveDto.ItemInput item(String gitemId, String indkey, String vk, Object val) {
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId("NONE");
        row.setValues(val == null ? Map.of() : Map.of(vk, val));
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId(gitemId);
        item.setIndkey(indkey);
        item.setRows(List.of(row));
        return item;
    }

    private DraftSaveDto.RowInput row(String dynId, Map<String, Object> values) {
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId(dynId);
        row.setValues(values);
        return row;
    }

    private DraftSaveDto.RowInput rowWithKey(String dynId, String rowKey, Map<String, Object> values) {
        DraftSaveDto.RowInput row = row(dynId, values);
        row.setRowKey(rowKey);
        return row;
    }

    private DraftSaveDto.ItemInput itemWithRows(String gitemId, String indkey, DraftSaveDto.RowInput... rows) {
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId(gitemId);
        item.setIndkey(indkey);
        item.setRows(List.of(rows));
        return item;
    }

    /** 动态加行指标夹具：dg1（dynamicadd=1），score 计分+proof 佐证 */
    private Scheme dynamicScheme() {
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("分数");
        score.setValuetype("3");
        score.setAssist(false);
        Scheme.ValueDef proof = new Scheme.ValueDef();
        proof.setValuekey("proof");
        proof.setName("佐证");
        proof.setValuetype("3");
        proof.setAssist(true);
        Scheme.Gitem g = gitem("dg1", "indD", "g1", List.of(score, proof));
        g.setDynamicadd("1");

        Scheme scheme = new Scheme();
        scheme.setGitems(List.of(g));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        scheme.setUnits(List.of(unit));
        Scheme.Group g1 = new Scheme.Group();
        g1.setId("g1");
        scheme.setGroups(List.of(g1));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /** 宇宙仅放 score：proof 既属佐证又不在宇宙，不产生必填义务 */
    private Map<String, Map<String, Set<String>>> dynamicUniverse() {
        return Map.of("u1", Map.of("dg1", Set.of("score")));
    }

    /** 覆盖核对专用：g1 含普通 gi1/gi2、纯佐证 gi3；g2 含跨组 gi4 */
    private Scheme coverageScheme() {
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("分数");
        score.setValuetype("3");
        score.setAssist(false);
        Scheme.ValueDef proof = new Scheme.ValueDef();
        proof.setValuekey("proof");
        proof.setName("佐证");
        proof.setValuetype("3");
        proof.setAssist(true);

        Scheme scheme = new Scheme();
        scheme.setGitems(List.of(
                gitem("gi1", "ind1", "g1", List.of(score)),
                gitem("gi2", "ind2", "g1", List.of(score)),
                gitem("gi3", "ind3", "g1", List.of(proof)),
                gitem("gi4", "ind4", "g2", List.of(score))));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        scheme.setUnits(List.of(unit));
        Scheme.Group g1 = new Scheme.Group();
        g1.setId("g1");
        Scheme.Group g2 = new Scheme.Group();
        g2.setId("g2");
        scheme.setGroups(List.of(g1, g2));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /** 附件型指标夹具：fg1/indF，值槽 attach（valuetype=7），indid 供活表白名单加载 */
    private Scheme fileScheme() {
        Scheme.ValueDef file = new Scheme.ValueDef();
        file.setValuekey("attach");
        file.setName("工作总结");
        file.setValuetype("7");
        file.setAssist(false);
        Scheme.Gitem g = gitem("fg1", "indF", "g1", List.of(file));
        g.setIndid("ind-f-1");
        Scheme scheme = new Scheme();
        scheme.setGitems(List.of(g));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        scheme.setUnits(List.of(unit));
        Scheme.Group group = new Scheme.Group();
        group.setId("g1");
        scheme.setGroups(List.of(group));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private Scheme.Gitem gitem(String id, String indkey, String groupId, List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setIndkey(indkey);
        g.setGroupId(groupId);
        g.setValues(values);
        return g;
    }

    private Scheme scheme(boolean assist) {
        Scheme scheme = new Scheme();
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("分数");
        score.setValuetype("3");
        score.setMinval(new BigDecimal("0"));
        score.setMaxval(new BigDecimal("100"));
        score.setAssist(false);
        Scheme.ValueDef level = new Scheme.ValueDef();
        level.setValuekey("level");
        level.setName("等级");
        level.setValuetype("11");
        level.setAssist(false);
        Scheme.OptionDef opt = new Scheme.OptionDef();
        opt.setValue("A");
        opt.setScore(new BigDecimal("90"));
        level.setOptions(List.of(opt));
        Scheme.ValueDef proof = new Scheme.ValueDef();
        proof.setValuekey("proof");
        proof.setName("佐证");
        proof.setValuetype("3");
        proof.setAssist(assist);
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndkey("ind1");
        gitem.setValues(List.of(score, level, proof));
        scheme.setGitems(List.of(gitem));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        scheme.setUnits(List.of(unit));
        Scheme.Group group = new Scheme.Group();
        group.setId("g1");
        scheme.setGroups(List.of(group));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }
}
