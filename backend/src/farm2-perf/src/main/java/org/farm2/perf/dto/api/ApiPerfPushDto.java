package org.farm2.perf.dto.api;

import lombok.Data;

import java.util.List;

/**
 * F6-2 开放接口推送批次请求体（/api/v1/perf/values/push）。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfPushDto {

    /** 调用方批次号（≤64，必填；同号同体重放幂等，同号异体冲突） */
    private String batchId;
    /** 推送行，1~500 */
    private List<ApiPerfPushItem> items;
}
