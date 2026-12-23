package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户 E2：我的绩效卡单行（POST /api/portal/me/perf-cycles）。
 * 一行=我参与的一个非归档周期考核表；五个入口＋公示的显隐布尔由后端统一下发，
 * 规则与 095 我的绩效页同口径，前端不自行推断周期阶段，防止两处规则漂移。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMyPerfCycleDto {

    /** 考核表 ID（方案/确认、申诉、过程窗的开窗定位键） */
    private String sheetId;
    private String cycleId;
    private String cycleName;
    /** 考核项目（方案）名，卡片首标题；项目软删时为 null，前端回退周期名 */
    private String projectName;
    /** 周期态 1~7（已停止 8/归档周期不下发） */
    private String cstate;
    /** 考核表态 1~9 */
    private String sstate;
    /** 本人签字位/上级复核位（0/1） */
    private String selfConfirm;
    private String mgrConfirm;
    /** 被考核人登录名/姓名、直属上级登录名 */
    private String objKey;
    private String objName;
    private String mgrKey;
    /** 确认截止日 yyyyMMdd，null=不限期 */
    private String confirmDeadline;
    /** 周期起止 yyyyMMdd（过程沟通日期限幅） */
    private String beginDate;
    private String endDate;
    /** 本考核表未办结申诉数（无申诉为 0，申诉入口角标） */
    private int openAppealCount;

    /*---------------- 入口显隐布尔（后端单点规则） ----------------*/

    /** 方案/确认入口：恒显（窗内按态只读或可签） */
    private boolean schemeEntry;
    /** 结果入口：持 perfResult.mine ＋本人行＋周期 6/7 */
    private boolean resultEntry;
    /** 申诉入口：持 perfAppeal.mine ＋本人行＋周期 6 公示中 */
    private boolean appealEntry;
    /** 过程（check-in）入口：本人行（D4 只接 check-in，不含关键事件） */
    private boolean checkinEntry;
    /** 点评面谈办理入口：持点码且该周期存在我作为点评人的记录（周期已发布）；被点评人不显示 */
    private boolean interviewEntry;
    /** 行内"公示（N）"按钮：持 perfPublic.view 且周期处于公示中（CSTATE=6） */
    private boolean publicityVisible;
    /** 该周期公示名单人数（publicityVisible=false 时仍给数，前端不渲染即可） */
    private int publicityCount;

    /*---------------- 点评面谈直达定位（interviewEntry=true 时有值） ----------------*/

    /** 点评面谈记录 ID */
    private String interviewId;
}
