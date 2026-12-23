package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 驾驶舱"最近出结果的周期"一个点：已发布且未归档的周期。
 * 字段全小写驼峰对齐 SQL 别名，不依赖驼峰映射开关。
 *
 * @author SPL
 */
@Data
public class PortalPublishedCyclePoint {

    private String cycleId;
    private String cycleName;
    /** 所属考核项目名；项目被删为 null */
    private String projectName;
    /** 考核期间起止 yyyyMMdd */
    private String beginDate;
    private String endDate;
    /** 正式发布时刻 yyyyMMddHHmmss */
    private String publishTime;
    /** 参与人次=周期内有效考核表数 */
    private int memberCount;
}
