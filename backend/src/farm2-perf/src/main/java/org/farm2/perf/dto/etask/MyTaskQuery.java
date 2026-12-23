package org.farm2.perf.dto.etask;

import lombok.Data;

/**
 * 029「我的评价」任务列表查询入参（F3-1 M3c）。
 *
 * @author farm2-perf
 */
@Data
public class MyTaskQuery {

    /** 周期 ID（可空=全部活动周期） */
    private String cycleid;
    /**
     * 任务态过滤：空/"todo"=仅待评 TSTATE=1（默认）；
     * "all"=待评+已交（TSTATE in 1,2，含历史只读）；共评组（GROUPTYPE=4）历史档另含
     * 已关闭 TSTATE=4（N16 只读回看，共评值不随任务关闭消失），环评组 4 态仍不进列表。
     */
    private String scope;
    /** 关键字（被评人姓名/单元名，富化后在服务端过滤） */
    private String keyword;
    private Integer page;
    private Integer pagesize;
}
