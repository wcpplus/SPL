package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.service.portal.dto.PortalPerfConfirmItemDto;
import org.farm2.service.portal.dto.PortalPerfEtaskItemDto;
import org.farm2.service.portal.dto.PortalPerfInterviewItemDto;
import org.farm2.service.portal.dto.PortalPerfTodoDto;
import org.farm2.service.portal.service.PortalMeService;

import java.util.List;

/**
 * Agent 工具：我的绩效待办（perf_my_todos）。
 * 直接复用门户 E1 装配 {@link PortalMeService#buildPerfTodos()}，计数与明细同门户同源；
 * 登录即可（与 /api/portal/me/perf-todos 的 SYS.login 口径一致）。
 */
public class PerfMyTodosTool implements AiAgentTool {

    /** 每类待办最多列几条明细（总数另报，避免刷屏） */
    private static final int DETAIL_LIMIT = 5;

    private final PortalMeService portalMeService;

    public PerfMyTodosTool(PortalMeService portalMeService) {
        this.portalMeService = portalMeService;
    }

    @Override
    public String name() {
        return "perf_my_todos";
    }

    @Override
    public String displayName() {
        return "我的绩效待办";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人的绩效待办：待本人目标确认、待我作为上级复核、待评价票（环评/共评）、"
                + "待我点评面谈的数量与简要明细。当用户问\"我有哪些绩效待办、要填评价、要确认目标、"
                + "还有几场点评面谈没做\"时使用。口径与员工门户绩效卡片完全一致；"
                + "目标签署完成状态明细改用 perf_target_confirm。";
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
        PortalPerfTodoDto todo = portalMeService.buildPerfTodos();
        if (todo == null) {
            return "暂未查询到绩效待办。";
        }
        int total = todo.getSelfConfirmCount() + todo.getMgrConfirmCount()
                + todo.getEtaskCount() + todo.getInterviewCount();
        if (total == 0) {
            return "您当前没有绩效待办（无待确认、待复核、待评价、待点评面谈任务）。";
        }
        StringBuilder sb = new StringBuilder("您当前共有 ").append(total).append(" 项绩效待办：\n");
        sb.append("- 待本人目标确认：").append(todo.getSelfConfirmCount()).append(" 项；\n");
        sb.append("- 待我作为上级复核：").append(todo.getMgrConfirmCount()).append(" 项；\n");
        sb.append("- 待评价票：").append(todo.getEtaskCount()).append(" 项；\n");
        sb.append("- 待我点评面谈：").append(todo.getInterviewCount()).append(" 项。\n");

        appendConfirmDetails(sb, todo.getConfirmItems());
        appendEtaskDetails(sb, todo.getEtaskItems());
        appendInterviewDetails(sb, todo.getInterviewItems());
        sb.append("（口径：与员工门户\"绩效待办\"卡片同源；需要前往办理时可再调用 perf_user_menus 获取功能菜单。）");
        return sb.toString();
    }

    private static void appendConfirmDetails(StringBuilder sb, List<PortalPerfConfirmItemDto> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        sb.append("确认类明细（最多 ").append(DETAIL_LIMIT).append(" 条）：\n");
        items.stream().limit(DETAIL_LIMIT).forEach(item -> sb.append("- ")
                .append("self".equals(item.getTodoType()) ? "本人目标确认" : "上级复核")
                .append("｜").append(projectCycle(item.getProjectName(), item.getCycleName()))
                .append("｜对象「").append(safe(item.getObjName())).append("」\n"));
    }

    private static void appendEtaskDetails(StringBuilder sb, List<PortalPerfEtaskItemDto> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        sb.append("评价类明细（最多 ").append(DETAIL_LIMIT).append(" 条）：\n");
        items.stream().limit(DETAIL_LIMIT).forEach(item -> sb.append("- ")
                .append(projectCycle(item.getProjectName(), item.getCycleName()))
                .append("｜被评价人「").append(safe(item.getObjName()))
                .append("」｜评价组「").append(safe(item.getGroupName())).append("」｜评价单元「")
                .append(safe(item.getUnitName())).append("」\n"));
    }

    private static void appendInterviewDetails(StringBuilder sb, List<PortalPerfInterviewItemDto> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        sb.append("点评面谈明细（最多 ").append(DETAIL_LIMIT).append(" 条）：\n");
        items.stream().limit(DETAIL_LIMIT).forEach(item -> sb.append("- ")
                .append(projectCycle(item.getProjectName(), item.getCycleName()))
                .append("｜被点评人「").append(safe(item.getObjName())).append("」\n"));
    }

    /**
     * 方案名＋周期名白话片段：周期名跨方案易重名，方案名前置作主识别；
     * 项目软删导致方案名为空时只输出周期段，不产生「方案「—」」废话。
     */
    private static String projectCycle(String projectName, String cycleName) {
        String cyclePart = "周期「" + safe(cycleName) + "」";
        return StringUtils.isBlank(projectName) ? cyclePart : "方案「" + projectName + "」｜" + cyclePart;
    }

    private static String safe(String value) {
        return StringUtils.defaultIfBlank(value, "—");
    }
}
