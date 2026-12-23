package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.service.PortalMeService;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Agent 工具：我的目标确认状态（perf_target_confirm），096 点码门控。
 *
 * <p>数据源复用门户 E2 行（含已签完的表），避免 myPendingConfirm 只返回待签行导致
 * "没有待办=已全部确认"的误判。这里的 mgrConfirm 是"我的上级对我的考核表复核位"，
 * 与 perf_my_todos 中"我作为上级待复核别人"的 mgrConfirmCount 不是同一含义。
 */
public class PerfTargetConfirmTool implements AiAgentTool {

    private static final String ACTION_CONFIRM_MINE = "perfSheet.confirmMine";
    private static final int ROW_LIMIT = 10;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    private final PortalMeService portalMeService;

    public PerfTargetConfirmTool(PortalMeService portalMeService) {
        this.portalMeService = portalMeService;
    }

    @Override
    public String name() {
        return "perf_target_confirm";
    }

    @Override
    public String displayName() {
        return "我的目标确认";
    }

    @Override
    public String description() {
        return "查询当前登录用户本人各考核周期的目标确认签署状态：本人是否已签字、直属上级是否已复核、"
                + "确认截止日与是否逾期。当用户问\"我的目标确认了吗、我签过字没有、上级复核了吗、"
                + "目标确认有没有逾期\"时使用。口径：仅本人 OBJKEY 的在途考核表；"
                + "我作为上级待复核别人的任务请用 perf_my_todos。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String visibleActionKey() {
        return ACTION_CONFIRM_MINE;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        List<PortalMyPerfCycleDto> rows = portalMeService.buildMyPerfCycles();
        if (rows == null || rows.isEmpty()) {
            return "未查询到您参与中的考核记录（已归档/已停止周期不在此列），无法判断目标确认状态。";
        }
        int selfPending = 0;
        int mgrPending = 0;
        StringBuilder detail = new StringBuilder();
        int listed = 0;
        for (PortalMyPerfCycleDto row : rows) {
            // 只有 CSTATE=2 确认中且 SSTATE=1 待目标确认的考核表才有签署任务；
            // 免确认项目会直接进入 CSTATE=3/SSTATE=2，签字位虽是默认 0 也不能报“待签”。
            boolean confirmStage = "2".equals(StringUtils.trimToEmpty(row.getCstate()))
                    && "1".equals(StringUtils.trimToEmpty(row.getSstate()));
            boolean self0 = confirmStage && "0".equals(StringUtils.trimToEmpty(row.getSelfConfirm()));
            boolean mgr0 = confirmStage && "0".equals(StringUtils.trimToEmpty(row.getMgrConfirm()));
            if (self0) {
                selfPending++;
            }
            if (mgr0) {
                mgrPending++;
            }
            if ((self0 || mgr0) && listed < ROW_LIMIT) {
                listed++;
                detail.append("- 「").append(StringUtils.defaultIfBlank(row.getCycleName(), "—")).append("」：")
                        .append("本人").append(self0 ? "**未签字**" : signText(row.getSelfConfirm()))
                        .append("，上级复核").append(mgr0 ? "**未完成**" : signText(row.getMgrConfirm()));
                if (StringUtils.isNotBlank(row.getConfirmDeadline())) {
                    detail.append("；截止日 ").append(PerfAgentToolSupport.d8(row.getConfirmDeadline()));
                    if (isOverdue(row.getConfirmDeadline())) {
                        detail.append("（已过截止日）");
                    }
                }
                detail.append('\n');
            }
        }
        StringBuilder sb = new StringBuilder();
        if (selfPending == 0 && mgrPending == 0) {
            sb.append("您参与中的 ").append(rows.size())
                    .append(" 个考核周期里，未见未完成的目标确认签署（无需上级复核的周期不视为待办）。");
        } else {
            sb.append("您还有 ").append(selfPending).append(" 个周期待本人签字、")
                    .append(mgrPending).append(" 个周期待上级复核：\n").append(detail);
        }
        sb.append("（口径：仅本人被考核的在途表；已归档/已停止周期不在此列。）");
        return sb.toString();
    }

    /** 签字位：1=已签；空/其他=无需或未开启该环节（0 的未签由调用方单独判定）。 */
    private static String signText(String flag) {
        if ("1".equals(StringUtils.trimToEmpty(flag))) {
            return "已完成";
        }
        return "无需该环节";
    }

    private static boolean isOverdue(String deadline) {
        try {
            String day = deadline.trim();
            if (day.length() < 8) {
                return false;
            }
            LocalDate date = LocalDate.parse(day.substring(0, 8), DAY_FMT);
            return date.isBefore(LocalDate.now());
        } catch (Exception e) {
            return false;
        }
    }
}
