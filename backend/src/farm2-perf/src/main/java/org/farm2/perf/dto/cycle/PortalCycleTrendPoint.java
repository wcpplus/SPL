package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 驾驶舱周期趋势一个数据点（最近 N 个在途/已发布周期之一）。
 * 字段全小写驼峰对齐 SQL 别名，不依赖驼峰映射开关。
 * 只表达参与人次规模；跨项目均分不可比，故不含平均分（同项目均分对比走分析模块）。
 *
 * @author SPL
 */
@Data
public class PortalCycleTrendPoint {

    private String cycleId;
    private String cycleName;
    /** 周期态 2~7 */
    private String cstate;
    /** 考核期间起止 yyyyMMdd */
    private String beginDate;
    private String endDate;
    /** 参与人次=周期内有效考核表数 */
    private int memberCount;
}
