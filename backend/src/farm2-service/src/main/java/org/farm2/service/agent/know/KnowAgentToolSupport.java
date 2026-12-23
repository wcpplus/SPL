package org.farm2.service.agent.know;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.tools.web.Farm2HtmlUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识类 Agent 工具的入参解析与文本清洗。
 *
 * <p>弱模型经常漏参、把数字写成字符串或传入非法 JSON，解析层一律返回 null/默认值，
 * 工具自身不得因入参抛 NPE。
 */
final class KnowAgentToolSupport {

    private KnowAgentToolSupport() {
    }

    /** 非法 JSON / 空白入参返回 null，由调用方转成模型可读的提示。 */
    static JSONObject parseArgs(String argsJson) {
        if (StringUtils.isBlank(argsJson)) {
            return null;
        }
        try {
            return JSON.parseObject(argsJson.trim());
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String argString(JSONObject args, String key) {
        if (args == null) {
            return null;
        }
        String value = args.getString(key);
        return StringUtils.isBlank(value) ? null : value.trim();
    }

    /** 兼容数字与字符串数字；无法解析时回退默认值，并收敛到 [min, max]。 */
    static int intArg(JSONObject args, String key, int defaultValue, int min, int max) {
        int value = defaultValue;
        if (args != null) {
            Object raw = args.get(key);
            if (raw instanceof Number number) {
                value = number.intValue();
            } else if (raw instanceof String s) {
                try {
                    value = Integer.parseInt(s.trim());
                } catch (NumberFormatException ignore) {
                    // 保持默认值
                }
            }
        }
        return Math.max(min, Math.min(max, value));
    }

    /** 去掉检索高亮/HTML 标签，并把连续空白压成一个空格，适合标题、摘要、分类。 */
    static String cleanText(Object raw) {
        String value = asString(raw);
        if (StringUtils.isBlank(value)) {
            return "";
        }
        String text = Farm2HtmlUtils.getTextByHtml(value);
        return text == null ? "" : text.replace((char) 160, ' ').replaceAll("\\s+", " ").trim();
    }

    /** 索引字段可能是单值，也可能是多值；统一转成逗号分隔文本。 */
    static String asString(Object raw) {
        if (raw == null) {
            return "";
        }
        if (raw instanceof List<?> list) {
            return list.stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.joining(","));
        }
        String value = String.valueOf(raw);
        return "null".equals(value) ? "" : value;
    }

    static String defaultIfBlank(String value, String fallback) {
        return StringUtils.isBlank(value) ? fallback : value;
    }

    /** 14 位时间串转成模型更容易阅读的 yyyy-MM-dd HH:mm；无法识别时原样返回。 */
    static String formatTime(String raw) {
        String value = StringUtils.trimToEmpty(raw);
        if (value.length() >= 12 && StringUtils.isNumeric(value.substring(0, 12))) {
            return value.substring(0, 4) + "-" + value.substring(4, 6) + "-"
                    + value.substring(6, 8) + " " + value.substring(8, 10) + ":"
                    + value.substring(10, 12);
        }
        if (value.length() == 8 && StringUtils.isNumeric(value)) {
            return value.substring(0, 4) + "-" + value.substring(4, 6) + "-" + value.substring(6, 8);
        }
        return value;
    }

    /** 把知识分类转成"上级/下级"路径并去重；调用方应先按当前用户可读分类过滤。 */
    static String formatTypePaths(List<WebTypeDto> types) {
        if (types == null || types.isEmpty()) {
            return "";
        }
        Set<String> paths = new LinkedHashSet<>();
        for (WebTypeDto type : types) {
            if (type == null) {
                continue;
            }
            StringBuilder path = new StringBuilder();
            if (type.getAllPath() != null && !type.getAllPath().isEmpty()) {
                for (WebTypeDto node : type.getAllPath()) {
                    if (node != null && node.getName() != null) {
                        if (path.length() > 0) {
                            path.append('/');
                        }
                        path.append(node.getName());
                    }
                }
            }
            if (path.length() == 0 && type.getName() != null) {
                path.append(type.getName());
            }
            if (path.length() > 0) {
                paths.add(path.toString());
            }
        }
        return String.join("，", paths);
    }

    static String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0) {
            return "";
        }
        return text.length() > maxChars ? text.substring(0, maxChars) + "……" : text;
    }
}
