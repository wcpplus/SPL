package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * P6-4 门户 E4：进行中周期列表行（服务端内部记录，不出 farm2-perf；
 * 门户行另由 farm2-service 装配为小驼峰 PortalPerfCycleRowDto）。
 * 字段全小写无下划线，与 Mapper SQL 别名逐字对齐，不依赖驼峰映射开关。
 * 刻意不带 CONFJSON 等大字段。
 *
 * @author SPL
 */
@Data
public class ActiveCycleRowView {

    private String id;
    private String name;
    /** 所属考核项目名（LEFT JOIN，项目被删时为 null） */
    private String projectname;
    /** 周期态 2~7 */
    private String cstate;
    /** 考核期间起 yyyyMMdd */
    private String begindate;
    /** 考核期间止 yyyyMMdd */
    private String enddate;
    /** 参与人数=该周期有效考核表数（PERF_SHEET STATE=1 子查询） */
    private int membercount;
}
