package org.farm2.perf.dto.etask;

import lombok.Data;

/**
 * 票写操作（存草稿/提交/本人撤回）返回的新版本令牌（F3-1 M3c-5）。
 * 独立小对象包装而非裸 String：FarmResponseResult 的 String 重载会把字符串吞进 msg 致 data=null。
 *
 * @author farm2-perf
 */
@Data
public class EtagResult {

    /** 多设备并发版本 token=perf_score.ETIME 最大值；任务无任何票行时为 null */
    private String etag;
}
