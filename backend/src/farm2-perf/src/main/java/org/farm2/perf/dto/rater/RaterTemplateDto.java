package org.farm2.perf.dto.rater;

import lombok.Data;

import java.util.List;

/**
 * 圈定模板应用（F2b）：把源被评人的圈选集合（LSTATE=2 的评价人）覆盖对齐到目标被评人。
 * 只携带圈选不携带回避；目标 sheet 的回避行一律不动；仅 HR 圈定档（PICKMODE=2）可用。
 *
 * @author farm2-perf
 */
@Data
public class RaterTemplateDto {

    private String cycleid;
    private String ratergroupid;
    /** 模板来源考核表（被评人）ID */
    private String sourcesheetid;
    /** 目标考核表 ID 集合（前端多选默认全选；源表由服务端剔除） */
    private List<String> targetsheetids;
}
