package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.perf.analysis.dto.PerfAnalysisDistribution;
import org.farm2.perf.analysis.dto.PerfAnalysisOverview;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.service.PerfPortalStatsServiceInter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 工具：已发布周期绩效分析概览（perf_analysis_overview），147 门控。
 * 只出聚合数字（参与/出分/特殊/定档/均分/校准变化/等次分布），不含个人明细。
 */
public class PerfAnalysisOverviewTool implements AiAgentTool {

    private final PerfAnalysisServiceInter analysisService;
    private final PerfPortalStatsServiceInter portalStatsService;

    public PerfAnalysisOverviewTool(PerfAnalysisServiceInter analysisService,
                                    PerfPortalStatsServiceInter portalStatsService) {
        this.analysisService = analysisService;
        this.portalStatsService = portalStatsService;
    }

    @Override
    public String name() {
        return "perf_analysis_overview";
    }

    @Override
    public String displayName() {
        return "周期绩效分析";
    }

    @Override
    public String description() {
        return "查询某个已发布考核周期的整体绩效分析：参与人数、有总分人数、特殊处理数、定档人数、"
                + "平均分及与上一周期的变化、校准调整人数、各等次人数与占比。"
                + "当用户问\"这个周期绩效整体怎么样、等次分布如何、平均分多少、校准改了多少人\"时使用。"
                + "口径：仅已发布周期；cycleId 不传时取最近已发布周期；只给聚合，不含个人姓名与票行。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"cycleId\":{\"type\":\"string\",\"description\":\"已发布考核周期ID；可选，缺省为最近已发布周期\"}"
                + "}}";
    }

    @Override
    public String visibleActionKey() {
        return PerfAgentPermissionService.PERF_ANALYSIS_VIEW;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        if (PerfAgentToolSupport.loginname(ctx) == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        String cycleId = PerfAgentToolSupport.argString(argsJson, "cycleId");
        if (StringUtils.isBlank(cycleId)) {
            List<PortalPublishedCyclePoint> published = portalStatsService.loadPublishedCycles(1);
            if (published == null || published.isEmpty()) {
                return "暂无已发布且未归档的考核周期分析数据。";
            }
            cycleId = published.get(0).getCycleId();
        }
        try {
            PerfAnalysisOverview overview = analysisService.overview(cycleId);
            PerfAnalysisDistribution distribution = analysisService.distribution(cycleId, null);
            return render(overview, distribution);
        } catch (RuntimeException e) {
            return "该周期尚未发布、已归档或暂无可分析数据，请选择其他已发布周期。";
        }
    }

    private static String render(PerfAnalysisOverview o, PerfAnalysisDistribution d) {
        StringBuilder sb = new StringBuilder();
        sb.append("周期「").append(StringUtils.defaultIfBlank(o.getCycleName(), "—")).append("」");
        if (StringUtils.isNotBlank(o.getProjectName())) {
            sb.append("（项目：").append(o.getProjectName()).append("）");
        }
        sb.append("：参与 ").append(o.getParticipantCount()).append(" 人，有总分 ")
                .append(o.getScoreCount()).append(" 人，特殊处理 ").append(o.getSpecialCount()).append(" 人");
        if (o.isNoGrade()) {
            sb.append("；本周期不定档");
        } else if (o.getGradedCount() != null) {
            sb.append("，正常定档 ").append(o.getGradedCount()).append(" 人");
        }
        if (o.getAverageScore() != null) {
            sb.append("，平均分 ").append(PerfAgentToolSupport.fmtScore(o.getAverageScore()));
            if (o.getAverageScoreDelta() != null) {
                sb.append("（较上周期 ").append(signed(o.getAverageScoreDelta())).append("）");
            }
        }
        sb.append("。\n");
        if (!o.isNoGrade() && o.getChangeCount() != null) {
            sb.append("校准净调整 ").append(o.getChangeCount()).append(" 人（上调 ")
                    .append(o.getUpCount()).append("、下调 ").append(o.getDownCount())
                    .append("、不变 ").append(o.getUnchangedCount()).append("）。\n");
        }
        appendGrades(sb, d);
        sb.append("（口径：已发布周期正式结果；聚合统计，不含个人明细。）");
        return sb.toString();
    }

    private static void appendGrades(StringBuilder sb, PerfAnalysisDistribution d) {
        if (d == null || d.isNoGrade() || d.getTotals() == null || d.getTotals().getCells() == null) {
            return;
        }
        Map<String, PerfAnalysisDistribution.Cell> byGrade = new LinkedHashMap<>();
        for (PerfAnalysisDistribution.Cell cell : d.getTotals().getCells()) {
            byGrade.put(cell.getGradeKey(), cell);
        }
        sb.append("等次分布：");
        boolean first = true;
        for (PerfAnalysisDistribution.GradeItem grade : d.getGrades()) {
            PerfAnalysisDistribution.Cell cell = byGrade.get(grade.getKey());
            if (cell == null || cell.getCount() == 0) {
                continue;
            }
            if (!first) {
                sb.append("，");
            }
            first = false;
            sb.append(grade.getName()).append(' ').append(cell.getCount()).append(" 人");
            if (cell.getPercentage() != null) {
                sb.append("（").append(pct(cell.getPercentage())).append("%）");
            }
        }
        if (first) {
            sb.append("暂无定档数据");
        }
        sb.append("。\n");
    }

    private static String pct(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String signed(BigDecimal value) {
        String text = PerfAgentToolSupport.fmtScore(value);
        return value.signum() > 0 ? "+" + text : text;
    }
}
