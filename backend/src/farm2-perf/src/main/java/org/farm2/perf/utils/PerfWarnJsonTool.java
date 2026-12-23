package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;

/**
 * 项目催办配置 WARNJSON 解析（F5，D-78）。
 *
 * <p>存储结构：{@code {"windowRemindDays":N}}，N=关窗前 N 个自然日进入催办带；
 * NULL/空/0=不催办（口径 B：显式填天数才催）。扫描器读活表实时解析、不入 CONFJSON 快照。
 *
 * <p>坏 JSON 容错=视为未配置并记 warn 日志，绝不抛异常打断扫描车道；
 * 配置写入侧（M5）另有范围校验，本类只做读取期防御。
 *
 * @author farm2-perf
 */
@Slf4j
public final class PerfWarnJsonTool {

    /** WARNJSON 内催办天数键名（与 M5 写入侧同版钉死） */
    public static final String KEY_REMIND_DAYS = "windowRemindDays";

    private PerfWarnJsonTool() {
    }

    /**
     * 解析催办提前天数。
     *
     * @param warnjson 项目 WARNJSON 原文（可空）
     * @return 正整数 N=提前 N 天催办；null=不催办（未配置/显式 0/坏数据）
     */
    public static Integer parseRemindDays(String warnjson) {
        if (warnjson == null || warnjson.isBlank()) {
            return null;
        }
        try {
            JSONObject obj = JSON.parseObject(warnjson);
            if (obj == null || !obj.containsKey(KEY_REMIND_DAYS)) {
                return null;
            }
            Integer days = obj.getInteger(KEY_REMIND_DAYS);
            if (days == null || days <= 0) {
                return null;
            }
            return days;
        } catch (Exception e) {
            //坏配置不炸扫描器：当作未配置，下轮配置修好后自然恢复
            log.warn("WARNJSON 解析失败，按未配置催办处理: {} {}", abbreviate(warnjson), e.getMessage());
            return null;
        }
    }

    /**
     * 装配 WARNJSON 原文（M5 写入侧用）。
     *
     * @param days 催办天数，null/≤0 归一为 null（清空配置）
     */
    public static String toWarnJson(Integer days) {
        if (days == null || days <= 0) {
            return null;
        }
        JSONObject obj = new JSONObject();
        obj.put(KEY_REMIND_DAYS, days);
        return obj.toJSONString();
    }

    /** 催办天数上限（自然日） */
    public static final int MAX_REMIND_DAYS = 365;

    /** 编辑期三态决策种类：KEEP 保留现值、CLEAR 清空、WRITE 写入新 JSON */
    public enum DecisionKind { KEEP, CLEAR, WRITE }

    /**
     * 编辑入参与现值的三态决策（D-83，updateProject 白名单防回翻的核心口径）。
     *
     * @param input    DTO 入参 windowRemindDays：null=本次编辑不涉及该字段，保留现值；
     *                 0=显式清空；1~365=写入；超界硬拒
     * @param existing 库内现有 WARNJSON（KEEP 时原样带回）
     */
    public static WarnjsonDecision decide(Integer input, String existing) {
        if (input == null) {
            return new WarnjsonDecision(DecisionKind.KEEP, existing);
        }
        if (input <= 0) {
            return new WarnjsonDecision(DecisionKind.CLEAR, null);
        }
        if (input > MAX_REMIND_DAYS) {
            throw new IllegalArgumentException(
                    "催办提前天数须在 0~" + MAX_REMIND_DAYS + " 个自然日之间:" + input);
        }
        return new WarnjsonDecision(DecisionKind.WRITE, toWarnJson(input));
    }

    /** 三态决策结果 */
    public record WarnjsonDecision(DecisionKind kind, String warnjson) {
        public boolean isClear() {
            return kind == DecisionKind.CLEAR;
        }
    }

    private static String abbreviate(String text) {
        return text.length() <= 80 ? text : text.substring(0, 80) + "...";
    }
}
