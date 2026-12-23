package org.farm2.perf.utils;

import org.farm2.base.utils.FarmEmojiUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** R4F 双方富文本唯一清洗口：实际落库内容同时是签字指纹依据。 */
public final class PerfInterviewHtmlUtils {

    /** 只允许基础排版和文字颜色；颜色样式在清洗后再次逐值校验，不开放任意样式。 */
    private static final Safelist CONTENT_LIST = Safelist.none()
            .addTags("p", "br", "hr", "strong", "b", "em", "i", "u", "s", "ul", "ol", "li",
                    "blockquote", "h1", "h2", "h3", "pre", "code", "span")
            .addAttributes("span", "style");
    private static final Pattern HEX_COLOR = Pattern.compile("#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6})");
    private static final Pattern RGB_COLOR = Pattern.compile(
            "rgb\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final int MAX_LENGTH = 20000;

    private PerfInterviewHtmlUtils() {
    }

    public static String normalize(String raw, String label) {
        String cleaned = Jsoup.clean(FarmEmojiUtils.removeEmoji(raw == null ? "" : raw), CONTENT_LIST).trim();
        cleaned = retainSafeTextColors(cleaned);
        if (cleaned.length() > MAX_LENGTH) {
            throw new RuntimeException(label + "最长 " + MAX_LENGTH + " 个字符");
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    /** 只重建合法的 color 声明；无有效颜色的 span 直接展开，其他样式绝不带出。 */
    private static String retainSafeTextColors(String cleaned) {
        Document document = Jsoup.parse(cleaned);
        document.outputSettings().prettyPrint(false);
        for (Element span : document.select("span")) {
            String color = safeColor(span.attr("style"));
            if (color == null) {
                span.unwrap();
            } else {
                span.attr("style", "color: " + color);
            }
        }
        return document.body().html().trim();
    }

    private static String safeColor(String style) {
        String color = null;
        for (String declaration : style.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0 || !"color".equalsIgnoreCase(declaration.substring(0, colon).trim())) continue;
            String candidate = declaration.substring(colon + 1).trim();
            String normalized = normalizeColor(candidate);
            if (normalized != null) color = normalized;
        }
        return color;
    }

    private static String normalizeColor(String candidate) {
        if (HEX_COLOR.matcher(candidate).matches()) return candidate.toLowerCase(Locale.ROOT);
        Matcher rgb = RGB_COLOR.matcher(candidate);
        if (!rgb.matches()) return null;
        int red = Integer.parseInt(rgb.group(1));
        int green = Integer.parseInt(rgb.group(2));
        int blue = Integer.parseInt(rgb.group(3));
        if (red > 255 || green > 255 || blue > 255) return null;
        return String.format(Locale.ROOT, "#%02x%02x%02x", red, green, blue);
    }

    public static String fingerprint(String cleanedContent) {
        return PerfSha256Utils.sha256OfCanonical(java.util.Map.of("content", cleanedContent == null ? "" : cleanedContent));
    }

    /** 审计只留限长纯文本摘要，不复制整篇富文本。 */
    public static String auditSummary(String cleanedContent) {
        String text = Jsoup.parse(cleanedContent == null ? "" : cleanedContent).text().trim();
        return text.length() <= 160 ? text : text.substring(0, 160);
    }
}
