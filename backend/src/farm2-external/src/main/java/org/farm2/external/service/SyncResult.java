package org.farm2.external.service;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 同步结果包装
 * <p>
 * 携带同步总数 / 新增 / 更新 / 跳过 / 错误列表 / 耗时，前端展示用。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class SyncResult {
    /** 任务状态：STARTED / RUNNING / SUCCESS / FAIL / PARTIAL（v0.4.1 加，前端识别 STARTED 后轮询 SSE） */
    private String status;
    /** 进度查询 key（v0.4.1 加，配合 /api/process/stream?key=xxx&type=SYNC_WECOM 轮询） */
    private String processKey;
    /** 外部系统返回的总条数 */
    private int total;
    /** 新插入条数 */
    private int inserted;
    /** 更新条数 */
    private int updated;
    /** 跳过条数（已存在或无需处理） */
    private int skipped;
    /** v0.4.3：本次同步后置为"已失效"的条数（企微侧已删除/禁用/未激活，仅整批全量成功时执行） */
    private int invalidated;
    /** 错误列表（行级错误，不中断整体同步） */
    private List<String> errors = new ArrayList<>();
    /** 同步开始时间（毫秒） */
    private long startTime;
    /** 同步结束时间（毫秒） */
    private long endTime;

    /** 同步耗时（毫秒） */
    public long getDurationMs() {
        return endTime - startTime;
    }
}
