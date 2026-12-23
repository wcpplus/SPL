package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 动态 schema 的目标字段视图（{@link FlowDynamicFieldProvider#getFields()} 的元素）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowDynamicField {
    /** 字段标识（映射 target） */
    private String fieldkey;
    /** 字段名称（配置 UI 显示） */
    private String name;
    /** 字段类型码（org.farm2.form.service.impl.FormFieldType） */
    private String fieldtype;
    /** 是否必填 */
    private boolean required;
    /** 是否多值字段（字典多选6/附件7/选项多选12） */
    private boolean multi;
    /** 所属分组名称（同名字段区分；空=无分组） */
    private String groupName;
}
