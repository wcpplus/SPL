package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户 E1：绩效待办·待评价条目（点击按 fillMode 直达环评评分窗/共评共填窗）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfEtaskItemDto {

    /** 评价任务 ID（评分窗开窗定位键） */
    private String etaskId;
    private String cycleId;
    private String sheetId;
    private String groupId;
    private String unitId;
    /** 评价人登录名（服务端硬条=当前登录人） */
    private String raterKey;
    /** 任务态（恒为 1 待评） */
    private String tstate;
    /** 展示件：周期名（副行）/方案名（首标题）/被评人/组名/单元名 */
    private String cycleName;
    /** 考核项目（方案）名，待办首标题；项目软删时为 null，前端回退周期名 */
    private String projectName;
    private String objName;
    private String groupName;
    private String unitName;
    /** 组型 1聚合/2环评/3引用/4共评；组注销为 null */
    private String groupType;
    /** 填写模式：ticket=环评一人一票，shared=共评共填（前端分流两个评分窗） */
    private String fillMode;
}
