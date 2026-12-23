package org.farm2.perf.engine;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 票据归一化单测：重点钉死跨单元回显打底的<b>行序号对齐</b>口径。
 * 背景（真机主管窄宇宙 0 分缺陷）：正式运行期各单元 dynitem 独立、行 ID 互不相同，
 * 旧实现按 DYNID 配对恒失败，前排权重借不过来，行模板缺数整票算 0。
 * 试算侧行 ID 是 d1/d2 顺序键恰好同名，黄金双源测试长期掩盖了该差异，故本类
 * 一律使用跨单元不同 ID 的真机形状造数。
 */
class TicketNormalizerTest {

    private static final String GROUP = "g1";
    private static final String SELF = "u_self";
    private static final String BOSS = "u_boss";
    private static final String GITEM = "gi_w";

    /*--------------------------------- 夹具 ---------------------------------*/

    private Scheme scheme() {
        Scheme scheme = new Scheme();
        Scheme.Unit self = new Scheme.Unit();
        self.setId(SELF);
        self.setUnitkey("u_self");
        self.setGroupId(GROUP);
        self.setName("本人自评");
        Scheme.Unit boss = new Scheme.Unit();
        boss.setId(BOSS);
        boss.setUnitkey("u_boss");
        boss.setGroupId(GROUP);
        boss.setName("主管评价");
        //主管配前排回显：源=本人单元，回显字段含 weight/score
        boss.setShowUnits(List.of("u_self"));
        boss.setShowValues(Map.of(GITEM, new java.util.LinkedHashSet<>(List.of("weight", "score"))));
        scheme.setUnits(List.of(self, boss));

        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("评分");
        score.setValuetype("3");
        score.setAssist(false);
        Scheme.ValueDef weight = new Scheme.ValueDef();
        weight.setValuekey("weight");
        weight.setName("权重");
        weight.setValuetype("3");
        weight.setAssist(false);
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId(GITEM);
        gitem.setGroupId(GROUP);
        gitem.setIndkey("i_w");
        gitem.setIndname("工作完成评价");
        gitem.setDynamicadd("1");
        gitem.setValues(List.of(score, weight));
        scheme.setGitems(List.of(gitem));
        scheme.setGroups(List.of());
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    /** 主管宇宙只圈 score；本人单元缺省=全可评 */
    private Map<String, Map<String, Set<String>>> bossOnlyScoreUniverse() {
        Map<String, Map<String, Set<String>>> universe = new LinkedHashMap<>();
        universe.put(BOSS, Map.of(GITEM, Set.of("score")));
        return universe;
    }

    private RawTicket ticket(String unitId, String raterKey, RawTicket.RawRow... rows) {
        RawTicket t = new RawTicket();
        t.setGroupId(GROUP);
        t.setUnitId(unitId);
        t.setRaterKey(raterKey);
        RawTicket.RawItem item = new RawTicket.RawItem();
        item.setGitemId(GITEM);
        item.setIndkey("i_w");
        item.setRows(new ArrayList<>(List.of(rows)));
        t.setItems(List.of(item));
        return t;
    }

    private RawTicket.RawRow row(String dynId, Map<String, Object> values) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId(dynId);
        r.setValues(values);
        return r;
    }

    private Map<String, Object> vals(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private Vote findVote(TicketNormalizer.Result result, String unitId) {
        return result.votes().stream().filter(v -> unitId.equals(v.getUnitId())).findFirst().orElseThrow();
    }

    /*--------------------------------- 用例 ---------------------------------*/

    @Test
    void bottomFill_distinctDynIds_alignedByRowIndex() {
        //真机形状：本人 d1/d2，主管 b1/b2，ID 完全不同；主管只填 score，weight 靠前排打底
        RawTicket selfTicket = ticket(SELF, "r_self",
                row("d1", vals("score", bd("85"), "weight", bd("1"))),
                row("d2", vals("score", bd("88"), "weight", bd("3"))));
        RawTicket bossTicket = ticket(BOSS, "r_boss",
                row("b1", vals("score", bd("80"))),
                row("b2", vals("score", bd("90"))));

        TicketNormalizer.Result result = new TicketNormalizer(scheme(), bossOnlyScoreUniverse())
                .normalize(List.of(selfTicket, bossTicket));

        assertTrue(result.dropped().isEmpty(), "主管票有义务值 score，不应成残票");
        Vote boss = findVote(result, BOSS);
        List<Vote.RowValue> rows = boss.getItems().get(0).getRows();
        assertEquals(2, rows.size());
        //按行序号借到本人同行 weight，且主管自填 score 原样保留
        assertEquals(0, bd("1").compareTo((BigDecimal) rows.get(0).getValues().get("weight")));
        assertEquals(0, bd("80").compareTo((BigDecimal) rows.get(0).getValues().get("score")));
        assertEquals(0, bd("3").compareTo((BigDecimal) rows.get(1).getValues().get("weight")));
        assertEquals(0, bd("90").compareTo((BigDecimal) rows.get(1).getValues().get("score")));
        //回显行集合已装配，供 RowFolder 行模板 {echo.单元.x} 按同序号消费
        Map<String, List<Vote.RowValue>> echo = boss.getItems().get(0).getEchoRowsByUnit();
        assertNotNull(echo);
        assertEquals(2, echo.get("u_self").size());
    }

    @Test
    void bottomFill_sourceHasFewerRows_lastTargetRowKeepsMissing() {
        //本人只有 2 行、主管 3 行：第 3 行源行不足，不跨行借用，weight 缺席（缺数语义交引擎）
        RawTicket selfTicket = ticket(SELF, "r_self",
                row("d1", vals("weight", bd("1"))),
                row("d2", vals("weight", bd("3"))));
        RawTicket bossTicket = ticket(BOSS, "r_boss",
                row("b1", vals("score", bd("80"))),
                row("b2", vals("score", bd("90"))),
                row("b3", vals("score", bd("70"))));

        TicketNormalizer.Result result = new TicketNormalizer(scheme(), bossOnlyScoreUniverse())
                .normalize(List.of(selfTicket, bossTicket));

        Vote boss = findVote(result, BOSS);
        List<Vote.RowValue> rows = boss.getItems().get(0).getRows();
        assertEquals(0, bd("1").compareTo((BigDecimal) rows.get(0).getValues().get("weight")));
        assertEquals(0, bd("3").compareTo((BigDecimal) rows.get(1).getValues().get("weight")));
        assertNull(rows.get(2).getValues().get("weight"), "源票只有 2 行，第 3 行不得借位");
        assertEquals(0, bd("70").compareTo((BigDecimal) rows.get(2).getValues().get("score")));
    }

    @Test
    void bottomFill_staticRowsNone_alsoAlignedByIndexZero() {
        //静态单行（dynId=NONE）：两单元 ID 同为 NONE 也只按序号 0 对齐，不依赖 ID 相等
        RawTicket selfTicket = ticket(SELF, "r_self",
                row("NONE", vals("score", bd("85"), "weight", bd("100"))));
        RawTicket bossTicket = ticket(BOSS, "r_boss",
                row("NONE", vals("score", bd("80"))));

        TicketNormalizer.Result result = new TicketNormalizer(scheme(), bossOnlyScoreUniverse())
                .normalize(List.of(selfTicket, bossTicket));

        Vote boss = findVote(result, BOSS);
        assertEquals(0, bd("100").compareTo(
                (BigDecimal) boss.getItems().get(0).getRows().get(0).getValues().get("weight")));
    }

    @Test
    void residualTicket_bossOwnObligationMissing_stillDropped() {
        //残票判定只认本单元宇宙义务：主管票连 score 都没填，打底不能替它履行义务，整票丢弃
        RawTicket selfTicket = ticket(SELF, "r_self",
                row("d1", vals("score", bd("85"), "weight", bd("1"))));
        RawTicket bossTicket = ticket(BOSS, "r_boss",
                row("b1", vals("comment", "表现良好")));

        TicketNormalizer.Result result = new TicketNormalizer(scheme(), bossOnlyScoreUniverse())
                .normalize(List.of(selfTicket, bossTicket));

        assertTrue(result.dropped().stream().anyMatch(d -> BOSS.equals(d.getUnitId())),
                "主管义务值 score 缺失应判残票丢弃");
        assertFalse(result.votes().stream().anyMatch(v -> BOSS.equals(v.getUnitId())));
    }

    @Test
    void bottomFill_ownValueNeverOverwrittenBySource() {
        //前排打底只补本票缺席字段；主管自填值优先，源行同名字段不覆盖
        RawTicket selfTicket = ticket(SELF, "r_self",
                row("d1", vals("score", bd("85"), "weight", bd("1"))));
        RawTicket bossTicket = ticket(BOSS, "r_boss",
                row("b1", vals("score", bd("80"), "weight", bd("9"))));

        //宇宙放开两个值，boss 自填的 weight 不会被 self 的 1 覆盖
        Map<String, Map<String, Set<String>>> universe = new LinkedHashMap<>();
        universe.put(BOSS, Map.of(GITEM, Set.of("score", "weight")));
        TicketNormalizer.Result result = new TicketNormalizer(scheme(), universe)
                .normalize(List.of(selfTicket, bossTicket));

        Vote boss = findVote(result, BOSS);
        assertEquals(0, bd("9").compareTo(
                (BigDecimal) boss.getItems().get(0).getRows().get(0).getValues().get("weight")));
        assertEquals(0, bd("80").compareTo(
                (BigDecimal) boss.getItems().get(0).getRows().get(0).getValues().get("score")));
    }
}
