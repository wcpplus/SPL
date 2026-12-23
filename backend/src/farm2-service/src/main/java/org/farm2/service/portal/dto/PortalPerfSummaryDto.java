package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 门户 E5：绩效驾驶舱管理视角聚合（POST /api/portal/perf/summary）。
 * 第三刀重设计（2026-12）：从"个人待办"转为"管理者全局运转看板"——
 * KPI 全部为在途周期（CSTATE 2~7、非归档）全局口径，不含任何本人待办/我的周期。
 * 比率由后端按原始计数算好（分母为 0 归 0），前端只做展示与动画。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfSummaryDto {

    /*---------------- 管理 KPI（七块砖） ----------------*/

    /** 进行中周期数（六档求和；排除待启动/已停止/已归档） */
    private int activeCycleCount;
    /** 考核覆盖工作量=在途有效考核表数（跨周期不去重，单位"人次"语义） */
    private int coveredSheetCount;
    /** 在职员工总数（试用＋正式，含正式推定，与 HR 驾驶舱同源） */
    private int activeEmployeeCount;
    /** 在途考核覆盖的不重复员工数（DISTINCT OBJKEY） */
    private int coveredUserCount;
    /** 员工覆盖率（百分比 0~100）=覆盖不重复员工/在职总数，分母 0 归 0 */
    private int coverageRate;
    /** 目标确认率（百分比 0~100）：已本人签字表数 / 在途考核表数 */
    private int confirmRate;
    /** 评价完成率（百分比 0~100）：已提交真人评价票 / 真人评价票总数 */
    private int etaskCompletionRate;
    /** 公示中周期数（CSTATE=6 的周期数） */
    private int publicityCycleCount;
    /** 在途周期内未办结申诉工单数（ASTATE 1/2/3） */
    private int pendingAppealCount;
    /** 待受理申诉数（ASTATE=1），与 pendingHandleCount 之和=pendingAppealCount */
    private int pendingReceiveCount;
    /** 待处理申诉数（已分派/处理中 ASTATE=2,3） */
    private int pendingHandleCount;
    /**
     * 待办点评面谈数（跨周期求和，含点评人空缺缺口）。
     * 口径与 HR 待办组同源：只覆盖已发布(CSTATE=7)非归档周期、FINISHTIME 为空的有效面谈记录；
     * 面谈仅在周期发布后产生，故在途 2~6 档周期天然为 0，非漏统。
     */
    private int pendingInterviewCount;

    /*---------------- 图表数据 ----------------*/

    /** 绩效阶段六档分布（玫瑰图/漏斗图共用，按周期数，恒六档缺档补 0） */
    private List<PortalPerfStageDto> stages = new ArrayList<>();
    /** 周期趋势点（参与人次＋各周期覆盖率，时间正序） */
    private List<PortalCycleTrendDto> cycleTrend = new ArrayList<>();
    /** 考核表按 SSTATE 表态的分布（只含有行的状态，前端按字典补齐零值档） */
    private List<PortalSheetStateDto> sheetStates = new ArrayList<>();
    /** 最近出结果的已发布未归档周期（按发布时刻倒序，限 6 个，点击弹分析报表） */
    private List<PortalPublishedCycleDto> publishedCycles = new ArrayList<>();
}
