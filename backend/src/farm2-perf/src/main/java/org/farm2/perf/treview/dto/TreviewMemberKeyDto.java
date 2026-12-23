package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 单成员操作入参（移除名单等）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewMemberKeyDto {
    private String treviewId;
    private String memberKey;
}
