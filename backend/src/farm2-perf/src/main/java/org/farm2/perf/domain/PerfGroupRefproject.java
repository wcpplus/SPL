package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 引用组引用项目行（perf_group_refproject）。
 * 引用组（perf_group GROUPTYPE=3）从其他项目已完成周期实例收集总分；
 * 配置期只存规则，实例解析与汇总在 P4（本表 F3.5 骨架）。
 * 实例范围口径（2026-10-26 拍板，取消 REFPERIOD 粒度配置）：本项目周期实例起止为窗口，
 * 被引项目考核结束日落入窗口的已完成实例计入。
 *
 * @author farm2-perf
 */
@Data
public class PerfGroupRefproject {

    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 引用组所属项目（冗余回填） */
    private String projectid;
    /** 所属引用组 */
    private String groupid;
    /** 被引用项目 ID（v1 只引项目根组总分） */
    private String refprojectid;
    /** 多实例聚合：avg 平均（默认）/sum 累加/last 取最近/max 取最大/min 取最小 */
    private String instaggr;
    /** 实例缺失：skip 跳过（默认）/zero 按 0/block 阻塞发布 */
    private String missingpolicy;
    /** 权重（%，本行汇入引用组的权重），引用组 CHILDAGGR=weighted_sum 时生效 */
    private BigDecimal weight;
    /** 位次（作用域=GROUPID） */
    private Integer sortcode;
}
