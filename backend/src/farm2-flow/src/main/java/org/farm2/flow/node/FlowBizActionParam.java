package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 业务动作参数声明（动作自描述，供配置 UI 与引擎必填校验）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowBizActionParam {
    /** 参数名（引擎按此名从节点 paramMap 解析） */
    private String name;
    /** 是否必填（映射缺失/上下文无值时发布后执行被拦） */
    private boolean required;
    /** 值类型（S/N/B/U/P/O，口径见 org.farm2.flow.enums.FlowVariableType；配置 UI 按此过滤可绑变量） */
    private String vtype;
    /** 说明（配置 UI 提示） */
    private String note;
    /**
     * 多值字段类型（v0.16.0 静态参数多值支持）：null=标量参数（现状，值=String）；
     * 填表单字段类型（如 "7"=附件）=多值参数——引擎把上下文 JSON 数组文本解码为 List&lt;String&gt;
     * 传入 execute，配置 UI 按该字段类型过滤可绑变量（仅同类多值表单字段可选）。
     * 值口径同动态字段映射的 multi（FormFieldType 6/7/12），附件注册语义由动作侧自理。
     */
    private String multiType;

    /** 标量参数构造器（存量动作零改动；multiType=null） */
    public FlowBizActionParam(String name, boolean required, String vtype, String note) {
        this(name, required, vtype, note, null);
    }
}
