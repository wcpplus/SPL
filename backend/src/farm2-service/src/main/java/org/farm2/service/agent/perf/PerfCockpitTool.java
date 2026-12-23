package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;

import java.util.List;
import java.util.Map;

/**
 * Agent 工具：绩效驾驶舱汇总（perf_cockpit），PORTAL_PERF 门控。
 * 只出全局聚合与周期概况，不含个人结果明细（D10）。
 */
public class PerfCockpitTool implements AiAgentTool {

    private static final String ACTION_PORTAL_PERF = "PORTAL_PERF";
    private static final String[] STAGES = {"2", "3", "4", "5", "6", "7"};

    private final PerfPortalStatsServiceInter portalStatsService;
    private final PerfCycleServiceInter cycleService;

    public PerfCockpitTool(PerfPortalStatsServiceInter portalStatsService,
                           PerfCycleServiceInter cycleService) {
        this.portalStatsService = portalStatsService;
        this.cycleService = cycleService;
    }

    @Override
    public String name() {
        return "perf_cockpit";
    }

    @Override
    public String displayName() {
        return "绩效驾驶舱";
    }

    @Override
    public String description() {
        return "查询绩效驾驶舱的全局汇总：在途考核表数与覆盖员工数、目标确认数、评价票提交进度、"
                + "未办结申诉数、各阶段周期数量，以及最近已发布周期。"
                + "当用户问\"绩效整体进展、多少人待评价/待申诉、进行中周期都在什么阶段、最近发布了哪些周期\"时使用。"
                + "口径：在途周期（2~7、非归档）跨周期不去重；只给全局聚合，不提供个人分数或下属明细。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String visibleActionKey() {
        return ACTION_PORTAL_PERF;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        if (PerfAgentToolSupport.loginname(ctx) == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        PortalCockpitStats stats = portalStatsService.loadCockpitStats();
        Map<String, Integer> stages = cycleService.countActiveGroupByCstate();
        StringBuilder sb = new StringBuilder("绩效驾驶舱（在途周期 2~7、非归档口径）：\n");
        if (stats != null) {
            sb.append("- 考核覆盖：").append(stats.getCoveredSheetCount()).append(" 张考核表，覆盖 ")
                    .append(stats.getCoveredUserCount()).append(" 名员工；被考核人本人已签字 ")
                    .append(stats.getConfirmedSheetCount()).append(" 张；\n");
            sb.append("- 评价进度：已提交 ").append(stats.getSubmittedEtaskCount()).append("/")
                    .append(stats.getTotalEtaskCount()).append(" 张评价票；\n");
            sb.append("- 申诉：未办结 ").append(stats.getPendingAppealCount()).append(" 件（待受理 ")
                    .append(stats.getPendingReceiveCount()).append("、处理中 ")
                    .append(stats.getPendingHandleCount()).append("）。\n");
        }
        if (stages != null) {
            sb.append("- 周期阶段：");
            boolean first = true;
            for (String stage : STAGES) {
                if (!first) {
                    sb.append("，");
                }
                first = false;
                sb.append(PerfAgentToolSupport.cstateName(stage)).append(' ')
                        .append(stages.getOrDefault(stage, 0));
            }
            sb.append("。\n");
        }
        appendPublished(sb, portalStatsService.loadPublishedCycles(5));
        sb.append("（口径：全局聚合，跨周期考核表数不去重；不含个人结果明细。）");
        return sb.toString();
    }

    private static void appendPublished(StringBuilder sb, List<PortalPublishedCyclePoint> published) {
        if (published == null || published.isEmpty()) {
            return;
        }
        sb.append("- 最近已发布未归档周期：");
        for (int i = 0; i < published.size(); i++) {
            PortalPublishedCyclePoint p = published.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append("「").append(StringUtils.defaultIfBlank(p.getCycleName(), "—")).append("」（")
                    .append(p.getMemberCount()).append(" 人");
            if (StringUtils.isNotBlank(p.getPublishTime())) {
                sb.append("，发布 ").append(PerfAgentToolSupport.d8(p.getPublishTime()));
            }
            sb.append("）");
        }
        sb.append("。\n");
    }
}
