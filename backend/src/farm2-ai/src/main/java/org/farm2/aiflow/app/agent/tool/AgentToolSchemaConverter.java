package org.farm2.aiflow.app.agent.tool;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonBooleanSchema;
import dev.langchain4j.model.chat.request.json.JsonIntegerSchema;
import dev.langchain4j.model.chat.request.json.JsonNumberSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchemaElement;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Agent 工具参数 Schema 转换器：JSON Schema 字符串（白名单子集）→ LangChain4j {@link JsonObjectSchema}。
 *
 * <p>白名单键：{@code type / description / properties / required / items / enum}；
 * 支持 object 嵌套、string/integer/number/boolean/array、string 枚举。
 * 其余键（$ref/anyOf/oneOf/allOf/not/additionalProperties 等）一律拒绝——
 * Qwen/OpenAI 本身也只支持子集， authoring 错误在注册期就暴露，不留到运行期。
 *
 * <p>SPI 框架中立的关键：业务模块只写 JSON Schema 字符串，LangChain4j 类型不出 farm2-ai。
 */
public final class AgentToolSchemaConverter {

    private static final Set<String> ALLOWED_KEYS =
            Set.of("type", "description", "properties", "required", "items", "enum");

    private AgentToolSchemaConverter() {
    }

    /**
     * 转换根 schema。空串/null 视为无参工具，返回空 object schema。
     *
     * @throws IllegalArgumentException schema 非法（含白名单外键、缺 type、enum 非 string 等）
     */
    public static JsonObjectSchema convert(String schemaJson) {
        if (StringUtils.isBlank(schemaJson)) {
            return JsonObjectSchema.builder().build();
        }
        JSONObject root;
        try {
            root = JSON.parseObject(schemaJson.trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("工具参数 schema 不是合法 JSON：" + e.getMessage());
        }
        if (root == null) {
            return JsonObjectSchema.builder().build();
        }
        JsonSchemaElement element = convertNode(root, "(根)");
        if (!(element instanceof JsonObjectSchema objSchema)) {
            throw new IllegalArgumentException("工具参数根 schema 必须是 type=object");
        }
        return objSchema;
    }

    private static JsonSchemaElement convertNode(JSONObject node, String path) {
        for (String key : node.keySet()) {
            if (!ALLOWED_KEYS.contains(key)) {
                throw new IllegalArgumentException(
                        "工具参数 schema 含白名单外键 '" + key + "'（" + path + "）；"
                                + "仅支持 type/description/properties/required/items/enum");
            }
        }
        String type = node.getString("type");
        String description = node.getString("description");
        if (StringUtils.isBlank(type)) {
            // 宽容推断：空对象（{}）或带 properties 而省略 type 的，按 object 处理（无参工具/authoring 简写）
            if (node.isEmpty() || node.containsKey("properties")) {
                return convertObject(node, path);
            }
            throw new IllegalArgumentException("工具参数 schema 缺少 type（" + path + "）");
        }
        // enum 仅 string 类型生效；其他类型写 enum 会被静默丢弃，注册期显式拒绝（authoring 错误不留在运行期）
        if (!"string".equals(type.trim()) && node.getJSONArray("enum") != null) {
            throw new IllegalArgumentException(
                    "工具参数 schema 的 enum 仅支持 string 类型（" + path + "，实际 type=" + type + "）");
        }
        return switch (type.trim()) {
            case "object" -> convertObject(node, path);
            case "string" -> convertString(node, description);
            case "integer" -> JsonIntegerSchema.builder().description(description).build();
            case "number" -> JsonNumberSchema.builder().description(description).build();
            case "boolean" -> JsonBooleanSchema.builder().description(description).build();
            case "array" -> convertArray(node, description, path);
            default -> throw new IllegalArgumentException(
                    "工具参数 schema 不支持的 type='" + type + "'（" + path + "）");
        };
    }

    private static JsonObjectSchema convertObject(JSONObject node, String path) {
        JsonObjectSchema.Builder builder = JsonObjectSchema.builder();
        String description = node.getString("description");
        if (StringUtils.isNotBlank(description)) {
            builder.description(description);
        }
        JSONObject properties = node.getJSONObject("properties");
        if (properties != null) {
            for (String propName : properties.keySet()) {
                JSONObject propNode = properties.getJSONObject(propName);
                if (propNode == null) {
                    throw new IllegalArgumentException(
                            "工具参数 schema 属性 '" + propName + "' 不是对象（" + path + "）");
                }
                builder.addProperty(propName, convertNode(propNode, path + "." + propName));
            }
        }
        JSONArray required = node.getJSONArray("required");
        if (required != null && !required.isEmpty()) {
            List<String> requiredNames = new ArrayList<>();
            for (int i = 0; i < required.size(); i++) {
                String reqName = required.getString(i);
                // required 必须落在 properties 内，写错属性名注册期即暴露（否则运行期模型才报）
                if (properties == null || !properties.containsKey(reqName)) {
                    throw new IllegalArgumentException(
                            "工具参数 schema 的 required['" + reqName + "'] 不在 properties 中（" + path + "）");
                }
                requiredNames.add(reqName);
            }
            builder.required(requiredNames);
        }
        return builder.build();
    }

    private static JsonSchemaElement convertString(JSONObject node, String description) {
        JSONArray enumValues = node.getJSONArray("enum");
        if (enumValues != null && !enumValues.isEmpty()) {
            List<String> values = new ArrayList<>();
            for (int i = 0; i < enumValues.size(); i++) {
                Object v = enumValues.get(i);
                if (!(v instanceof String s)) {
                    throw new IllegalArgumentException("工具参数 schema 的 enum 仅支持字符串值");
                }
                values.add(s);
            }
            return dev.langchain4j.model.chat.request.json.JsonEnumSchema.builder()
                    .description(description)
                    .enumValues(values)
                    .build();
        }
        return JsonStringSchema.builder().description(description).build();
    }

    private static JsonArraySchema convertArray(JSONObject node, String description, String path) {
        JSONObject items = node.getJSONObject("items");
        if (items == null) {
            throw new IllegalArgumentException(
                    "工具参数 schema 的 array 缺少 items 定义（" + path + "）");
        }
        return JsonArraySchema.builder()
                .description(description)
                .items(convertNode(items, path + "[]"))
                .build();
    }
}
