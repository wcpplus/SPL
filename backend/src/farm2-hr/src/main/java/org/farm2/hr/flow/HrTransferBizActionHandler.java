package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HR 调岗业务动作（M4.3）：审批通过后结束员工原主岗、在目标岗位开新岗（生效日=当天）。
 * 目标岗位以<b>岗位编码</b>传入（启动表单岗位选择字段产出），执行时解析为岗位。
 *
 * <p>幂等：员工当前主岗即目标岗位时跳过，重复执行/重入不产生脏数据。
 *
 * @author SPL
 */
@Component
public class HrTransferBizActionHandler implements FlowBizActionHandler {

    public static final String ACTION_KEY = "HR_TRANSFER";
    /** 变动类型=调岗（EmpAssignDto changetype：1入职 2调岗 4晋升/降级） */
    private static final String CHANGE_TYPE_TRANSFER = "2";

    private final HrEmpPositionServiceInter empPositionService;
    private final HrPositionServiceInter positionService;

    public HrTransferBizActionHandler(HrEmpPositionServiceInter empPositionService,
                                      HrPositionServiceInter positionService) {
        this.empPositionService = empPositionService;
        this.positionService = positionService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    public String getGroup() {
        return "人事管理";
    }

    @Override
    public String getTitle() {
        return "调岗";
    }

    @Override
    public String getDescription() {
        return "结束员工当前主岗任职，按岗位编码定位目标岗位开新岗（生效日=当天）";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        return List.of(
                new FlowBizActionParam("userkey", true, FlowVariableType.USER, "调岗员工登录名"),
                new FlowBizActionParam("positioncode", true, FlowVariableType.POSITION, "目标岗位编码"));
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        return List.of(
                new FlowBizActionOutput(OUT_NEW_POSITION_ID, FlowVariableType.STRING,
                        "新任职记录 ID"),
                new FlowBizActionOutput(OUT_START_DATE, FlowVariableType.STRING,
                        "新岗位生效日（yyyyMMdd）"),
                new FlowBizActionOutput(OUT_TARGET_POSITION_CODE, FlowVariableType.POSITION,
                        "目标岗位编码"));
    }

    /** 输出 key（actionKey 命名空间，全局唯一；下游条件/试运行模拟按此引用） */
    public static final String OUT_NEW_POSITION_ID = ACTION_KEY + ".newPositionId";
    public static final String OUT_START_DATE = ACTION_KEY + ".startDate";
    public static final String OUT_TARGET_POSITION_CODE = ACTION_KEY + ".targetPositionCode";

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        String userkey = String.valueOf(ctx.getParams().get("userkey"));
        String positioncode = String.valueOf(ctx.getParams().get("positioncode"));

        //岗位编码 → 岗位（编码不存在=失败，走失败分支）
        HrPosition target = positionService.getByCode(positioncode);
        if (target == null) {
            throw new RuntimeException("目标岗位编码不存在:" + positioncode);
        }

        //幂等：已在目标岗位则跳过（重复执行/失败后重入不产生脏数据）
        HrEmpPosition current = empPositionService.getCurrentMain(userkey);
        if (current != null && target.getId().equals(current.getPositionid())) {
            return FlowBizActionResult.ok("员工已在目标岗位，跳过重入");
        }

        String startDate = FarmTimeTool.getTimeDate14().substring(0, 8);
        EmpAssignDto dto = new EmpAssignDto();
        dto.setUserkey(userkey);
        dto.setPositionid(target.getId());
        dto.setStartdate(startDate);
        dto.setChangetype(CHANGE_TYPE_TRANSFER);
        dto.setNote("流程自动调岗，实例:" + ctx.getInstanceId());
        //流程经人工审批节点，视同超编二次确认；原因随任职备注留痕（软门控不阻断流程）
        dto.setHeadcountConfirmed("1");
        dto.setHeadcountReason("工作流审批办理自动确认，实例:" + ctx.getInstanceId());
        HrEmpPosition newPosition = empPositionService.transfer(dto);
        //回写声明的输出变量（与 getOutputs 对齐），供下游节点/条件引用
        Map<String, Object> outputs = new LinkedHashMap<>();
        outputs.put(OUT_NEW_POSITION_ID, newPosition.getId());
        outputs.put(OUT_START_DATE, startDate);
        outputs.put(OUT_TARGET_POSITION_CODE, positioncode);
        return FlowBizActionResult.ok("调岗成功，新任职记录:" + newPosition.getId(), outputs);
    }
}
