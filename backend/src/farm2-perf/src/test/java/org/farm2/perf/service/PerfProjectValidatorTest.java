package org.farm2.perf.service;

import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfValidateFinding;
import org.farm2.perf.dto.PerfValidateReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * PerfProjectValidator 规则测试（Mockito，无需 DB）：
 * 一套合法方案夹具（零错误）+ 逐规则单点变异断言 E1~E12/W1~W10。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectValidatorTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private org.farm2.perf.dao.PerfRruleDao perfRruleDao;
    @Mock
    private org.farm2.perf.dao.PerfRaterGroupDao perfRaterGroupDao;
    @Mock
    private PerfDataRegisterDao perfDataRegisterDao;
    @Mock
    private PerfWindowDependencyValidator windowDependencyValidator;

    @InjectMocks
    private PerfProjectValidator validator;

    /** 合法两档等次（A[80,∞) / D[0,80)，首尾衔接，distScope=1 全体） */
    private static final String GRADE_OK =
            "{\"grades\":["
                    + "{\"key\":\"A\",\"name\":\"优\",\"sort\":1},"
                    + "{\"key\":\"D\",\"name\":\"差\",\"sort\":2}"
                    + "],\"distScope\":\"1\",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                    + "{\"range\":[null,80],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                    + "{\"range\":[80,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}"
                    + "]}],\"rounding\":{\"quota\":\"HALF_UP\"},\"smallSample\":null}";

    private PerfProject project;
    private PerfGroup root;
    private PerfGroup g1;
    private PerfEunit u1;
    private final List<PerfGroup> groups = new ArrayList<>();
    private final List<PerfEunit> units = new ArrayList<>();
    private final List<PerfGitem> gitems = new ArrayList<>();
    private final List<PerfGroupRefproject> refs = new ArrayList<>();
    private final List<PerfIndicator> indicators = new ArrayList<>();
    private final List<PerfIvalue> ivalues = new ArrayList<>();
    private final Map<String, PerfProject> projectById = new HashMap<>();

    @BeforeEach
    void setUp() {
        //项目
        project = new PerfProject();
        project.setId("p1");
        project.setName("年度考核");
        project.setProkey("annual");
        project.setState("1");
        project.setNograde("0");
        project.setGradejson(GRADE_OK);
        projectById.put("p1", project);

        //根组+业绩评价组（权重 100）
        root = group("grp_root", "NONE", "g001", "总分", "1", 1, null);
        root.setTreecode("grp_root");
        g1 = group("grp_g1", "grp_root", "g002", "业绩组", "2", 1, new BigDecimal("100"));
        g1.setChildaggr("weighted_sum");

        //自评单元（本人，权重 100）
        u1 = unit("unit_u1", "grp_g1", "u001", "自评", 1, new BigDecimal("100"));
        u1.setEvaltype("1");
        u1.setEvalref("NONE");
        u1.setFailsafe("2");
        u1.setAnonymous("0");
        u1.setUnitaggr("avg");

        //3 个单数字值指标挂接（40/30/30，W2/W3 均不触发）
        gitemWithIndicator("gi_a", "ia", "指标甲", new BigDecimal("40"));
        gitemWithIndicator("gi_b", "ib", "指标乙", new BigDecimal("30"));
        gitemWithIndicator("gi_c", "ic", "指标丙", new BigDecimal("30"));

        when(perfProjectDao.findById(any())).thenAnswer(inv -> projectById.get(inv.getArgument(0)));
        when(perfGroupDao.findAllByProject("p1")).thenReturn(groups);
        when(perfEunitDao.findAllByProject("p1")).thenReturn(units);
        when(perfGitemDao.findAllByProject("p1")).thenReturn(gitems);
        when(perfGroupRefprojectDao.findAllByProject("p1")).thenReturn(refs);
        when(perfRruleDao.findByProject("p1")).thenReturn(List.of());
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of());
        when(perfIndicatorDao.findByIds(any())).thenAnswer(inv -> new ArrayList<>(indicators));
        when(perfIvalueDao.findByIndids(any())).thenAnswer(inv -> new ArrayList<>(ivalues));
        when(perfGroupRefprojectDao.findRefTargets(any())).thenReturn(List.of());
        //F2c-1：窗口依赖默认零问题（具体 issue 收集由各 e7_window* 用例单点 stub）
        when(windowDependencyValidator.validate(any(), any())).thenReturn(List.of());
    }

    /*--------------------------------- 合法基线 ---------------------------------*/

    @Test
    void validScheme_zeroErrors() {
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(), "合法方案不应有错误:" + codes(r, true));
    }

    /*--------------------------------- E1/E2 结构 ---------------------------------*/

    @Test
    void e1_evalGroupWithoutUnit() {
        units.clear();
        assertHas(run(), "E1", true);
    }

    @Test
    void e1_evalGroupWithoutGitem() {
        gitems.clear();
        PerfValidateReport r = run();
        //环评组（1 型本人单元）维持短文案，不带问卷指路（F7 起文案为环评组/共评组统一口径）
        assertTrue(r.getErrors().stream().anyMatch((f) -> "E1".equals(f.getCode())
                && f.getMessage().equals("环评组/共评组下至少挂接 1 个指标")), "环评组 E1 文案:" + r.getErrors());
    }

    @Test
    void e1_questionnaireOnlyGroupGuidance() {
        //2026-10-30 拍板：E1 不放宽纯问卷组；组内仅 7 型（外部问卷）单元且无指标时文案指路
        gitems.clear();
        u1.setEvaltype("7");
        PerfValidateReport r = run();
        assertTrue(r.getErrors().stream().anyMatch((f) -> "E1".equals(f.getCode())
                        && f.getMessage().contains("外部问卷")
                        && f.getMessage().contains("满意度得分")),
                "纯问卷评价组 E1 应给指标承载指路文案:" + r.getErrors());
    }

    @Test
    void e1_mixedUnitGroupNoQuestionnaireGuidance() {
        //混合单元（含一个 7 型+一个本人单元）不触发问卷指路：问卷结果仍与组内正常评分共存，原文案即可
        gitems.clear();
        PerfEunit u2 = unit("unit_u2", "grp_g1", "u002", "上级评", 2, new BigDecimal("0"));
        u2.setEvaltype("7");
        u1.setEvaltype("1");
        PerfValidateReport r = run();
        assertTrue(r.getErrors().stream().anyMatch((f) -> "E1".equals(f.getCode())
                && f.getMessage().equals("环评组/共评组下至少挂接 1 个指标")), "混合单元组 E1 文案:" + r.getErrors());
    }

    @Test
    void e2_rootMissing() {
        groups.remove(root);
        assertHas(run(), "E2", true);
    }

    @Test
    void e2_evalGroupWithChild() {
        group("grp_child", "grp_g1", "g003", "错挂子组", "1", 1, null);
        assertHas(run(), "E2", true);
    }

    @Test
    void e2_aggGroupWithoutChild() {
        //根下挂一个空的非根聚合组（权重各 50，避免连带 E4）
        g1.setWeight(new BigDecimal("50"));
        group("grp_empty", "grp_root", "g003", "空聚合组", "1", 2, new BigDecimal("50"));
        PerfValidateReport r = run();
        //2026-10-30 拍板：E2 不放宽纯公式空聚合组，此类场景推荐建模=引用组，文案须指路
        assertTrue(r.getErrors().stream().anyMatch((f) -> "E2".equals(f.getCode())
                        && f.getMessage().contains("聚合组下没有任何下级分组")
                        && f.getMessage().contains("引用组")),
                "非根空聚合组 E2 应含引用组指路文案:" + r.getErrors());
    }

    @Test
    void e2_unitUnderNonEvalGroup() {
        u1.setGroupid("grp_root");
        assertHas(run(), "E2", true);
    }

    /*--------------------------------- E3 key ---------------------------------*/

    @Test
    void e3_badGrpKey() {
        g1.setGrpkey("G_BAD");
        assertHas(run(), "E3", true);
    }

    @Test
    void e3_unitKeyDuplicatesGrpKey() {
        u1.setUnitkey("g002");
        assertHas(run(), "E3", true);
    }

    /*--------------------------------- E4 权重 ---------------------------------*/

    @Test
    void e4_unitWeightTotal() {
        u1.setWeight(new BigDecimal("80"));
        assertHas(run(), "E4", true);
    }

    @Test
    void e4_badChildAggr() {
        g1.setChildaggr("median");
        assertHas(run(), "E4", true);
    }

    @Test
    void s1_itemAggrSumIsValid() {
        //审查 S1 回归：ITEMAGG=sum 合法（P4-F0 起在单元上）
        u1.setItemagg("sum");
        PerfValidateReport r = run();
        assertFalse(codes(r, true).contains("E4"), "ITEMAGG=sum 合法，不应报 E4:" + messages(r, "E4"));
    }

    @Test
    void l1_badChildAndItemAggrBothReported() {
        //审查 L1 回归：非法 childaggr（组）与非法 itemagg（P4-F0 起在单元）各报一条
        g1.setChildaggr("median");
        u1.setItemagg("median");
        PerfValidateReport r = run();
        boolean childErr = r.getErrors().stream().anyMatch((f) -> "E4".equals(f.getCode())
                && f.getLoc() != null && "grp_g1".equals(f.getLoc().getId()));
        boolean itemErr = r.getErrors().stream().anyMatch((f) -> "E4".equals(f.getCode())
                && f.getLoc() != null && "unit_u1".equals(f.getLoc().getId()));
        assertTrue(childErr && itemErr,
                "childaggr/itemagg 双非法应分别定位到组与单元；E4=" + messages(r, "E4"));
    }

    @Test
    void m1_emptyRootNonWeightedAggr() {
        //审查 M1 回归：只剩根组且 childaggr=avg/sum/formula 时也要报结构错误（不靠 E4 合计旁路）
        groups.clear();
        units.clear();
        gitems.clear();
        indicators.clear();
        ivalues.clear();
        groups.add(root);
        root.setChildaggr("avg");
        PerfValidateReport r = run();
        assertTrue(r.getErrors().stream().anyMatch((f) -> "E2".equals(f.getCode())
                && f.getMessage().contains("根组")), "应报根组无下级 E2:" + r.getErrors());
        assertFalse(r.getErrors().stream().anyMatch((f) -> "E4".equals(f.getCode())),
                "空根组不应再连带 E4 权重合计:" + r.getErrors());
        assertFalse(r.getErrors().stream().anyMatch((f) -> "E2".equals(f.getCode())
                        && f.getMessage().contains("引用组")),
                "根组无下级文案不带引用组指路（指路仅限非根聚合组）:" + r.getErrors());
    }

    @Test
    void l3_nullSortcodeReported() {
        u1.setSortcode(null);
        assertHas(run(), "E7", true);
    }

    @Test
    void e4_gitemWeightTotal() {
        gitems.get(0).setWeight(new BigDecimal("10"));
        assertHas(run(), "E4", true);
    }

    @Test
    void e4_badUnitAggr() {
        u1.setUnitaggr("{bad}");
        assertHas(run(), "E4", true);
    }

    /*--------------------------------- E5 公式 ---------------------------------*/

    @Test
    void e5_childFormulaRequired() {
        g1.setChildaggr("formula");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_formulaSelfReference() {
        g1.setChildaggr("formula");
        g1.setFormula("{grp.g002.total}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_formulaCrossLevel() {
        //孙组挂在 g1 下不允许（评价组必为叶），改为 root→g2 聚合组→g3；root 公式引孙 g3
        g1.setWeight(new BigDecimal("50"));
        PerfGroup g2 = group("grp_g2", "grp_root", "g003", "素质聚合", "1", 2, new BigDecimal("50"));
        PerfGroup g3 = group("grp_g3", "grp_g2", "g004", "素质组", "2", 1, new BigDecimal("100"));
        //g3 需有单元+挂接才不产生连带错误噪音（不断言无错，只断言 E5 在）
        PerfEunit u2 = unit("unit_u2", "grp_g3", "u002", "自评2", 1, new BigDecimal("100"));
        u2.setEvaltype("1");
        u2.setEvalref("NONE");
        u2.setFailsafe("2");
        u2.setAnonymous("0");
        u2.setUnitaggr("avg");
        root.setChildaggr("formula");
        root.setFormula("{grp.g004.total}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_itemFormulaMissingIndicator() {
        //P4-F0：FORMULAITEM 在单元上
        u1.setItemagg("formula");
        u1.setFormulaItem("{ind.i_unknown}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_gitemOverrideFormulaUnknownIndicator() {
        //F7-S2 加固：挂接覆盖公式引用同组不存在的指标，发布期 E5 拦截
        gitems.get(0).setScoreformula("{grp.unit.item.i_gone.score}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_gitemOverrideFormulaUnknownValueKey() {
        //指标乙存在但值槽 nope 不存在
        gitems.get(0).setScoreformula("{grp.unit.item.ib.nope}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_gitemOverrideFormulaCycle() {
        //甲覆盖公式引乙、乙覆盖公式引甲 → 多节点环
        gitems.get(0).setScoreformula("{grp.unit.item.ib.score}");
        gitems.get(1).setScoreformula("{grp.unit.item.ia.score}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_danglingFormulaColumn() {
        //childaggr 非 formula 但 FORMULA 非空
        g1.setFormula("{grp.u001.total}");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_indicatorMultiScorableWithoutFormula() {
        //给指标甲再加一个数字计分值，且无得分公式 → 得分四态硬拒（夹具 indid=ind_gi_a）
        ivalue("iv_a2", "ind_gi_a", "qty", "数量", "3");
        assertHas(run(), "E5", true);
    }

    @Test
    void e5_validChildAndItemFormula() {
        //P4-F0：CHILD 公式在组、ITEM 公式在单元
        g1.setChildaggr("formula");
        g1.setFormula("{grp.u001.total}");
        u1.setItemagg("formula");
        u1.setFormulaItem("{ind.ia}");
        PerfValidateReport r = run();
        assertFalse(codes(r, true).contains("E5"), "合法双列公式不应报 E5:" + messages(r, "E5"));
    }

    /*---------------- 目标值覆盖：公式引 targetval/baseval/stretchval 必须已配 TARGETJSON ----------------*/

    /** 按 indkey 取夹具指标（ia/ib/ic） */
    private PerfIndicator indicator(String indkey) {
        return indicators.stream().filter(i -> indkey.equals(i.getIndkey())).findFirst().orElseThrow();
    }

    @Test
    void e5_scoreFormulaReferencesMissingTargetval() {
        //真机根因复现：得分公式引 targetval，但挂接三级目标值全空 → E5 硬拦，避免拖到算分才全员 NO_VOTE。
        //文案显业务中文名（ia=指标甲、score=得分），不向用户暴露技术 key
        indicator("ia").setScoreformula("min({grp.unit.item.ia.score.targetval},100)");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("指标甲") && m.contains("得分") && m.contains("目标值")),
                "应转义为指标甲/得分并点名缺目标值:" + messages(r, "E5"));
        assertFalse(messages(r, "E5").stream().anyMatch(m -> m.contains("「ia」") || m.contains("「score」")),
                "文案不应残留技术 key:" + messages(r, "E5"));
    }

    @Test
    void e5_scoreFormulaWithTargetConfigured_passes() {
        indicator("ia").setScoreformula("min({grp.unit.item.ia.score.targetval},100)");
        gitems.get(0).setTargetjson("{\"score\":{\"target\":100}}");
        PerfValidateReport r = run();
        assertFalse(codes(r, true).contains("E5"), "配齐目标值后不应报 E5:" + messages(r, "E5"));
    }

    @Test
    void e5_baseAndStretchCheckedSeparately() {
        indicator("ia").setScoreformula(
                "{grp.unit.item.ia.score.baseval}+{grp.unit.item.ia.score.stretchval}");
        PerfValidateReport before = run();
        assertTrue(messages(before, "E5").stream().anyMatch(m -> m.contains("基准值")));
        assertTrue(messages(before, "E5").stream().anyMatch(m -> m.contains("挑战值")));

        //只补基准值：基准值报错消失，挑战值仍缺
        gitems.get(0).setTargetjson("{\"score\":{\"base\":1}}");
        PerfValidateReport after = run();
        assertFalse(messages(after, "E5").stream().anyMatch(m -> m.contains("基准值")),
                "补了基准值不应再报:" + messages(after, "E5"));
        assertTrue(messages(after, "E5").stream().anyMatch(m -> m.contains("挑战值")));
    }

    @Test
    void e5_crossIndicatorTargetRefResolvedFromPeerGitem() {
        //甲(ia)公式引乙(ib)目标值：乙未配→点名指标乙（ib 转义为中文名）；乙配齐→通过（目标值按被引挂接解析）
        indicator("ia").setScoreformula("{grp.unit.item.ib.score.targetval}");
        PerfValidateReport missing = run();
        assertTrue(messages(missing, "E5").stream()
                        .anyMatch(m -> m.contains("指标乙") && m.contains("得分") && m.contains("目标值")),
                "跨指标缺目标值应转义点名指标乙/得分:" + messages(missing, "E5"));
        assertFalse(messages(missing, "E5").stream().anyMatch(m -> m.contains("「ib」")),
                "文案不应残留技术 key ib:" + messages(missing, "E5"));

        gitems.get(1).setTargetjson("{\"score\":{\"target\":50}}");
        PerfValidateReport fixed = run();
        assertFalse(codes(fixed, true).contains("E5"), "乙配齐目标值后跨指标引用应通过:" + messages(fixed, "E5"));
    }

    @Test
    void e5_indicatorLibraryCrossTextValueRejected() {
        //指标库公式未配置覆盖时，跨指标引用文本值也要在发布/体检 E5 拦下
        ivalue("iv_b_note", "ind_gi_b", "note", "工作说明", "1");
        indicator("ia").setScoreformula("{grp.unit.item.ib.note}");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("指标库公式")
                                && m.contains("工作说明") && m.contains("非数值型")),
                "实际 E5=" + messages(r, "E5"));
    }

    @Test
    void e5_indicatorLibraryCrossUnknownValueRejected() {
        //无覆盖时也不能只查类型：库公式跨指标写错值槽，发布/体检同样必须 E5
        indicator("ia").setScoreformula("{grp.unit.item.ib.typo}");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("指标库公式") && m.contains("不存在值槽")),
                "实际 E5=" + messages(r, "E5"));
    }

    @Test
    void e5_bareValueFormulaWithoutTargetAttr_noNewError() {
        //裸值公式（不引目标值属性）不触发本规则
        indicator("ia").setScoreformula("{grp.unit.item.ia.score}");
        PerfValidateReport r = run();
        assertFalse(messages(r, "E5").stream().anyMatch(m -> m.contains("三级目标值")),
                "裸值公式不应触发目标值覆盖校验:" + messages(r, "E5"));
    }

    /*---------------- 动态行行模板 {row.值.attr} 目标值完整性 ----------------*/

    /** 把首个挂接改成动态行 expr，tpl 由调用方给定 */
    private void makeDynamicRowExpr(String tpl) {
        PerfGitem gi = gitems.get(0);
        gi.setDynamicadd("1");
        gi.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"" + tpl + "\"}");
    }

    @Test
    void e5_rowExprReferencesMissingTargetval() {
        //动态行公式引目标值但 TARGETJSON 全空 → E5，文案转义为值槽中文名"得分"
        makeDynamicRowExpr("{row.score.targetval}");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("动态行公式") && m.contains("得分") && m.contains("目标值")),
                "动态行缺目标值应报 E5 并转义值槽名:" + messages(r, "E5"));
    }

    @Test
    void e5_rowExprWithTargetConfigured_passes() {
        makeDynamicRowExpr("{row.score.targetval}");
        gitems.get(0).setTargetjson("{\"score\":{\"target\":100}}");
        PerfValidateReport r = run();
        assertFalse(messages(r, "E5").stream().anyMatch(m -> m.contains("动态行公式")),
                "配齐目标值后不应再报动态行目标值 E5:" + messages(r, "E5"));
    }

    @Test
    void e5_rowExprBareValue_noTargetRequirement() {
        //行模板只用裸值 {row.score}（不挂目标值属性）→ 不触发目标值必填
        makeDynamicRowExpr("{row.score}");
        PerfValidateReport r = run();
        assertFalse(messages(r, "E5").stream().anyMatch(m -> m.contains("动态行公式")),
                "裸值行模板不应触发目标值校验:" + messages(r, "E5"));
    }

    /** 纯收集评价组夹具：评价组+本人单元+仅文本值指标（结构完整但无计分值） */
    private void pureCollectionFixture(String groupId, String grpkey, String groupName,
                                       String parentId, int groupSort) {
        PerfGroup g = group(groupId, parentId, grpkey, groupName, "2", groupSort, new BigDecimal("0"));
        PerfEunit u = unit("unit_" + groupId, groupId, "u_" + grpkey, groupName + "单元", 1,
                new BigDecimal("100"));
        u.setEvaltype("1");
        u.setEvalref("NONE");
        u.setFailsafe("2");
        u.setAnonymous("0");
        u.setUnitaggr("avg");
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind_" + groupId);
        ind.setState("1");
        ind.setIndkey("itxt_" + grpkey);
        ind.setName(groupName + "内容");
        indicators.add(ind);
        ivalue("iv_" + groupId, ind.getId(), "content", "文本内容", "1");
        PerfGitem gi = new PerfGitem();
        gi.setId("gi_" + groupId);
        gi.setState("1");
        gi.setProjectid("p1");
        gi.setGroupid(groupId);
        gi.setIndid(ind.getId());
        gi.setWeight(new BigDecimal("100"));
        gi.setDynamicadd("0");
        gi.setVeto("0");
        gi.setSortcode(1);
        gitems.add(gi);
    }

    @Test
    void e5_formulaReferenceScorableChildAllowed() {
        //可出分评价组（基线 g1 带 3 个数字指标）被根公式引用：不报 E5
        root.setChildaggr("formula");
        root.setFormula("{grp.g002.total} * {sheet.coef}");
        PerfValidateReport r = run();
        assertFalse(codes(r, true).contains("E5"), "可出分子组公式不应报 E5:" + messages(r, "E5"));
    }

    @Test
    void e5_formulaReferencePureCollectionChild() {
        //纯收集评价组（唯一指标仅文本值）：根公式引用即 E5 点名
        pureCollectionFixture("grp_gc", "g005", "合理化建议", "grp_root", 2);
        root.setChildaggr("formula");
        root.setFormula("{grp.g002.total} + {grp.g005.total}");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("纯收集") && m.contains("合理化建议")),
                "应点名纯收集子组:" + messages(r, "E5"));
    }

    @Test
    void e5_formulaReferenceAggregateOfPureCollection() {
        //聚合子组整棵子树只有纯收集评价组：根公式引用该聚合组同样 E5（点名直接子组名）
        group("grp_g2", "grp_root", "g003", "建议聚合", "1", 2, new BigDecimal("0"));
        pureCollectionFixture("grp_g3", "g004", "建议组", "grp_g2", 1);
        root.setChildaggr("formula");
        root.setFormula("{grp.g003.total}");
        PerfValidateReport r = run();
        assertTrue(messages(r, "E5").stream()
                        .anyMatch(m -> m.contains("纯收集") && m.contains("建议聚合")),
                "应点名纯收集聚合子组:" + messages(r, "E5"));
    }

    /*--------------------------------- E6 目标值/档分 ---------------------------------*/

    @Test
    void e6_targetDeadKey() {
        gitems.get(0).setTargetjson("{\"nope\":{\"base\":1}}");
        assertHas(run(), "E6", true);
    }

    @Test
    void e6_mapjsonOptionMissingScore() {
        //选项型值两活选项，MAPJSON 只覆盖其一 → 反向全覆盖失败
        PerfGitem gi = optionGitem();
        gi.setMapjson("{\"score\":{\"opt_aaaaaaaa\":{\"score\":100}}}");
        assertHas(run(), "E6", true);
    }

    /*--------------------------------- E7 单元 ---------------------------------*/

    @Test
    void e7_showunitsLaterSibling() {
        //两单元各 50；u1（sort1）引用后排 u2（sort2）非法
        u1.setWeight(new BigDecimal("50"));
        PerfEunit u2 = unit("unit_u2", "grp_g1", "u002", "领导评", 2, new BigDecimal("50"));
        u2.setEvaltype("1");
        u2.setEvalref("NONE");
        u2.setFailsafe("2");
        u2.setAnonymous("0");
        u2.setUnitaggr("avg");
        u1.setShowunits("[\"u002\"]");
        assertHas(run(), "E7", true);
    }

    @Test
    void e7_ratableDeadGitem() {
        u1.setRatablejson("{\"gi_dead\":{\"values\":[\"score\"]}}");
        assertHas(run(), "E7", true);
    }

    @Test
    void e7_ratableNoFillableValue() {
        //全部挂接都被覆盖且无可填值（纯回显）→ 单元整体至少一个可填值
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < gitems.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            //values 空=纯回显（归一口径剔除，此处直接给空 values 原始串）
            sb.append('"').append(gitems.get(i).getId()).append("\":{\"values\":[]}");
        }
        sb.append('}');
        u1.setRatablejson(sb.toString());
        assertHas(run(), "E7", true);
    }

    @Test
    void e7_windowErrorIssueCollectedAndLocatedToUnit() {
        //F2c-1：窗口形状 ERROR 由共享件产出，E7 收集进错误桶并正确定位到单元
        when(windowDependencyValidator.validate(any(), any())).thenReturn(List.of(
                new PerfWindowDependencyValidator.Issue("E7", "单元「自评」评价窗口起偏移不能晚于止偏移",
                        PerfWindowDependencyValidator.Severity.ERROR, u1.getId(), u1.getGroupid())));
        PerfValidateReport r = run();
        PerfValidateFinding hit = r.getErrors().stream()
                .filter(f -> "E7".equals(f.getCode()) && f.getMessage().contains("自评"))
                .findFirst().orElse(null);
        assertTrue(hit != null, "共享件 ERROR issue 应进错误桶:" + r.getErrors());
        assertEquals("unit", hit.getLoc().getType());
        assertEquals(u1.getId(), hit.getLoc().getId());
    }

    @Test
    void e7_windowWarningIssueGoesToWarningBucket() {
        //D-25：时序冲突 W14/循环依赖 W15 为 WARNING，进警告桶不拦启动；定位到评价组
        when(windowDependencyValidator.validate(any(), any())).thenReturn(List.of(
                new PerfWindowDependencyValidator.Issue("W15", "只读引用分组存在循环依赖",
                        PerfWindowDependencyValidator.Severity.WARNING, null, g1.getId())));
        PerfValidateReport r = run();
        PerfValidateFinding hit = r.getWarnings().stream()
                .filter(f -> "W15".equals(f.getCode()) && f.getMessage().contains("循环依赖"))
                .findFirst().orElse(null);
        assertTrue(hit != null, "共享件 WARNING issue 应进警告桶:" + r.getWarnings());
        assertEquals("group", hit.getLoc().getType());
        assertEquals(g1.getId(), hit.getLoc().getId());
        //WARNING 不产生错误
        assertFalse(r.getErrors().stream().anyMatch(f -> "W15".equals(f.getCode())));
    }

    @Test
    void e7_windowNoIssuePasses() {
        //共享件零问题时不产生窗口类错误/警告（默认 stub 空列表）
        PerfValidateReport r = run();
        assertFalse(r.getErrors().stream().anyMatch(f -> f.getMessage() != null
                && (f.getMessage().contains("评价窗口") || f.getMessage().contains("窗止"))),
                "共享件零问题时不应有窗口类 E7:" + r.getErrors());
    }

    @Test
    void e7_evalrefSpecifiedUserEmpty() {
        u1.setEvaltype("5");
        u1.setEvalref("{}");
        assertHas(run(), "E7", true);
    }

    /*--------------------------------- E7b 引用组 ---------------------------------*/

    @Test
    void e7b_refGroupWithoutRow() {
        setupRefGroup(null);
        assertHas(run(), "E7b", true);
    }

    @Test
    void e7b_refProjectMissing() {
        setupRefGroup(refRow("rf1", "grp_g3", "p_missing"));
        assertHas(run(), "E7b", true);
    }

    @Test
    void e7b_refSelf() {
        setupRefGroup(refRow("rf1", "grp_g3", "p1"));
        PerfValidateReport r = run();
        assertHas(r, "E7b", true);
        //审查 L6 回归：自引是环的长度 1 形态，只出"不能引用自身"，不再刷"将形成循环"
        assertFalse(r.getErrors().stream().anyMatch((f) -> f.getMessage().contains("循环")),
                "自引不应再刷循环卡:" + r.getErrors());
    }

    /*--------------------------------- E8 等次 ---------------------------------*/

    @Test
    void e8_gradeLessThanTwo() {
        project.setGradejson("{\"grades\":[{\"key\":\"A\",\"name\":\"优\",\"sort\":1,"
                + "\"minScore\":60,\"maxScore\":null}],\"distScope\":\"1\"}");
        assertHas(run(), "E8", true);
    }

    @Test
    void e8_nogradeFlagIllegal() {
        project.setNograde("7");
        assertHas(run(), "E8", true);
    }

    /*--------------------------------- E9/E11 ---------------------------------*/

    @Test
    void e9_vetoOnWithoutRule() {
        gitems.get(0).setVeto("1");
        gitems.get(0).setVetojson("");
        assertHas(run(), "E9", true);
    }

    @Test
    void e11_indicatorDisabled() {
        indicators.get(0).setState("0");
        assertHas(run(), "E11", true);
    }

    /*--------------------------------- E12 参数 ---------------------------------*/

    @Test
    void e12_paramDuplicateInSameGroup() {
        PerfProject p2 = otherProject("p2", "pk2");
        g1.setParamjson("[{\"key\":\"pk2\",\"prokey\":\"pk2\",\"refprojectid\":\"p2\","
                + "\"instaggr\":\"avg\",\"missingpolicy\":\"skip\"},"
                + "{\"key\":\"pk2\",\"prokey\":\"pk2\",\"refprojectid\":\"p2\","
                + "\"instaggr\":\"avg\",\"missingpolicy\":\"skip\"}]");
        assertHas(run(), "E12", true);
    }

    /*--------------------------------- W 提醒 ---------------------------------*/

    @Test
    void w1_numberValueNotInFormula() {
        //指标甲：两数字值 score+aux，公式只引 score → aux 报 W1（夹具 indid=ind_gi_a）
        ivalues.removeIf(v -> "ind_gi_a".equals(v.getIndid()));
        ivalue("iv_a1", "ind_gi_a", "score", "得分", "3");
        ivalue("iv_a2", "ind_gi_a", "aux", "佐证值", "3");
        indicators.get(0).setScoreformula("{grp.unit.item.ia.score}");
        PerfValidateReport r = run();
        assertHas(r, "W1", false);
        //R27 文案：指明公式来源与引用值，并给出佐证值消除途径
        assertTrue(r.getWarnings().stream().anyMatch(w -> "W1".equals(w.getCode())
                        && w.getMessage().contains("指标库公式") && w.getMessage().contains("佐证值")),
                "W1 文案应含公式来源与佐证值指引");
    }

    @Test
    void w1_assistValueNotWarned() {
        //佐证值（ISASSIST=1）不参与得分属预期配置 → 不再报 W1（R27）
        ivalues.removeIf(v -> "ind_gi_a".equals(v.getIndid()));
        ivalue("iv_a1", "ind_gi_a", "score", "得分", "3");
        ivalue("iv_a2", "ind_gi_a", "aux", "佐证值", "3").setIsassist("1");
        indicators.get(0).setScoreformula("{grp.unit.item.ia.score}");
        assertFalse(codes(run(), false).contains("W1"), "佐证值不应报 W1");
    }

    @Test
    void w1_judgedByEffectiveOverrideFormula() {
        //库公式只引 score、挂接覆盖公式引 score+aux → 生效=覆盖（R13），aux 参与得分不报 W1
        ivalues.removeIf(v -> "ind_gi_a".equals(v.getIndid()));
        ivalue("iv_a1", "ind_gi_a", "score", "得分", "3");
        ivalue("iv_a2", "ind_gi_a", "aux", "佐证值", "3");
        indicators.get(0).setScoreformula("{grp.unit.item.ia.score}");
        gitems.get(0).setScoreformula("{grp.unit.item.ia.score} + {grp.unit.item.ia.aux}");
        assertFalse(codes(run(), false).contains("W1"), "覆盖公式引用了该值，不应按库公式误报");
    }

    @Test
    void w2_tooFewIndicators() {
        gitems.removeIf(gi -> "gi_b".equals(gi.getId()) || "gi_c".equals(gi.getId()));
        ivalues.removeIf(v -> "ind_gi_b".equals(v.getIndid()) || "ind_gi_c".equals(v.getIndid()));
        indicators.removeIf(i -> "ib".equals(i.getIndkey()) || "ic".equals(i.getIndkey()));
        gitems.get(0).setWeight(new BigDecimal("100"));
        assertHas(run(), "W2", false);
    }

    @Test
    void w3_singleIndicatorOverHalf() {
        gitems.get(0).setWeight(new BigDecimal("60"));
        gitems.get(1).setWeight(new BigDecimal("30"));
        gitems.get(2).setWeight(new BigDecimal("10"));
        assertHas(run(), "W3", false);
    }

    @Test
    void w4_nullWeight() {
        g1.setWeight(null);
        PerfValidateReport r = run();
        assertHas(r, "W4", false);
    }

    @Test
    void orgSegmentDoesNotProduceInstitutionWarning() {
        //个人考核允许按机构分段，不再提示为机构考核能力
        project.setGradejson(GRADE_OK
                .replace("\"distScope\":\"1\"", "\"distScope\":\"2\"")
                .replace("\"rounding\"", "\"segmentOrgs\":[{\"id\":\"o1\",\"name\":\"单位一\","
                        + "\"treecode\":\"/o1/\"}],\"rounding\""));
        PerfValidateReport r = run();
        assertFalse(codes(r, false).contains("W6"));
    }

    @Test
    void w8_paramProjectMissing() {
        g1.setParamjson("[{\"key\":\"pgone\",\"prokey\":\"pgone\",\"refprojectid\":\"p_missing\","
                + "\"instaggr\":\"avg\",\"missingpolicy\":\"skip\"}]");
        PerfValidateReport r = run();
        assertHas(r, "W8", false);
        assertFalse(codes(r, true).contains("E12"));
    }

    @Test
    void w10_countRatioWithoutMaxScore() {
        u1.setUnitaggr("{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertHas(run(), "W10", false);
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfValidateReport run() {
        return validator.validate("p1");
    }

    private PerfGroup group(String id, String parentId, String grpkey, String name,
                            String type, int sort, BigDecimal weight) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid("p1");
        g.setParentid(parentId);
        g.setTreecode(id);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setGrouptype(type);
        g.setSortcode(sort);
        g.setWeight(weight);
        g.setChildaggr("weighted_sum");
        groups.add(g);
        return g;
    }

    private PerfEunit unit(String id, String groupId, String unitkey, String name,
                           int sort, BigDecimal weight) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setState("1");
        u.setProjectid("p1");
        u.setGroupid(groupId);
        u.setUnitkey(unitkey);
        u.setName(name);
        u.setSortcode(sort);
        u.setWeight(weight);
        u.setItemagg("weighted_sum");//P4-F0：票内汇总在单元上
        units.add(u);
        return u;
    }

    private void gitemWithIndicator(String giId, String indkey, String indName, BigDecimal weight) {
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind_" + giId);
        ind.setState("1");
        ind.setIndkey(indkey);
        ind.setName(indName);
        indicators.add(ind);
        ivalue("iv_" + giId, ind.getId(), "score", "得分", "3");

        PerfGitem gi = new PerfGitem();
        gi.setId(giId);
        gi.setState("1");
        gi.setProjectid("p1");
        gi.setGroupid("grp_g1");
        gi.setIndid(ind.getId());
        gi.setWeight(weight);
        gi.setDynamicadd("0");
        gi.setVeto("0");
        gi.setSortcode(gitems.size() + 1);
        gitems.add(gi);
    }

    private PerfIvalue ivalue(String id, String indid, String valuekey, String name, String valuetype) {
        PerfIvalue v = new PerfIvalue();
        v.setId(id);
        v.setState("1");
        v.setIndid(indid);
        v.setValuekey(valuekey);
        v.setName(name);
        v.setValuetype(valuetype);
        v.setScale(2);
        ivalues.add(v);
        return v;
    }

    /** 选项型指标挂接（值 score，两选项），挂入 g1 */
    private PerfGitem optionGitem() {
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind_opt");
        ind.setState("1");
        ind.setIndkey("io");
        ind.setName("选项指标");
        indicators.add(ind);
        PerfIvalue v = ivalue("iv_opt", "ind_opt", "score", "评级", "11");
        v.setOptions("[{\"label\":\"好\",\"value\":\"opt_aaaaaaaa\",\"score\":100},"
                + "{\"label\":\"差\",\"value\":\"opt_bbbbbbbb\",\"score\":0}]");

        PerfGitem gi = new PerfGitem();
        gi.setId("gi_opt");
        gi.setState("1");
        gi.setProjectid("p1");
        gi.setGroupid("grp_g1");
        gi.setIndid("ind_opt");
        gi.setWeight(BigDecimal.ZERO);
        gi.setDynamicadd("0");
        gi.setVeto("0");
        gi.setSortcode(gitems.size() + 1);
        gitems.add(gi);
        return gi;
    }

    private PerfProject otherProject(String id, String prokey) {
        PerfProject p = new PerfProject();
        p.setId(id);
        p.setProkey(prokey);
        p.setName(prokey);
        p.setState("1");
        projectById.put(id, p);
        return p;
    }

    /** 加引用组 g3（root 下，权重 30；g1 调成 70），可选挂 1 条引用行（权重 100） */
    private void setupRefGroup(PerfGroupRefproject row) {
        g1.setWeight(new BigDecimal("70"));
        PerfGroup g3 = group("grp_g3", "grp_root", "g003", "引用组", "3", 2, new BigDecimal("30"));
        if (row != null) {
            refs.add(row);
        }
    }

    private PerfGroupRefproject refRow(String id, String groupId, String refProjectId) {
        PerfGroupRefproject r = new PerfGroupRefproject();
        r.setId(id);
        r.setState("1");
        r.setProjectid("p1");
        r.setGroupid(groupId);
        r.setRefprojectid(refProjectId);
        r.setInstaggr("avg");
        r.setMissingpolicy("skip");
        r.setWeight(new BigDecimal("100"));
        r.setSortcode(1);
        return r;
    }

    /*--------------------------------- 断言 ---------------------------------*/

    private List<String> codes(PerfValidateReport r, boolean error) {
        return (error ? r.getErrors() : r.getWarnings()).stream().map(PerfValidateFinding::getCode).toList();
    }

    private List<String> messages(PerfValidateReport r, String code) {
        return r.getErrors().stream().filter(f -> code.equals(f.getCode()))
                .map(PerfValidateFinding::getMessage).toList();
    }

    private void assertHas(PerfValidateReport r, String code, boolean error) {
        assertTrue(codes(r, error).contains(code),
                () -> "期望报告含 " + code + "，实际 errors=" + codes(r, true) + " warnings=" + codes(r, false));
    }

    /*--------------------------------- E7 F6-4 数据提取单元 ---------------------------------*/

    /** 把存量单元夹具改成 7 型提取单元（含服务端钉死的隐藏控件规范值） */
    private void makeExtractUnit(PerfEunit u, String evalref) {
        u.setEvaltype("7");
        u.setEvalref(evalref);
        u.setFailsafe("1");
        u.setAnonymous("0");
        u.setUnitaggr("avg");
        u.setRatablejson(null);
    }

    /** v3 提取配置（单挂接单值） */
    private String extractEvalRef(String gitemId, String valuekey, String aggr) {
        return "{\"name\":\"ERP 推送\",\"items\":{\"" + gitemId + "\":{\"values\":{\""
                + valuekey + "\":{\"aggr\":\"" + aggr + "\",\"missing\":\"block\",\"defval\":null}}}}}";
    }

    private PerfDataRegister numberRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegname("数字注册行");
        r.setValuetype("3");
        r.setScale(2);
        r.setMinval(BigDecimal.ZERO);
        r.setMaxval(new BigDecimal("100"));
        return r;
    }

    @Test
    void e7_validExtractUnit_noErrors() {
        makeExtractUnit(u1, extractEvalRef("gi_a", "score", "sum"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(), "合法提取单元不应有错误:" + r.getErrors());
    }

    @Test
    void e7_extractWithoutRegisterRow() {
        makeExtractUnit(u1, extractEvalRef("gi_a", "score", "sum"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of());
        PerfValidateReport r = run();
        assertHas(r, "E7", true);
        assertTrue(messages(r, "E7").stream().anyMatch(m -> m.contains("数据注册行")),
                "应报注册行缺失:" + messages(r, "E7"));
    }

    @Test
    void e7_sharedGitemAcrossTwoExtractUnitsAllowed() {
        //F6-5（2026-11-18 拍板放开 D-12）：两个 7 型单元接管同一指标不再报错，各出各票按单元权重合并
        makeExtractUnit(u1, extractEvalRef("gi_a", "score", "sum"));
        PerfEunit u2 = unit("unit_u2", "grp_g1", "u002", "外部2", 2, BigDecimal.ZERO);
        makeExtractUnit(u2, extractEvalRef("gi_a", "score", "avg"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(),
                "共评同一指标不应有错误（D-12 已放开）:" + r.getErrors());
    }

    @Test
    void e7_manualUnitUniverseMayOverlapExtraction() {
        //D-12 放开：人工单元缺省宇宙=全值可评，与提取单元接管的 gi_a 重叠不再报错（u1 夹具保持本人型全值可评）
        PerfEunit u2 = unit("unit_u2", "grp_g1", "u002", "外部2", 2, BigDecimal.ZERO);
        makeExtractUnit(u2, extractEvalRef("gi_a", "score", "sum"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertFalse(messages(r, "E7").stream()
                .anyMatch(m -> m.contains("可评宇宙仍含已被数据提取单元接管")
                        || m.contains("同一指标只能归一个单元负责")),
                "D-12 已放开，共评不应再报互斥:" + messages(r, "E7"));
    }

    /*--------------------------------- F7 共评组（GROUPTYPE=4）定义层 ---------------------------------*/

    /** 在合法基线（root+g1）上追加一个最小合法共评组 g4（本人单元+1 数字挂接），返回其单元 */
    private PerfEunit buildSharedBed() {
        group("grp_g4", "grp_root", "g004", "共评组", "4", 2, BigDecimal.ZERO);
        PerfEunit u4 = unit("unit_u4", "grp_g4", "u004", "共评通道", 1, null);
        u4.setEvaltype("1");
        u4.setEvalref("NONE");
        u4.setFailsafe("1");
        u4.setAnonymous("0");
        u4.setUnitaggr("avg");
        PerfIndicator ind4 = new PerfIndicator();
        ind4.setId("ind_g4");
        ind4.setState("1");
        ind4.setIndkey("sh");
        indicators.add(ind4);
        ivalue("iv_g4", "ind_g4", "score", "得分", "3");
        PerfGitem gi4 = new PerfGitem();
        gi4.setId("gi4");
        gi4.setState("1");
        gi4.setProjectid("p1");
        gi4.setGroupid("grp_g4");
        gi4.setIndid("ind_g4");
        gi4.setWeight(new BigDecimal("100"));
        gi4.setDynamicadd("0");
        gi4.setVeto("0");
        gitems.add(gi4);
        return u4;
    }

    @Test
    void sharedGroup_validScheme_noErrors() {
        buildSharedBed();
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(), "合法共评组方案不应有错误:" + codes(r, true));
    }

    @Test
    void sharedGroup_rejectsType6_allowsType7() {
        PerfEunit u4 = buildSharedBed();
        //6 型 360 角色组永久禁入共评组
        u4.setEvaltype("6");
        assertHas(run(), "E7", true);
        //F7-S4：7 型数据提取在共评组合法（EVALREF v3 + 启用注册行）
        makeExtractUnit(u4, extractEvalRef("gi4", "score", "sum"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(), "共评 7 型合法方案不应有错误:" + r.getErrors());
        //回到人工 1 型同样无 E7（对照，证明报错来自通道型限制而非夹具本身）
        u4.setEvaltype("1");
        u4.setEvalref("NONE");
        assertFalse(codes(run(), true).contains("E7"));
    }

    @Test
    void sharedGroup_type7RejectsSkipPolicy() {
        PerfEunit u4 = buildSharedBed();
        String skipRef = "{\"name\":\"ERP 推送\",\"items\":{\"gi4\":{\"values\":{\"score\":"
                + "{\"aggr\":\"sum\",\"missing\":\"skip\",\"defval\":null}}}}}";
        makeExtractUnit(u4, skipRef);
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertHas(r, "E7", true);
        assertTrue(messages(r, "E7").stream().anyMatch(m -> m.contains("跳过")),
                "共评 7 型 skip 策略应被拒:" + messages(r, "E7"));
    }

    @Test
    void sharedGroup_type7RejectsDynamicGitem() {
        PerfEunit u4 = buildSharedBed();
        makeExtractUnit(u4, extractEvalRef("gi4", "score", "sum"));
        gitems.stream().filter(g -> "gi4".equals(g.getId())).findFirst().orElseThrow()
                .setDynamicadd("1");
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertHas(r, "E7", true);
        assertTrue(messages(r, "E7").stream().anyMatch(m -> m.contains("动态指标")),
                "共评 7 型接管动态指标应被拒:" + messages(r, "E7"));
    }

    @Test
    void sharedGroup_duplicateExtractCoordsWarnsW16() {
        PerfEunit u4 = buildSharedBed();
        makeExtractUnit(u4, extractEvalRef("gi4", "score", "sum"));
        //同组第二个 7 型单元接管同一值槽：不硬拦，W16 提醒运行时按位次后者覆盖
        PerfEunit u5 = unit("unit_u5", "grp_g4", "u005", "提取2", 2, null);
        makeExtractUnit(u5, extractEvalRef("gi4", "score", "avg"));
        when(perfDataRegisterDao.listEnabledByIndAndValue(any(), any()))
                .thenReturn(List.of(numberRegister()));
        PerfValidateReport r = run();
        assertTrue(codes(r, true).isEmpty(), "重复接管不硬拦:" + r.getErrors());
        assertHas(r, "W16", false);
    }

    @Test
    void sharedGroup_withoutGitem_reportsE1() {
        group("grp_g4", "grp_root", "g004", "共评组", "4", 2, BigDecimal.ZERO);
        PerfEunit u4 = unit("unit_u4", "grp_g4", "u004", "共评通道", 1, null);
        u4.setEvaltype("1");
        u4.setEvalref("NONE");
        u4.setFailsafe("1");
        u4.setAnonymous("0");
        u4.setUnitaggr("avg");
        assertHas(run(), "E1", true);
    }

    @Test
    void sharedGroup_echoRowExpr_reportsE5() {
        buildSharedBed();
        PerfGitem gi4 = gitems.stream().filter(g -> "gi4".equals(g.getId())).findFirst().orElseThrow();
        gi4.setDynamicadd("1");
        gi4.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}+{echo.score}\"}");
        assertHas(run(), "E5", true);
    }
}
