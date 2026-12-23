package org.farm2.form.domain;

import lombok.Data;

/**
 * 表单字段（FIELDKEY 同一表单定义内唯一、跨版本稳定）
 * 对应表 form_field。
 *
 * @author SPL
 */
@Data
public class FormField {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属表单版本 form_version.ID */
    private String versionid;
    /** 所属分组 form_group.ID */
    private String groupid;
    private String fieldkey;
    private String name;
    /** 1单行文本 2多行文本 3数字 4日期 5字典单选 6字典多选 7附件 8静态文本 */
    private String fieldtype;
    /** 1必填、0非必填 */
    private String isrequired;
    /** 1只读（文本回显不可编辑，用于流程回显前序内容）、0可编辑 */
    private String readonly;
    /** 布局跨度：1占一列、2跨两列 */
    private Integer span;
    private Integer sortcode;
    /** 字典型字段：字典实体 farm2_auth_dicentity.KEYID */
    private String dicid;
    /** 校验正则 */
    private String validreg;
    /** 值最大长度 */
    private Integer validlen;
    /** 静态文本内容（fieldtype=8；支持 {变量key} 占位符运行时插值） */
    private String content;
    /** 内置选项清单 JSON [{label,value}]（fieldtype=11/12；其余类型为空） */
    private String options;
    /** 附件字段（fieldtype=7）允许的扩展名，逗号分隔；空=沿用全局白名单 farm2.config.file.exnames */
    private String exnames;
}
