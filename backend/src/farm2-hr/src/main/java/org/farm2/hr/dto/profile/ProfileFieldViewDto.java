package org.farm2.hr.dto.profile;

import lombok.Data;

import java.util.List;

/**
 * 档案字段视图：字段定义 + 当前值（非附件）/文件（附件）
 *
 * @author SPL
 */
@Data
public class ProfileFieldViewDto {
    private String fieldkey;
    private String name;
    private String fieldtype;
    private String isrequired;
    /** 1只读、0可编辑 */
    private String readonly;
    /** 静态文本内容（fieldtype=8） */
    private String content;
    private Integer span;
    private Integer sortcode;
    private String dicid;
    private String validreg;
    private Integer validlen;
    /** 内置选项清单 JSON [{label,value}]（fieldtype=11/12；回显翻译 label 用） */
    private String options;
    /** 附件字段（fieldtype=7）允许的扩展名，逗号分隔；空=沿用全局白名单（v0.14.1 起下发） */
    private String exnames;
    /** 非附件字段当前值 */
    private List<ProfileValueNodeDto> values;
    /** 附件字段当前文件 */
    List<ProfileFileNodeDto> files;
}
