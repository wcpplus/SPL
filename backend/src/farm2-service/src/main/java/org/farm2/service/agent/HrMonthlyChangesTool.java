package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Agent 工具：本月人事变动与近 6 月趋势（hr_monthly_changes）。
 *
 * <p>与门户 HR 驾驶舱"本月人事变动"卡 + 月度趋势图同源：
 * 本月入职/转正/离职=countLifeEventsByRange(月初,今)，调岗=countTransferUsers(月初,今)，
 * 趋势=listMonthlyEntryLeaveTrend(5 个月前月初,今)。
 */
public class HrMonthlyChangesTool implements AiAgentTool {

    private final HrEmpLifecycleServiceInter lifecycleService;
    private final HrEmpPositionServiceInter empPositionService;

    public HrMonthlyChangesTool(HrEmpLifecycleServiceInter lifecycleService,
                                HrEmpPositionServiceInter empPositionService) {
        this.lifecycleService = lifecycleService;
        this.empPositionService = empPositionService;
    }

    @Override
    public String name() {
        return "hr_monthly_changes";
    }

    @Override
    public String displayName() {
        return "本月人事变动";
    }

    @Override
    public String description() {
        return "查询本月人事变动（入职/转正/调岗/离职各多少人）及近6个月入离职趋势。"
                + "当用户询问本月入职人数、转正人数、调岗人数、离职人数、近几个月入离职趋势时使用。"
                + "口径：本月=自然月1日至查询当日，按人事事件统计；调岗按人去重；"
                + "与门户HR驾驶舱本月人事变动卡同源。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String visibleActionKey() {
        return HrAgentToolSupport.VISIBLE_PORTAL_HR;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        LocalDate now = LocalDate.now();
        String today = HrAgentToolSupport.yyyyMmDd(now);
        String monthStart = HrAgentToolSupport.yyyyMmDd(YearMonth.from(now).atDay(1));
        String trendFrom = HrAgentToolSupport.yyyyMmDd(YearMonth.from(now).minusMonths(5).atDay(1));
        HrLifeEventMonthCountDto monthEvents = lifecycleService.countLifeEventsByRange(monthStart, today);
        int transfer = empPositionService.countTransferUsers(monthStart, today);
        List<HrLifeTrendPointDto> trend = lifecycleService.listMonthlyEntryLeaveTrend(trendFrom, today);
        return render(monthEvents.getEntry(), monthEvents.getRegular(), monthEvents.getLeave(),
                transfer, trend, now);
    }

    static String render(int entry, int regular, int leave, int transfer,
                         List<HrLifeTrendPointDto> trend, LocalDate now) {
        StringBuilder sb = new StringBuilder();
        sb.append(YearMonth.from(now)).append(" 月（截至 ").append(HrAgentToolSupport.iso(now))
                .append("）人事变动：入职 ").append(entry).append(" 人、转正 ").append(regular)
                .append(" 人、调岗 ").append(transfer).append(" 人、离职 ").append(leave).append(" 人。");
        if (trend != null && !trend.isEmpty()) {
            sb.append("近 6 个月入离职趋势：");
            for (int i = 0; i < trend.size(); i++) {
                HrLifeTrendPointDto p = trend.get(i);
                if (i > 0) {
                    sb.append("；");
                }
                sb.append(p.getMonth()).append(" 入职 ").append(p.getEntry())
                        .append(" 人/离职 ").append(p.getLeave()).append(" 人");
            }
            sb.append("。");
        }
        sb.append("（口径：本月=自然月1日至查询当日，按人事事件统计；调岗按人去重；"
                + "与门户HR驾驶舱本月人事变动卡同源）");
        return sb.toString();
    }
}
