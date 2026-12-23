package org.farm2.flow.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.farm2.flow.engine.model.AiOutputDecl;
import org.farm2.flow.enums.FlowVariableType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 节点输出提取器（B.3）。
 *
 * <p>两种输出模式：
 * <ul>
 *   <li>TEXT：AI 整段返回按动态输出声明（name/vtype）写出；</li>
 *   <li>JSON：以设计者录入的 JSON 样例模板声明 key（一层）与类型，运行时经
 *       <b>修复阶梯</b>从 AI 不可控文本中恢复 JSON（①直接 parse ②```json 代码块
 *       ③括号配对扫描 ④lenient parse ⑤截断修复 ⑥按模板 key 正则打捞），
 *       最多努力到容错档对应的级别；缺 key 跳过，值类型不匹配即失败。</li>
 * </ul>
 *
 * <p>提取失败统一抛 {@link ExtractException}，由 FlowEngine 走失败边。
 *
 * @author SPL
 */
public final class AiOutputExtractor {

    /** 合法输出名（一层 key） */
    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private static final ObjectMapper STANDARD = new ObjectMapper();
    private static final ObjectMapper LENIENT = JsonMapper.builder()
            //AI 手滑常见：单引号、键名不加引号、尾逗号、// 与 /* */ 注释
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_SINGLE_QUOTES)
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_UNQUOTED_FIELD_NAMES)
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_TRAILING_COMMA)
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_JAVA_COMMENTS)
            .build();

    /** 闭合的 ```json 代码块（也兼容裸 ```） */
    private static final Pattern FENCED_CLOSED = Pattern.compile(
            "```(?:json)?\\s*([\\s\\S]*?)\\s*```", Pattern.CASE_INSENSITIVE);
    /** 未闭合的代码块（AI 被截断时） */
    private static final Pattern FENCED_OPEN = Pattern.compile(
            "```(?:json)?\\s*([\\s\\S]*)", Pattern.CASE_INSENSITIVE);

    private AiOutputExtractor() {
    }

    //------------------------------------------------------------------ TEXT

    /** TEXT 模式：整段返回按输出声明写出（未声明输出即失败） */
    public static AiExtractResult extractText(List<AiOutputDecl> outputs, String text) {
        if (outputs == null || outputs.isEmpty()) {
            throw new ExtractException("TEXT 输出模式未声明任何输出");
        }
        String whole = text == null ? "" : text;
        Map<String, Object> values = new LinkedHashMap<>();
        for (AiOutputDecl decl : outputs) {
            String name = checkName(decl.getName());
            values.put(name, coerceScalar(whole, decl.getVtype(), name));
        }
        return new AiExtractResult(values, 0);
    }

    //------------------------------------------------------------------ JSON

    /** JSON 模式：模板声明 + 修复阶梯恢复 + 一层 key 提取 */
    public static AiExtractResult extractJson(String template, String text, String tolerance) {
        List<Declared> declared = parseTemplate(template);
        int maxLevel = AiToleranceLevel.maxLevel(tolerance);
        //字符串化 JSON 剥壳：部分模型把 JSON 作为字符串字面量输出（整体被引号包裹、内部转义，
        //如 "{\"result\":0}"），先解掉这层外壳再走修复阶梯
        String raw = unwrapJsonString(text);

        String fenced = fencedBlock(raw);
        String scanned = braceScan(raw);

        Recovery recovery = null;
        JsonNode node;
        //① 直接 parse
        if ((node = readObject(STANDARD, raw)) != null) {
            recovery = Recovery.object(node, 1);
        }
        //② ```json 代码块
        if (recovery == null && maxLevel >= 2 && fenced != null
                && (node = readObject(STANDARD, fenced)) != null) {
            recovery = Recovery.object(node, 2);
        }
        //③ 括号配对扫描
        if (recovery == null && maxLevel >= 3 && scanned != null
                && (node = readObject(STANDARD, scanned)) != null) {
            recovery = Recovery.object(node, 3);
        }
        String bestCandidate = scanned != null ? scanned : (fenced != null ? fenced : raw);
        //④ lenient parse
        if (recovery == null && maxLevel >= 4
                && (node = readObject(LENIENT, bestCandidate)) != null) {
            recovery = Recovery.object(node, 4);
        }
        //⑤ 截断修复
        if (recovery == null && maxLevel >= 5) {
            String repaired = truncationRepair(bestCandidate);
            if ((node = readObject(STANDARD, repaired)) != null) {
                recovery = Recovery.object(node, 5);
            }
        }
        //⑥ 按模板 key 正则打捞（结果不完整，仅捞局部可辨认键值）
        if (recovery == null && maxLevel >= 6) {
            String salvageSource = fenced != null ? fenced : (scanned != null ? scanned : raw);
            recovery = Recovery.salvage(regexSalvage(salvageSource, declared), 6);
        }

        if (recovery == null) {
            throw new ExtractException("AI 返回无法解析为有效 JSON（已按容错档「"
                    + AiToleranceLevel.parse(tolerance == null ? AiToleranceLevel.DEFAULT : tolerance)
                    + "」尝试至级别 " + maxLevel + "）");
        }

        Map<String, Object> values = new LinkedHashMap<>();
        if (recovery.salvage != null) {
            values.putAll(recovery.salvage);
        } else {
            for (Declared d : declared) {
                JsonNode actual = recovery.node.get(d.name());
                if (actual == null || actual.isNull()) {
                    continue;//实际返回缺 key：不写入（下游 is_null() 判断），不算失败
                }
                values.put(d.name(), coerceJsonValue(actual, d.vtype(), d.name()));
            }
        }
        return new AiExtractResult(values, recovery.level);
    }

    /** JSON 样例模板 → 有序声明（name + 由样例值推断的 vtype） */
    private static List<Declared> parseTemplate(String template) {
        JsonNode root;
        try {
            root = STANDARD.readTree(template == null ? "" : template);
        } catch (Exception e) {
            throw new ExtractException("JSON 模板不是合法 JSON：" + e.getMessage());
        }
        if (root == null || !root.isObject()) {
            throw new ExtractException("JSON 模板必须是 JSON 对象（{...}）");
        }
        List<Declared> declared = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String name = checkName(field.getKey());
            JsonNode sample = field.getValue();
            String vtype;
            if (sample.isTextual() || sample.isNull()) {
                vtype = FlowVariableType.STRING;
            } else if (sample.isNumber()) {
                vtype = FlowVariableType.NUMBER;
            } else if (sample.isBoolean()) {
                vtype = FlowVariableType.BOOLEAN;
            } else {
                throw new ExtractException("JSON 模板 key「" + name
                        + "」的样例值类型不支持（仅支持字符串/数字/布尔）");
            }
            declared.add(new Declared(name, vtype));
        }
        if (declared.isEmpty()) {
            throw new ExtractException("JSON 模板未声明任何 key");
        }
        return declared;
    }

    //------------------------------------------------------------- 恢复阶梯

    /** 读为 JSON 对象；非对象/失败返回 null（不抛错） */
    private static JsonNode readObject(ObjectMapper mapper, String s) {
        try {
            JsonNode node = mapper.readTree(s);
            return node != null && node.isObject() ? node : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 字符串化 JSON 剥壳：整体是 JSON 字符串字面量（首尾引号）且内容为 JSON 对象文本时
     * 返回解出的内容，其余情况原样返回。模型把 JSON 当"纯文本字符串"输出时常见此形态。
     */
    private static String unwrapJsonString(String text) {
        String raw = text == null ? "" : text;
        String trimmed = raw.trim();
        if (trimmed.length() < 2
                || trimmed.charAt(0) != '"' || trimmed.charAt(trimmed.length() - 1) != '"') {
            return raw;
        }
        try {
            JsonNode node = STANDARD.readTree(trimmed);
            if (node.isTextual()) {
                String inner = node.asText().trim();
                if (inner.startsWith("{")) {
                    return inner;
                }
            }
        } catch (Exception e) {
            //不是合法字符串字面量，按原文继续走修复阶梯
        }
        return raw;
    }

    /** 截取 ```json 代码块内容（优先闭合块，其次开放块） */
    private static String fencedBlock(String raw) {
        Matcher closed = FENCED_CLOSED.matcher(raw);
        if (closed.find()) {
            return closed.group(1);
        }
        Matcher open = FENCED_OPEN.matcher(raw);
        return open.find() ? open.group(1) : null;
    }

    /** 括号配对扫描：从第一个 { 做字符串感知扫描，截到配对的 }；不平衡返回 null */
    private static String braceScan(String raw) {
        int start = raw.indexOf('{');
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        int i = start;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;//跳过被转义字符（可能是引号）
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return raw.substring(start, i + 1);
                }
            }
            i++;
        }
        return null;
    }

    /**
     * 截断修复：补全未闭合的字符串与容器，并把不完整的尾部值处理为 null。
     *
     * <p>典型：AI 达 max token 被切断——{@code {"riskLevel":"高","score":87,"pass":tr}。
     */
    private static String truncationRepair(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        Deque<Character> stack = new ArrayDeque<>();
        boolean inString = false;
        char quote = 0;
        char beforeString = 0;//字符串开始前最后一个非空白字符（判 key 位置）
        char lastMeaningful = 0;
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\') {
                    if (i + 1 < s.length()) {
                        out.append(c).append(s.charAt(i + 1));
                        i += 2;
                        continue;
                    }
                    //尾部悬空反斜杠：丢弃
                    break;
                }
                out.append(c);
                if (c == quote) {
                    inString = false;
                    lastMeaningful = c;
                }
                i++;
                continue;
            }
            out.append(c);
            if (!Character.isWhitespace(c)) {
                if (c == '"' || c == '\'') {
                    inString = true;
                    quote = c;
                    beforeString = lastMeaningful;
                } else if (c == '{' || c == '[') {
                    stack.push(c);
                    lastMeaningful = c;
                } else if (c == '}' || c == ']') {
                    stack.poll();
                    lastMeaningful = c;
                } else {
                    lastMeaningful = c;
                }
            }
            i++;
        }
        if (inString) {
            //key 位置（前一个有效字符是 { 或 ,）→ 补 ":null"；否则只补引号
            if (beforeString == '{' || beforeString == ',') {
                out.append(quote).append(":null");
            } else {
                out.append(quote);
            }
        }
        //尾部整理：去空白 → 去尾逗号 → 冒号后残缺裸值（如 tr）补成 null
        int end = out.length();
        while (end > 0 && Character.isWhitespace(out.charAt(end - 1))) {
            end--;
        }
        if (end > 0 && out.charAt(end - 1) == ',') {
            end--;
        }
        out.setLength(end);
        int lastColon = out.lastIndexOf(":");
        int lastComma = out.lastIndexOf(",");
        int lastOpen = Math.max(out.lastIndexOf("{"), out.lastIndexOf("["));
        if (lastColon >= 0 && lastColon > lastComma && lastColon > lastOpen) {
            String suffix = out.substring(lastColon + 1).trim();
            if (suffix.isEmpty()) {
                out.append("null");
            } else if (NAME_PATTERN.matcher(suffix).matches()
                    && !"true".equalsIgnoreCase(suffix)
                    && !"false".equalsIgnoreCase(suffix)
                    && !"null".equalsIgnoreCase(suffix)) {
                out.setLength(lastColon + 1);
                out.append("null");
            }
        }
        while (!stack.isEmpty()) {
            out.append(stack.poll() == '{' ? '}' : ']');
        }
        return out.toString();
    }

    /** ⑥ 正则打捞：按模板 key 在原文中找 "key": 值 片段并按声明类型转换 */
    private static Map<String, Object> regexSalvage(String source, List<Declared> declared) {
        Map<String, Object> salvaged = new LinkedHashMap<>();
        for (Declared d : declared) {
            Pattern p = Pattern.compile(
                    "[\"']" + Pattern.quote(d.name()) + "[\"']?\\s*:\\s*"
                            + "(\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'"
                            + "|true|false|null|-?\\d+(?:\\.\\d+)?)",
                    Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(source);
            if (!m.find()) {
                continue;
            }
            String literal = m.group(1);
            String rawValue = literal;
            if (literal.charAt(0) == '"' || literal.charAt(0) == '\'') {
                rawValue = unquoteLiteral(literal);
            }
            salvaged.put(d.name(), coerceScalar(rawValue, d.vtype(), d.name()));
        }
        return salvaged;
    }

    /** 引号字面量 → 去转义后的文本（经 lenient mapper 读，兼容单引号） */
    private static String unquoteLiteral(String literal) {
        try {
            JsonNode node = LENIENT.readTree("{\"v\":" + literal + "}");
            return node.get("v").asText();
        } catch (Exception e) {
            return literal.substring(1, literal.length() - 1);
        }
    }

    //------------------------------------------------------------- 值类型转换

    /**
     * 字符串原始值 → 按 vtype 转换标量。
     * S=原文；N=整数/小数（无法解析即失败）；B=true/false（无法解析即失败）。
     */
    private static Object coerceScalar(String raw, String vtype, String name) {
        String t = raw.trim();
        if (vtype == null || FlowVariableType.STRING.equals(vtype)) {
            return raw;
        }
        if (FlowVariableType.NUMBER.equals(vtype)) {
            if (t.isEmpty()) {
                throw new ExtractException("输出「" + name + "」声明为数字，但实际无有效数字");
            }
            try {
                //显式装箱到 Object：避免三元把 Long 提升为 double 装箱成 Double
                return t.contains(".") ? (Object) Double.valueOf(t) : (Object) Long.valueOf(t);
            } catch (NumberFormatException e) {
                throw new ExtractException("输出「" + name + "」不是有效数字：" + t);
            }
        }
        if (FlowVariableType.BOOLEAN.equals(vtype)) {
            if ("true".equalsIgnoreCase(t)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(t)) {
                return Boolean.FALSE;
            }
            throw new ExtractException("输出「" + name + "」不是有效布尔(true/false)：" + t);
        }
        throw new ExtractException("输出「" + name + "」声明了不支持的类型：" + vtype);
    }

    /** JSON 节点值 → 按声明 vtype 转换（字符串形态的数字/布尔会尝试解析） */
    private static Object coerceJsonValue(JsonNode actual, String vtype, String name) {
        if (actual.isTextual()) {
            return coerceScalar(actual.asText(), vtype, name);
        }
        if (actual.isNumber()) {
            if (FlowVariableType.NUMBER.equals(vtype)) {
                //显式装箱：三元 long/double 会统一提升为 double（IntNode 也变 Double）
                return actual.isIntegralNumber()
                        ? (Object) Long.valueOf(actual.asLong())
                        : (Object) Double.valueOf(actual.asDouble());
            }
            if (FlowVariableType.STRING.equals(vtype)) {
                return actual.asText();
            }
            throw new ExtractException("输出「" + name + "」声明为布尔，但实际为数字：" + actual);
        }
        if (actual.isBoolean()) {
            if (FlowVariableType.BOOLEAN.equals(vtype)) {
                return actual.asBoolean();
            }
            if (FlowVariableType.STRING.equals(vtype)) {
                return String.valueOf(actual.asBoolean());
            }
            throw new ExtractException("输出「" + name + "」声明为数字，但实际为布尔：" + actual);
        }
        if (FlowVariableType.STRING.equals(vtype)) {
            try {
                return STANDARD.writeValueAsString(actual);
            } catch (Exception e) {
                return actual.toString();
            }
        }
        throw new ExtractException("输出「" + name + "」的值类型无法转换为 " + vtype + "：" + actual);
    }

    /** 校验输出名（合法标识符，非空） */
    private static String checkName(String name) {
        if (name == null || !NAME_PATTERN.matcher(name.trim()).matches()) {
            throw new ExtractException("输出名非法（须为字母/下划线开头的字母数字下划线）：" + name);
        }
        return name.trim();
    }

    //------------------------------------------------------------- 内部模型

    /** 模板声明：输出名 + 类型 */
    private record Declared(String name, String vtype) {
    }

    /** 恢复结果：node=完整对象解析；salvage=⑥级局部打捞（二者互斥） */
    private static final class Recovery {
        private static Recovery object(JsonNode node, int level) {
            return new Recovery(node, null, level);
        }

        private static Recovery salvage(Map<String, Object> salvage, int level) {
            if (salvage == null || salvage.isEmpty()) {
                return null;
            }
            return new Recovery(null, salvage, level);
        }

        private final JsonNode node;
        private final Map<String, Object> salvage;
        private final int level;

        private Recovery(JsonNode node, Map<String, Object> salvage, int level) {
            this.node = node;
            this.salvage = salvage;
            this.level = level;
        }
    }

    /** 提取异常（消息面向失败原因展示） */
    public static class ExtractException extends RuntimeException {
        public ExtractException(String message) {
            super(message);
        }
    }
}
