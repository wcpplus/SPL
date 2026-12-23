package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.service.HrEmpRosterServiceInter;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 工具：档案模板字段清单（hr_profile_fields_list）。
 *
 * <p>开放工具（visibleActionKey=null，模板元数据非敏感）：发布版字段链经
 * getProfileFields 现成装配（标量字段，已排除明细组），下发 fieldtype +
 * 选项/字典 code-label 对照——支撑 hr_emp_profile_query 的值归一化与模型填参准确率。
 */
public class HrProfileFieldsListTool implements AiAgentTool {

    private final HrEmpRosterServiceInter rosterService;

    public HrProfileFieldsListTool(HrEmpRosterServiceInter rosterService) {
        this.rosterService = rosterService;
    }

    @Override
    public String name() {
        return "hr_profile_fields_list";
    }

    @Override
    public String displayName() {
        return "档案字段清单";
    }

    @Override
    public String description() {
        return "查看员工档案模板有哪些字段（字段名称+标识+类型+可选项对照），用于了解能问哪些档案问题。"
                + "当用户询问「档案里有什么信息、能查哪些字段」，或按字段查人前不确定字段名时使用。"
                + "hr_emp_profile_query 的 field 参数填「字段名称」或「标识」均可。"
                + "口径：当前发布版本档案模板的标量字段（不含明细分组）；仅字段定义，不含任何人的数据。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        RosterProfileFieldsDto dto = rosterService.getProfileFields();
        if (dto == null || dto.getFields() == null || dto.getFields().isEmpty()) {
            return "当前没有发布中的员工档案模板（或模板无标量字段）。";
        }
        List<String> lines = new ArrayList<>();
        for (RosterProfileFieldsDto.Item item : dto.getFields()) {
            StringBuilder line = new StringBuilder();
            // 标识必须显式列出（联调实踩："最高学历（学历）"括号里是类型名，
            // 模型误当字段标识去 profile_query 连试连拒）
            line.append(item.getName()).append("（标识 ").append(item.getFieldkey())
                    .append("，类型 ").append(HrAgentToolSupport.typeName(item.getFieldtype()));
            if (item.isRequired()) {
                line.append("，必填");
            }
            line.append("）");
            if (item.getOptions() != null && !item.getOptions().isEmpty()) {
                List<String> opts = new ArrayList<>();
                for (RosterProfileFieldsDto.Option o : item.getOptions()) {
                    opts.add(o.getLabel() + "=" + o.getValue());
                }
                line.append(" 选项：").append(String.join("、", opts));
            }
            if (item.getDicItems() != null && !item.getDicItems().isEmpty()) {
                List<String> dics = new ArrayList<>();
                int shown = 0;
                for (RosterProfileFieldsDto.DicItem d : item.getDicItems()) {
                    if (shown++ >= 10) {
                        dics.add("等 " + item.getDicItems().size() + " 项");
                        break;
                    }
                    dics.add(d.getName());
                }
                line.append(" 字典：").append(String.join("、", dics));
            }
            if (FormFieldType.TEXT.equals(item.getFieldtype())
                    || FormFieldType.TEXTAREA.equals(item.getFieldtype())
                    || FormFieldType.ID_CARD.equals(item.getFieldtype())) {
                line.append("（模糊查询仅HR）");
            }
            lines.add(line.toString());
        }
        return "员工档案模板（版本 " + (dto.getVersion() == null ? "?" : dto.getVersion())
                + "）共 " + lines.size() + " 个可查询字段：\n" + String.join("\n", lines)
                + "\n（口径：当前发布版模板的标量字段，不含明细分组；仅字段定义，不含任何人数据）";
    }
}
