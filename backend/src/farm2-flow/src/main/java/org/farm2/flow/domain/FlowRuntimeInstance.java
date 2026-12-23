package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程实例（运行时）
 * 对应表 flow_instance。
 *
 * @author SPL
 */
@Data
public class FlowRuntimeInstance {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1运行、2完成、4取消、5异常（3驳回终止已废弃） */
    private String state;
    private String note;
    /** 锚定的发布版本 flow_version.ID（版本快照） */
    private String versionid;
    /** 流程标识冗余 */
    private String flowkey;
    /** 实例标题（发起时按 TITLETPL 渲染落库） */
    private String title;
    /** 发起人 userkey */
    private String starterkey;
    /** 当前节点（运行中）；办结清空 */
    private String currentnodeid;
    /** 业务类型（弱关联，本批不产生） */
    private String biztype;
    /** 业务单据 id（弱关联，本批不产生） */
    private String bizid;
    /** 办结时间 */
    private String endtime;
    /** 结果文本（结束节点结果模板渲染快照；无模板为空，前端回退显示结束节点名） */
    private String resulttext;
    /** 0正常、1调试 */
    private String debug;
}
