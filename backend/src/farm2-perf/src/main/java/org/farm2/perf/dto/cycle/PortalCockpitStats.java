package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * P6-4 第三刀·绩效驾驶舱全局管理 KPI 原始计数（farm2-perf 门户统计服务聚合产出）。
 * 全部为在途周期（CSTATE 2~7、非归档）口径；比率由门户装配层/前端按原始计数计算，
 * 不在本层固化分母为 0 的策略。
 *
 * @author SPL
 */
@Data
public class PortalCockpitStats {

    /** 在途有效考核表数（考核覆盖工作量，跨周期不去重） */
    private int coveredSheetCount;
    /** 在途考核覆盖的不重复员工数（DISTINCT OBJKEY），员工覆盖率分子 */
    private int coveredUserCount;
    /** 本人已签字考核表数（SELFCONFIRM='1'），与 coveredSheetCount 配对算目标确认率 */
    private int confirmedSheetCount;
    /** 在途真人评价票总数（RATERKEY&lt;&gt;'NONE'） */
    private int totalEtaskCount;
    /** 已提交评价票数（TSTATE='2'，不含跳过/关闭），与 totalEtaskCount 配对算评价完成率 */
    private int submittedEtaskCount;
    /** 在途周期内未办结申诉工单数（ASTATE 1/2/3） */
    private int pendingAppealCount;
    /** 待受理申诉数（ASTATE=1），与 pendingHandleCount 之和=pendingAppealCount */
    private int pendingReceiveCount;
    /** 待处理申诉数（已分派/处理中 ASTATE=2,3） */
    private int pendingHandleCount;
}
