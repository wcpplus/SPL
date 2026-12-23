package org.farm2.form.domain;

import lombok.Data;

/**
 * 表单分组
 * 对应表 form_group。
 *
 * @author SPL
 */
@Data
public class FormGroup {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属表单版本 form_version.ID */
    private String versionid;
    private String name;
    /** 分组类型：1普通分组、2明细分组（运行时可增删行的表格，如报销项目明细） */
    private String gtype;
    /** 分组标识（明细分组必填，小写字母开头≤32位；工作流上下文变量 key=表单key.GROUPKEY） */
    private String groupkey;
    /** 1分组只读（字段文本回显/明细不可增删行）、0可编辑（缺省） */
    private String greadonly;
    private Integer sortcode;
}
