package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 方案包自洽校验器规则测试（导出/导入共用的单一规则源）。
 * 用纯 LinkedHashMap 构造包，证明校验不依赖 fastjson2 专有类型。
 *
 * @author farm2-perf
 */
class PerfPackageStructureValidatorTest {

    /** 最小合法包：两组（父子）+一指标值槽+一挂接+本人单元（ratable 闭合） */
    private Map<String, Object> validPackage() {
        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put("project", new LinkedHashMap<>(Map.of("prokey", "p1", "name", "测试项目", "cycletype", "2")));

        Map<String, Object> g1 = new LinkedHashMap<>();
        g1.put("grpkey", "g001");
        g1.put("parentGrpkey", "NONE");
        g1.put("grouptype", "1");
        Map<String, Object> g2 = new LinkedHashMap<>();
        g2.put("grpkey", "g002");
        g2.put("parentGrpkey", "g001");
        g2.put("grouptype", "2");
        pkg.put("groups", List.of(g1, g2));

        Map<String, Object> rg = new LinkedHashMap<>();
        rg.put("name", "平级组");
        pkg.put("raterGroups", List.of(rg));

        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("indkey", "i001");
        Map<String, Object> val = new LinkedHashMap<>();
        val.put("valuekey", "value");
        val.put("valuetype", "3");
        ind.put("values", List.of(val));
        pkg.put("indicators", List.of(ind));

        Map<String, Object> gi = new LinkedHashMap<>();
        gi.put("grpkey", "g002");
        gi.put("indkey", "i001");
        pkg.put("gitems", List.of(gi));

        Map<String, Object> u1 = new LinkedHashMap<>();
        u1.put("grpkey", "g002");
        u1.put("unitkey", "u001");
        u1.put("evaltype", "1");
        u1.put("evalref", "NONE");
        u1.put("ratablejson", "{\"i001\":{\"values\":[\"value\"]}}");
        pkg.put("units", List.of(u1));
        return pkg;
    }

    /** 旧文案断言入口：取中文消息，保证历史 errors 字符串逐字不变 */
    private List<String> validate(Map<String, Object> pkg) {
        return PerfPackageStructureValidator.validate(pkg).stream()
                .map(PerfPackageIssue::message).toList();
    }

    /** 机器码断言入口 */
    private List<PerfPackageIssue> validateIssues(Map<String, Object> pkg) {
        return PerfPackageStructureValidator.validate(pkg);
    }

    private Map<String, Object> projectOf(Map<String, Object> pkg) {
        @SuppressWarnings("unchecked")
        Map<String, Object> project = (Map<String, Object>) pkg.get("project");
        return project;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listOf(Map<String, Object> pkg, String segment) {
        return (List<Map<String, Object>>) pkg.get(segment);
    }

    @Test
    void validPackagePasses() {
        assertTrue(validate(validPackage()).isEmpty());
    }

    @Test
    void missingProjectBlocked() {
        Map<String, Object> pkg = validPackage();
        pkg.remove("project");
        List<String> errors = validate(pkg);
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("project"));
    }

    @Test
    void danglingParentGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(1).put("parentGrpkey", "g999");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("父 grpkey")));
    }

    @Test
    void gitemDanglingGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "gitems").get(0).put("grpkey", "g999");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("挂接引用了包内不存在的 grpkey")));
    }

    @Test
    void unitDanglingGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("grpkey", "g999");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("单元引用了包内不存在的 grpkey")));
    }

    @Test
    void unsupportedEvalTypeBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("evaltype", "5");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("1/2/6")));
    }

    @Test
    void raterGroupNameMissingBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> u6 = new LinkedHashMap<>();
        u6.put("grpkey", "g002");
        u6.put("unitkey", "u006");
        u6.put("evaltype", "6");
        u6.put("evalref", "{\"raterGroupName\":\"不存在的组\"}");
        pkg.put("units", List.of(listOf(pkg, "units").get(0), u6));
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("评价人组名在包内不存在")));
    }

    @Test
    void ratableIndicatorKeyNotClosedBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("ratablejson", "{\"i999\":{\"values\":[\"value\"]}}");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("indkey:i999")));
    }

    @Test
    void showValueIndicatorKeyNotClosedBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("showvaluejson", "{\"i998\":{\"values\":[\"value\"]}}");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("indkey:i998")));
    }

    @Test
    void vetoScopeNotClosedBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "gitems").get(0).put("vetojson", "{\"action\":{\"scope\":\"g999\"}}");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("加减分规则作用域")));
    }

    @Test
    void testDataDanglingGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("grpkey", "g999");
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("setname", "场景一");
        set.put("groups", List.of(row));
        pkg.put("testData", List.of(set));
        List<String> errors = validate(pkg);
        assertTrue(errors.stream().anyMatch(e -> e.contains("测试数据") && e.contains("g999")));
    }

    @Test
    void testDataClosedGrpkeyPasses() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("grpkey", "g002");
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("setname", "场景一");
        set.put("groups", List.of(row));
        pkg.put("testData", List.of(set));
        //组行 grpkey 闭合即通过；DATAJSON 内部漂移 ID 不归自洽校验管（分段泄漏闸承接）
        assertFalse(validate(pkg).stream().anyMatch(e -> e.contains("测试数据")));
    }

    /*--------------------------------- 形态合规（盲测驱动新增） ---------------------------------*/

    @Test
    void illegalCycletypeBlocked() {
        Map<String, Object> pkg = validPackage();
        projectOf(pkg).put("cycletype", "9");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("cycletype") && e.contains("0周/1月")));
    }

    @Test
    void blankCycletypeBlocked() {
        Map<String, Object> pkg = validPackage();
        projectOf(pkg).put("cycletype", null);
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("cycletype")));
    }

    @Test
    void illegalGrouptypeBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(0).put("grouptype", "9");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("grouptype") && e.contains("1聚合/2环评")));
    }

    @Test
    void badGrpkeyFormatBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(1).put("grpkey", "G-BAD");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("分组 grpkey") && e.contains("不合规")));
    }

    @Test
    void reservedGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(1).put("grpkey", "grp");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("分组 grpkey") && e.contains("保留词")));
    }

    @Test
    void duplicateGrpkeyBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(1).put("grpkey", "g001");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("grpkey 包内重复")));
    }

    @Test
    void parentCycleBlockedAsUnreachable() {
        Map<String, Object> pkg = validPackage();
        List<Map<String, Object>> groups = listOf(pkg, "groups");
        groups.get(0).put("parentGrpkey", "g002");//g001↔g002 互指成环
        groups.get(1).put("parentGrpkey", "g001");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("无法定位父级")));
    }

    @Test
    void duplicateRaterGroupNameBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> rg2 = new LinkedHashMap<>();
        rg2.put("name", "平级组");
        pkg.put("raterGroups", List.of(listOf(pkg, "raterGroups").get(0), rg2));
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("评价人组名项目内重复")));
    }

    @Test
    void gitemIndkeyNotDefinedBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "gitems").get(0).put("indkey", "i_undefined");
        assertTrue(validate(pkg).stream()
                .anyMatch(e -> e.contains("未在 indicators 段定义") && e.contains("i_undefined")));
    }

    @Test
    void duplicateGitemCompositeBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> gi2 = new LinkedHashMap<>(listOf(pkg, "gitems").get(0));
        pkg.put("gitems", List.of(listOf(pkg, "gitems").get(0), gi2));
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("挂接重复")));
    }

    @Test
    void badUnitkeyFormatAndDuplicateBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("unitkey", "u001");
        Map<String, Object> u2 = new LinkedHashMap<>(listOf(pkg, "units").get(0));
        u2.put("unitkey", "u001");
        pkg.put("units", List.of(listOf(pkg, "units").get(0), u2));
        List<String> errors = validate(pkg);
        assertTrue(errors.stream().anyMatch(e -> e.contains("unitkey 项目内重复")));
    }

    @Test
    void illegalValuetypeBlocked() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "99");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("valuetype") && e.contains("11选项单选")));
    }

    @Test
    void optionsOnNonOptionTypeBlocked() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("options", "[{\"label\":\"优\",\"value\":\"opt_abcd1234\",\"score\":100}]");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("非选项型值槽") && e.contains("options")));
    }

    @Test
    void optionTypeMissingOptionsBlocked() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "11");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("选项型值槽(valuetype=11)缺少 options")));
    }

    @Test
    void optionWrongShapeBlocked() {
        //盲测真实病灶：AI 猜成 {value,name}，生产口径是 {label,value,score}
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "11");
        valueSlot.put("options", "[{\"value\":\"opt_abcd1234\",\"name\":\"优秀\"}]");
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("label/value/score")));
    }

    @Test
    void optionBadValuePatternAndDuplicateBlocked() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "11");
        valueSlot.put("options", "["
                + "{\"label\":\"优\",\"value\":\"opt_xx\",\"score\":100},"
                + "{\"label\":\"良\",\"value\":\"opt_xx\",\"score\":80}]");
        List<String> errors = validate(pkg);
        assertTrue(errors.stream().anyMatch(e -> e.contains("opt_+8位")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("选项存值重复")));
    }

    @Test
    void wellFormedOptionSlotPasses() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "11");
        valueSlot.put("options", "["
                + "{\"label\":\"优秀\",\"value\":\"opt_abcd1234\",\"score\":100},"
                + "{\"label\":\"合格\",\"value\":\"opt_wxyz5678\",\"score\":80}]");
        assertTrue(validate(pkg).isEmpty(), "合法选项型值槽应通过，实际:" + validate(pkg));
    }

    @Test
    void indicatorWithoutValuesBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "indicators").get(0).put("values", List.of());
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("缺少 values 值槽")));
    }

    @Test
    void duplicateValuekeyWithinIndicatorBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> v1 = new LinkedHashMap<>();
        v1.put("valuekey", "value");
        v1.put("valuetype", "3");
        Map<String, Object> v2 = new LinkedHashMap<>();
        v2.put("valuekey", "value");
        v2.put("valuetype", "3");
        listOf(pkg, "indicators").get(0).put("values", List.of(v1, v2));
        assertTrue(validate(pkg).stream().anyMatch(e -> e.contains("值key在同一指标内重复")));
    }

    @Test
    void badIndkeyFormatBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "indicators").get(0).put("indkey", "COUNT");
        listOf(pkg, "gitems").get(0).put("indkey", "COUNT");
        List<String> errors = validate(pkg);
        assertTrue(errors.stream().anyMatch(e -> e.contains("指标 indkey") && e.contains("不合规")));
    }

    /*--------------------------------- 机器码（对外稳定契约） ---------------------------------*/

    @Test
    void everyIssueCarriesStablePkgCode() {
        //多病灶坏包：每条问题都必须带 PKG_ 前缀机器码，且中文消息非空
        Map<String, Object> pkg = validPackage();
        projectOf(pkg).put("cycletype", "9");
        listOf(pkg, "groups").get(0).put("grouptype", "9");
        listOf(pkg, "gitems").get(0).put("grpkey", "g999");
        listOf(pkg, "units").get(0).put("evaltype", "7");
        for (PerfPackageIssue issue : validateIssues(pkg)) {
            assertNotNull(issue.code());
            assertTrue(issue.code().name().startsWith("PKG_"), "机器码须 PKG_ 前缀:" + issue);
            assertFalse(issue.message().isBlank());
        }
    }

    @Test
    void danglingGrpkeyCarriesDanglingCodeAcrossSegments() {
        //粗粒度归并：挂接与单元两处悬空 grpkey 共用同一机器码
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "gitems").get(0).put("grpkey", "g999");
        listOf(pkg, "units").get(0).put("grpkey", "g998");
        List<PerfPackageErrorCode> codes = validateIssues(pkg).stream()
                .map(PerfPackageIssue::code).toList();
        assertEquals(2, codes.stream().filter(c -> c == PerfPackageErrorCode.PKG_GRPKEY_DANGLING).count());
    }

    @Test
    void unsupportedEvalTypeCarriesEvalTypeCode() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("evaltype", "5");
        assertTrue(validateIssues(pkg).stream()
                .anyMatch(i -> i.code() == PerfPackageErrorCode.PKG_EVALTYPE_UNSUPPORTED));
    }

    @Test
    void blankAndDuplicateKeysCarryDistinctCodes() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(1).put("grpkey", "g001");//与首组撞键
        List<PerfPackageErrorCode> codes = validateIssues(pkg).stream()
                .map(PerfPackageIssue::code).toList();
        assertTrue(codes.contains(PerfPackageErrorCode.PKG_GRPKEY_DUPLICATE));

        Map<String, Object> blankPkg = validPackage();
        listOf(blankPkg, "groups").get(1).put("grpkey", " ");
        assertTrue(validateIssues(blankPkg).stream()
                .anyMatch(i -> i.code() == PerfPackageErrorCode.PKG_KEY_BLANK));
    }

    @Test
    void optionShapeAndValueDefectsCarriesOptionCodes() {
        Map<String, Object> pkg = validPackage();
        @SuppressWarnings("unchecked")
        Map<String, Object> valueSlot = (Map<String, Object>)
                ((List<?>) listOf(pkg, "indicators").get(0).get("values")).get(0);
        valueSlot.put("valuetype", "11");
        valueSlot.put("options", "["
                + "{\"value\":\"opt_bad\",\"name\":\"错形态\"},"
                + "{\"label\":\"良\",\"value\":\"opt_xx\",\"score\":80}]");
        List<PerfPackageErrorCode> codes = validateIssues(pkg).stream()
                .map(PerfPackageIssue::code).toList();
        assertTrue(codes.contains(PerfPackageErrorCode.PKG_OPTION_SHAPE_INVALID));
        assertTrue(codes.contains(PerfPackageErrorCode.PKG_OPTION_VALUE_INVALID));
    }

    @Test
    void missingProjectCarriesProjectMissingCode() {
        Map<String, Object> pkg = validPackage();
        pkg.remove("project");
        assertEquals(List.of(PerfPackageErrorCode.PKG_PROJECT_MISSING),
                validateIssues(pkg).stream().map(PerfPackageIssue::code).toList());
    }

    /*--------------------------------- 公式静态闸（⑧） ---------------------------------*/

    /** 合法包变体：i001 带两个数字值槽（value/target），供得分公式引用 */
    private Map<String, Object> formulaBasePackage() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> ind = listOf(pkg, "indicators").get(0);
        ind.put("values", List.of(formulaValue("value", "3"), formulaValue("target", "3")));
        return pkg;
    }

    private Map<String, Object> formulaValue(String key, String type) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("valuekey", key);
        v.put("name", key + "名");
        v.put("valuetype", type);
        return v;
    }

    private boolean hasFormulaIssue(Map<String, Object> pkg, String messageFragment) {
        return validateIssues(pkg).stream().anyMatch(i ->
                i.code() == PerfPackageErrorCode.PKG_FORMULA_INVALID
                        && i.message().contains(messageFragment));
    }

    private boolean hasFormulaCodeOnly(Map<String, Object> pkg) {
        return validateIssues(pkg).stream()
                .allMatch(i -> i.code() == PerfPackageErrorCode.PKG_FORMULA_INVALID);
    }

    @Test
    void indicatorScoreFormulaPasses() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i001.value} / {grp.unit.item.i001.target} * 100");
        assertTrue(validate(pkg).isEmpty(), "合法指标得分公式应通过，实际:" + validate(pkg));
    }

    @Test
    void ifAndCaseRangeFormulaPasses() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "if({grp.unit.item.i001.value} > 100, 100, "
                        + "case_range({grp.unit.item.i001.target}, 0, 60, 60, 80, 80))");
        assertTrue(validate(pkg).isEmpty(), "if+case_range 合法公式应通过，实际:" + validate(pkg));
    }

    @Test
    void gitemOverrideFormulaPasses() {
        //单计分值槽指标的库公式可留空；挂接覆盖公式引本指标值槽即合法（R23 只管多计分值场景）
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "gitems").get(0).put("scoreformula",
                "{grp.unit.item.i001.value} * 0.8");
        assertTrue(validate(pkg).isEmpty(), "合法挂接覆盖公式应通过，实际:" + validate(pkg));
    }

    @Test
    void groupChildFormulaPasses() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> root = listOf(pkg, "groups").get(0);
        root.put("childaggr", "formula");
        root.put("formula", "{grp.g002.total}");
        assertTrue(validate(pkg).isEmpty(), "合法组公式（CHILD）应通过，实际:" + validate(pkg));
    }

    @Test
    void sharedGroupItemFormulaPasses() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> leaf = listOf(pkg, "groups").get(1);
        leaf.put("grouptype", "4");//共评组走 ITEM 作用域
        leaf.put("childaggr", "formula");
        leaf.put("formula", "{ind.i001}");
        assertTrue(validate(pkg).isEmpty(), "共评组 ITEM 公式应通过，实际:" + validate(pkg));
    }

    @Test
    void unitItemFormulaWithWeightAndValPasses() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> u = listOf(pkg, "units").get(0);
        u.put("itemagg", "formula");
        u.put("formulaItem", "{weight.i001} / 100 * {val.i001.value}");
        assertTrue(validate(pkg).isEmpty(), "合法单元票内公式应通过，实际:" + validate(pkg));
    }

    @Test
    void blankFormulaWithTwoScorableValuesBlocked() {
        Map<String, Object> pkg = formulaBasePackage();//两个计分值槽却不给公式
        assertTrue(hasFormulaIssue(pkg, "必须配置得分公式"));
    }

    @Test
    void indicatorFormulaDirectTextValueBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        Map<String, Object> ind = listOf(pkg, "indicators").get(0);
        ind.put("values", List.of(formulaValue("value", "3"), formulaValue("note", "1")));
        ind.put("scoreformula", "{grp.unit.item.i001.value} + {grp.unit.item.i001.note}");
        assertTrue(hasFormulaIssue(pkg, "非数值型"),
                "方案包导入/预检必须与页面保存同尺，实际=" + validate(pkg));
    }

    @Test
    void indicatorLibraryFormulaCrossTextValueBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i002.note}");
        Map<String, Object> ind2 = indicator("i002", List.of(formulaValue("note", "1")));
        pkg.put("indicators", List.of(listOf(pkg, "indicators").get(0), ind2));
        assertTrue(hasFormulaIssue(pkg, "非数值型"),
                "无覆盖公式时，指标库公式的跨指标文本引用也必须在包预检被拦，实际=" + validate(pkg));
    }

    @Test
    void indicatorLibraryFormulaCrossUnknownValueBlockedInGroupContext() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i002.typo}");
        Map<String, Object> ind2 = indicator("i002", List.of(formulaValue("value", "3")));
        pkg.put("indicators", List.of(listOf(pkg, "indicators").get(0), ind2));
        Map<String, Object> gi2 = new LinkedHashMap<>();
        gi2.put("grpkey", "g002");
        gi2.put("indkey", "i002");
        pkg.put("gitems", List.of(listOf(pkg, "gitems").get(0), gi2));
        assertTrue(hasFormulaIssue(pkg, "指标库公式")
                        && hasFormulaIssue(pkg, "不存在值槽"),
                "无覆盖公式的跨指标悬空值槽也必须在 B 段被拦，实际=" + validate(pkg));
    }

    @Test
    void unknownFunctionBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "foo({grp.unit.item.i001.value})");
        assertTrue(hasFormulaIssue(pkg, "不支持的函数"));
    }

    @Test
    void unbalancedBracketsBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i001.value} + (");
        assertTrue(hasFormulaCodeOnly(pkg));
    }

    @Test
    void gitemFormulaDanglingValueBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        //库公式先满足 R23，挂接覆盖公式再制造不存在值槽的单一病灶
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i001.value}");
        listOf(pkg, "gitems").get(0).put("scoreformula",
                "{grp.unit.item.i001.missing}");
        assertTrue(hasFormulaIssue(pkg, "不存在的值"));
    }

    @Test
    void gitemFormulaCycleBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        //加第二条指标 i002 并挂到同组，两条覆盖公式互引成环
        Map<String, Object> ind2 = new LinkedHashMap<>();
        ind2.put("indkey", "i002");
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("valuekey", "value");
        v.put("valuetype", "3");
        ind2.put("values", List.of(v));
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "{grp.unit.item.i001.value}");//库公式先满足 R23，环只由两条覆盖公式构成
        pkg.put("indicators", List.of(listOf(pkg, "indicators").get(0), ind2));
        Map<String, Object> gi1 = listOf(pkg, "gitems").get(0);
        gi1.put("scoreformula", "{grp.unit.item.i002.value}");
        Map<String, Object> gi2 = new LinkedHashMap<>();
        gi2.put("grpkey", "g002");
        gi2.put("indkey", "i002");
        gi2.put("scoreformula", "{grp.unit.item.i001.value}");
        pkg.put("gitems", List.of(gi1, gi2));
        assertTrue(hasFormulaIssue(pkg, "循环引用"));
    }

    @Test
    void groupFormulaWithoutAggrModeBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(0).put("formula", "{grp.g002.total}");//childaggr 仍 weighted_sum
        assertTrue(hasFormulaIssue(pkg, "公式不会生效"));
    }

    @Test
    void formulaModeWithoutFormulaBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "groups").get(0).put("childaggr", "formula");
        assertTrue(hasFormulaIssue(pkg, "公式表达式必填"));
    }

    @Test
    void groupFormulaSelfReferenceBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> leaf = listOf(pkg, "groups").get(1);
        leaf.put("childaggr", "formula");
        leaf.put("formula", "{grp.g002.total}");//引本组
        assertTrue(hasFormulaIssue(pkg, "不能引用本组"));
    }

    @Test
    void groupFormulaCrossLayerRefBlocked() {
        Map<String, Object> pkg = validPackage();
        //g003 挂在 g002 下，根组 g001 公式引用孙子组=跨层
        Map<String, Object> g3 = new LinkedHashMap<>();
        g3.put("grpkey", "g003");
        g3.put("parentGrpkey", "g002");
        g3.put("grouptype", "1");
        pkg.put("groups", List.of(listOf(pkg, "groups").get(0), listOf(pkg, "groups").get(1), g3));
        Map<String, Object> root = listOf(pkg, "groups").get(0);
        root.put("childaggr", "formula");
        root.put("formula", "{grp.g003.total}");
        assertTrue(hasFormulaIssue(pkg, "直接下级"));
    }

    @Test
    void groupFormulaNonScorableChildBlocked() {
        Map<String, Object> pkg = validPackage();
        //g003 环评组但无任何计分挂接=纯收集组，根组引用即硬拦
        Map<String, Object> g3 = new LinkedHashMap<>();
        g3.put("grpkey", "g003");
        g3.put("parentGrpkey", "g001");
        g3.put("grouptype", "2");
        g3.put("name", "空收集组");
        pkg.put("groups", List.of(listOf(pkg, "groups").get(0), listOf(pkg, "groups").get(1), g3));
        Map<String, Object> root = listOf(pkg, "groups").get(0);
        root.put("childaggr", "formula");
        root.put("formula", "{grp.g003.total}");
        assertTrue(hasFormulaIssue(pkg, "纯收集组"));
    }

    @Test
    void unitItemFormulaWithGroupTokenBlocked() {
        Map<String, Object> pkg = validPackage();
        Map<String, Object> u = listOf(pkg, "units").get(0);
        u.put("itemagg", "formula");
        u.put("formulaItem", "{grp.g002.total}");//票内公式不支持组坐标
        assertTrue(hasFormulaIssue(pkg, "不支持组级坐标"));
    }

    @Test
    void unitFormulaModeWithoutFormulaBlocked() {
        Map<String, Object> pkg = validPackage();
        listOf(pkg, "units").get(0).put("itemagg", "formula");
        assertTrue(hasFormulaIssue(pkg, "公式表达式必填"));
    }

    @Test
    void caseRangeBadArityBlocked() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "case_range({grp.unit.item.i001.value}, 0, 60)");//3 参，至少 4 参
        assertTrue(hasFormulaIssue(pkg, "case_range"));
    }

    @Test
    void formulaDefectsCarryFormulaCode() {
        Map<String, Object> pkg = formulaBasePackage();
        listOf(pkg, "indicators").get(0).put("scoreformula",
                "bar({grp.unit.item.i001.value})");
        assertTrue(validateIssues(pkg).stream()
                .allMatch(i -> i.code() == PerfPackageErrorCode.PKG_FORMULA_INVALID));
    }

    @Test
    void gitemFormulaReferencingLaterSiblingPasses() {
        //顺序无关：i001 的覆盖公式引用同组后位挂接 i002，不得因子组装配顺序误报指标不存在
        Map<String, Object> pkg = validPackage();
        Map<String, Object> ind1 = listOf(pkg, "indicators").get(0);//i001
        Map<String, Object> ind2 = new LinkedHashMap<>();
        ind2.put("indkey", "i002");
        Map<String, Object> v2 = new LinkedHashMap<>();
        v2.put("valuekey", "value");
        v2.put("valuetype", "3");
        ind2.put("values", List.of(v2));
        pkg.put("indicators", List.of(ind1, ind2));
        Map<String, Object> gi1 = listOf(pkg, "gitems").get(0);
        gi1.put("scoreformula", "{grp.unit.item.i002.value}");//引后位兄弟指标
        Map<String, Object> gi2 = new LinkedHashMap<>();
        gi2.put("grpkey", "g002");
        gi2.put("indkey", "i002");
        pkg.put("gitems", List.of(gi1, gi2));
        assertTrue(validate(pkg).isEmpty(), "后位兄弟指标引用应通过，实际:" + validate(pkg));
    }

    @Test
    void guideChapter8SampleFormulasAllPass() {
        //说明书第 8.7 节六个示例的公式装进同一个完整包，背书"示例均可直接通过开放校验"的承诺；
        //改公式引擎规则导致文档示例失效时，本测试先红
        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put("project", new LinkedHashMap<>(Map.of("prokey", "p1", "name", "公式示例", "cycletype", "2")));

        Map<String, Object> g1 = group("g001", "NONE", "1");
        g1.put("childaggr", "formula");
        g1.put("formula", "{grp.g002.total} * 0.6 + {grp.g003.total} * 0.4");//示例 3
        Map<String, Object> g2 = group("g002", "g001", "2");
        Map<String, Object> g3 = group("g003", "g001", "2");
        pkg.put("groups", List.of(g1, g2, g3));

        Map<String, Object> sales = indicator("i_sales", List.of(
                numericSlot("value"), numericSlot("target")));
        sales.put("scoreformula",
                "if({grp.unit.item.i_sales.target} == 0, 0, "
                        + "if({grp.unit.item.i_sales.value} / {grp.unit.item.i_sales.target} > 1, 100, "
                        + "{grp.unit.item.i_sales.value} / {grp.unit.item.i_sales.target} * 100))");//示例 1
        Map<String, Object> qcs = indicator("i_qcs", List.of(numericSlot("value")));
        qcs.put("scoreformula",
                "case_range({grp.unit.item.i_qcs.value}, 0, 60, 60, 80, 80, 90, 90, 100, 100)");//示例 2
        Map<String, Object> ia = indicator("i_a", List.of(numericSlot("value")));
        Map<String, Object> ib = indicator("i_b", List.of(numericSlot("value")));
        Map<String, Object> veto = indicator("i_veto", List.of(numericSlot("value")));
        Map<String, Object> main = indicator("i_main", List.of(numericSlot("value")));
        pkg.put("indicators", List.of(sales, qcs, ia, ib, veto, main));

        pkg.put("gitems", List.of(
                gitem("g002", "i_sales"), gitem("g002", "i_qcs"), gitem("g002", "i_a"),
                gitem("g002", "i_b"), gitem("g002", "i_veto"), gitem("g002", "i_main"),
                gitem("g003", "i_main")));//g003 须有计分挂接才不是纯收集组

        Map<String, Object> u1 = unit("u001", "g002");
        u1.put("itemagg", "formula");
        u1.put("formulaItem", "{ind.i_a} * 0.7 + {ind.i_b} * 0.3");//示例 4
        Map<String, Object> u2 = unit("u002", "g002");
        u2.put("itemagg", "formula");
        u2.put("formulaItem", "({weight.i_a} / 100) * {ind.i_a} + ({weight.i_b} / 100) * {ind.i_b}");//示例 5
        Map<String, Object> u3 = unit("u003", "g002");
        u3.put("itemagg", "formula");
        u3.put("formulaItem", "if({val.i_veto.value} == 1, 0, {ind.i_main})");//示例 6
        pkg.put("units", List.of(u1, u2, u3));

        assertTrue(PerfPackageStructureValidator.validate(pkg).isEmpty(),
                "说明书 8.7 示例公式应全部通过校验:" + PerfPackageStructureValidator.validate(pkg));
    }

    private Map<String, Object> group(String grpkey, String parent, String type) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("grpkey", grpkey);
        g.put("parentGrpkey", parent);
        g.put("grouptype", type);
        return g;
    }

    private Map<String, Object> indicator(String indkey, List<Map<String, Object>> values) {
        Map<String, Object> ind = new LinkedHashMap<>();
        ind.put("indkey", indkey);
        ind.put("name", indkey);
        ind.put("values", values);
        return ind;
    }

    private Map<String, Object> numericSlot(String valuekey) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("valuekey", valuekey);
        v.put("name", valuekey);
        v.put("valuetype", "3");
        return v;
    }

    private Map<String, Object> gitem(String grpkey, String indkey) {
        Map<String, Object> gi = new LinkedHashMap<>();
        gi.put("grpkey", grpkey);
        gi.put("indkey", indkey);
        return gi;
    }

    private Map<String, Object> unit(String unitkey, String grpkey) {
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("unitkey", unitkey);
        u.put("grpkey", grpkey);
        u.put("name", unitkey);
        u.put("evaltype", "1");
        u.put("evalref", "NONE");
        return u;
    }
}
