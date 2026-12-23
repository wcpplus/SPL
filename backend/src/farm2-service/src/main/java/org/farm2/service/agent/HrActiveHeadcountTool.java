package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.service.HrEmpStatusClassifier;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Agent 工具：在职员工总数查询（hr_active_headcount）。
 *
 * <p>取数与门户 HR 驾驶舱 KPI"在职员工总数"轻量同源：直接用
 * {@link HrEmpStatusClassifier#load()} 的状态快照算在职集合（状态{1,2}），
 * <b>不调 buildSummary()</b>——那是 15+ SQL 的驾驶舱重聚合，Agent 场景可能被反复调用。
 *
 * <p>口径（与 PortalHrServiceImpl 第 5 步注释同源）：状态{1 试用, 2 正式}的员工总数，
 * 含"无生命周期事件但已配主岗"的正式推定；不含未入职、离职、退休。
 *
 * <p>设计见 docs/4-阶段档案/archive/第一期/详细设计/智能体Agent/M1-Agent节点方案设计.md 第七节。
 */
public class HrActiveHeadcountTool implements AiAgentTool {

    private final HrEmpStatusClassifier classifier;

    public HrActiveHeadcountTool(HrEmpStatusClassifier classifier) {
        this.classifier = classifier;
    }

    @Override
    public String name() {
        return "hr_active_headcount";
    }

    @Override
    public String displayName() {
        return "在职人数";
    }

    @Override
    public String description() {
        return "查询公司当前在职员工总人数。当用户询问公司人数、在职人数、员工规模时使用。"
                + "口径：状态为试用和正式的员工总数（含无入职事件但已配主岗的正式推定），"
                + "不含未入职、离职、退休人员；统计时点为查询当日实时快照。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String visibleActionKey() {
        // 公司级聚合（M2 R1）：仅 PORTAL_HR 持有者可见
        return HrAgentToolSupport.VISIBLE_PORTAL_HR;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        int count = countActive(classifier.load().statusCodes());
        return render(count, LocalDate.now());
    }

    /** 在职集合计数：状态码 ∈ {1 试用, 2 正式}（正式推定已被快照标为 2，自然包含） */
    static int countActive(Map<String, String> statusCodes) {
        int n = 0;
        for (String code : statusCodes.values()) {
            if (HrEmpStatusClassifier.STATUS_PROBATION.equals(code)
                    || HrEmpStatusClassifier.STATUS_REGULAR.equals(code)) {
                n++;
            }
        }
        return n;
    }

    /** 回灌文本：数字 + 完整口径（模型按 sys_prompt 纪律须原样转述口径） */
    static String render(int count, LocalDate date) {
        return "截至" + date.format(DateTimeFormatter.ISO_LOCAL_DATE)
                + "，公司在职员工共 " + count + " 人。"
                + "（口径：状态为试用和正式的员工总数，含无入职事件但已配主岗的正式推定；"
                + "不含未入职、离职、退休人员；统计时点=查询当日实时快照）";
    }
}
