package org.farm2.flow.engine;

/**
 * AI 节点 JSON 容错档（B.3）。
 *
 * <p>档位决定 JSON 修复阶梯最多努力到哪一级：
 * <ul>
 *   <li>{@link #STRICT}：①直接 parse ②```json 代码块；</li>
 *   <li>{@link #STANDARD}（默认）：再加 ③括号配对扫描 ④lenient parse ⑤截断修复；</li>
 *   <li>{@link #LENIENT}：再加 ⑥按模板 key 正则打捞。</li>
 * </ul>
 *
 * @author SPL
 */
public final class AiToleranceLevel {

    public static final String STRICT = "strict";
    public static final String STANDARD = "standard";
    public static final String LENIENT = "lenient";

    /** 默认档（farm 参数与节点覆盖均缺失/非法时使用） */
    public static final String DEFAULT = STANDARD;

    private AiToleranceLevel() {
    }

    /** 容错档 → 修复阶梯最大级别（1~6）；未知档按默认 */
    public static int maxLevel(String tolerance) {
        return switch (normalize(tolerance)) {
            case STRICT -> 2;
            case LENIENT -> 6;
            default -> 5;
        };
    }

    /** 宽松解析容错档名；非法值返回 null（调用方决定降级与告警） */
    public static String parse(String raw) {
        String normalized = normalize(raw);
        return switch (normalized) {
            case STRICT, STANDARD, LENIENT -> normalized;
            default -> null;
        };
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase();
    }
}
