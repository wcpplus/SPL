package org.farm2.form.domain;

import lombok.Data;

/**
 * 表单定义（一行=一个可被业务绑定的表单；业务按 KEY 引用）
 * 对应表 form_define。
 *
 * @author SPL
 */
@Data
public class FormDefine {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String name;
    /** 绑定标识（如 HR_EMP_PROFILE），全局唯一，创建后不可改 */
    private String formkey;
    /** 所属分类 form_category.ID，无关联填 NONE */
    private String categoryid;
    private Integer sortcode;
}
