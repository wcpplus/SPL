package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流转留痕（运行时；只追加）
 * 对应表 flow_record。
 *
 * @author SPL
 */
@Data
public class FlowRuntimeRecord {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1有效 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** START/SUBMIT/TRANSFER/COMPLETE/ERROR */
    private String action;
    /** 来源节点 */
    private String fromnodeid;
    /** 目标节点 */
    private String tonodeid;
    /** 实际经过的连线 id（过边留痕用；NONE=不对应具体边） */
    private String edgeid;
    /** 操作人 userkey（系统=SYS） */
    private String operatorkey;
    /** 说明（本批仅转交备注可能写入；SUBMIT 意见在表单字段里，此列留空） */
    private String comment;
}
