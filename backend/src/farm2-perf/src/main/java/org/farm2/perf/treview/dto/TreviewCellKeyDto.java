package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 单格位操作入参（一键恢复等）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewCellKeyDto {
    private String treviewId;
    private String memberKey;
    private Integer expectedRevision;
    private String reason;
}
