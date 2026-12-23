package org.farm2.perf.dto;

import lombok.Data;

import java.util.List;

/**
 * 指标的引用方案行（指标管理"方案引用"弹窗）：一个方案一行，组明细收在 groups。
 * 数据源 perf_gitem 挂接（STATE='1'）联 perf_project/perf_group；
 * uk(GROUPID,INDID) 决定同组同指标至多 1 行，故 gitemcount=groups 条数。
 *
 * @author farm2-perf
 */
@Data
public class PerfIndicatorRefDto {
    /** 考核方案 ID */
    private String projectid;
    /** 方案名称 */
    private String projectname;
    /** 方案标识（PROKEY） */
    private String prokey;
    /** 发布状态：0 草稿、1 已发布 */
    private String pubstate;
    /** 挂接处数（=涉及评价组数；同组同指标唯一） */
    private Integer gitemcount;
    /** 挂接涉及的评价组明细（按组位次升序） */
    private List<GroupRef> groups;

    /** 方案内挂接该指标的评价组 */
    @Data
    public static class GroupRef {
        /** 评价组 ID */
        private String groupid;
        /** 评价组名称（组已删兜底"（评价组已删除）"） */
        private String groupname;
        /** 组类型：2 环评组、4 共评组（余值原样透传） */
        private String grouptype;
    }
}
