package org.farm2.hr.flow;

import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 员工档案写入业务动作：按节点动态字段映射把流程数据（如合同附件）合并写入员工档案。
 *
 * <p>字段写入与附件注册由 {@link HrEmpProfileServiceInter#mergeProfileFields} 完成
 * （只动映射字段、幂等可重入）；输出档案完成百分比，供下游连线条件分流。
 *
 * @author SPL
 */
@Component
public class HrProfileSaveBizActionHandler implements FlowBizActionHandler {

    public static final String ACTION_KEY = "HR_PROFILE_SAVE";
    /** 输出 key（actionKey 命名空间） */
    public static final String OUT_PERCENT = ACTION_KEY + ".percent";
    public static final String OUT_PERCENT_ALL = ACTION_KEY + ".percentAll";

    private final HrEmpProfileServiceInter empProfileService;

    public HrProfileSaveBizActionHandler(HrEmpProfileServiceInter empProfileService) {
        this.empProfileService = empProfileService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    public String getGroup() {
        //v0.19 分组拆分：账号与人员主数据类动作归"人员管理"，人事事件/合同类留"人事管理"
        return "人员管理";
    }

    @Override
    public String getTitle() {
        return "写入员工档案";
    }

    @Override
    public String getDescription() {
        return "按字段映射把流程数据（如合同）合并写入员工档案，返回档案完成百分比";
    }

    @Override
    public String getDynamicSchema() {
        return HrProfileDynamicFieldProvider.SCHEMA_KEY;
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        return List.of(new FlowBizActionParam("userkey", true, FlowVariableType.USER,
                "目标员工登录名"));
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        return List.of(
                new FlowBizActionOutput(OUT_PERCENT, FlowVariableType.NUMBER,
                        "必填完成率（0~100）"),
                new FlowBizActionOutput(OUT_PERCENT_ALL, FlowVariableType.NUMBER,
                        "全部字段完成率（0~100）"));
    }

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        String userkey = String.valueOf(ctx.getParams().get("userkey"));
        ProfileMergeResultDto result = empProfileService.mergeProfileFields(
                userkey, ctx.getDynamicArgs(), "流程实例:" + ctx.getInstanceId());
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_PERCENT, result.getPercent());
        outputs.put(OUT_PERCENT_ALL, result.getPercentAll());
        return FlowBizActionResult.ok(
                "员工档案写入完成，必填完成率 " + result.getPercent()
                        + "%，总完成率 " + result.getPercentAll() + "%", outputs);
    }
}
