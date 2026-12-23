package org.farm2.aiflow.app.paras.utils;

import com.alibaba.fastjson2.JSONArray;

import java.util.*;
import java.util.stream.Collectors;

/**
 * JSON 参数变量工具类，用于将多种格式的输入（如 JSONArray、JSON 字符串、逗号分隔字符串、List 等）
 * 安全地转换为统一的 {@code List<String>} 格式。
 * <p>
 * 适用于处理来自 HTTP 请求参数、配置项或动态表单等场景中不确定类型的多值字段。
 * </p>
 */
public class JsonParamVarUtils {
    /**
     * 将任意类型的输入对象安全地转换为 {@code List<String>}。
     * 支持以下输入类型：
     * <ul>
     *   <li>{@link com.alibaba.fastjson2.JSONArray}：直接转换为字符串列表；</li>
     *   <li>{@link String}：
     *     <ul>
     *       <li>若为合法的 JSON 数组字符串（如 {@code "[\"A\",\"B\"]"}），解析后转为列表；</li>
     *       <li>否则按逗号（{@code ,}）分割，并去除每项前后空白字符；</li>
     *     </ul>
     *   </li>
     *   <li>{@link java.util.List}：遍历所有元素，调用 {@code toString()} 转为字符串；</li>
     *   <li>其他类型（包括单个值）：转为仅包含一个元素的列表；</li>
     *   <li>{@code null}：返回空列表。</li>
     * </ul>
     *
     * <p><strong>注意：</strong>所有非 {@code null} 元素均会被转换为字符串，空字符串（经 trim 后）会被过滤掉。</p>
     *
     * @param jsonList 可能为 {@code JSONArray}、{@code String}、{@code List} 或其他类型的对象
     * @return 转换后的字符串列表，永不返回 {@code null}；若输入无效或为空，则返回空列表
     */
    public static List<String> getStringList(Object jsonList) {
        if (jsonList == null) {
            return Collections.emptyList();
        }

        if (jsonList instanceof JSONArray) {
            return ((JSONArray) jsonList).toList(String.class);
        }

        if (jsonList instanceof String) {
            String str = (String) jsonList;
            str = str.trim();
            if (str.isEmpty()) {
                return Collections.emptyList();
            }

            try {
                // 尝试解析为 JSON 数组
                JSONArray arr = JSONArray.parseArray(str);
                return arr.toList(String.class);
            } catch (Exception e) {
                // 解析失败，按逗号分隔处理
                return Arrays.stream(str.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toList());
            }
        }

        if (jsonList instanceof List) {
            @SuppressWarnings("unchecked")
            List<Object> list = (List<Object>) jsonList;
            return list.stream()
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .collect(Collectors.toList());
        }

        // 其他类型（如单个字符串、数字等）→ 转为单元素列表
        return Arrays.asList(jsonList.toString().trim());
    }
}