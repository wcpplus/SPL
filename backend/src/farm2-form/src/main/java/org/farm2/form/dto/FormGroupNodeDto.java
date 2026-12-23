package org.farm2.form.dto;

import lombok.Data;

import java.util.List;

/**
 * 表单分组节点
 *
 * @author SPL
 */
@Data
public class FormGroupNodeDto {
    /** 响应返回；请求保存时忽略（后端重建 ID） */
    private String id;
    private String name;
    /** 分组类型：1普通分组（缺省）、2明细分组（可重复行表格） */
    private String gtype;
    /** 分组标识（明细分组必填，小写字母开头≤32位；上下文变量 key=表单key.GROUPKEY） */
    private String groupkey;
    /** 1分组只读（字段文本回显/明细不可增删行）、0可编辑（缺省） */
    private String greadonly;
    private Integer sortcode;
    private List<FormFieldNodeDto> fields;
}
