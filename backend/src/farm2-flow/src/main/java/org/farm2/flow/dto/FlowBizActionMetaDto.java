package org.farm2.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;

import java.util.List;

/**
 * 业务动作元信息（BIZ_ACTION 节点配置清单项，GET /api/flownode/bizactions）。
 *
 * @author SPL
 */
@Data
public class FlowBizActionMetaDto {
    /** 动作标识 */
    private String actionKey;
    /** 动作名称 */
    private String title;
    /** 所属分组（选择器左栏） */
    private String group;
    /** 动作说明 */
    private String description;
    /** 动态字段 schema（非空=节点支持动态映射；null=无动态映射） */
    private String dynamicSchema;
    /** 参数声明 */
    private List<Param> params;
    /** 输出（返回值）声明 */
    private List<Output> outputs;

    @Data
    @AllArgsConstructor
    public static class Param {
        /** 参数名 */
        private String name;
        /** 是否必填 */
        private boolean required;
        /** 值类型 S/N/B/U/P/O */
        private String vtype;
        /** 说明 */
        private String note;
        /** 多值字段类型（null=标量；如 "7"=附件多值，UI 按此过滤可绑变量并显示"附件"） */
        private String multiType;
    }

    @Data
    @AllArgsConstructor
    public static class Output {
        /** 输出变量 key */
        private String name;
        /** 值类型 S/N/B/U/P */
        private String vtype;
        /** 说明 */
        private String note;
    }

    public static FlowBizActionMetaDto of(FlowBizActionHandler handler) {
        FlowBizActionMetaDto dto = new FlowBizActionMetaDto();
        dto.setActionKey(handler.getActionKey());
        dto.setTitle(handler.getTitle());
        dto.setGroup(handler.getGroup());
        dto.setDescription(handler.getDescription());
        dto.setDynamicSchema(handler.getDynamicSchema());
        dto.setParams(handler.getParams().stream()
                .map(FlowBizActionMetaDto::toParam)
                .toList());
        dto.setOutputs(handler.getOutputs().stream()
                .map(FlowBizActionMetaDto::toOutput)
                .toList());
        return dto;
    }

    private static Param toParam(FlowBizActionParam p) {
        return new Param(p.getName(), p.isRequired(), p.getVtype(), p.getNote(), p.getMultiType());
    }

    private static Output toOutput(FlowBizActionOutput o) {
        return new Output(o.getName(), o.getVtype(), o.getNote());
    }
}
