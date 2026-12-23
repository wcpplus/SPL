package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 重新落格入参。force=false 默认保留人工调整（仅未拖动者按新绑定重算当前格）；
 * force=true 全部重算（覆盖人工结果，需二次确认）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewRecalcDto {
    private String treviewId;
    /** 是否全部重算（覆盖人工结果） */
    private boolean force;
}
