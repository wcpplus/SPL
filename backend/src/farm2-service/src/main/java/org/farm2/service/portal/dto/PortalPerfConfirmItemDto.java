package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户 E1：绩效待办·待确认条目（点击直达目标确认知情卡，不经过列表）。
 * 同一张考核表在自管特例下可拆出 self/mgr 两条，与两态计数严格对账。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfConfirmItemDto {

    /** 考核表 ID（确认窗开窗定位键） */
    private String sheetId;
    /** 周期 ID */
    private String cycleId;
    /** 周期名（副行展示件） */
    private String cycleName;
    /** 考核项目（方案）名，待办首标题；项目软删时为 null，前端回退周期名 */
    private String projectName;
    /** 被考核人登录名/姓名 */
    private String objKey;
    private String objName;
    /** 直属上级登录名 */
    private String mgrKey;
    /** 考核表态 1~9 */
    private String sstate;
    /** 本人签字位/上级复核位（0/1） */
    private String selfConfirm;
    private String mgrConfirm;
    /** 周期态 1~8（确认窗文案/超期判断用） */
    private String cstate;
    /** 周期起止 yyyyMMdd */
    private String beginDate;
    private String endDate;
    /** 确认截止日 yyyyMMdd，null=不限期 */
    private String confirmDeadline;
    /** 待办身份：self=待我本人确认，mgr=待我上级复核 */
    private String todoType;
}
