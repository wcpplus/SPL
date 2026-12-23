package org.farm2.flow.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.engine.model.FieldBind;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.enums.FlowVariableType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 节点表单数据 → 上下文变量写入行（M4.2）。
 *
 * <p>口径：静态文本(8)/字段只读/组只读一律不写（防前端篡改只读字段覆盖上下文）；
 * 标量 VKEY=fieldBinds.bind（无则 formKey.fieldkey），数字字段 VTYPE=N；
 * 明细组 VKEY=detailBinds.bind（无则 formKey.groupkey），行数组 JSON。
 *
 * @author SPL
 */
@Component
public class FlowContextVariableFactory {

    private final ObjectMapper objectMapper;

    @Autowired
    public FlowContextVariableFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * @param tree     节点表单发布树
     * @param formKey  表单标识
     * @param formData 提交数据
     * @param paras    节点参数（绑定来源；发起 START 节点时传 null=无绑定）
     */
    public List<FlowRuntimeVariable> create(FormTreeDto tree, String formKey,
                                            Map<String, Object> formData,
                                            NodeParas paras) {
        List<FlowRuntimeVariable> result = new ArrayList<>();
        if (tree == null || tree.getGroups() == null || formData == null) {
            return result;
        }
        for (FormGroupNodeDto group : tree.getGroups()) {
            boolean groupReadonly = "1".equals(group.getGreadonly());
            if ("2".equals(group.getGtype())) {
                if (!groupReadonly) {
                    addDetail(group, formKey, formData, paras, result);
                }
                continue;
            }
            for (FormFieldNodeDto field : group.getFields() == null ? List.<FormFieldNodeDto>of() : group.getFields()) {
                if ("8".equals(field.getFieldtype())
                        || "13".equals(field.getFieldtype())
                        || "1".equals(field.getReadonly()) || groupReadonly) {
                    continue;
                }
                addScalar(field, formKey, formData, paras, result);
            }
        }
        return result;
    }

    private void addScalar(FormFieldNodeDto field, String formKey,
                           Map<String, Object> formData, NodeParas paras,
                           List<FlowRuntimeVariable> result) {
        String vkey = formKey + "." + field.getFieldkey();
        if (paras != null && paras.getFieldBinds() != null) {
            FieldBind bind = paras.getFieldBinds().get(field.getFieldkey());
            if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                vkey = bind.getBind();
            }
        }

        Object value = formData.get(field.getFieldkey());
        FlowRuntimeVariable variable = new FlowRuntimeVariable();
        variable.setVkey(vkey);
        if ("3".equals(field.getFieldtype())) {
            variable.setVtype(FlowVariableType.NUMBER);
            variable.setVvalue(value == null ? "" : String.valueOf(value));
        } else if ("9".equals(field.getFieldtype())) {
            //人员选择：值=登录名，标记 U（相对规则基准人等场景按此识别）
            variable.setVtype(FlowVariableType.USER);
            variable.setVvalue(value == null ? "" : String.valueOf(value));
        } else if ("10".equals(field.getFieldtype())) {
            //岗位选择：值=岗位编码，标记 P
            variable.setVtype(FlowVariableType.POSITION);
            variable.setVvalue(value == null ? "" : String.valueOf(value));
        } else if ("15".equals(field.getFieldtype())) {
            //机构选择：值=机构 ID，标记 O
            variable.setVtype(FlowVariableType.ORG);
            variable.setVvalue(value == null ? "" : String.valueOf(value));
        } else if (value instanceof List<?> || value instanceof Map<?, ?>) {
            //多选字典等复合值：JSON 文本
            variable.setVtype(FlowVariableType.STRING);
            variable.setVvalue(writeJson(value));
        } else {
            variable.setVtype(FlowVariableType.STRING);
            variable.setVvalue(value == null ? "" : String.valueOf(value));
        }
        result.add(variable);
    }

    private void addDetail(FormGroupNodeDto group, String formKey,
                           Map<String, Object> formData, NodeParas paras,
                           List<FlowRuntimeVariable> result) {
        String vkey = formKey + "." + group.getGroupkey();
        if (paras != null && paras.getDetailBinds() != null) {
            FieldBind bind = paras.getDetailBinds().get(group.getGroupkey());
            if (bind != null && bind.getBind() != null && !bind.getBind().isBlank()) {
                vkey = bind.getBind();
            }
        }
        Object rows = formData.get(group.getGroupkey());
        FlowRuntimeVariable variable = new FlowRuntimeVariable();
        variable.setVkey(vkey);
        variable.setVtype(FlowVariableType.STRING);
        variable.setVvalue(writeJson(rows instanceof List ? rows : List.of()));
        result.add(variable);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }
}
