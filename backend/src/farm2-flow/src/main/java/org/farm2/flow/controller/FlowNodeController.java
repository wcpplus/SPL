package org.farm2.flow.controller;

import org.farm2.flow.dto.FlowAssigneeTestDto;
import org.farm2.flow.dto.FlowBizActionMetaDto;
import org.farm2.flow.dto.FlowExprCheckDto;
import org.farm2.flow.dto.FlowInlineFormDto;
import org.farm2.flow.dto.FlowVarTreeDto;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.flow.service.FlowNodeServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流程节点（设计器支撑：节点类型清单/变量树/内联表单创建）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flownode")
public class FlowNodeController {

    @Autowired
    private FlowNodeServiceInter flowNodeServiceImpl;
    @Autowired
    private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Autowired
    private FlowBizActionRegistry bizActionRegistry;
    @Autowired
    private org.farm2.flow.node.FlowDynamicFieldRegistry dynamicFieldRegistry;

    /** 节点类型清单（设计器左侧节点面板；含 enabled 标记，未启用的前端不渲染） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @GetMapping("/types")
    public FarmResponseResult getNodeTypes() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowNodeServiceImpl.getNodeTypes());
    }

    /** 变量树（变量树选择器/连线条件弹窗数据源；草稿优先、无草稿取当前发布） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @GetMapping("/loadAllVars")
    public FarmResponseResult loadAllVars(@RequestParam String defineid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowNodeServiceImpl.loadAllVars(defineid));
    }

    /** 变量树（画布实时模式）：以请求携带的当前画布节点为输入聚合，变量树与画布即时一致 */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @PostMapping("/loadAllVars")
    public FarmResponseResult loadAllVarsLive(@RequestBody FlowVarTreeDto req) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowNodeServiceImpl.loadAllVars(req));
    }

    /** 业务动作清单（BIZ_ACTION 节点配置数据源：动作下拉 + 参数声明） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @GetMapping("/bizactions")
    public FarmResponseResult listBizActions() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                bizActionRegistry.listAll().stream().map(FlowBizActionMetaDto::of).toList());
    }

    /** 动态字段清单（动态映射配置：目标字段下拉；schemaKey 无对应定义返回业务错误） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @GetMapping("/dynamicfields")
    public FarmResponseResult dynamicFields(@RequestParam String schemaKey) {
        if (!dynamicFieldRegistry.isRegistered(schemaKey)) {
            throw new RuntimeException("动态字段定义不存在：" + schemaKey);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                dynamicFieldRegistry.getFields(schemaKey));
    }

    /** 节点专属表单自动创建（节点即表单；KEY=FLOW_<流程KEY>_<节点ID>，同节点幂等） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/inlineform")
    public FarmResponseResult createInlineForm(@RequestBody FlowInlineFormDto req) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowInlineFormServiceImpl.createInlineForm(req));
    }

    /** 执行人规则测试（弹窗；脱离实例按显式入参解析，返回最终执行人登录名+姓名） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @PostMapping("/resolve-assignees")
    public FarmResponseResult resolveAssignees(@RequestBody FlowAssigneeTestDto req) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowNodeServiceImpl.resolveAssignees(req));
    }

    /**
     * 连线条件试编译（设计器「公式构造」模式校验按钮）：只编译不执行，
     * 与发布期 FlowPublishReview 共用同一沙箱实例的 validateSyntax，语法口径 100% 同尺。
     * 语法错误也回 HTTP 200+{valid:false,error:中文}，不抛全局错；
     * 不校验变量存在性（发布期同口径，失效变量运行时按"条件不成立"容错）；空表达式=无条件边直接通过。
     */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/expr/compile-check")
    public FarmResponseResult compileCheckExpr(@RequestBody(required = false) FlowExprCheckDto req) {
        String error = flowNodeServiceImpl.checkConditionSyntax(req == null ? null : req.getExpr());
        Map<String, Object> data = new LinkedHashMap<>();
        if (error == null) {
            data.put("valid", true);
        } else {
            data.put("valid", false);
            data.put("error", error);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }
}
