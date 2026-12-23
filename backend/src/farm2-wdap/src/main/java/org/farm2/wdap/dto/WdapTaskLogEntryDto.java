package org.farm2.wdap.dto;

import lombok.Data;

/**
 * 转换任务执行日志条目。
 * <p>
 * 来源：{@code WdapTask.LOGJSON}（TEXT 列，存 JSON 数组）。
 * 原始格式：{@code "LOG_TYPE:yyyy-MM-dd HH:mm:ss/消息内容"}，
 * 例如 {@code "INFO:2025-01-01 12:00:00/开始流程-XXX"}。
 * <p>
 * 解析失败的单条会被丢弃，整体异常返回空列表——避免历史脏数据阻塞管理页。
 * 排序由后端不做，由前端按需要 reverse（最新在前）。
 *
 * @see org.farm2.wdap.utils.WdapJsonLogs
 */
@Data
public class WdapTaskLogEntryDto {
    /** 日志级别：INFO / WARN / ERROR。 */
    private String level;
    /** 日志时间，格式 yyyy-MM-dd HH:mm:ss。 */
    private String time;
    /** 日志内容。 */
    private String message;
}
