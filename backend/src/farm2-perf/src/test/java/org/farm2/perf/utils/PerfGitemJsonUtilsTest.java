package org.farm2.perf.utils;

import org.farm2.perf.domain.PerfIvalue;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfGitemJsonUtils F4a 校验分支测试：
 * DYNAMICADD×AGGRFUNC 勾稽拒 expr:（P2-23）、
 * TARGETJSON 键=现存数字值/精度≤SCALE/失效键拒绝（§5.3，E6 同口径）。
 *
 * @author farm2-perf
 */
class PerfGitemJsonUtilsTest {

    private PerfIvalue numValue(String key, Integer scale) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("3");
        v.setScale(scale);
        return v;
    }

    private PerfIvalue textValue(String key) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("1");
        return v;
    }

    /*------------ DYNAMICADD×AGGRFUNC ------------*/

    @Test
    void dynamicOffForcesAggrNull() {
        //DYNAMICADD=0 强制空（即使绕传 aggrfunc）
        assertNull(PerfGitemJsonUtils.checkDynamicAggr("0", "sum", null));
        assertNull(PerfGitemJsonUtils.checkDynamicAggr(null, null, null));
    }

    @Test
    void dynamicOnRequiresWhitelistedFunc() {
        assertEquals("sum", PerfGitemJsonUtils.checkDynamicAggr("1", "sum", null));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", null, null));
        //旧 expr: 前缀形态不是合法 JSON，按非法聚合拒绝（P3-F0 起合法形态为 JSON 对象）
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", "expr:sum(a)", null));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", "median", null));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("3", "sum", null));
    }

    /*------------ 行级 expr 模板（P3-F0，详设 §5.2）------------*/

    private String rowExpr(String aggr, String tpl) {
        return "{\"fn\":\"expr\",\"aggr\":\"" + aggr + "\",\"tpl\":\"" + tpl + "\"}";
    }

    private List<PerfIvalue> rowExprValues() {
        return List.of(numValue("qty_score", 2), numValue("weight", 2), textValue("content"));
    }

    @Test
    void rowExprAcceptsValidTemplates() {
        List<PerfIvalue> values = rowExprValues();
        //00 号刚需：行评分×行权重求和
        String out = PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.qty_score} * {row.weight}"), values);
        assertTrue(out.contains("\"fn\":\"expr\""));
        assertTrue(out.contains("\"aggr\":\"sum\""));
        assertTrue(out.contains("{row.qty_score} * {row.weight}"));
        //四枚举外层聚合均可
        for (String aggr : new String[]{"sum", "avg", "max", "min"}) {
            assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr(aggr, "{row.qty_score}"), values));
        }
        //三级目标值属性（attr 仅数字型值）
        assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "if({row.qty_score}>={row.qty_score.targetval},100,0)"), values));
        //白名单标量函数（case_range/count/嵌套算术；case_range 6 参=x,v0,t1,v1,t2,v2）
        assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("avg", "case_range({row.qty_score},60,80,80,100,100)"), values));
        assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "count({row.qty_score},{row.weight})"), values));
        //P4：行间聚合变量 {rows.值key.sum/avg/max/min}（动态权重归一化场景）
        for (String fn : new String[]{"sum", "avg", "max", "min"}) {
            assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                    rowExpr("sum", "{row.qty_score}*{row.weight}/{rows.weight." + fn + "}"), values));
        }
        //P4-echo：回显源简写（职次最近源）与限定源（echo.单元key.x）四种形态
        assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{row.qty_score}*{echo.weight}/{echo.rows.weight.sum}"), values));
        for (String fn : new String[]{"sum", "avg", "max", "min"}) {
            assertNotNull(PerfGitemJsonUtils.checkDynamicAggr("1",
                    rowExpr("sum", "{echo.self.weight}/{echo.self.rows.weight." + fn + "}"), values));
        }
    }

    @Test
    void rowExprRejectsBadEchoRefs() {
        List<PerfIvalue> values = rowExprValues();
        //值 key 不是本指标数字值（简写/限定源同拒）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{echo.nope}"), values));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{echo.self.nope}"), values));
        //文本值仅供只读回显，不进公式
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{echo.content}"), values));
        //行间聚合缺函数（{echo.rows.x} 形态）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{echo.rows.weight}"), values));
        //聚合词非法
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{echo.self.rows.weight.count}"), values));
    }

    @Test
    void rowExprRejectsBadRowsAggregate() {
        List<PerfIvalue> values = rowExprValues();
        //聚合词非法（count 未开放）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{row.qty_score}/{rows.weight.count}"), values));
        //值 key 不是本指标数字值
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{row.qty_score}/{rows.nope.sum}"), values));
        //文本值不能做行间聚合
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkDynamicAggr("1",
                rowExpr("sum", "{row.qty_score}/{rows.content.sum}"), values));
    }

    @Test
    void rowExprRejectsInvalidJsonAndShape() {
        List<PerfIvalue> values = rowExprValues();
        //坏 JSON / fn 缺失或非 expr / 外层聚合非法 / tpl 空
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkRowExpr("{not-json", values));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkRowExpr(rowExpr("sum", "{row.qty_score}").replace("\"expr\"", "\"sum\""), values));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("median", "{row.qty_score}"), values));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "  "), values));
        //超长
        String tooLong = "{row.qty_score}" + "x".repeat(2048);
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", tooLong), values));
    }

    @Test
    void rowExprRejectsUnknownValuesAndAttrs() {
        List<PerfIvalue> values = rowExprValues();
        //值 key 不存在
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.notexist}"), values));
        //文本型值不能进行级运算
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.content}"), values));
        //未知 attr（unit 不属行模板三属性）
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.qty_score.unit}"), values));
        //非 row 根变量
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{grp.g001.total}"), values));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{sheet.coef}"), values));
    }

    @Test
    void rowExprRejectsBadFunctionsAndBrackets() {
        List<PerfIvalue> values = rowExprValues();
        //集合策略函数不进公式
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "trimmean({row.qty_score},1)"), values));
        //事件函数不属行模板世界
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "has_event('X')"), values));
        //大写函数名按未注册拒
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "SUM({row.qty_score})"), values));
        //括号/花括号不配对
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "({row.qty_score}*2"), values));
        //少右花括号
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.qty_score"), values));
        assertThrows(RuntimeException.class,
                () -> PerfGitemJsonUtils.checkDynamicAggr("1", rowExpr("sum", "{row.qty_score * 2}"), values));
    }

    /*------------ TARGETJSON ------------*/

    @Test
    void targetjsonBlankNormalizesNull() {
        List<PerfIvalue> values = List.of(numValue("value", 2));
        assertNull(PerfGitemJsonUtils.normalizeTargetjson(null, values));
        assertNull(PerfGitemJsonUtils.normalizeTargetjson("", values));
        assertNull(PerfGitemJsonUtils.normalizeTargetjson("{}", values));
        //全空档条目剔除后归一 null
        assertNull(PerfGitemJsonUtils.normalizeTargetjson("{\"value\":{}}", values));
    }

    @Test
    void targetjsonNormalizesAndKeepsOrder() {
        List<PerfIvalue> values = List.of(numValue("value", 2), numValue("hours", 0));
        String out = PerfGitemJsonUtils.normalizeTargetjson(
                "{\"value\":{\"base\":60,\"target\":80.50,\"stretch\":null}}", values);
        assertEquals("{\"value\":{\"base\":60,\"target\":80.5}}", out);
        //整数精度值可带 0 位小数
        String out2 = PerfGitemJsonUtils.normalizeTargetjson("{\"hours\":{\"target\":40}}", values);
        assertEquals("{\"hours\":{\"target\":40}}", out2);
    }

    @Test
    void targetjsonRejectsDeadKey() {
        //失效键（指标值定义变更）保存期拒绝，E6 同口径
        List<PerfIvalue> values = List.of(numValue("value", 2));
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("{\"ghost\":{\"target\":80}}", values));
        assertTrue(ex.getMessage().contains("ghost"));
    }

    @Test
    void targetjsonRejectsNonNumericKey() {
        //非数字值不出键
        List<PerfIvalue> values = List.of(numValue("value", 2), textValue("comment"));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("{\"comment\":{\"target\":80}}", values));
    }

    @Test
    void targetjsonRejectsOverScale() {
        //小数位≤该值 SCALE
        List<PerfIvalue> values = List.of(numValue("value", 2), numValue("hours", 0));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("{\"value\":{\"target\":80.123}}", values));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("{\"hours\":{\"target\":40.5}}", values));
    }

    @Test
    void targetjsonRejectsMalformed() {
        List<PerfIvalue> values = List.of(numValue("value", 2));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("not-json", values));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeTargetjson("{\"value\":{\"target\":\"abc\"}}", values));
    }

    /*------------ MAPJSON（F4b §5.4，P2-24/25） ------------*/

    private PerfIvalue optionValue(String key, String optionsJson) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("11");
        v.setOptions(optionsJson);
        return v;
    }

    private static final String OPTS = "[{\"label\":\"优\",\"value\":\"opt_a\",\"score\":100},"
            + "{\"label\":\"良\",\"value\":\"opt_b\",\"score\":80}]";

    @Test
    void mapjsonBlankNormalizesNull() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        assertNull(PerfGitemJsonUtils.normalizeMapjson(null, values));
        assertNull(PerfGitemJsonUtils.normalizeMapjson("", values));
        assertNull(PerfGitemJsonUtils.normalizeMapjson("{}", values));
    }

    @Test
    void mapjsonNormalizesScoreAndBars() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //score 必填（P2-25）、允许负数、≤2 位；bars 空不落键、非空落键
        String out = PerfGitemJsonUtils.normalizeMapjson(
                "{\"grade\":{\"opt_a\":{\"score\":100,\"bars\":\"\"},"
                        + "\"opt_b\":{\"score\":-5.50,\"bars\":\"师德失范\"}}}", values);
        assertEquals("{\"grade\":{\"opt_a\":{\"score\":100},"
                + "\"opt_b\":{\"score\":-5.5,\"bars\":\"师德失范\"}}}", out);
    }

    @Test
    void mapjsonRejectsDeadValueKeyAndDeadOption() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //失效指标值键
        RuntimeException ex1 = assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeMapjson("{\"ghost\":{\"opt_a\":{\"score\":1}}}", values));
        assertTrue(ex1.getMessage().contains("ghost"));
        //失效档（选项已从指标定义删除）——不静默删，红行人工消解
        RuntimeException ex2 = assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeMapjson(
                        "{\"grade\":{\"opt_a\":{\"score\":1},\"opt_z\":{\"score\":2}}}", values));
        assertTrue(ex2.getMessage().contains("opt_z"));
    }

    @Test
    void mapjsonRejectsNonOptionValue() {
        List<PerfIvalue> values = List.of(numValue("value", 2));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeMapjson("{\"value\":{\"opt_a\":{\"score\":1}}}", values));
    }

    @Test
    void mapjsonRequiresScoreAndScale() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //档分一刀切必填（P2-25）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.normalizeMapjson(
                "{\"grade\":{\"opt_a\":{\"score\":null},\"opt_b\":{\"score\":80}}}", values));
        //≤2 位
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.normalizeMapjson(
                "{\"grade\":{\"opt_a\":{\"score\":80.123},\"opt_b\":{\"score\":80}}}", values));
    }

    @Test
    void mapjsonRequiresFullCoverageOfLiveOptions() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //反向全覆盖（P2-24②）：活选项漏配拒绝（新选项须经配置窗自动补行）
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.normalizeMapjson("{\"grade\":{\"opt_a\":{\"score\":100}}}", values));
        assertTrue(ex.getMessage().contains("opt_b"));
        //多选项值整值缺键同样拒绝（只配其一）
        List<PerfIvalue> two = List.of(optionValue("grade", OPTS), optionValue("level", OPTS));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.normalizeMapjson(
                "{\"grade\":{\"opt_a\":{\"score\":100},\"opt_b\":{\"score\":80}}}", two));
    }

    @Test
    void mapjsonRejectsOverlongBars() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.normalizeMapjson(
                "{\"grade\":{\"opt_a\":{\"score\":1,\"bars\":\"x\".repeat(501)},"
                        + "\"opt_b\":{\"score\":2}}}", values));
    }

    /*------------ 跨级加减分（2026-10-29 拍板由"否决权"泛化；E9 同口径） ------------*/

    /**作用域链：本组 g1（上限 100）→根组 root（上限 100）*/
    private List<org.farm2.perf.domain.PerfGroup> chain() {
        org.farm2.perf.domain.PerfGroup eval = new org.farm2.perf.domain.PerfGroup();
        eval.setId("g1");
        eval.setName("业绩组");
        eval.setMaxscore(new BigDecimal("100"));
        org.farm2.perf.domain.PerfGroup root = new org.farm2.perf.domain.PerfGroup();
        root.setId("root");
        root.setName("总分");
        root.setMaxscore(new BigDecimal("100"));
        return List.of(eval, root);
    }

    @Test
    void vetoOffForcesConfigNull() {
        assertNull(PerfGitemJsonUtils.checkVeto("0", "{\"trigger\":{}}", List.of(), chain()));
        assertNull(PerfGitemJsonUtils.checkVeto(null, null, List.of(), chain()));
    }

    @Test
    void vetoOnRequiresConfig() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.checkVeto("1", null, values, chain()));
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.checkVeto("1", "not-json", values, chain()));
    }

    @Test
    void vetoNormalizesOptionTriggerWithAddAction() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //选项触发+加减分（正负皆可：-20=扣 20）
        String out = PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},"
                        + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":-20}}",
                values, chain());
        assertEquals("{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},"
                + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":-20},\"review\":false}", out);
    }

    @Test
    void vetoNumberTriggerRange() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS), numValue("complaints", 0));
        //数值触发：投诉≥1 即命中（下限闭区间）
        String out = PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"complaints\",\"min\":1},"
                        + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":-10}}",
                values, chain());
        assertTrue(out.contains("\"min\":1"));
        //仅上限/两端齐全也合法
        assertNotNull(PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"complaints\",\"max\":0},"
                        + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":5}}", values, chain()));
        //两端全空拒绝；min>max 拒绝；非数字型值拒绝
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"complaints\"},"
                        + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":5}}", values, chain()));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"complaints\",\"min\":5,\"max\":1},"
                        + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":5}}", values, chain()));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"grade\",\"min\":1},"
                        + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":5}}", values, chain()));
    }

    @Test
    void vetoReviewTrueAllowsPureMarking() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        String out = PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_b\"},\"review\":true}",
                values, chain());
        assertTrue(out.contains("\"review\":true"));
        assertTrue(!out.contains("action"));
    }

    @Test
    void vetoRejectsDeadTriggerOption() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //触发选项已从指标定义删除
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_z\"},"
                        + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":-1}}", values, chain()));
        //触发值不存在
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"ghost\",\"optValue\":\"opt_a\"},"
                        + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":-1}}", values, chain()));
        //type 只支持 option/number
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"event\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"}}",
                values, chain()));
    }

    @Test
    void vetoActionBounds() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        String head = "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},";
        //review=false 时 action 必填
        assertThrows(RuntimeException.class, () ->
                PerfGitemJsonUtils.checkVeto("1", head + "}", values, chain()));
        //add 值≠0（正加负减）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":0}}", values, chain()));
        //setto 非负；上限按作用域组 MAXSCORE（root=100：120 拒、80 过）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"root\",\"op\":\"setto\",\"value\":120}}", values, chain()));
        assertNotNull(PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"root\",\"op\":\"setto\",\"value\":80}}", values, chain()));
        //setto 负数拒
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"root\",\"op\":\"setto\",\"value\":-1}}", values, chain()));
        //作用域必须是祖先链上的组（sheet/group 旧枚举与链外组 ID 均拒）
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"sheet\",\"op\":\"add\",\"value\":1}}", values, chain()));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"g_outsider\",\"op\":\"add\",\"value\":1}}", values, chain()));
        //旧操作 deduct 已废弃拒收
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                head + "\"action\":{\"scope\":\"root\",\"op\":\"deduct\",\"value\":1}}", values, chain()));
    }

    @Test
    void vetoRobustnessAndActionWhitelist() {
        List<PerfIvalue> values = List.of(optionValue("grade", OPTS));
        //review 非布尔标量按 false（不泄 fastjson 异常，审查 L1）→ 无 action 被拒
        RuntimeException ex = assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},"
                        + "\"review\":\"yes\"}", values, chain()));
        assertTrue(ex.getMessage().contains("必须配置操作"));
        //action 多余键不落库（白名单三键重建归一，审查 L1）
        String out = PerfGitemJsonUtils.checkVeto("1",
                "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"grade\",\"optValue\":\"opt_a\"},"
                        + "\"action\":{\"scope\":\"root\",\"op\":\"add\",\"value\":-10,\"extra\":\"x\"}}",
                values, chain());
        assertTrue(!out.contains("extra"));
        assertTrue(out.contains("\"value\":-10"));
    }

    /*------------ 0/1 开关归一 ------------*/

    @Test
    void switchNormalizes() {
        assertEquals("0", PerfGitemJsonUtils.normalizeSwitch(null, "开关"));
        assertEquals("0", PerfGitemJsonUtils.normalizeSwitch("0", "开关"));
        assertEquals("1", PerfGitemJsonUtils.normalizeSwitch("1", "开关"));
        assertThrows(RuntimeException.class, () -> PerfGitemJsonUtils.normalizeSwitch("2", "开关"));
    }

    /*------------ 行模板三级目标值引用提取 ------------*/

    @Test
    void extractRowTargetRefs_threeAttrsAndDedup() {
        List<PerfGitemJsonUtils.RowTargetRef> refs = PerfGitemJsonUtils.extractRowTargetRefs(
                rowExpr("sum", "{row.qty_score.targetval}+{row.weight.baseval}-{row.weight.stretchval}"));
        assertEquals(3, refs.size());
        assertTrue(refs.contains(new PerfGitemJsonUtils.RowTargetRef("qty_score", "targetval")));
        assertTrue(refs.contains(new PerfGitemJsonUtils.RowTargetRef("weight", "baseval")));
        assertTrue(refs.contains(new PerfGitemJsonUtils.RowTargetRef("weight", "stretchval")));
        //同坐标重复只保留一条
        List<PerfGitemJsonUtils.RowTargetRef> dup = PerfGitemJsonUtils.extractRowTargetRefs(
                rowExpr("sum", "{row.qty_score.targetval}+{row.qty_score.targetval}"));
        assertEquals(1, dup.size());
    }

    @Test
    void extractRowTargetRefs_bareRowAndRowsAggIgnored() {
        //裸 row 变量（无属性）与行间聚合 rows.* 不属于三级目标值引用
        List<PerfGitemJsonUtils.RowTargetRef> refs = PerfGitemJsonUtils.extractRowTargetRefs(
                rowExpr("sum", "{row.qty_score}*{rows.weight.sum}"));
        assertTrue(refs.isEmpty());
    }

    @Test
    void extractRowTargetRefs_blankNonExprAndBadJson() {
        assertTrue(PerfGitemJsonUtils.extractRowTargetRefs(null).isEmpty());
        assertTrue(PerfGitemJsonUtils.extractRowTargetRefs("  ").isEmpty());
        //裸枚举聚合（非 expr JSON）不提取
        assertTrue(PerfGitemJsonUtils.extractRowTargetRefs("sum").isEmpty());
        //坏 JSON 安全降级为空，不抛
        assertTrue(PerfGitemJsonUtils.extractRowTargetRefs("{not-json").isEmpty());
    }
}
