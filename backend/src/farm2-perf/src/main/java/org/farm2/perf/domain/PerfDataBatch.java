package org.farm2.perf.domain;

import lombok.Data;

/**
 * 数据推送批次：一批外部数据的接收凭证与幂等锚点（F6 切片消费，P4-F1 只建表与实体）。
 * 对应表 perf_data_batch。BATCHID 业务唯一；BODYHASH 防同号重放冲突
 * （同 hash 返回首结果，不同 hash 报 BATCH_CONFLICT）。
 *
 * @author farm2-perf
 */
@Data
public class PerfDataBatch {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1；批次态走 LSTATE） */
    private String state;
    /** 业务批次号（HTTP=调用方传/Excel=EXCEL-毫秒-短UUID/事件=身份主体日期拼装） */
    private String batchid;
    /** 来源：1HTTP、2EXCEL、3EVENT */
    private String source;
    /** 推送接口账号 loginname */
    private String apicuser;
    /** 总行数 */
    private Integer total;
    /** 成功行数 */
    private Integer success;
    /** 失败行数 */
    private Integer fail;
    /** 规范化请求体 SHA-256 */
    private String bodyhash;
    /** 逐行结果/错误明细 */
    private String detailjson;
    /** 批次态：1全成、2部分成功 */
    private String lstate;
}
