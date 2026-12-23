package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * P7-2 智能点评素材拼装器（D4 拍板粒度）。
 *
 * <p>安全红线：只读 {@link PerfMineResultView} 的汇总层字段（总分/等次/排名）、
 * EngineOutput 组级最终分与本人动态指标行（dynRows）；<b>永不读取 scoreRows/sharedRows
 * 票行</b>——具名票 channelKey 含真人登录名，N 人单元出 N 行数值可对号入座。
 * 文本/长文本/日期/附件值槽一律不进素材，只放数字(3)与选项(11，受控词汇)。
 *
 * <p>无状态 Spring Bean，单测可直接 new；输出 markdown 轻格式纯文本，由前端拼入用户消息。
 *
 * @author farm2-perf
 */
@Component
public class PerfInterviewAiMaterialBuilder {

    /** 历史成绩最多带入的周期点数（超出取最近 N 个并注明省略） */
    public static final int HISTORY_LIMIT = 8;

    /** 允许进入素材的值槽类型：3=数字、11=选项单选（其余 1文本/2长文本/4日期/7附件 排除） */
    private static final Set<String> ALLOWED_VALUE_TYPES = Set.of("3", "11");

    /** 动态指标行正式态（1=草稿仅属主可见，草稿行不进素材） */
    private static final String ROWSTATE_FORMAL = "2";

    /** 无成绩兜底句：防模型编造分数与等次 */
    static final String NO_SCORE_NOTE = "该周期无考核成绩，请仅依据可获取信息撰写，不得编造分数与等次。";

    public String build(PerfMineResultView current, PerfMineHistoryView history) {
        if (current == null) {
            throw new RuntimeException("考核结果视图为空，无法生成智能点评素材");
        }
        StringBuilder sb = new StringBuilder();
        appendObject(sb, current);
        appendCurrentSummary(sb, current);
        appendIndicatorLayer(sb, current);
        appendHistory(sb, history);
        appendWritingNote(sb);
        return sb.toString();
    }

    /*--------------------------------- 一、考核对象 ---------------------------------*/

    private void appendObject(StringBuilder sb, PerfMineResultView v) {
        sb.append("## 一、考核对象\n");
        sb.append("- 姓名：").append(nullToDash(v.getObjname())).append('\n');
        if (StringUtils.isNotBlank(v.getOrgname())) {
            sb.append("- 机构：").append(v.getOrgname()).append('\n');
        }
        sb.append("- 考核周期：").append(nullToDash(v.getCycleName()));
        if (StringUtils.isNotBlank(v.getBeginDate()) || StringUtils.isNotBlank(v.getEndDate())) {
            sb.append("（").append(d8(v.getBeginDate())).append(" 至 ").append(d8(v.getEndDate())).append("）");
        }
        sb.append('\n');
        if (v.isResigned()) {
            sb.append("- 特殊情况：考核期间离职（离职事实已冻结，本场不重算）\n");
        } else if (StringUtils.isNotBlank(v.getExempttype()) && !"0".equals(v.getExempttype())) {
            sb.append("- 特殊情况：特殊处理考核表（类型码 ").append(v.getExempttype()).append("）\n");
        }
    }

    /*--------------------------------- 二、本次总体结果 ---------------------------------*/

    private void appendCurrentSummary(StringBuilder sb, PerfMineResultView v) {
        sb.append("\n## 二、本次考核总体结果\n");
        if (v.getTotalscore() == null) {
            sb.append(NO_SCORE_NOTE).append('\n');
            return;
        }
        sb.append("- 综合总分：").append(fmtScore(v.getTotalscore())).append(" 分\n");
        if (StringUtils.isNotBlank(v.getGradeName())) {
            sb.append("- 最终等次：").append(v.getGradeName()).append('\n');
        }
        if (v.getRankNo() != null && v.getRosterSize() != null) {
            sb.append("- 段内排名：").append(v.getRankNo()).append('/').append(v.getRosterSize())
                    .append("（同分并列）\n");
        }
    }

    /*--------------------------------- 三、指标层（组级最终分 + 本人动态行） ---------------------------------*/

    private void appendIndicatorLayer(StringBuilder sb, PerfMineResultView v) {
        //两个子方法各自带小标题输出；整段无内容时不留空标题（无成绩场景第二段已有兜底句）
        appendGroupScores(sb, v);
        appendDynRows(sb, v);
    }

    /**
     * 供绩效 Agent 工具复用的指标层事实（P7-3 D6）：组级最终分 + 本人正式动态行数字/选项槽，
     * 含既有三级小标题；不含总体汇总、历史与撰写约束。安全边界与 P7-2 完全一致——
     * 底层两个 append 方法均不读 scoreRows/sharedRows，文本/附件/草稿行不出。
     * 视图为 null 或无指标事实时返回空串。
     */
    public String buildIndicatorFacts(PerfMineResultView v) {
        if (v == null) {
            return "";
        }
        StringBuilder body = new StringBuilder();
        appendGroupScores(body, v);
        appendDynRows(body, v);
        return body.toString();
    }

    /**
     * 指标组最终得分（EngineOutput.groupTotals，组级聚合值，无评价人身份）。
     * 根组与总分重复，跳过；纯收集组 score 为 null，跳过。
     * @return 是否输出了内容
     */
    private boolean appendGroupScores(StringBuilder body, PerfMineResultView v) {
        Scheme scheme = v.getScheme();
        EngineOutput output = v.getResult() == null ? null : v.getResult().getOutput();
        if (scheme == null || scheme.getGroups() == null || output == null
                || output.getGroupTotals() == null || output.getGroupTotals().isEmpty()) {
            return false;
        }
        scheme.ensureIndexes();
        StringBuilder block = new StringBuilder();
        scheme.getGroups().stream()
                .filter(g -> !Scheme.isRootGroup(g))
                .sorted(Comparator.comparing(Scheme.Group::getSortcode,
                        Comparator.nullsLast(Integer::compareTo)))
                .forEach(g -> {
                    EngineOutput.GroupScore gs = output.getGroupTotals().get(g.getGrpkey());
                    if (gs == null || gs.getScore() == null) {
                        return;
                    }
                    block.append("- ").append(g.getName()).append("：").append(fmtScore(gs.getScore())).append(" 分");
                    if (gs.getMaxscore() != null) {
                        block.append("（满分 ").append(fmtScore(gs.getMaxscore())).append("）");
                    }
                    block.append('\n');
                });
        if (block.isEmpty()) {
            return false;
        }
        body.append("\n## 三、指标层结果\n### 指标组最终得分\n").append(block);
        return true;
    }

    /**
     * 本人动态指标正式行：只取数字/选项槽，文本类槽位排除（D4）。
     * @return 是否输出了内容
     */
    private boolean appendDynRows(StringBuilder body, PerfMineResultView v) {
        Scheme scheme = v.getScheme();
        if (scheme == null || v.getDynRows() == null || v.getDynRows().isEmpty()) {
            return false;
        }
        scheme.ensureIndexes();
        StringBuilder block = new StringBuilder();
        for (PerfMineResultView.DynRow row : v.getDynRows()) {
            if (!ROWSTATE_FORMAL.equals(row.getRowstate()) || row.getValues() == null || row.getValues().isEmpty()) {
                continue;
            }
            Scheme.Gitem gitem = locateGitem(scheme, row.getGroupId(), row.getIndkey());
            if (gitem == null) {
                continue;
            }
            Map<String, String> allowed = renderAllowedValues(gitem, row.getValues());
            if (allowed.isEmpty()) {
                continue;
            }
            block.append("- ").append(StringUtils.defaultIfBlank(gitem.getIndname(), row.getIndkey())).append("：");
            boolean first = true;
            for (Map.Entry<String, String> e : allowed.entrySet()) {
                if (!first) {
                    block.append("；");
                }
                block.append(e.getKey()).append('=').append(e.getValue());
                first = false;
            }
            block.append('\n');
        }
        if (block.isEmpty()) {
            return false;
        }
        body.append("### 个人动态指标（正式记录）\n").append(block);
        return true;
    }

    /** 按 groupId+indkey 定位挂接指标项（同组同指标取首个，动态行作用域与之对齐）。 */
    private static Scheme.Gitem locateGitem(Scheme scheme, String groupId, String indkey) {
        List<Scheme.Gitem> gitems = scheme.gitemsByGroup == null ? null : scheme.gitemsByGroup.get(groupId);
        if (gitems == null) {
            return null;
        }
        return gitems.stream().filter(g -> indkey != null && indkey.equals(g.getIndkey())).findFirst().orElse(null);
    }

    /**
     * 从一行 values 中挑数字/选项槽并渲染为「值名 → 展示值」。
     * 选项值翻译为 option label（翻译不到回落原值）；数字去尾零并附单位。
     */
    private Map<String, String> renderAllowedValues(Scheme.Gitem gitem, Map<String, Object> values) {
        Map<String, Scheme.ValueDef> defs = new LinkedHashMap<>();
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef def : gitem.getValues()) {
                defs.put(def.getValuekey(), def);
            }
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : values.entrySet()) {
            if (e.getValue() == null) {
                continue;
            }
            Scheme.ValueDef def = defs.get(e.getKey());
            if (def == null || !ALLOWED_VALUE_TYPES.contains(def.getValuetype())) {
                continue;
            }
            out.put(StringUtils.defaultIfBlank(def.getName(), e.getKey()), renderValue(def, e.getValue()));
        }
        return out;
    }

    private static String renderValue(Scheme.ValueDef def, Object raw) {
        if ("11".equals(def.getValuetype())) {
            String optValue = String.valueOf(raw);
            if (def.getOptions() != null) {
                for (Scheme.OptionDef opt : def.getOptions()) {
                    if (optValue.equals(opt.getValue())) {
                        return StringUtils.defaultIfBlank(opt.getLabel(), optValue);
                    }
                }
            }
            return optValue;
        }
        String text = raw instanceof BigDecimal bd ? fmtScore(bd) : String.valueOf(raw);
        return StringUtils.isBlank(def.getUnit()) ? text : text + " " + def.getUnit();
    }

    /*--------------------------------- 四、同方案历次走势 ---------------------------------*/

    private void appendHistory(StringBuilder sb, PerfMineHistoryView history) {
        sb.append("\n## 四、同方案历次考核结果（最近 ").append(HISTORY_LIMIT).append(" 次）\n");
        if (history == null || history.getPoints() == null || history.getPoints().isEmpty()) {
            sb.append("暂无历史考核结果。\n");
            return;
        }
        List<PerfMineHistoryPoint> points = history.getPoints();
        int omitted = Math.max(0, points.size() - HISTORY_LIMIT);
        List<PerfMineHistoryPoint> recent = omitted == 0 ? points
                : points.subList(points.size() - HISTORY_LIMIT, points.size());
        for (PerfMineHistoryPoint p : recent) {
            sb.append("- ").append(nullToDash(p.getCycleName()))
                    .append("（").append(d8(p.getBeginDate())).append('-').append(d8(p.getEndDate())).append("）：");
            if (p.getTotalscore() == null) {
                sb.append("无成绩");
            } else {
                sb.append("总分 ").append(fmtScore(p.getTotalscore())).append(" 分");
                if (StringUtils.isNotBlank(p.getGradeName())) {
                    sb.append("，等次 ").append(p.getGradeName());
                }
                if (p.getRankNo() != null) {
                    sb.append("，排名 ").append(p.getRankNo());
                }
            }
            if (p.isArchived()) {
                sb.append("（已归档）");
            }
            sb.append('\n');
        }
        if (omitted > 0) {
            sb.append("更早 ").append(omitted).append(" 次考核结果略。\n");
        }
    }

    /*--------------------------------- 五、撰写约束 ---------------------------------*/

    private void appendWritingNote(StringBuilder sb) {
        sb.append("\n## 五、撰写约束\n")
                .append("仅依据以上事实数据撰写，禁止编造未出现的分数、等次、排名或事件；")
                .append("客观对事，不足处给出可执行的改进建议。\n");
    }

    /*--------------------------------- 公共小工具 ---------------------------------*/

    /** 分数统一去尾零纯文本（80.0000→80、80.50→80.5），toPlainString 保证不出科学计数法。 */
    static String fmtScore(BigDecimal value) {
        if (value == null) {
            return "—";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /** yyyyMMdd → yyyy-MM-dd，坏值/空值原样回落。 */
    private static String d8(String raw) {
        if (StringUtils.isBlank(raw) || raw.length() < 8) {
            return nullToDash(raw);
        }
        return raw.substring(0, 4) + "-" + raw.substring(4, 6) + "-" + raw.substring(6, 8);
    }

    private static String nullToDash(String s) {
        return StringUtils.isBlank(s) ? "—" : s;
    }
}
