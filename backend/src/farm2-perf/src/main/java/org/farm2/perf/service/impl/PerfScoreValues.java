package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * perf_score.VALUESJSON 解析公共件（F3-2a M2）：
 * 收口 PerfEtaskServiceImpl/CycleRuntimeDataProvider 两份同构私有 parseValues。
 *
 * <p>VALUESJSON 契约：一行=一个 (INDKEY,DYNID) 的值 Map，即 {"valuekey": 值}，
 * 与 RawRow.values/TicketView.Row.values 同构；数字统一转 BigDecimal（与 TdataProvider 同口径），
 * 坏 JSON/空白按空 Map 处置，装载不因单行脏数据炸整包。
 *
 * @author farm2-perf
 */
public final class PerfScoreValues {

    private PerfScoreValues() {
    }

    /** 解析票行值 Map；空白/坏 JSON 返回空 Map（永不返回 null） */
    public static Map<String, Object> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return new LinkedHashMap<>();
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> values = new LinkedHashMap<>();
        if (obj != null) {
            for (String vk : obj.keySet()) {
                Object v = obj.get(vk);
                values.put(vk, v instanceof Number ? obj.getBigDecimal(vk) : v);
            }
        }
        return values;
    }
}
