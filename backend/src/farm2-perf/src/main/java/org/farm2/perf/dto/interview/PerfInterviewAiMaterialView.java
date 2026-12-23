package org.farm2.perf.dto.interview;

import lombok.Data;

/**
 * P7-2 智能点评素材白名单视图（GET /api/perfinterview/participants/{id}/ai-material）。
 *
 * <p>仅本条记录的点评人可获取：materialText 由后端 Builder 拼装，只含汇总层成绩与
 * 本人指标最终值，不含任何评价票行/评价人身份字段（D4 拍板粒度）。前端拿到后与固定
 * 指令拼成用户消息发给 APP_PERF_INTERVIEW 智能应用，本 DTO 不接触 AI 模块。
 *
 * @author farm2-perf
 */
@Data
public class PerfInterviewAiMaterialView {

    /** 智能应用 key（事实源在后端常量，前端不硬编码，同时用于应用启用状态探测） */
    private String appKey;

    /** 周期名（弹窗展示兜底） */
    private String cycleName;

    /** 被点评人姓名 */
    private String objName;

    /** 拼好的纯文本素材（markdown 轻格式，分段带小标题） */
    private String materialText;

    /** 素材字符数（审计与排障用） */
    private Integer materialLength;
}
