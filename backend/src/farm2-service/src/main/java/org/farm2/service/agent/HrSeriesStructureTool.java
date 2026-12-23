package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dto.HrSeriesStructureItemDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;

import java.time.LocalDate;
import java.util.List;

/**
 * Agent 工具：岗位序列人数分布（hr_series_structure）。
 *
 * <p>与门户 HR 驾驶舱"人员结构"环图同源：当前有效主岗按序列去重计人，
 * 不在任何序列主岗上的员工不计入（中心总数=各序列合计）。
 */
public class HrSeriesStructureTool implements AiAgentTool {

    private final HrEmpPositionServiceInter empPositionService;

    public HrSeriesStructureTool(HrEmpPositionServiceInter empPositionService) {
        this.empPositionService = empPositionService;
    }

    @Override
    public String name() {
        return "hr_series_structure";
    }

    @Override
    public String displayName() {
        return "岗位序列结构";
    }

    @Override
    public String description() {
        return "查询公司在职员工按岗位序列（如管理/技术/职能序列）的人数分布。"
                + "当用户询问各序列人数、人员结构、岗位序列构成时使用。"
                + "口径：按员工当前主岗所属序列统计，主岗不在任何序列的员工不计入；"
                + "与门户HR驾驶舱人员结构环图同源。";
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
        return render(empPositionService.listSeriesStructure(), LocalDate.now());
    }

    static String render(List<HrSeriesStructureItemDto> items, LocalDate date) {
        if (items == null || items.isEmpty()) {
            return "当前无序列分布数据（在职员工的主岗均未归入任何岗位序列，或序列主数据未配置）。"
                    + "（口径：按员工当前主岗所属序列统计）";
        }
        int total = 0;
        StringBuilder sb = new StringBuilder();
        sb.append("截至").append(HrAgentToolSupport.iso(date)).append("，公司在职员工序列分布：");
        for (int i = 0; i < items.size(); i++) {
            HrSeriesStructureItemDto item = items.get(i);
            total += item.getCount();
            if (i > 0) {
                sb.append("、");
            }
            sb.append(item.getSeriesname()).append(" ").append(item.getCount()).append(" 人");
        }
        sb.append("，合计 ").append(total).append(" 人。")
                .append("（口径：按员工当前主岗所属序列统计，主岗不在任何序列的员工不计入合计；"
                        + "与门户HR驾驶舱人员结构环图同源）");
        return sb.toString();
    }
}
