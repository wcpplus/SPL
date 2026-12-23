package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 员工自助头卡（POST /api/portal/me/summary.profile）。
 * 服务端强制取当前登录人，无任何他人标识入参。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMeProfileDto {

    private String loginname;
    private String name;
    private String photoid;
    /** 1 试用 / 2 正式 / 3 离职 / 4 退休；无事件无主岗（未入职）为 null */
    private String statusCode;
    private String statusName;
    /** 是否"无事件有主岗"的正式推定 */
    private boolean statusInferred;
    private String positionName;
    private String seriesName;
    private String levelName;
    private String dutyName;
    /** 部门取账号 ORGID */
    private String orgId;
    private String orgName;
    /** 入职日 yyyyMMdd；无 lifecycle 入职事件为 null（不回退主岗起始日） */
    private String entryDate;
    /** 司龄文案，无入职事件为 null */
    private String tenureText;
    /** 直接上级登录名；无上级（NONE）为 null */
    private String managerKey;
    private String managerName;
}
