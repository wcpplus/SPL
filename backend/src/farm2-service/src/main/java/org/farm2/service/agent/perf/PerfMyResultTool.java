package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.service.impl.PerfInterviewAiMaterialBuilder;

import java.util.Comparator;
import java.util.List;

/**
 * Agent 工具：我的考核结果（perf_my_result）。
 *
 * <p>登录人只从 ctx 取，模型不能传他人 login；cycleId 可选，但 mine 内部仍按 OBJKEY=本人 兜底。
 * 未指定周期时先用 history 定位本人最近考核点；归档点直接用历史摘要回答（mine 拒绝归档），
 * 未归档且 6/7 再取完整视图与本人指标层。任何不可读异常都转成业务话术，不回灌异常 message。
 *
 * <p>安全：输出仅汇总三件套 + 组级最终分 + 本人正式 dynRows 数字/选项槽，
 * 指标层复用 {@link PerfInterviewAiMaterialBuilder#buildIndicatorFacts}，票行与文本评语永不出。
 */
public class PerfMyResultTool implements AiAgentTool {

    private static final String ACTION_MINE = "perfResult.mine";

    private final PerfResultServiceInter resultService;
    private final PerfInterviewAiMaterialBuilder materialBuilder;

    public PerfMyResultTool(PerfResultServiceInter resultService,
                            PerfInterviewAiMaterialBuilder materialBuilder) {
        this.resultService = resultService;
        this.materialBuilder = materialBuilder;
    }

    @Override
    public String name() {
        return "perf_my_result";
    }

    @Override
    public String displayName() {
        return "我的考核结果";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人最近一次（或指定周期）的绩效考核结果：总分、等次、段内排名、"
                + "指标组最终得分与本人动态指标最终值。当用户问\"我这次/上次考核多少分、什么等次、"
                + "排第几、我的指标得分\"时使用。口径：仅已公示/已发布周期；排名为考核段内排名；"
                + "不含评价人票行与文本评语。历史走势类问题改用 perf_my_result_history。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"cycleId\":{\"type\":\"string\",\"description\":\"考核周期ID，可选；"
                + "不传则取本人最近一次考核结果\"}"
                + "}}";
    }

    @Override
    public String visibleActionKey() {
        return ACTION_MINE;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        String cycleId = PerfAgentToolSupport.argString(argsJson, "cycleId");
        PerfMineHistoryPoint latest = null;
        if (cycleId == null) {
            PerfMineHistoryView history = resultService.history(login);
            latest = pickLatest(history);
            if (latest == null) {
                return "暂未查询到您已公示/已发布的考核结果。";
            }
            if (latest.isArchived()) {
                return renderHistoryPoint(latest, true);
            }
            cycleId = latest.getCycleId();
        }
        try {
            PerfMineResultView view = resultService.mine(cycleId, login);
            return renderCurrent(view);
        } catch (RuntimeException e) {
            // mine 在未公示/归档/停止/不在花名册时抛业务异常；统一转安全话术，不透传 e.getMessage()
            if (latest != null) {
                return renderHistoryPoint(latest, false)
                        + "（该周期完整结果当前不可读，以上为历史摘要）";
            }
            return "该周期结果当前不可查看（可能尚未公示、已归档、已停止，或您不在该周期花名册中）；"
                    + "可改查 perf_my_result_history 或当前绩效待办。";
        }
    }

    /** 历史点按考核期间倒序取最近；日期为 yyyyMMdd 定长字符串可直接比较。 */
    private static PerfMineHistoryPoint pickLatest(PerfMineHistoryView history) {
        if (history == null || history.getPoints() == null || history.getPoints().isEmpty()) {
            return null;
        }
        List<PerfMineHistoryPoint> points = history.getPoints();
        return points.stream().max(Comparator
                .comparing((PerfMineHistoryPoint p) -> StringUtils.defaultString(p.getEndDate()))
                .thenComparing(p -> StringUtils.defaultString(p.getBeginDate()))
                .thenComparing(p -> StringUtils.defaultString(p.getCycleName()))).orElse(null);
    }

    private String renderCurrent(PerfMineResultView v) {
        StringBuilder sb = new StringBuilder();
        sb.append("周期「").append(PerfAgentToolSupport.defaultIfBlank(v.getCycleName(), "—")).append("」");
        sb.append("（").append(PerfAgentToolSupport.d8(v.getBeginDate()))
                .append(" 至 ").append(PerfAgentToolSupport.d8(v.getEndDate())).append("，")
                .append(PerfAgentToolSupport.cstateName(v.getCstate())).append("）。");
        if (v.isNoGrade()) {
            sb.append("本周期为不定档项目，不产出等次。");
        }
        if (v.getTotalscore() == null) {
            sb.append("暂无总分。");
        } else {
            sb.append("综合总分 ").append(PerfAgentToolSupport.fmtScore(v.getTotalscore())).append(" 分；");
            if (StringUtils.isNotBlank(v.getGradeName())) {
                sb.append("等次 ").append(v.getGradeName()).append("；");
            }
            if (v.getRankNo() != null && v.getRosterSize() != null) {
                sb.append("段内排名 ").append(v.getRankNo()).append('/').append(v.getRosterSize())
                        .append("（同分并列，分母为该考核段参评人数）；");
            }
        }
        if (v.isResigned()) {
            sb.append("考核期间离职（事实已按启动基线冻结）；");
        }
        if (PerfAgentToolSupport.isExempt(v.getExempttype())) {
            sb.append("特殊处理考核表（具体原因以系统页面为准）；");
        }
        sb.append('\n');
        String facts = materialBuilder.buildIndicatorFacts(v);
        if (StringUtils.isNotBlank(facts)) {
            sb.append(facts).append('\n');
        }
        sb.append("（口径：仅汇总结果与本人正式指标最终值；不含评价人票行、渠道信息与文本评语。）");
        return sb.toString();
    }

    private static String renderHistoryPoint(PerfMineHistoryPoint p, boolean archived) {
        StringBuilder sb = new StringBuilder();
        sb.append("您最近一次有成绩的考核周期为「")
                .append(PerfAgentToolSupport.defaultIfBlank(p.getCycleName(), "—")).append("」");
        sb.append("（").append(PerfAgentToolSupport.d8(p.getBeginDate()))
                .append(" 至 ").append(PerfAgentToolSupport.d8(p.getEndDate())).append("）：");
        if (p.getTotalscore() == null) {
            sb.append("暂无总分；");
        } else {
            sb.append("总分 ").append(PerfAgentToolSupport.fmtScore(p.getTotalscore())).append(" 分；");
            if (StringUtils.isNotBlank(p.getGradeName())) {
                sb.append("等次 ").append(p.getGradeName()).append("；");
            }
            if (p.getRankNo() != null) {
                // 历史点不返回 rosterSize，不得用周期总人数冒充分母
                sb.append("段内排名 ").append(p.getRankNo()).append("（历史摘要未返回段内人数）；");
            }
        }
        if (p.isSpecial()) {
            sb.append("特殊处理考核表；");
        }
        if (archived || p.isArchived()) {
            sb.append("该周期已归档，完整指标明细需在系统结果页查看；");
        }
        return sb.toString();
    }
}
