package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 可选已发布定档周期下拉行（端点 /cycle/options）：CSTATE='7' 且项目 NOGRADE='0'。
 *
 * @author farm2-perf
 */
@Data
public class CycleOptionRow {
    private String id;
    private String name;
    private String projectid;
    private String projectname;
    private String publishtime;
}
