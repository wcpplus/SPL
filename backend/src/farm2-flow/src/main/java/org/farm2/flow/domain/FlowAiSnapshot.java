package org.farm2.flow.domain;

import lombok.Data;

/**
 * AI 节点执行快照（运行时；每次 AI 节点执行一条，只追加）。
 * 对应表 flow_ai_snapshot；SNAPSHOT 为执行现场 JSON（大字段，懒拉）。
 *
 * @author SPL
 */
@Data
public class FlowAiSnapshot {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1有效、9删除 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** AI 节点图内 ID */
    private String nodeid;
    /** 同实例同节点第几次执行（从 1） */
    private Integer runseq;
    /** 1成功、0失败 */
    private String success;
    /** 执行现场 JSON（大字段）：配置/实际提示词/原始返回/提取结果/修复级别/失败原因 */
    private String snapshot;
}
