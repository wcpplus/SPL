package org.farm2.perf.service.impl;

import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * P7-2 素材拼装器单测：五段结构、无成绩兜底、脱敏不变量、历史截断与空安全。
 * 票行身份红线（D4）以「输出不随评价人数变化」的不变量断言钉死。
 */
class PerfInterviewAiMaterialBuilderTest {

    private final PerfInterviewAiMaterialBuilder builder = new PerfInterviewAiMaterialBuilder();

    @Test
    void happyPath_containsAllFiveSectionsWithFactsOnly() {
        PerfMineResultView view = fullView();
        PerfMineHistoryView history = historyOf(3, false);

        String text = builder.build(view, history);

        //一、对象
        assertTrue(text.contains("## 一、考核对象"));
        assertTrue(text.contains("姓名：张三"));
        assertTrue(text.contains("机构：研发部"));
        assertTrue(text.contains("2026-01-01 至 2026-12-31"));
        //二、总体
        assertTrue(text.contains("综合总分：80.5 分"), "分数应去尾零: " + text);
        assertTrue(text.contains("最终等次：优秀"));
        assertTrue(text.contains("段内排名：3/25"));
        //三、指标层：根组跳过、纯收集组（score=null）跳过、子组带满分
        assertTrue(text.contains("## 三、指标层结果"));
        assertTrue(text.contains("业绩组：82 分（满分 100）"));
        assertFalse(text.contains("根组"), "根组与总分重复，不得输出");
        //动态行：数字槽带单位、选项槽翻译 label、文本槽排除、草稿行排除
        assertTrue(text.contains("完成产值=120.5 万元"));
        assertTrue(text.contains("评级=超额完成"));
        assertFalse(text.contains("主观评语"), "文本槽不得进入素材");
        assertFalse(text.contains("草稿项目"), "rowstate=1 草稿行不得进入素材");
        //四、历史
        assertTrue(text.contains("## 四、同方案历次考核结果"));
        assertTrue(text.contains("历史周期-1"));
        //五、约束
        assertTrue(text.contains("## 五、撰写约束"));
        //全文无 null 字面量
        assertFalse(text.contains("null"));
    }

    @Test
    void noScore_specialAndResigned_getsFallbackSentenceAndNoFabrication() {
        PerfMineResultView exempt = fullView();
        exempt.setTotalscore(null);
        exempt.setGradeName(null);
        exempt.setRankNo(null);
        exempt.setRosterSize(null);
        exempt.setExempttype("2");
        exempt.setResult(null);

        String text = builder.build(exempt, new PerfMineHistoryView());

        assertTrue(text.contains(PerfInterviewAiMaterialBuilder.NO_SCORE_NOTE));
        assertTrue(text.contains("特殊处理考核表（类型码 2）"));
        assertFalse(text.contains("综合总分"));
        assertTrue(text.contains("暂无历史考核结果"));
        assertFalse(text.contains("null"));

        PerfMineResultView resigned = fullView();
        resigned.setTotalscore(null);
        resigned.setResult(null);
        resigned.setResigned(true);
        String resignedText = builder.build(resigned, new PerfMineHistoryView());
        assertTrue(resignedText.contains("考核期间离职"));
        assertTrue(resignedText.contains(PerfInterviewAiMaterialBuilder.NO_SCORE_NOTE));
    }

    @Test
    void ticketRows_neverLeak_outputIsInvariantToRaterCount() {
        PerfMineResultView oneRater = fullView();
        PerfMineResultView threeRaters = fullView();
        //具名票带真人登录名与 channelKey；匿名票 raterKey=null。行数差异不得影响素材
        threeRaters.getScoreRows().addAll(List.of(scoreRow("alice", "g1|u1|alice"),
                scoreRow("bob", "g1|u1|bob"), scoreRow(null, "g1|u1|ANON_1")));

        String textOne = builder.build(oneRater, new PerfMineHistoryView());
        String textThree = builder.build(threeRaters, new PerfMineHistoryView());

        assertEquals(textOne, textThree, "素材输出不得随评价人数/票行变化");
        assertFalse(textThree.contains("alice"));
        assertFalse(textThree.contains("bob"));
        assertFalse(textThree.contains("ANON_1"));
        assertFalse(textThree.contains("channelKey"));
        //sharedRows 同样不进素材
        PerfMineResultView.SharedRow shared = new PerfMineResultView.SharedRow();
        shared.setIndkey("IND-SHARED");
        shared.setValues(Map.of("v", "共填文本"));
        threeRaters.getSharedRows().add(shared);
        assertEquals(textOne, builder.build(threeRaters, new PerfMineHistoryView()));
    }

    @Test
    void history_truncatedToLastEightWithOmissionNote() {
        PerfMineHistoryView history = historyOf(10, true);

        String text = builder.build(fullView(), history);

        long cycleLines = text.lines().filter(l -> l.startsWith("- 历史周期-")).count();
        assertEquals(PerfInterviewAiMaterialBuilder.HISTORY_LIMIT, cycleLines);
        assertTrue(text.contains("更早 2 次考核结果略。"));
        //取最近 8 个：保留 3~10，淘汰 1~2（周期名后紧跟期间括号，断言带上括号防前缀误判）
        assertFalse(text.contains("历史周期-1（"));
        assertFalse(text.contains("历史周期-2（"));
        assertTrue(text.contains("历史周期-10（"));
        assertTrue(text.contains("（已归档）"));
    }

    @Test
    void nullSafe_emptySchemeAndEmptyDynRowsDoNotBreak() {
        PerfMineResultView view = new PerfMineResultView();
        view.setObjname("李四");
        view.setCycleName("空方案周期");
        view.setTotalscore(new BigDecimal("70"));
        view.setGradeName("合格");

        String text = builder.build(view, null);
        assertTrue(text.contains("综合总分：70 分"));
        assertTrue(text.contains("暂无历史考核结果"));
        assertFalse(text.contains("null"));
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfMineResultView fullView() {
        PerfMineResultView view = new PerfMineResultView();
        view.setObjname("张三");
        view.setOrgname("研发部");
        view.setCycleName("2026 年度考核");
        view.setBeginDate("20260101");
        view.setEndDate("20261231");
        view.setExempttype("0");
        view.setTotalscore(new BigDecimal("80.5000"));
        view.setGradeName("优秀");
        view.setRankNo(3L);
        view.setRosterSize(25);

        Scheme scheme = new Scheme();
        Scheme.Group root = group("g001", "g001", "根组", 0, "NONE");
        Scheme.Group biz = group("g002", "g002", "业绩组", 1, "g001");
        Scheme.Group collect = group("g003", "g003", "纯收集组", 2, "g001");
        scheme.setGroups(List.of(root, biz, collect));

        Scheme.ValueDef amount = valueDef("v_amount", "完成产值", "3", "万元", null);
        Scheme.ValueDef level = valueDef("v_level", "评级", "11", null,
                List.of(option("A", "超额完成"), option("B", "达标")));
        Scheme.ValueDef comment = valueDef("v_comment", "主观评语", "1", null, null);
        Scheme.Gitem dynItem = new Scheme.Gitem();
        dynItem.setId("gi1");
        dynItem.setGroupId("g002");
        dynItem.setIndkey("IND-DYN");
        dynItem.setIndname("重点项目");
        dynItem.setDynamicadd("1");
        dynItem.setValues(List.of(amount, level, comment));
        scheme.setGitems(List.of(dynItem));
        scheme.ensureIndexes();
        view.setScheme(scheme);

        EngineOutput output = new EngineOutput();
        Map<String, EngineOutput.GroupScore> totals = new LinkedHashMap<>();
        EngineOutput.GroupScore bizScore = new EngineOutput.GroupScore();
        bizScore.setScore(new BigDecimal("82.0000"));
        bizScore.setMaxscore(new BigDecimal("100"));
        totals.put("g002", bizScore);
        EngineOutput.GroupScore nullScore = new EngineOutput.GroupScore(); //纯收集组无分
        totals.put("g003", nullScore);
        output.setGroupTotals(totals);
        PerfSheetResultSnapshot snapshot = new PerfSheetResultSnapshot();
        snapshot.setOutput(output);
        view.setResult(snapshot);

        //正式动态行：数字+选项+文本三槽
        PerfMineResultView.DynRow formal = new PerfMineResultView.DynRow();
        formal.setGroupId("g002");
        formal.setIndkey("IND-DYN");
        formal.setRowstate("2");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("v_amount", new BigDecimal("120.5"));
        values.put("v_level", "A");
        values.put("v_comment", "这是一段自由文本评语，必须被排除");
        formal.setValues(values);
        //草稿行：同指标 rowstate=1，不得出现
        PerfMineResultView.DynRow draft = new PerfMineResultView.DynRow();
        draft.setGroupId("g002");
        draft.setIndkey("IND-DYN");
        draft.setRowstate("1");
        draft.setValues(Map.of("v_amount", new BigDecimal("999")));
        view.setDynRows(new ArrayList<>(List.of(formal, draft)));
        return view;
    }

    private PerfMineHistoryView historyOf(int count, boolean archived) {
        PerfMineHistoryView history = new PerfMineHistoryView();
        List<PerfMineHistoryPoint> points = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            PerfMineHistoryPoint p = new PerfMineHistoryPoint();
            p.setCycleName("历史周期-" + i);
            p.setBeginDate("202" + (i % 10) + "0101");
            p.setEndDate("202" + (i % 10) + "1231");
            p.setTotalscore(new BigDecimal(70 + i));
            p.setGradeName("良好");
            p.setRankNo((long) i);
            p.setArchived(archived);
            points.add(p);
        }
        history.setPoints(points);
        return history;
    }

    private static PerfMineResultView.ScoreRow scoreRow(String raterKey, String channelKey) {
        PerfMineResultView.ScoreRow row = new PerfMineResultView.ScoreRow();
        row.setRaterKey(raterKey);
        row.setChannelKey(channelKey);
        row.setIndkey("IND-X");
        row.setValues(Map.of("score", new BigDecimal("90")));
        return row;
    }

    private static Scheme.Group group(String id, String grpkey, String name, int sort, String parent) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setSortcode(sort);
        g.setParentId(parent);
        return g;
    }

    private static Scheme.ValueDef valueDef(String key, String name, String type, String unit,
                                            List<Scheme.OptionDef> options) {
        Scheme.ValueDef def = new Scheme.ValueDef();
        def.setValuekey(key);
        def.setName(name);
        def.setValuetype(type);
        def.setUnit(unit);
        def.setOptions(options);
        return def;
    }

    private static Scheme.OptionDef option(String value, String label) {
        Scheme.OptionDef opt = new Scheme.OptionDef();
        opt.setValue(value);
        opt.setLabel(label);
        return opt;
    }
}
