package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 挪格/安置入参（拖拽校准）。targetX/targetY 为目标轴档 binId，NONE=拖回待归置。
 *
 * @author farm2-perf
 */
@Data
public class TreviewMoveDto {
    private String treviewId;
    private String memberKey;
    private String targetX;
    private String targetY;
    /** 行级乐观锁期望版本 */
    private Integer expectedRevision;
    /** 调整理由（选填） */
    private String reason;
}
