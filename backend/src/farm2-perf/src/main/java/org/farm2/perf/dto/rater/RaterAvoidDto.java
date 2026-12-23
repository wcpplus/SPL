package org.farm2.perf.dto.rater;

import lombok.Data;

import java.util.List;

/**
 * 圈定工作台回避（F2b）：候选/中签 → LSTATE=3，必填原因（≤512 字，批量共用同一原因）。
 * 系统未中签行（LSTATE=3 且 AUDITKEY=NONE）只读，不可再回避/撤销。
 *
 * @author farm2-perf
 */
@Data
public class RaterAvoidDto {

    private String cycleid;
    private String ratergroupid;
    /** 回避原因，必填，≤512 字 */
    private String reason;
    /** ids=行 ID 集合模式；match=筛选全量模式 */
    private String mode;
    private List<String> ids;
    private RaterMatch match;
}
