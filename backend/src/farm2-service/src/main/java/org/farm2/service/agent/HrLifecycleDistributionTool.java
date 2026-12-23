package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：员工生命周期状态分布（hr_lifecycle_distribution）。
 *
 * <p>口径严格复刻门户 HR 驾驶舱"员工生命周期"卡（PortalHrServiceImpl.buildSummary 第 1 步）：
 * 状态快照一次 load；未入职=全集减去有状态码者再排除系统管理员账号（管理员排除已在分类器快照单点收口，
 * 直接取 snap.adminKeys()，不再自行查用户表）；
 * 当月离职/退休=快照状态{3,4} ∩ 本月离职(含退休)事件人；离职员工库=状态{3,4}累计。
 */
public class HrLifecycleDistributionTool implements AiAgentTool {

    private final HrEmpStatusClassifier classifier;
    private final HrEmpLifecycleServiceInter lifecycleService;

    public HrLifecycleDistributionTool(HrEmpStatusClassifier classifier,
                                       HrEmpLifecycleServiceInter lifecycleService) {
        this.classifier = classifier;
        this.lifecycleService = lifecycleService;
    }

    @Override
    public String name() {
        return "hr_lifecycle_distribution";
    }

    @Override
    public String displayName() {
        return "生命周期分布";
    }

    @Override
    public String description() {
        return "查询公司员工生命周期状态分布：未入职/试用/正式/当月离职退休/离职员工库累计各多少人。"
                + "当用户询问人员状态构成、试用期人数、正式员工人数、本月离职人数时使用。"
                + "口径：统计时点=查询当日；未入职不含系统管理员账号；当月离职退休=状态为离职/退休且事件发生在本月；"
                + "与门户HR驾驶舱员工生命周期卡同源。";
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
        HrEmpStatusClassifier.Snapshot snap = HrAgentToolSupport.loadSnapshot(ctx, classifier);
        Set<String> admins = snap.adminKeys();
        Set<String> leaveMonthKeys = lifecycleService.findActiveUserKeysByEventRange(
                monthStart, today, List.of(HrEmpStatusClassifier.STATUS_LEAVE,
                        HrEmpStatusClassifier.STATUS_RETIRE));
        return render(compute(snap.universe(), snap.statusCodes(), admins, leaveMonthKeys), now);
    }

    /**
     * 分布计算（与 buildSummary L88-103 逐步同源）。
     *
     * @return int[5]：未入职 / 试用 / 正式 / 当月离职退休 / 离职员工库累计
     */
    static int[] compute(Set<String> universe, Map<String, String> codes,
                         Set<String> admins, Set<String> leaveMonthKeys) {
        int probation = 0;
        int regular = 0;
        Set<String> archived = new HashSet<>();
        for (Map.Entry<String, String> e : codes.entrySet()) {
            if (HrEmpStatusClassifier.STATUS_PROBATION.equals(e.getValue())) {
                probation++;
            } else if (HrEmpStatusClassifier.STATUS_REGULAR.equals(e.getValue())) {
                regular++;
            } else if (HrEmpStatusClassifier.STATUS_LEAVE.equals(e.getValue())
                    || HrEmpStatusClassifier.STATUS_RETIRE.equals(e.getValue())) {
                archived.add(e.getKey());
            }
        }
        int notOnboard = 0;
        for (String key : universe) {
            if (!codes.containsKey(key) && !admins.contains(key)) {
                notOnboard++;
            }
        }
        int leaveMonth = 0;
        for (String key : leaveMonthKeys) {
            if (archived.contains(key)) {
                leaveMonth++;
            }
        }
        return new int[]{notOnboard, probation, regular, leaveMonth, archived.size()};
    }

    static String render(int[] d, LocalDate date) {
        return "截至" + HrAgentToolSupport.iso(date) + "，公司员工状态分布：未入职 " + d[0]
                + " 人、试用 " + d[1] + " 人、正式 " + d[2]
                + " 人、当月离职/退休 " + d[3] + " 人、离职员工库累计 " + d[4] + " 人。"
                + "（口径：未入职=无在职状态且非系统管理员账号；当月离职/退休=状态为离职或退休且事件发生在本月；"
                + "离职员工库=状态为离职/退休的累计总数；与门户HR驾驶舱员工生命周期卡同源）";
    }
}
