package org.farm2.form.dto;

import lombok.Data;

/**
 * 表单字段节点
 *
 * @author SPL
 */
@Data
public class FormFieldNodeDto {
    private String id;
    /** 跨版本稳定标识；新增字段为空，由后端分配 f### */
    private String fieldkey;
    private String name;
    /** 1单行文本 2多行文本 3数字 4日期 5字典单选 6字典多选 7附件 */
    private String fieldtype;
    /** 1必填、0非必填 */
    private String isrequired;
    /** 1只读（文本回显不可编辑）、0可编辑（缺省） */
    private String readonly;
    /** 1占一列、2跨两列 */
    private Integer span;
    private Integer sortcode;
    private String dicid;
    private String validreg;
    private Integer validlen;
    /** 静态文本内容（fieldtype=8；支持 {变量key} 占位符插值） */
    private String content;
    /** 内置选项清单 JSON [{label,value}]（fieldtype=11/12；其余类型为空） */
    private String options;
    /** 附件字段（fieldtype=7）允许的扩展名，逗号分隔；空=沿用全局白名单 farm2.config.file.exnames */
    private String exnames;
}
