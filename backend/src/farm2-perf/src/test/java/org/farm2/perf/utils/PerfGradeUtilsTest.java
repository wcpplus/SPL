package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfGradeUtils（P3-F5 v2=用户模型）：规则三分（score/rank/condition）+分支递归+定档叶。
 * 分支带 range/slot/expr，分支内容=定档或嵌套规则（无限递归）；提醒类归编辑器，本类只测硬闸。
 *
 * @author farm2-perf
 */
class PerfGradeUtilsTest {

    /** 档字典（A 最高 → D 最低） */
    private static final String DICT = """
            {"grades":[
              {"key":"A","name":"优秀","color":"#4379c6","sort":1},
              {"key":"B","name":"良好","sort":2},
              {"key":"C","name":"合格","sort":3},
              {"key":"D","name":"待改进","sort":4}
            ],"distScope":"1","unknownKey":{"x":1}""";

    /** 10 号全套：score 分数归类（<60→定D；≥60→嵌套 rank：比例名额 A10%/B20%/兜底 C） */
    private static final String TREE_10 = """
            ,"gradeTree":[
              {"type":"score","children":[
                {"range":[null,60],"node":{"type":"leaf","gradeKey":"D"}},
                {"range":[60,null],"node":{"type":"rank","children":[
                  {"slot":{"type":"ratio","maxRatio":0.1},"node":{"type":"leaf","gradeKey":"A"}},
                  {"slot":{"type":"ratio","maxRatio":0.2},"node":{"type":"leaf","gradeKey":"B"}},
                  {"slot":{"type":"rest"},"node":{"type":"leaf","gradeKey":"C"}}
                ]}}
              ]}
            ],"rounding":{"quota":"HALF_UP"},"smallSample":{"threshold":2,"action":"manual"}}""";

    private JSONObject normalize(String raw, String nograde) {
        return JSON.parseObject(PerfGradeUtils.normalize(raw, nograde));
    }

    @Test
    void nogradeForcesEmptyEnvelope() {
        JSONObject env = normalize(DICT + TREE_10, "1");
        assertTrue(env.getJSONArray("grades").isEmpty());
        assertTrue(env.getJSONArray("gradeTree").isEmpty());
        assertNull(env.get("distScope"));
        assertFalse(env.containsKey("unknownKey"));
    }

    @Test
    void validTreeCanonicalizesAndDropsUnknownKeys() {
        JSONObject env = normalize(DICT + TREE_10, "0");
        assertFalse(env.containsKey("unknownKey"));
        JSONObject score = env.getJSONArray("gradeTree").getJSONObject(0);
        assertEquals("score", score.getString("type"));
        JSONArray branches = score.getJSONArray("children");
        assertEquals(2, branches.size());
        //分支1：<60 定 D（区间保留+定档叶融合在 node）
        JSONObject b1 = branches.getJSONObject(0);
        assertEquals(0, b1.getJSONArray("range").getBigDecimal(1)
                .compareTo(new java.math.BigDecimal("60")));
        assertEquals("D", b1.getJSONObject("node").getString("gradeKey"));
        //分支2：≥60 → 嵌套 rank，三名额保序（ratio/ratio/rest），名额挂在分支上
        JSONObject rank = branches.getJSONObject(1).getJSONObject("node");
        assertEquals("rank", rank.getString("type"));
        JSONArray slots = rank.getJSONArray("children");
        assertEquals("ratio", slots.getJSONObject(0).getJSONObject("slot").getString("type"));
        assertEquals(0, slots.getJSONObject(0).getJSONObject("slot").getBigDecimal("maxRatio")
                .compareTo(new java.math.BigDecimal("0.1")));
        assertEquals("A", slots.getJSONObject(0).getJSONObject("node").getString("gradeKey"));
        assertEquals("rest", slots.getJSONObject(2).getJSONObject("slot").getString("type"));
        assertEquals("HALF_UP", env.getJSONObject("rounding").getString("quota"));
        //R42：smallSample 已移除，旧信封带该键时白名单重拼丢弃（不报错、不透传）
        assertNull(env.getJSONObject("smallSample"));
        //unknownKey 同样丢弃
        assertFalse(env.containsKey("unknownKey"));
    }

    @Test
    void checkEnterExprPassesValidFormula() {
        //合法 ENTER 公式（含事件函数/选项函数/运行变量/嵌套调用）：null=通过
        assertNull(PerfGradeUtils.checkEnterExpr(
                "{node.g001.total} >= 90 && !has_event('PUNISH')"));
        assertNull(PerfGradeUtils.checkEnterExpr(
                "if({rank} <= 3, opt_value('i001', 'v001') != 'D', true)"));
        assertNull(PerfGradeUtils.checkEnterExpr(
                "event_count('COMPLAINT') >= 2 || {roster_size} <= 5"));
    }

    @Test
    void checkEnterExprRejectsGarbageAndSyntaxErrors() {
        //真机实踩：函数间缺运算符+裸中文，前端形态校验放行，Aviator 真编译必须拦
        String garbage = "sum({node.g001.total}, {sheet.coef})min({node.g001.total}, 100)阿三发射点";
        assertNotNull(PerfGradeUtils.checkEnterExpr(garbage));
        //变量与相邻文本粘合（翻译层边界闸）：{rank}111x 会被译成 rank111x 静默通过
        assertNotNull(PerfGradeUtils.checkEnterExpr("{rank}111sadfasdf"));
        assertNotNull(PerfGradeUtils.checkEnterExpr("{rank}{roster_size}"));
        //未注册函数
        assertNotNull(PerfGradeUtils.checkEnterExpr("evil_eval('x')"));
        //括号不配对
        assertNotNull(PerfGradeUtils.checkEnterExpr("if({rank} <= 3, true, false"));
        //opt_value 反写
        assertNotNull(PerfGradeUtils.checkEnterExpr("'D' == opt_value('i001','v001')"));
        //事件函数元数非法（has_event 须 1~3 参）
        assertNotNull(PerfGradeUtils.checkEnterExpr("has_event()"));
        //空串
        assertEquals("条件表达式为空", PerfGradeUtils.checkEnterExpr("   "));
    }

    @Test
    void dictRejectsBadKeyDupAndSortGap() {
        String badKey = "{\"grades\":[{\"key\":\"a\",\"name\":\"优\",\"sort\":1},"
                + "{\"key\":\"B\",\"name\":\"良\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":[]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(badKey, "0"));
        String dup = "{\"grades\":[{\"key\":\"A\",\"name\":\"优\",\"sort\":1},"
                + "{\"key\":\"A\",\"name\":\"良\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":[]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(dup, "0"));
        String gap = "{\"grades\":[{\"key\":\"A\",\"name\":\"优\",\"sort\":1},"
                + "{\"key\":\"B\",\"name\":\"良\",\"sort\":3}],\"distScope\":\"1\",\"gradeTree\":[]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(gap, "0"));
    }

    @Test
    void roundingQuotaThreeModesAcceptedBadRejected() {
        for (String mode : new String[]{"CEILING", "FLOOR"}) {
            String json = DICT + ",\"gradeTree\":[{\"type\":\"leaf\",\"gradeKey\":\"A\"}],"
                    + "\"rounding\":{\"quota\":\"" + mode + "\"}}";
            assertEquals(mode, normalize(json, "0").getJSONObject("rounding").getString("quota"));
        }
        String bad = DICT + ",\"gradeTree\":[{\"type\":\"leaf\",\"gradeKey\":\"A\"}],"
                + "\"rounding\":{\"quota\":\"UP\"}}";
        RuntimeException ex = assertThrows(RuntimeException.class, () -> normalize(bad, "0"));
        assertTrue(ex.getMessage().contains("rounding.quota"));
    }

    @Test
    void emptyTreeOrUnknownGradeKeyRejected() {
        assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + ",\"gradeTree\":[]}", "0"));
        String unknown = DICT + ",\"gradeTree\":[{\"type\":\"leaf\",\"gradeKey\":\"X\"}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(unknown, "0"));
        assertTrue(ex.getMessage().contains("等次不存在"));
        //规则缺分支拒
        String noBranch = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":[]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(noBranch, "0"));
        //分支缺内容拒
        String noContent = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[null,60]}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(noContent, "0"));
    }

    @Test
    void scoreBranchesOrderedNoOverlapSingleSideOkGapOk() {
        //单边+留口合法（留口提醒归编辑器）
        String ok = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[null,60],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"range\":[70,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}"
                + "]}]}";
        assertEquals("score", normalize(ok, "0").getJSONArray("gradeTree")
                .getJSONObject(0).getString("type"));
        //重叠拒
        String overlap = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[null,60],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"range\":[50,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}"
                + "]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(overlap, "0"));
        //区间无效拒
        String empty = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[80,60],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(empty, "0"));
        //两端都空拒
        String bothNull = DICT + ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[null,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(bothNull, "0"));
    }

    @Test
    void rankSlotConstraints() {
        //缺名额拒
        String noSlot = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(noSlot, "0"));
        //rest 不在末位拒
        String restMiddle = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}},"
                + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0.1},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}"
                + "]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(restMiddle, "0"));
        //两个 last 拒 / n=0 拒 / ratio 越界拒
        String twoLast = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"last\",\"n\":3},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"slot\":{\"type\":\"last\",\"n\":2},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}}"
                + "]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(twoLast, "0"));
        String n0 = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"last\",\"n\":0},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(n0, "0"));
        String r0 = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(r0, "0"));
        //last 名额带 qualExpr + 名额内挂嵌套规则（v2 新表达力：优秀池里再劈）
        String lastOk = DICT + ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"last\",\"n\":3},\"qualExpr\":\"!has_event('PUNISH')\","
                + "\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}}"
                + "]}]}";
        JSONArray slots = normalize(lastOk, "0").getJSONArray("gradeTree")
                .getJSONObject(0).getJSONArray("children");
        assertEquals("!has_event('PUNISH')", slots.getJSONObject(0).getString("qualExpr"));
    }

    @Test
    void conditionBranchesCompiledAndNestable() {
        //expr 缺拒 / 坏表达式拒
        String noExpr = DICT + ",\"gradeTree\":[{\"type\":\"condition\",\"children\":["
                + "{\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";
        assertThrows(RuntimeException.class, () -> PerfGradeUtils.normalize(noExpr, "0"));
        String bad = DICT + ",\"gradeTree\":[{\"type\":\"condition\",\"children\":["
                + "{\"expr\":\"{rank<=\",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(bad, "0"));
        assertTrue(ex.getMessage().contains("条件表达式"));
        //v2 核心表达力：条件分支挂嵌套规则（03 模板——重处分直定差，其余进分数归类）
        String ok = DICT + ",\"gradeTree\":[{\"type\":\"condition\",\"children\":["
                + "{\"expr\":\"has_event('ACCOUNT_FRAUD')\",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"expr\":\"true\",\"node\":{\"type\":\"score\",\"children\":["
                + "  {\"range\":[null,70],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}},"
                + "  {\"range\":[70,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}"
                + "]}}"
                + "]}]}";
        JSONArray branches = normalize(ok, "0").getJSONArray("gradeTree")
                .getJSONObject(0).getJSONArray("children");
        assertEquals("score", branches.getJSONObject(1).getJSONObject("node").getString("type"));
        assertEquals(2, branches.getJSONObject(1).getJSONObject("node")
                .getJSONArray("children").size());
    }

    @Test
    void ratioByParamRejected() {
        //机构考核移除后，比例名额只接受固定 maxRatio，不再接受组织等次驱动比例
        String byParam = ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"ratio\",\"ratioByParam\":"
                + "{\"paramKey\":\"org\",\"default\":0.2,\"map\":{\"S\":0.25}}},"
                + "\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}]}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + byParam, "0"));
        assertTrue(ex.getMessage().contains("maxRatio"));
    }

    @Test
    void parserRejectsLegacyRatioByParamClearly() {
        //旧 CONFJSON 快照也必须快速失败并说明改法，不能忽略 ratioByParam 后拿空比例计算
        String byParam = ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"ratio\",\"ratioByParam\":"
                + "{\"paramKey\":\"org\",\"default\":0.2}},"
                + "\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}]}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> org.farm2.perf.service.impl.GradeTreeParser.parse(DICT + byParam));
        assertTrue(ex.getMessage().contains("固定比例 maxRatio"), "实际=" + ex.getMessage());
    }

    @Test
    void ratioSlotAfterLastRejected() {
        //R02 补洞：[ratio,last,ratio,rest] 末位名额之后再出比例名额=非法（last 后只许 rest）
        String bad = ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0.3},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}},"
                + "{\"slot\":{\"type\":\"last\",\"n\":1},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0.2},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}},"
                + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}}]}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + bad, "0"));
        assertTrue(ex.getMessage().contains("末位名额之后"));
        //last 后直接 rest 合法
        String ok = ",\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"last\",\"n\":1},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}}]}]}";
        assertTrue(PerfGradeUtils.normalize(DICT + ok, "0").contains("rest"));
    }

    private String condTree(String expr) {
        return ",\"gradeTree\":[{\"type\":\"condition\",\"children\":["
                + "{\"expr\":" + JSON.toJSONString(expr) + ",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"expr\":\"1 == 1\",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"C\"}}]}]}";
    }

    @Test
    void enterExprFunctionGate() {
        //未注册函数（拼写错误）保存期拦（compile 不校函数存在性）
        RuntimeException ex1 = assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + condTree("has_evnt('PUNISH')"), "0"));
        assertTrue(ex1.getMessage().contains("未注册函数"));
        //元数错误：opt_value 须 2 参
        assertTrue(assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + condTree("opt_value('i_self') == 'x'"), "0"))
                .getMessage().contains("参数个数"));
        //event_count 超元数
        assertTrue(assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + condTree("event_count('A','B','C')>=1"), "0"))
                .getMessage().contains("参数个数"));
        //反向写法静态拦（字符串字面量在左）
        assertTrue(assertThrows(RuntimeException.class,
                () -> PerfGradeUtils.normalize(DICT + condTree("'opt_low' == opt_value('i','v')"), "0"))
                .getMessage().contains("比较运算符左侧"));
        //合法：白名单函数+正确元数+正向写法，过闸
        String ok = condTree("opt_value('i_self','v_level') != 'opt_low' && has_event('PUNISH','p1',2)");
        assertTrue(PerfGradeUtils.normalize(DICT + ok, "0").contains("opt_value"));
    }

    @Test
    void legacyGradeParamsDiscarded() {
        //机构考核移除后，历史信封中的组织等次声明按未知键丢弃
        String gp = ",\"gradeParams\":["
                + "{\"key\":\"org_year\",\"prokey\":\"org_year\",\"refprojectid\":\"p1\"}]" + TREE_10;
        JSONObject env = normalize(DICT + gp, "0");
        assertFalse(env.containsKey("gradeParams"));
    }

    @Test
    void segmentOrgsRequiredAndMutuallyExclusive() {
        String scoreTree = ",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                + "{\"range\":[null,60],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                + "{\"range\":[60,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}]}]";
        //按机构但无段集=拒
        String d2 = DICT.replace("\"distScope\":\"1\"", "\"distScope\":\"2\"");
        assertThrows(RuntimeException.class, () -> normalize(d2 + scoreTree, "0"));
        //有段集通过
        String withSegs = scoreTree + ",\"segmentOrgs\":["
                + "{\"id\":\"o1\",\"name\":\"单位一\",\"treecode\":\"/o1/\"},"
                + "{\"id\":\"o2\",\"name\":\"单位二\",\"treecode\":\"/o2/\"}]}";
        JSONObject env = normalize(d2 + withSegs, "0");
        assertEquals(2, env.getJSONArray("segmentOrgs").size());
        //包含关系=拒（o1 是 o1x 祖先）
        String nested = scoreTree + ",\"segmentOrgs\":["
                + "{\"id\":\"o1\",\"name\":\"市局\",\"treecode\":\"/o1/\"},"
                + "{\"id\":\"o1x\",\"name\":\"区县局\",\"treecode\":\"/o1/x/\"}]}";
        assertTrue(assertThrows(RuntimeException.class, () -> normalize(d2 + nested, "0"))
                .getMessage().contains("包含关系"));
        //全体分布不需要段集（即使提交了也归一为空）
        JSONObject envAll = normalize(DICT + scoreTree
                + ",\"segmentOrgs\":[{\"id\":\"o1\",\"name\":\"x\",\"treecode\":\"/o1/\"}]}", "0");
        assertEquals(0, envAll.getJSONArray("segmentOrgs").size());
    }

    @Test
    void gradeKeysOfStillReadsNewEnvelope() {
        String env = PerfGradeUtils.normalize(DICT + TREE_10, "0");
        assertEquals(java.util.Set.of("A", "B", "C", "D"), PerfRruleUtils.gradeKeysOf(env));
    }
}
