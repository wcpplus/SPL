package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.service.PortalMeService;

import java.util.List;

/**
 * Agent 工具：我参与的绩效周期（perf_my_cycles）。
 * 复用门户 E2 {@link PortalMeService#buildMyPerfCycles()}：非归档、本人考核表，
 * 含周期/考核表态与可用入口；已停止 8、已归档周期不在此列。
 */
public class PerfMyCyclesTool implements AiAgentTool {

    private static final int CYCLE_LIMIT = 10;

    private final PortalMeService portalMeService;

    public PerfMyCyclesTool(PortalMeService portalMeService) {
        this.portalMeService = portalMeService;
    }

    @Override
    public String name() {
        return "perf_my_cycles";
    }

    @Override
    public String displayName() {
        return "我的绩效周期";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人参与中的绩效考核周期清单：周期名称、周期阶段、考核表当前状态、"
                + "确认截止日，以及结果/申诉/点评面谈入口是否可用。"
                + "当用户问\"我最近参加了哪些考核、现在到哪一步了、这个周期我能不能看结果/申诉\"时使用。"
                + "口径：仅非归档且未停止的本人考核表；已归档历史结果用 perf_my_result_history；"
                + "本人签字/上级复核是否完成请改用 perf_target_confirm。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        List<PortalMyPerfCycleDto> rows = portalMeService.buildMyPerfCycles();
        if (rows == null || rows.isEmpty()) {
            return "未查询到您参与中的考核周期（已归档或已停止的周期不在此列）。";
        }
        StringBuilder sb = new StringBuilder("您参与中的绩效周期共 ").append(rows.size())
                .append(" 个，最多列 ").append(CYCLE_LIMIT).append(" 个：\n");
        rows.stream().limit(CYCLE_LIMIT).forEach(row -> {
            //周期名跨方案易重名，方案名前置作主识别；项目软删方案名为空时回退只显周期名
            String head = StringUtils.isBlank(row.getProjectName())
                    ? "「" + safe(row.getCycleName()) + "」"
                    : "方案「" + row.getProjectName() + "」／周期「" + safe(row.getCycleName()) + "」";
            sb.append("- ").append(head).append("：")
                    .append(PerfAgentToolSupport.cstateName(row.getCstate())).append("／")
                    .append(PerfAgentToolSupport.sstateName(row.getSstate()));
            if (StringUtils.isNotBlank(row.getConfirmDeadline())) {
                sb.append("；确认截止日 ").append(PerfAgentToolSupport.d8(row.getConfirmDeadline()));
            }
            sb.append("；入口：");
            boolean any = false;
            if (row.isResultEntry()) {
                sb.append("考核结果 ");
                any = true;
            }
            if (row.isAppealEntry()) {
                sb.append("申诉 ");
                any = true;
            }
            if (row.isInterviewEntry()) {
                sb.append("点评面谈 ");
                any = true;
            }
            if (!any) {
                sb.append("仅查看/确认 ");
            }
            sb.append('\n');
        });
        sb.append("（口径：与员工门户\"我的绩效\"卡片同源；目标两签明细用 perf_target_confirm，"
                + "待办数量用 perf_my_todos。）");
        return sb.toString();
    }

    private static String safe(String value) {
        return StringUtils.defaultIfBlank(value, "—");
    }
}
