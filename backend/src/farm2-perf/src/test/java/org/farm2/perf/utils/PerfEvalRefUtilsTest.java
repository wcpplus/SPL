package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfEvalRefUtils 七型 EVALREF 归一化与按型限制分支测试（纯函数，无需 DB）。
 *
 * @author farm2-perf
 */
class PerfEvalRefUtilsTest {

    /*--------------------------------- normalize 七型 ---------------------------------*/

    @Test
    void type1And2AlwaysNone() {
        assertEquals("NONE", PerfEvalRefUtils.normalize(null, "1"));
        assertEquals("NONE", PerfEvalRefUtils.normalize("{\"whatever\":1}", "2"));
    }

    @Test
    void type3PostsNormalized() {
        //入参为前端映射后的小写 {id,name}；重复 id 去重保留首条名称
        String out = PerfEvalRefUtils.normalize(
                "{\"posts\":[{\"id\":\"x\",\"name\":\"分管副总\"},{\"id\":\"x\",\"name\":\"重复去重\"}]}", "3");
        JSONObject o = JSON.parseObject(out);
        assertEquals(1, o.getJSONArray("posts").size());
        assertEquals("x", o.getJSONArray("posts").getJSONObject(0).getString("id"));
        assertEquals("分管副总", o.getJSONArray("posts").getJSONObject(0).getString("name"));
    }

    @Test
    void type3RejectsEmptyPosts() {
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.normalize("{\"posts\":[]}", "3"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"posts\":[{\"id\":\"\",\"name\":\"无名\"}]}", "3"));
    }

    @Test
    void type4DutiesNormalized() {
        String out = PerfEvalRefUtils.normalize(
                "{\"duties\":[{\"id\":\"d1\",\"name\":\"局长\"}]}", "4");
        assertEquals("局长", JSON.parseObject(out).getJSONArray("duties")
                .getJSONObject(0).getString("name"));
    }

    @Test
    void type5UsersNormalizedAndDedup() {
        String out = PerfEvalRefUtils.normalize(
                "{\"users\":[\"zhangsan\",\"lisi\",\"zhangsan\"]}", "5");
        assertEquals(java.util.List.of("zhangsan", "lisi"),
                JSON.parseObject(out).getJSONArray("users").toJavaList(String.class));
    }

    @Test
    void type5RejectsEmptyUsers() {
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.normalize("{\"users\":[]}", "5"));
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.normalize(null, "5"));
    }

    @Test
    void type6RequiresRaterGroupRef() {
        //必须带 raterGroupId+name
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{}", "6"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"raterGroupId\":\"rg1\"}", "6"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"name\":\"同事组\"}", "6"));
        String out = PerfEvalRefUtils.normalize(
                "{\"raterGroupId\":\"rg1\",\"name\":\"同事组\",\"extra\":\"x\"}", "6");
        JSONObject o = JSON.parseObject(out);
        assertEquals("rg1", o.getString("raterGroupId"));
        assertEquals("同事组", o.getString("name"));
        assertNull(o.getString("extra"));//未知键剔除
    }

    @Test
    void raterGroupIdOfTolerant() {
        assertEquals("rg1", PerfEvalRefUtils.raterGroupIdOf("{\"raterGroupId\":\"rg1\"}"));
        assertNull(PerfEvalRefUtils.raterGroupIdOf("NONE"));
        assertNull(PerfEvalRefUtils.raterGroupIdOf("not-json"));
        assertNull(PerfEvalRefUtils.raterGroupIdOf(null));
    }

    /*--------------------------------- 7 型 EVALREF v3 值级提取配置（F6-4） ---------------------------------*/

    /** 单值配置包一层完整 v3 文档 */
    private static String extractDoc(String valueConf) {
        return "{\"name\":\"ERP 推送\",\"items\":{\"gi1\":{\"values\":{\"value\":" + valueConf + "}}}}";
    }

    @Test
    void type7NormalizesV3ShapeAndStripsUnknownKeys() {
        String raw = "{\"name\":\"ERP 推送\",\"extra\":\"x\",\"items\":{\"gi1\":{\"values\":{"
                + "\"value\":{\"aggr\":\"sum\"},"
                + "\"qty\":{\"aggr\":{\"fn\":\"trimmean\",\"n\":20},\"defval\":0}}}}}";
        String out = PerfEvalRefUtils.normalize(raw, "7");
        JSONObject o = JSON.parseObject(out);
        assertEquals("ERP 推送", o.getString("name"));
        assertNull(o.getString("extra"));//未知键剔除
        JSONObject values = o.getJSONObject("items").getJSONObject("gi1").getJSONObject("values");
        JSONObject value = values.getJSONObject("value");
        assertEquals("sum", value.getString("aggr"));
        assertEquals("block", value.getString("missing"));//缺省=block
        assertNull(value.get("defval"));
        JSONObject qty = values.getJSONObject("qty");
        assertEquals("{\"fn\":\"trimmean\",\"n\":20}", qty.getString("aggr"));
        assertEquals("block", qty.getString("missing"));
        assertNull(qty.get("defval"));//非 defval 策略的残留默认值被清
    }

    @Test
    void type7DefvalKeptOnlyUnderDefvalPolicy() {
        String out = PerfEvalRefUtils.normalize(extractDoc(
                "{\"aggr\":\"avg\",\"missing\":\"defval\",\"defval\":0}"), "7");
        JSONObject conf = JSON.parseObject(out).getJSONObject("items").getJSONObject("gi1")
                .getJSONObject("values").getJSONObject("value");
        assertEquals("defval", conf.getString("missing"));
        assertEquals(0, conf.getIntValue("defval"));
        //选项型字符串默认值原样保留
        String opt = PerfEvalRefUtils.normalize(extractDoc(
                "{\"aggr\":\"last\",\"missing\":\"defval\",\"defval\":\"opt_a1\"}"), "7");
        assertEquals("opt_a1", JSON.parseObject(opt).getJSONObject("items").getJSONObject("gi1")
                .getJSONObject("values").getJSONObject("value").getString("defval"));
        //defval 策略但没给默认值→拒
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.normalize(extractDoc(
                "{\"aggr\":\"avg\",\"missing\":\"defval\"}"), "7"));
    }

    @Test
    void type7RejectsLegacyAndBadShapes() {
        //旧形态（仅备注无 items）不再合法
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"name\":\"客户满意度问卷\"}", "7"));
        //name 空白但无 items：items 硬必填，仍拒
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"name\":\"\"}", "7"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize("{\"name\":\"d\",\"items\":{}}", "7"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize(extractDoc("{\"aggr\":\"bad_aggr\"}"), "7"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize(extractDoc("{\"aggr\":\"sum\",\"missing\":\"wait\"}"), "7"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalize(
                        "{\"name\":\"d\",\"items\":{\"gi1\":{\"values\":{}}}}", "7"));
    }

    @Test
    void type7BlankNameFallsBackToDefault() {
        //F6-5：设计器隐藏规则名称，name 空白不再报错，服务端兜底（items 合法即可）
        String out = PerfEvalRefUtils.normalize(
                "{\"name\":\"  \",\"items\":{\"gi1\":{\"values\":{"
                        + "\"value\":{\"aggr\":\"sum\"}}}}}", "7");
        assertEquals("数据提取", JSON.parseObject(out).getString("name"));
        //完全缺 name 键同样兜底
        String noName = PerfEvalRefUtils.normalize(
                "{\"items\":{\"gi1\":{\"values\":{\"value\":{\"aggr\":\"avg\"}}}}}", "7");
        assertEquals("数据提取", JSON.parseObject(noName).getString("name"));
    }

    @Test
    void type7NormalizeIsIdempotent() {
        String once = PerfEvalRefUtils.normalize(extractDoc(
                "{\"aggr\":{\"fn\":\"count_ratio\",\"rate\":0.8},\"missing\":\"skip\"}"), "7");
        assertEquals(once, PerfEvalRefUtils.normalize(once, "7"));
    }

    @Test
    void parseExtractModelAndTolerantScan() {
        String out = PerfEvalRefUtils.normalize(extractDoc(
                "{\"aggr\":\"sum\",\"missing\":\"block\"}"), "7");
        PerfExtractConfig cfg = PerfEvalRefUtils.parseExtract(out);
        assertEquals("ERP 推送", cfg.name());
        assertEquals(Set.of("gi1"), cfg.gitemIds());
        assertEquals(1, cfg.valueCount());
        PerfExtractConfig.ValueConf vc = cfg.valuesOf("gi1").get("value");
        assertEquals("sum", vc.aggr());
        assertEquals(PerfMissingPolicyEnum.BLOCK, vc.missing());
        assertNull(vc.defval());
        //宽容扫描（刷新 bean 坐标匹配用；坏形状回空集不炸链）
        assertEquals(Set.of("gi1"), PerfEvalRefUtils.extractGitemIdsTolerant(out));
        assertEquals(Set.of(), PerfEvalRefUtils.extractGitemIdsTolerant("not-json"));
        assertEquals(Set.of(), PerfEvalRefUtils.extractGitemIdsTolerant(null));
        assertEquals(Set.of(), PerfEvalRefUtils.extractGitemIdsTolerant("{\"name\":\"x\"}"));
    }

    @Test
    void unknownEvalTypeRejected() {
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.normalize("{}", "9"));
    }

    /*--------------------------------- 按型限制 ---------------------------------*/

    @Test
    void failsafeCompatibility() {
        assertEquals("2", PerfEvalRefUtils.checkFailsafe(null, "1"));
        assertEquals("1", PerfEvalRefUtils.checkFailsafe("1", "6"));
        //6/7 型不许回退直属上级
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkFailsafe("2", "6"));
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkFailsafe("2", "7"));
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkFailsafe("9", "1"));
    }

    @Test
    void anonymousRestrictions() {
        //身份确定型绕传匿名直接拒（不静默归零，防前端 bug 被吞）
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkAnonymous("1", "1"));
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkAnonymous("1", "2"));
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkAnonymous("1", "5"));
        assertEquals("1", PerfEvalRefUtils.checkAnonymous("1", "6"));
        assertEquals("1", PerfEvalRefUtils.checkAnonymous("1", "3"));
        assertEquals("0", PerfEvalRefUtils.checkAnonymous(null, "4"));
    }

    @Test
    void unitAggrWhitelist() {
        assertEquals("avg", PerfEvalRefUtils.checkUnitAggr(null));
        assertEquals("median", PerfEvalRefUtils.checkUnitAggr("median"));
        //裸写带参函数非法（必须带参数 JSON）
        assertThrows(RuntimeException.class, () -> PerfEvalRefUtils.checkUnitAggr("trimmean"));
        //expr: 自定义表达式 F3 不开放（随 F5/P3）
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("expr:a+b"));
    }

    @Test
    void trimmeanParam() {
        assertEquals("{\"fn\":\"trimmean\",\"n\":1}",
                PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"trimmean\",\"n\":1}"));
        assertEquals("{\"fn\":\"trimmean\",\"n\":2}",
                PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"trimmean\",\"n\":2}"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"trimmean\"}"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"trimmean\",\"n\":3}"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"trimmean\",\"n\":0}"));
    }

    @Test
    void countRatioParam() {
        String out = PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\",\"rate\":0.8}");
        assertEquals(0.8, JSON.parseObject(out).getBigDecimal("rate").doubleValue(), 0.0001);
        //边界 1 合法（100% 达标）；0 与越界非法
        PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\",\"rate\":1}");
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\",\"rate\":0}"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\",\"rate\":1.2}"));
        //小数位 ≤2
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\",\"rate\":0.855}"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkUnitAggr("{\"fn\":\"count_ratio\"}"));
    }

    @Test
    void groupRatersCrossCheck() {
        //最少有效票/N 基本合法性
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkGroupRaters(0, null));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkGroupRaters(null, 0));
        //最少有效票不能大于评价人数 N
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.checkGroupRaters(5, 3));
        //两者皆空=全员且无下限，通过
        PerfEvalRefUtils.checkGroupRaters(null, null);
        //只配 N（抽样人数）/只配下限，通过
        PerfEvalRefUtils.checkGroupRaters(null, 8);
        PerfEvalRefUtils.checkGroupRaters(3, null);
        //min≤N 通过（含边界）
        PerfEvalRefUtils.checkGroupRaters(3, 5);
        PerfEvalRefUtils.checkGroupRaters(5, 5);
    }

    /*--------------------------------- SHOWUNITS ---------------------------------*/

    @Test
    void showUnitsNormalized() {
        assertNull(PerfEvalRefUtils.normalizeShowUnits(""));
        assertNull(PerfEvalRefUtils.normalizeShowUnits("[]"));
        String out = PerfEvalRefUtils.normalizeShowUnits("[\"self_eval\",\"self_eval\",\"leader\"]");
        assertEquals(java.util.List.of("self_eval", "leader"), JSON.parseArray(out, String.class));
    }

    @Test
    void showUnitsRejectsBadKey() {
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalizeShowUnits("[\"BAD_KEY\"]"));
        assertThrows(RuntimeException.class,
                () -> PerfEvalRefUtils.normalizeShowUnits("[\"total\"]"));//保留词
    }
}
