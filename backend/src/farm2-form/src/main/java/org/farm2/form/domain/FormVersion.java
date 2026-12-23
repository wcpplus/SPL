package org.farm2.form.domain;

import lombok.Data;

/**
 * 表单版本（一行=一个版本：0草稿、1当前发布、9历史版本）
 * 对应表 form_version。
 *
 * @author SPL
 */
@Data
public class FormVersion {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属表单定义 form_define.ID */
    private String defineid;
    /** 发布版本号从 1 递增（定义内）；草稿为 0 */
    private Integer version;
    /** 发布时间 yyyyMMddHHmmss，草稿为空 */
    private String publishtime;
}
