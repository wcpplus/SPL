package org.farm2.hr.service.impl;

import java.util.Map;

/**
 * 导入单行执行计划（预检阶段解析/校验产物，确认阶段重新生成后直接执行）。
 *
 * @author SPL
 */
class HrEmpImportRowPlan {

    int rowNo;
    String loginname;
    String name;
    String note;
    /** NEW / UPDATE */
    String action;
    /** 新员工状态：0 未入职 / 1 试用 / 2 正式；更新行恒为 null（不触发生命周期） */
    String status;
    /** 解析后的机构 ID */
    String orgid;
    /** 更新行是否改机构（机构列留空=false 保留原机构） */
    boolean updateOrg;
    /** 岗位 ID（试用/正式） */
    String positionid;
    /** 入职事件日 yyyyMMdd（试用=EVENT=1；正式=EVENT=1+同日 EVENT=2 转正） */
    String eventdate8;
    /** 转换为存储形态的档案标量值（字典/选项=code，多值=List，日期=yyyyMMdd） */
    Map<String, Object> profileValues;
}
