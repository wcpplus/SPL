package org.farm2.perf.dto.data;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * F6-2 批次接收结果（三态：全成/部分成功含全败/重放）。
 *
 * <p>HTTP 响应映射：fail=0→code=1；fail&gt;0（含零行入库）→code=2；
 * 请求级失败不走本结构，由 {@link org.farm2.perf.exception.PerfPushRequestException} 整单退回。
 * 本对象同时序列化进 perf_data_batch.DETAILJSON，同号同体重放时原样反序列化返回。
 *
 * @author farm2-perf
 */
@Data
public class PerfReceiveResult {

    /** 业务批次号 */
    private String batchId;
    /** 总行数 */
    private int total;
    /** 成功行数 */
    private int success;
    /** 失败行数 */
    private int fail;
    /** 批次态：1全成/2部分（含全败），与 perf_data_batch.LSTATE 同源 */
    private String lstate;
    /** 是否同号同体重放（重放不重复写，原样返回首结果） */
    private boolean replayed;
    /** 失败行明细（只装失败行；全成为空列表） */
    private List<PerfLineResult> errors = new ArrayList<>();

    public boolean allSuccess() {
        return fail == 0;
    }

    /** 零行入库（全部行失败）：表无第三态，LSTATE 仍落 2 部分 */
    public boolean allFailed() {
        return total > 0 && success == 0;
    }
}
