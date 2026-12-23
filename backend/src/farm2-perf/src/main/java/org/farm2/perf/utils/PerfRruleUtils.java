package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.event.registry.EventDefinitionRegistry;

import com.alibaba.fastjson2.JSONArray;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 结果运用规则保存期/校验器同源工具（P2-F7）。
 * <ul>
 *   <li>动作=系统事件身份串 {@code 对象.动作}（如 SYSTEM.NOTIFY），存在性以事件注册表为准
 *       （EventDefinitionRegistry.all 全表，含未分组事件；前端选择器另走 /eventlog/cascade）；</li>
 *   <li>触发类型 1 当次/2 连续 N 次/3 累计 N 次，2/3 次数≥1，1 归一 NULL；</li>
 *   <li>PARASJSON=所选事件参数规格（EventParamSpec）下的静态字面量，键必须在规格内、
 *       值类型匹配、文本≤512（与 F2EventBuilder 发射白名单同口径），全选填；</li>
 *   <li>等次=项目现存等级 key 或固定 EXEMPT（不确定档次/豁免，可与任意触发类型组合）。</li>
 * </ul>
 * P2 只配置不发射；运行期上下文（被考核人/分数/周期）由 P5 注册事件时补规格。
 *
 * @author farm2-perf
 */
public class PerfRruleUtils {

    /** 固定等次：不确定档次/豁免（连续两年不确定档次→调岗类规则，不进 GRADEJSON 等级清单） */
    public static final String EXEMPT = "EXEMPT";

    private static final Set<String> TRIGGER_TYPES = Set.of("1", "2", "3");
    /** 事件身份串：对象.动作，两端均大写下划线枚举名 */
    private static final Pattern EVENT_TOKEN = Pattern.compile("^[A-Z][A-Z0-9_]*\\.[A-Z][A-Z0-9_]*$");
    /** DATETIME 参数：12/14 位时间码（F2EventBuilder.date 同源口径） */
    private static final Pattern TIME_CODE = Pattern.compile("^(\\d{12}|\\d{14})$");

    private PerfRruleUtils() {
    }

    /** 校验动作事件身份串并返回事件定义；非法/未登记抛运行期异常 */
    public static EventDefinition requireEvent(String actionType) {
        String token = actionType == null ? "" : actionType.trim();
        if (!EVENT_TOKEN.matcher(token).matches() || token.indexOf('.') != token.lastIndexOf('.')) {
            throw new RuntimeException("动作事件身份串形态须为 对象.动作（如 SYSTEM.NOTIFY）:" + actionType);
        }
        int dot = token.indexOf('.');
        F2EObjectT objectType;
        F2EActionT actionT;
        try {
            objectType = F2EObjectT.valueOf(token.substring(0, dot));
            actionT = F2EActionT.valueOf(token.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("动作事件不存在于系统事件目录:" + token);
        }
        EventDefinition def = EventDefinitionRegistry.get(new EventKey(objectType, actionT));
        if (def == null) {
            throw new RuntimeException("动作事件未登记事件定义:" + token);
        }
        return def;
    }

    /**
     * 触发类型+次数勾稽归一。
     *
     * @return 持久化的 TRIGNUM（类型 1 恒 null；2/3 为≥1 整数）
     */
    public static Integer normalizeTrigNum(String triggerType, Integer trigNum) {
        String type = triggerType == null ? "" : triggerType.trim();
        if (!TRIGGER_TYPES.contains(type)) {
            throw new RuntimeException("触发类型非法（1当次/2连续N次/3累计N次）:" + triggerType);
        }
        if ("1".equals(type)) {
            return null;
        }
        if (trigNum == null || trigNum < 1) {
            throw new RuntimeException("触发类型为「连续/累计 N 次」时次数须为≥1 的整数");
        }
        return trigNum;
    }

    /** 从项目 GRADEJSON 信封取现存等级 key 集（坏信封返回空集，由调用方/校验器他处报错） */
    public static Set<String> gradeKeysOf(String gradejson) {
        Set<String> keys = new HashSet<>();
        if (gradejson == null || gradejson.isBlank()) {
            return keys;
        }
        try {
            JSONObject envelope = JSON.parseObject(gradejson);
            JSONArray grades = envelope == null ? null : envelope.getJSONArray("grades");
            if (grades != null) {
                for (int i = 0; i < grades.size(); i++) {
                    JSONObject g = grades.getJSONObject(i);
                    if (g != null && g.getString("key") != null) {
                        keys.add(g.getString("key"));
                    }
                }
            }
        } catch (Exception ignored) {
            //信封合法性归 E8/PerfGradeUtils 口径，此处只取 key
        }
        return keys;
    }

    /** 等次校验：命中项目等级 key 或 =EXEMPT */
    public static void checkGrade(String grade, Set<String> gradeKeys) {
        String g = grade == null ? "" : grade.trim();
        if (EXEMPT.equals(g)) {
            return;
        }
        if (gradeKeys == null || !gradeKeys.contains(g)) {
            throw new RuntimeException("规则等次「" + g + "」不在项目当前等次清单中（或使用固定值 EXEMPT），"
                    + "请先在等次配置中保存该等次");
        }
    }

    /**
     * PARASJSON 校验并规范化。
     *
     * @param rawJson 前端提交（空白=无参数）
     * @param eventDef 所选事件定义（参数规格来源）
     * @return 规范化 JSON 串（值统一字符串，保序）；无参数返回 null
     */
    public static String normalizeParasJson(String rawJson, EventDefinition eventDef) {
        String raw = rawJson == null ? null : rawJson.trim();
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            throw new RuntimeException("事件参数不是合法 JSON");
        }
        if (obj == null || obj.isEmpty()) {
            return null;
        }
        Map<String, EventParamSpec> specs = eventDef.getParamSpecs();
        Map<String, String> normalized = new LinkedHashMap<>();
        for (String key : obj.keySet()) {
            EventParamSpec spec = specs.get(key);
            if (spec == null) {
                throw new RuntimeException("事件 " + eventDef.getKey() + " 不允许传入参数:" + key);
            }
            Object val = obj.get(key);
            if (val == null) {
                continue;
            }
            String s = val.toString();
            checkValueType(spec, s);
            normalized.put(key, s);
        }
        return normalized.isEmpty() ? null : JSON.toJSONString(normalized);
    }

    private static void checkValueType(EventParamSpec spec, String s) {
        F2EParamT type = spec.getType();
        if (s.length() > F2EParam.MAX_VALUE_LENGTH) {
            throw new RuntimeException("事件参数[" + spec.getName() + "]值超过 "
                    + F2EParam.MAX_VALUE_LENGTH + " 字");
        }
        switch (type) {
            case INT -> {
                try {
                    Integer.parseInt(s);
                } catch (NumberFormatException e) {
                    throw new RuntimeException("事件参数[" + spec.getName() + "]须为整数:" + s);
                }
            }
            case LONG -> {
                try {
                    Long.parseLong(s);
                } catch (NumberFormatException e) {
                    throw new RuntimeException("事件参数[" + spec.getName() + "]须为长整数:" + s);
                }
            }
            case DECIMAL -> {
                try {
                    new BigDecimal(s);
                } catch (NumberFormatException e) {
                    throw new RuntimeException("事件参数[" + spec.getName() + "]须为数值:" + s);
                }
            }
            case BOOL -> {
                if (!"true".equalsIgnoreCase(s) && !"false".equalsIgnoreCase(s)) {
                    throw new RuntimeException("事件参数[" + spec.getName() + "]须为 true/false:" + s);
                }
            }
            case DATETIME -> {
                if (!TIME_CODE.matcher(s).matches()) {
                    throw new RuntimeException("事件参数[" + spec.getName()
                            + "]须为 12 或 14 位时间码（yyyyMMddHHmm[ss]）:" + s);
                }
            }
            case TEXT -> {
                //仅长度约束（统一在上）
            }
        }
    }
}
