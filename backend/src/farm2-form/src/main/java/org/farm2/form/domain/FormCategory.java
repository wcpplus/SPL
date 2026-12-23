package org.farm2.form.domain;

import lombok.Data;

/**
 * 表单分类（树形）
 * 对应表 form_category。
 *
 * @author SPL
 */
@Data
public class FormCategory {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    /** 父分类 ID，顶级填 NONE */
    private String parentid;
    /** 树路径码（祖先ID链拼接） */
    private String treecode;
    private Integer sortcode;
}
