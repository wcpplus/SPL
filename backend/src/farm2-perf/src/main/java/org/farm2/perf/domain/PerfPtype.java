package org.farm2.perf.domain;

import lombok.Data;

/**
 * 考核项目分类（树形）：考核项目的归类维度（P2 考核项目定义层）。
 * 对应表 perf_ptype；蓝本=perf_itype：move 防环/FarmSortUtils 位次制/删除双保护。
 *
 * @author farm2-perf
 */
@Data
public class PerfPtype {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 父分类 ID，顶级填 NONE */
    private String parentid;
    /** 树路径码（祖先ID链拼接，每节 32 位） */
    private String treecode;
    /** 位次（同级从 1 连续编号） */
    private Integer sortcode;
    /** 分类名称 */
    private String name;
}
