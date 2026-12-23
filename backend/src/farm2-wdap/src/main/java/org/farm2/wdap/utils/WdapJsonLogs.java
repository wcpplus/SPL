package org.farm2.wdap.utils;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.wdap.domain.WdapTask;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 管理和维护json日志
 *
 * 长度约束（防止 WdapTask.LOGJSON 列（MySQL TEXT，65535 字节）溢出）：
 * - 单条 msg 硬截断到 {@link #MAX_SINGLE_MSG_CHARS} 字符，超出部分丢弃并附省略号；
 * - 整体 JSON 序列化后若超过 {@link #MAX_TOTAL_JSON_BYTES} 字节（按 UTF-8 计），
 *   从最旧的日志开始"丢头保尾"，直到落回 {@link #SAFE_WATERMARK_BYTES}（80% 水位），
 *   并在头部插入一条 INFO 说明本次丢弃了多少条历史日志。
 * - 阈值走硬编码，避免为一次修复引入新的可配置项；后续如需可再抽出去。
 */
public class WdapJsonLogs {

    /** 单条日志消息最大字符数——够容纳几层堆栈关键行，超出即截断附省略号。 */
    public static final int MAX_SINGLE_MSG_CHARS = 2000;
    /** 整体 JSON 上限（UTF-8 字节数）——MySQL TEXT 上限 65535，留 5535 字节 buffer 避 utf8mb4 边界。 */
    public static final int MAX_TOTAL_JSON_BYTES = 60000;
    /** 触发裁剪后回落水位（约 80%）——避免每条新日志都刚好越线反复裁剪。 */
    public static final int SAFE_WATERMARK_BYTES = 48000;

    List<String> logs = new ArrayList<>();

    public static WdapJsonLogs getInstance(String logjson) {
        WdapJsonLogs jsonLogs = new WdapJsonLogs();
        if (StringUtils.isBlank(logjson)) {
            return new WdapJsonLogs();
        }
        jsonLogs.logs = (ArrayList<String>) FarmJsons.toBean(logjson, (new ArrayList<String>()).getClass());
        return jsonLogs;
    }

    public static WdapTask addLog(WdapTask task, LogType logType, String msg) {
        task.setLogjson(WdapJsonLogs.getInstance(task.getLogjson()).add(logType, msg).toJson());
        return task;
    }

    /**
     * 便捷方法：附带异常写入 ERROR 日志。
     * 会拼接 root cause 的短描述（类名 + message），比 e.getMessage() 更有诊断价值——
     * 项目里异常常被 RuntimeException 层层包裹，只取最外层 message 往往丢失关键信息。
     * 单条超长仍走 {@link #MAX_SINGLE_MSG_CHARS} 截断，不影响列宽保护。
     */
    public static WdapTask addLog(WdapTask task, LogType logType, String msg, Throwable e) {
        String composed = msg;
        if (e != null) {
            String rootMsg = ExceptionUtils.getRootCauseMessage(e);
            if (StringUtils.isNotBlank(rootMsg) && !StringUtils.equals(rootMsg, msg)) {
                composed = msg + " | " + rootMsg;
            }
        }
        return addLog(task, logType, composed);
    }

    public enum LogType {
        INFO, WARN, ERROR
    }

    public static WdapJsonLogs getInstance() {
        return new WdapJsonLogs();
    }

    public WdapJsonLogs add(LogType type, String msg) {
        String safeMsg = truncate(msg, MAX_SINGLE_MSG_CHARS);
        logs.add(type.name() + ":" + FarmTimeTool.getTimeDate(new Date(), "yyyy-MM-dd HH:mm:ss") + "/" + safeMsg);
        //每次 add 后就地检查整体大小；越线则丢头保尾，避免下次 toJson 序列化出超列宽字符串。
        ensureCapacity();
        return this;
    }

    public String toJson() {
        //toJson 前再兜底一次——防御历史 logjson 反序列化后就已超限的极端场景。
        ensureCapacity();
        return FarmJsons.toFormatJson(logs);
    }

    /**
     * 单条消息硬截断：超过上限时保留前 N-3 字符加 "..."。
     * 用 null 输入直接返回空串，避免下游拼接 "null"。
     */
    private static String truncate(String msg, int max) {
        if (msg == null) {
            return "";
        }
        if (msg.length() <= max) {
            return msg;
        }
        return msg.substring(0, max - 3) + "...";
    }

    /**
     * 整体大小控制：若整体 JSON 字节数超过 {@link #MAX_TOTAL_JSON_BYTES}，
     * 从最旧的日志（列表头）开始丢弃，直到落回 {@link #SAFE_WATERMARK_BYTES}。
     *
     * 策略选择：排查现场时最新的错误/上下文最重要，因此丢头保尾。
     * 首次触发时会在头部插入一条 INFO 记录丢弃数量，方便后期回溯"日志是否被裁过"。
     */
    private void ensureCapacity() {
        if (logs.isEmpty()) {
            return;
        }
        int currentBytes = estimateJsonBytes();
        if (currentBytes <= MAX_TOTAL_JSON_BYTES) {
            return;
        }
        int dropped = 0;
        // 至少保留 1 条尾部日志——即使单条超大也不能全丢。
        while (logs.size() > 1 && estimateJsonBytes() > SAFE_WATERMARK_BYTES) {
            logs.remove(0);
            dropped++;
        }
        if (dropped > 0) {
            String notice = LogType.INFO.name() + ":"
                    + FarmTimeTool.getTimeDate(new Date(), "yyyy-MM-dd HH:mm:ss")
                    + "/[日志超限，已丢弃最早 " + dropped + " 条]";
            logs.add(0, notice);
        }
    }

    /**
     * 估算整体 JSON 序列化后的字节数。
     * 直接调用 FarmJsons 序列化再取 UTF-8 字节，保证与最终写库长度一致；
     * 相较逐条累加更准确（能覆盖 JSON 数组括号、引号、逗号、转义等开销）。
     */
    private int estimateJsonBytes() {
        String json = FarmJsons.toFormatJson(logs);
        return json == null ? 0 : json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }
}
