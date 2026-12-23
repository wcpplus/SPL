package org.farm2.luser.domain;

import lombok.Data;

/**
 * 用户联系方式（1:N，v0.17.0 从 farm2-external 归位 IAM 域）。
 * <p>
 * 关联 {@code FARM2_LOCAL_USER.LOGINNAME}（逻辑外键，无物理外键）。
 * 一个用户可拥有多个不同/相同 MODEL 的联系方式，同 MODEL 至多一条首选（ISPRIMARY='1'）。
 * <ul>
 *     <li>MODEL 取值见 {@link org.farm2.luser.enums.ContactType}，值格式由枚举正则校验；</li>
 *     <li>ISPRIMARY：'1' 首选 / '0' 普通，互斥由 Service 在用户行锁内保证，不建 DB 唯一约束；</li>
 *     <li>SRCKEY：NONE=手工登记，FLW:实例ID=流程业务动作创建（幂等锚，照 hr_contract 口径）；</li>
 *     <li>LOCAL_USER 表不加 MOBILE/EMAIL 列（v0.4.1 决策）：联系方式统一走本表。</li>
 * </ul>
 *
 * @author SPL
 */
@Data
public class LocalContacts {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String loginname;
    private String model;
    /** 是否首选：1是、0否 */
    private String isprimary;
    private String contact;
    /** 来源：NONE 手工 / FLW:实例ID 流程创建 */
    private String srckey;
}
