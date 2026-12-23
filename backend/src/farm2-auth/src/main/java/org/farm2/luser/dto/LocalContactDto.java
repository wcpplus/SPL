package org.farm2.luser.dto;

import lombok.Data;

/**
 * 联系方式输入/输出 DTO（v0.17.0）。
 * <p>
 * 写接口白名单字段：loginname/model/contact/isprimary/note——STATE/SRCKEY/审计列
 * 不接受客户端传入（SRCKEY 由写路径决定：手工=NONE，流程=FLW:实例ID）。
 *
 * @author SPL
 */
@Data
public class LocalContactDto {
    /** 主键（编辑/档案窗对账时携带；新增为空） */
    private String id;
    /** 所属用户登录名 */
    private String loginname;
    /** 类型码（ContactType 枚举名） */
    private String model;
    /** 类型中文名（输出富化） */
    private String modelLabel;
    /** 联系方式值 */
    private String contact;
    /** 是否首选：1是、0否 */
    private String isprimary;
    /** 备注 */
    private String note;
    /** 来源（输出）：NONE 手工 / FLW:实例ID 流程创建 */
    private String srckey;
}
