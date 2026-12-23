package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 人员标签关联（perf_treview_tag，P6-1）：贴标结果按盘点项目隔离（TREVIEWID 为边界，跨项目互不可见）。
 * 字典项 KEY + 名称冗余双存（L2），字典项被删时容错显原值标"已停用"；撤标走 STATE='0' 软删。
 *
 * @author farm2-perf
 */
@Data
public class PerfTreviewTag {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1有效、0撤标软删 */
    private String state;
    private String note;
    private String treviewid;
    private String memberkey;
    /** 字典项 KEYID（字典实体 PERF_TALENT_TAG） */
    private String tagkey;
    /** 标签名称冗余快照 */
    private String tagnamesnap;
}
