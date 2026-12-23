package org.farm2.service.agent.perf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 绩效域 Agent 工具共享件（P7-3）。
 *
 * <p>注意：HR 域的 {@code HrAgentToolSupport} 是包级私有，perf 子包不可见，
 * 故在此独立维护，避免绩效口径与 HR 口径互相牵连。
 */
final class PerfAgentToolSupport {

    private PerfAgentToolSupport() {
    }

    static final String NEED_LOGIN = "该查询需要登录后使用（无法确定您的数据可见范围）。";

    /** 名单/明细最多输出条数（与 M2 护栏一致：超出报总数+仅列前 N） */
    static final int LIST_LIMIT = 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 从工具上下文取登录名；无登录态/空白返回 null（fail-closed）。 */
    static String loginname(AiAgentToolContext ctx) {
        FarmUserContext user = ctx == null ? null : ctx.getCurrentUser();
        if (user == null) {
            return null;
        }
        return StringUtils.trimToNull(user.getLoginname());
    }

    /**
     * 解析入参 JSON 的字符串字段；空白/非法 JSON/不可文本化一律 null（弱模型常漏参，不得 NPE）。
     * 数字节点按文本放行（schema 声明 string 时模型可能传数字）。
     */
    static String argString(String argsJson, String field) {
        if (StringUtils.isBlank(argsJson)) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(argsJson);
            JsonNode value = node == null ? null : node.get(field);
            if (value == null || !(value.isTextual() || value.isNumber())) {
                return null;
            }
            return StringUtils.trimToNull(value.asText());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析布尔入参：仅接受 true/false 布尔或文本 "true"/"false"；缺失/非法返回 null，
     * 由调用方决定默认值。不能复用 argString——它会丢弃 boolean 节点。
     */
    static Boolean argBoolean(String argsJson, String field) {
        if (StringUtils.isBlank(argsJson)) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(argsJson);
            JsonNode value = node == null ? null : node.get(field);
            if (value == null) {
                return null;
            }
            if (value.isBoolean()) {
                return value.asBoolean();
            }
            if (value.isTextual()) {
                String text = value.asText().trim();
                if ("true".equalsIgnoreCase(text)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(text)) {
                    return Boolean.FALSE;
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 分数去尾零纯文本（80.0000→80、80.50→80.5），不用科学计数法。 */
    static String fmtScore(BigDecimal value) {
        if (value == null) {
            return "—";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    /** yyyyMMdd → yyyy-MM-dd；非法/空值原样回落，空值返回占位符。 */
    static String d8(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "—";
        }
        if (raw.length() >= 8) {
            return raw.substring(0, 4) + "-" + raw.substring(4, 6) + "-" + raw.substring(6, 8);
        }
        return raw;
    }

    static String today() {
        return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    /** 周期态文案（PerfCycle.CSTATE 1~8）。 */
    static String cstateName(String cstate) {
        if (cstate == null) {
            return "未知状态";
        }
        return switch (cstate) {
            case "1" -> "待启动";
            case "2" -> "确认中";
            case "3" -> "执行中";
            case "4" -> "评价中";
            case "5" -> "校准中";
            case "6" -> "公示中";
            case "7" -> "已发布";
            case "8" -> "已停止";
            default -> "状态 " + cstate;
        };
    }

    /** 考核表态文案（PerfSheet.SSTATE 1~9，以 domain 注释为准）。 */
    static String sstateName(String sstate) {
        if (sstate == null) {
            return "未知";
        }
        return switch (sstate) {
            case "1" -> "待目标确认";
            case "2" -> "执行中";
            case "3" -> "待评价";
            case "4" -> "评价中";
            case "5" -> "待校准";
            case "6" -> "待点评面谈";
            case "7" -> "待本人确认";
            case "8" -> "已完成";
            case "9" -> "特殊处理";
            default -> "状态 " + sstate;
        };
    }

    static boolean isExempt(String exempttype) {
        return StringUtils.isNotBlank(exempttype) && !"0".equals(exempttype);
    }

    static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    static String defaultIfBlank(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value;
    }
}
