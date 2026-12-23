package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.service.PerfResultServiceInter;

import java.util.Comparator;
import java.util.List;

/**
 * Agent 工具：我的历次绩效结果（perf_my_result_history）。
 * 149 点码门控；只读本人历史序列（含已归档），不返回排名分母与票行。
 */
public class PerfMyResultHistoryTool implements AiAgentTool {

    private static final String ACTION_HISTORY = "perfResult.history";
    private static final int HISTORY_LIMIT = 10;

    private final PerfResultServiceInter resultService;

    public PerfMyResultHistoryTool(PerfResultServiceInter resultService) {
        this.resultService = resultService;
    }

    @Override
    public String name() {
        return "perf_my_result_history";
    }

    @Override
    public String displayName() {
        return "我的绩效历史";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人历次已发布/公示考核结果的序列：每个周期的总分、等次、段内排名，"
                + "含已归档周期。当用户问\"我的绩效历史、历年走势、最近几次考核怎么样、同比/环比\"时使用。"
                + "口径：仅含有成绩的周期，按考核期间倒序最多列 10 次；历史排名不返回段内人数；"
                + "单次结果明细改用 perf_my_result。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String visibleActionKey() {
        return ACTION_HISTORY;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        PerfMineHistoryView history = resultService.history(login);
        if (history == null || history.getPoints() == null || history.getPoints().isEmpty()) {
            return "暂未查询到您的历史考核结果。";
        }
        List<PerfMineHistoryPoint> points = history.getPoints();
        List<PerfMineHistoryPoint> sorted = points.stream()
                .sorted(Comparator
                        .comparing((PerfMineHistoryPoint p) -> StringUtils.defaultString(p.getEndDate()))
                        .thenComparing(p -> StringUtils.defaultString(p.getBeginDate()))
                        .reversed())
                .limit(HISTORY_LIMIT)
                .toList();
        StringBuilder sb = new StringBuilder("我的历次考核结果（按考核期间倒序，最多 ")
                .append(HISTORY_LIMIT).append(" 次）：\n");
        for (PerfMineHistoryPoint p : sorted) {
            sb.append("- 「").append(PerfAgentToolSupport.defaultIfBlank(p.getCycleName(), "—")).append("」（")
                    .append(PerfAgentToolSupport.d8(p.getBeginDate())).append(" 至 ")
                    .append(PerfAgentToolSupport.d8(p.getEndDate())).append("）：");
            if (p.getTotalscore() == null) {
                sb.append("无成绩");
            } else {
                sb.append("总分 ").append(PerfAgentToolSupport.fmtScore(p.getTotalscore())).append(" 分");
                if (StringUtils.isNotBlank(p.getGradeName())) {
                    sb.append("，等次 ").append(p.getGradeName());
                }
                if (p.getRankNo() != null) {
                    sb.append("，段内排名 ").append(p.getRankNo());
                }
            }
            if (p.isArchived()) {
                sb.append("（已归档）");
            }
            if (p.isSpecial()) {
                sb.append("（特殊处理）");
            }
            sb.append('\n');
        }
        int omitted = Math.max(0, points.size() - HISTORY_LIMIT);
        if (omitted > 0) {
            sb.append("更早 ").append(omitted).append(" 次未列出。\n");
        }
        sb.append("（口径：仅已公示/已发布且有成绩的考核表；排名为考核段内排名，历史点不含段内人数。）");
        return sb.toString();
    }
}
