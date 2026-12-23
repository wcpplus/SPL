package org.farm2.luser.domain;

import lombok.Data;

/**
 * 外部系统用户映射
 * <p>
 * 关联 {@code FARM2_LOCAL_USER.LOGINNAME}（外键逻辑关联，DDL 未建物理外键）。
 * 一条记录 = 一个外部渠道（SOURCE）下的一个外部账号（EXUSERID）。
 * {@code LOGINNAME} 可空：表示"该外部账号已同步到 SKC，但管理员尚未手动绑定到本地账号"。
 * <p>
 * 设计要点：
 * <ul>
 *     <li>无 {@code LOCAL_USER.SOURCE} 字段（v0.4.1 决策）：本地账号的"来源"通过本表反查</li>
 *     <li>{@code LOGINNAME} 在 OUTER / CONTACTS / LOCAL_USER 三表同名：业务上都指"本地登录名"语义</li>
 *     <li>{@code EXDEPTID} 冗余存主部门（v0.4.1 决策"只存主部门"）：避免反查时再 JOIN LOCAL_ORG</li>
 * </ul>
 * <p>
 * v0.0.6 归位：本类由 {@code org.farm2.external.domain} 迁至 {@code org.farm2.luser.domain}，
 * 与 {@code LocalOrg / LocalUser / LocalContacts} 同归 farm2-auth，
 * 消除"外部账号映射"与"本地组织人员"两处实现的分裂（对齐 v0.17.0 FARM2_LOCAL_CONTACTS 归位先例）。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class LocalOuter {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String source;
    private String exuserid;
    private String exdeptid;
    private String loginname;
    private String exname;
}