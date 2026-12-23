package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfPackageRefTranslator 纯函数测试（v1 纯模板口径）：
 * 白名单三型 EVALREF、挂接键 JSON、VETOJSON、PARAMJSON 翻译与坏 JSON 中文报错。
 *
 * @author farm2-perf
 */
class PerfPackageRefTranslatorTest {

    @Test
    void evalRefOnlySupportsOneTwoSix() {
        //1/2 型归一 NONE
        assertEquals("NONE", PerfPackageRefTranslator.rewriteEvalRef("1", "NONE", x -> null, x -> null));
        assertEquals("NONE", PerfPackageRefTranslator.rewriteEvalRef("2", "NONE", x -> null, x -> null));
        //6 型组 ID→组名
        JSONObject t6 = JSON.parseObject(PerfPackageRefTranslator.rewriteEvalRef("6",
                "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", x -> "权威组名", x -> null));
        assertEquals("权威组名", t6.getString("raterGroupName"));
        //6 型组已删→硬报错（不产 missing 悬空包）
        assertThrows(RuntimeException.class, () -> PerfPackageRefTranslator.rewriteEvalRef("6",
                "{\"raterGroupId\":\"gone\",\"name\":\"x\"}", x -> null, x -> null));
        //3/4/5/7 型装配入口已阻断，翻译器防御性报错
        assertThrows(RuntimeException.class, () -> PerfPackageRefTranslator.rewriteEvalRef("7",
                "{\"items\":{}}", x -> null, x -> null));
        assertThrows(RuntimeException.class, () -> PerfPackageRefTranslator.rewriteEvalRef("5",
                "{\"users\":[\"u\"]}", x -> null, x -> null));
    }

    @Test
    void gitemKeyedJsonTranslatesKeysToIndkey() {
        String out = PerfPackageRefTranslator.rewriteGitemKeyedJson(
                "{\"gi1\":{\"values\":[\"v1\"]},\"gi2\":{\"values\":[]}}",
                x -> java.util.Map.of("gi1", "i001", "gi2", "i002").get(x), "共填");
        JSONObject o = JSON.parseObject(out);
        assertTrue(o.containsKey("i001") && o.containsKey("i002"));
        assertFalse(o.containsKey("gi1"));
        assertNull(PerfPackageRefTranslator.rewriteGitemKeyedJson(null, x -> "x", "共填"));
        assertThrows(RuntimeException.class, () -> PerfPackageRefTranslator.rewriteGitemKeyedJson(
                "{\"ghost\":{}}", x -> null, "共填"));
    }

    @Test
    void vetojsonScopeToGrpkey() {
        String raw = "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"v1\",\"min\":60},"
                + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":-5},\"review\":false}";
        String out = PerfPackageRefTranslator.rewriteVetojson(raw, x -> "g003".equals(x) ? null : "g003");
        assertEquals("g003", JSON.parseObject(out).getJSONObject("action").getString("scope"));
        //仅打标无 action 原样
        String reviewOnly = "{\"trigger\":{},\"review\":true}";
        assertEquals(reviewOnly, PerfPackageRefTranslator.rewriteVetojson(reviewOnly, x -> "g001"));
        //作用域组缺失硬报错
        assertThrows(RuntimeException.class, () ->
                PerfPackageRefTranslator.rewriteVetojson(raw, x -> null));
    }

    @Test
    void paramJsonDistinguishesSelfAndExternalAndMissing() {
        String raw = "[{\"key\":\"other_pro\",\"prokey\":\"other_pro\",\"refprojectid\":\"pid2\","
                + "\"instaggr\":\"avg\",\"missingpolicy\":\"zero\"},"
                + "{\"key\":\"self_pro\",\"prokey\":\"self_pro\",\"refprojectid\":\"pid-self\","
                + "\"instaggr\":\"last\",\"missingpolicy\":\"block\"}]";
        JSON.parseArray(PerfPackageRefTranslator.rewriteParamJson(raw,
                x -> "pid2".equals(x) ? "other_pro" : null, "pid-self", "self_pro")).forEach(item -> {
            JSONObject o = (JSONObject) item;
            if (o.containsKey("selfReference")) {
                assertEquals("self_pro", o.getString("refProkey"));
            } else {
                assertEquals("other_pro", o.getString("refProkey"));
            }
        });
        //外部被引项目已删→missing 且不回退裸 ID
        String missing = PerfPackageRefTranslator.rewriteParamJson(
                "[{\"key\":\"x\",\"prokey\":\"x\",\"refprojectid\":\"gone\",\"instaggr\":\"avg\",\"missingpolicy\":\"zero\"}]",
                x -> null, "self", "self_pro");
        JSONObject mo = JSON.parseArray(missing).getJSONObject(0);
        assertTrue(mo.getBoolean("missing"));
        assertNull(mo.getString("refProkey"));
        assertFalse(missing.contains("gone"));
    }

    @Test
    void badJsonThrowsChineseContext() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfPackageRefTranslator.rewriteVetojson("{bad", x -> "g1"));
        assertTrue(ex.getMessage().contains("跨级加减分规则"));
        assertThrows(RuntimeException.class,
                () -> PerfPackageRefTranslator.rewriteGitemKeyedJson("oops", x -> "x", "共填"));
    }

    @Test
    void tdataRoundTripExportAndImport() {
        //源库形态：tickets（评价组）+ sharedTickets（共评组）+ skippedUnitIds + refScores（引用组，键为 PROKEY）
        String source = "{\"skippedUnitIds\":[\"unit-id-1\"],"
                + "\"tickets\":[{\"objkey\":\"张三\",\"groupId\":\"g-id-1\",\"unitId\":\"unit-id-2\","
                + "\"raterKey\":null,\"items\":[{\"gitemId\":\"gi-id-1\",\"rows\":[]}]}],"
                + "\"sharedTickets\":[{\"objkey\":\"李四\",\"groupId\":\"g-id-1\",\"unitId\":\"NONE\","
                + "\"raterKey\":\"SHARED\",\"items\":[{\"gitemId\":\"gi-id-2\",\"rows\":[]}]}],"
                + "\"refScores\":{\"王五\":{\"other_pro\":[90]}}}";
        Map<String, String> groups = Map.of("g-id-1", "g002");
        Map<String, String> units = Map.of("unit-id-1", "u001", "unit-id-2", "u002");
        Map<String, String> gitems = Map.of("gi-id-1", "i001", "gi-id-2", "i002");

        String exported = PerfPackageRefTranslator.rewriteTdataForExport(source, groups, units, gitems);
        JSONObject ex = JSON.parseObject(exported);
        assertEquals("u001", ex.getJSONArray("skippedUnitIds").get(0));
        JSONObject ticket = ex.getJSONArray("tickets").getJSONObject(0);
        assertEquals("g002", ticket.getString("groupId"));
        assertEquals("u002", ticket.getString("unitId"));
        assertEquals("i001", ticket.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        JSONObject shared = ex.getJSONArray("sharedTickets").getJSONObject(0);
        assertEquals("NONE", shared.getString("unitId"));
        assertEquals("i002", shared.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        //引用组分数键为 PROKEY，原样保留
        assertTrue(exported.contains("other_pro"));

        //导入向：业务键→新库 ID，挂接用 grpkey/indkey 复合键
        Map<String, String> newGroups = Map.of("g002", "new-gid");
        Map<String, String> newUnits = Map.of("u001", "new-uid1", "u002", "new-uid2");
        Map<String, String> newGitems = Map.of("g002/i001", "new-gi1", "g002/i002", "new-gi2");
        String imported = PerfPackageRefTranslator.rewriteTdataForImport(
                exported, "g002", newGroups, newUnits, newGitems);
        JSONObject im = JSON.parseObject(imported);
        JSONObject it = im.getJSONArray("tickets").getJSONObject(0);
        assertEquals("new-gid", it.getString("groupId"));
        assertEquals("new-uid2", it.getString("unitId"));
        assertEquals("new-gi1", it.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        assertEquals("new-gi2", im.getJSONArray("sharedTickets").getJSONObject(0)
                .getJSONArray("items").getJSONObject(0).getString("gitemId"));
        assertEquals("new-uid1", im.getJSONArray("skippedUnitIds").get(0));
    }

    @Test
    void tdataKeepsDanglingRefsInsteadOfFailing() {
        //映射缺失保留原值（试算偏差告警承接，不阻断）
        String source = "{\"tickets\":[{\"groupId\":\"ghost-g\",\"unitId\":\"NONE\",\"items\":[]}]}";
        String out = PerfPackageRefTranslator.rewriteTdataForExport(source, Map.<String, String>of(), Map.<String, String>of(), Map.<String, String>of());
        assertTrue(out.contains("ghost-g"));
        String back = PerfPackageRefTranslator.rewriteTdataForImport(out, "g002", Map.<String, String>of(), Map.<String, String>of(), Map.<String, String>of());
        assertTrue(back.contains("ghost-g"));
    }

    @Test
    void personJsonHrFieldsStripped() {
        String person = "{\"persons\":[{\"objkey\":\"张三\",\"orgid\":\"org-1\",\"postid\":\"post-1\","
                + "\"coef\":1,\"exempttype\":null}]}";
        JSONObject out = JSON.parseObject(PerfPackageRefTranslator.stripPersonHrFields(person));
        JSONObject p = out.getJSONArray("persons").getJSONObject(0);
        assertFalse(p.containsKey("orgid"));
        assertFalse(p.containsKey("postid"));
        assertEquals("张三", p.getString("objkey"));
        assertEquals(1, p.getInteger("coef"));
    }
}
