package org.farm2.tools.web;

import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.data.MutableDataSet;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Safelist;
import org.jsoup.select.Elements;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Farm2HtmlUtils {
    /**
     * 删除文本中的xml标签
     *
     * @param text
     * @return
     */
    public static String removeXmlTag(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        // 正则表达式用于匹配XML标签
        String xmlTagRegex = "<[^>]+>";
        Pattern pattern = Pattern.compile(xmlTagRegex);
        Matcher matcher = pattern.matcher(text);
        // 使用StringBuilder来构建结果字符串
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;
        while (matcher.find()) {
            // 将非XML标签部分添加到结果中
            result.append(text, lastEnd, matcher.start());
            lastEnd = matcher.end();
        }
        // 添加最后一段非XML标签部分
        result.append(text.substring(lastEnd));
        return result.toString();
    }

    /**
     * 删除html中所有的标签和样式js等，只返回可见的文本内容
     *
     * @param html
     * @return
     */
    public static String getTextByHtml(String html) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        // 使用Jsoup的clean方法去除所有标签和样式，只保留纯文本
        String cleanText = Jsoup.clean(html, Safelist.none());
        // 解析清理后的文本以进一步提取可见文本
        Document document = Jsoup.parse(cleanText);
        // 使用text()方法获取文档中的可见文本
        return document.text();
    }


    public static String getTextByHtml(String html, int maxnum, boolean isDot) {
        String text = getTextByHtml(html);
        if (text.length() > maxnum) {
            if (isDot) {
                // 添加省略号 "..."，需预留3个字符位置
                if (maxnum <= 3) {
                    return "...".substring(0, maxnum); // 如 maxnum=2 → ".."，maxnum=1 → "."，maxnum=0 → ""
                } else {
                    return text.substring(0, maxnum - 3) + "...";
                }
            } else {
                // 不加省略号，直接截断
                return text.substring(0, maxnum);
            }
        } else {
            return text;
        }
    }

    public static String getSrc(Element img) {
        String src = img.attr("src");
        if (StringUtils.isBlank(src)) {
            src = img.attr("data-original");
        }
        img.removeAttr("data-original");
        if (StringUtils.isBlank(src)) {
            src = img.attr("data-src");
        }
        img.removeAttr("data-src");
        return src;
    }

    /**
     * 删除空白段落
     *
     * @param html
     * @return
     */
    public static String removeEmptyPTags(String html) {
        Document document = Jsoup.parse(html);
        // 获取所有<p>标签
        Elements ps = document.getElementsByTag("p");
        Elements lis = document.getElementsByTag("li");
        Elements uls = document.getElementsByTag("ul");
        List<Element> paragraphs = new ArrayList<>();
        paragraphs.addAll(ps);
        paragraphs.addAll(lis);
        paragraphs.addAll(uls);
        // 创建一个迭代器以安全地遍历并移除元素
        for (Iterator<Element> it = paragraphs.iterator(); it.hasNext(); ) {
            Element paragraph = it.next();
            // 清理段落中的空白字符 - 注意：不再移除<br>标签，因为它们通常用于表示换行意图
            String text = paragraph.text().trim(); // 获取<p>标签内的纯文本内容，并去除首尾空白
            // 如果<p>标签内没有文本内容，并且没有子元素，则移除这个<p>标签
            if (text.isEmpty() && paragraph.children().isEmpty()) {
                paragraph.remove();
            }
        }
        return document.html();
    }

    /**
     * 合并pre标签内得<code>并且code间插入换行
     * 在 HTML 中，将 <pre> 标签内的多个 <code> 标签合并为一个，并且在每个原本的 <code> 内容之间插入换行符（\n 或 HTML 中的 <br>）。
     *
     * 使用了 Jsoup 这个强大的 HTML 解析库。
     * 合并 <code> 的内容时，用 \n 分隔不同 <code> 的内容。
     * 原来的多个 <code> 被移除，替换为一个新的 <code> 标签。
     * 如果你在网页中展示，记得 HTML 中换行要用 <br> 或者 white-space: pre-line/pre-wrap 来显示换行。
     *
     * @param img
     */
    public static void formatPre(Element img) {
        // 遍历所有 <pre> 标签
        for (Element pre : img.select("pre")) {
            StringBuilder mergedCode = new StringBuilder();

            // 收集并移除所有 <code> 子节点的内容
            for (Element code : pre.getElementsByTag("code")) {
                if (mergedCode.length() > 0) {
                    mergedCode.append("<br>"); // 使用<br>标签而不是\n，避免被转义
                }
                // 使用html()而不是text()来保留<br>等HTML标签
                mergedCode.append(code.html());
                code.remove(); // 删除旧的 <code>
            }

            // 创建新的 <code> 标签并插入合并后的内容
            if (mergedCode.length() > 0) {
                Element newCode = new Element("code");
                // 使用html()方法设置内容，这样<br>会被正确解析为HTML标签
                newCode.html(mergedCode.toString());
                pre.appendChild(newCode);
            }
        }
    }


    /**
     * 从html中提取属性
     *
     * @param html
     * @param tag
     * @param attr
     * @return
     */
    public static void getAttrs(Element html, String tag, String attr, Farm2HtmlUtilsHandleInter handle) {
        for (Element node : html.getElementsByTag(tag)) {
            handle.handle(node, node.attr(attr));
        }
    }


    /**
     * 将普通超链接转换为 skc-link-card 卡片结构
     *
     * @param linkText 链接显示文本（如 "asdfasdf"）
     * @param linkUrl  链接地址（如 "http://..."）
     * @param target   target 属性，默认 "_self"
     * @return 生成的 HTML 字符串
     */
    public static String generateSkcLinkCard(String linkText, String linkUrl, String target) {
        if (target == null || target.trim().isEmpty()) {
            target = "_self";
        }
        if (linkText == null) linkText = "";
        if (linkUrl == null) linkUrl = "#";

        // 转义特殊字符（防止 XSS，按需启用）
        String escapedText = org.jsoup.nodes.Entities.escape(linkText);
        String escapedUrl = org.jsoup.nodes.Entities.escape(linkUrl);

        return String.format(
                "<div class=\"skc-link-card\" target=\"%s\">\n" +
                        "  <div>\n" +
                        "    <img src=\"/icon/link.png\" data-src=\"/icon/link.png\">\n" +
                        "  </div>\n" +
                        "  <div class=\"skc-text-box\">\n" +
                        "    <span class=\"skc-text\">%s</span><span class=\"skc-link\">%s</span>\n" +
                        "  </div>\n" +
                        "</div>",
                target, escapedText, escapedUrl
        );
    }

    /**
     * 生成知识库中的文件附件卡片 HTML 结构
     *
     * @param fileId   文件唯一 ID（如 "019c2eadb20972569db60a324490d70d"）
     * @param fileName 文件显示名称（如 "paste1690536008114.png"）
     * @return 生成的 HTML 字符串
     */
    public static String generateSkcFileCard(String fileId, String fileName) {
        if (fileId == null) fileId = "";
        if (fileName == null) fileName = "";

        // 转义特殊字符，防止 XSS（可选，但推荐）
        String escapedFileId = org.jsoup.nodes.Entities.escape(fileId);
        String escapedFileName = org.jsoup.nodes.Entities.escape(fileName);

        return String.format(
                "<div class=\"skc-file\" style=\"text-align: center;\" fileid=\"%s\">\n" +
                        "  <img src=\"/icon/file.png\">\n" +
                        "  <div style=\"text-align: center;\">%s</div>\n" +
                        "</div>",
                escapedFileId, escapedFileName
        );
    }


    /**
     * 将颜色值（rgb/rgba/hex）标准化为 #RRGGBB 格式
     * <p>
     * 支持：
     * - #xxx → #RRGGBB
     * - #xxxxxx → #RRGGBB
     * - rgb(r,g,b)
     * - rgba(r,g,b,a) （忽略 alpha）
     *
     * @return 标准十六进制颜色字符串，如 "#dfc5a4"；若无法解析则返回 null
     */
    public static String normalizeToHex(String color) {
        if (color == null || color.isEmpty()) return null;

        color = color.trim();

        // 已是 hex
        if (color.startsWith("#")) {
            if (color.length() == 4) { // #abc → #aabbcc
                char r = color.charAt(1);
                char g = color.charAt(2);
                char b = color.charAt(3);
                return "#" + r + r + g + g + b + b;
            } else if (color.length() == 7) {
                return color.toLowerCase();
            }
            return null; // 无效 hex
        }

        // rgb 或 rgba
        if (color.startsWith("rgb(") || color.startsWith("rgba(")) {
            // 提取括号内内容
            int start = color.indexOf('(');
            int end = color.indexOf(')');
            if (start == -1 || end == -1) return null;
            String nums = color.substring(start + 1, end);
            String[] parts = nums.split(",");
            if (parts.length < 3) return null;

            try {
                int r = Integer.parseInt(parts[0].trim());
                int g = Integer.parseInt(parts[1].trim());
                int b = Integer.parseInt(parts[2].trim());
                // 限制范围 [0,255]
                r = Math.max(0, Math.min(255, r));
                g = Math.max(0, Math.min(255, g));
                b = Math.max(0, Math.min(255, b));
                return String.format("#%02x%02x%02x", r, g, b);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        return null; // 不支持的格式
    }

    /**
     * html转markdown（保留格式和图片，去掉视频等内容）
     *
     * @param text
     * @return
     */

    // 定义本地图片前缀（字面量）
    private static final String LOCAL_IMG_PREFIX = "[FARM2_BASEPATH_FLAG]api/files/download/";

    /**
     * 将HTML转为Markdown（仅保留文本和本地图片）
     * 本地图片格式必须为: <img src="[FARM2_BASEPATH_FLAG]api/files/download/xxxx">
     */
    public static String getMarkdownTextByHtml(String html) {
        if (html == null || html.trim().isEmpty()) {
            return "";
        }

        Document doc = Jsoup.parse(html);
        // 移除不需要的标签
        doc.select("script, style, video, audio, iframe, object, embed, form, button, input").remove();

        StringBuilder sb = new StringBuilder();
        markdownVisitor(doc.body(), sb);
        return sb.toString().trim();
    }

    /**
     * 递归遍历元素，将元素转为Markdown
     */
    private static void markdownVisitor(Element parent, StringBuilder sb) {
        for (Node node : parent.childNodes()) {
            if (node instanceof TextNode) {
                String text = ((TextNode) node).getWholeText();
                if (text != null) {
                    sb.append(text.replace("\n", " ").replace("\r", " "));
                }
            } else if (node instanceof Element) {
                Element elem = (Element) node;
                String tagName = elem.tagName().toLowerCase();

                if ("img".equals(tagName)) {
                    String src = elem.attr("src");
                    String alt = elem.attr("alt").replace("[", "").replace("]", "");

                    // ✅ 只保留以 [FARM2_BASEPATH_FLAG]api/files/download/ 开头的图片
                    if (src != null && src.startsWith(LOCAL_IMG_PREFIX)) {
                        sb.append("![")
                                .append(alt)
                                .append("](")
                                .append(src)
                                .append(")");
                    }
                    // 否则：忽略该图片（不输出）
                } else if (isBlockLevel(tagName)) {
                    sb.append("\n");
                    markdownVisitor(elem, sb);
                    sb.append("\n");
                } else {
                    markdownVisitor(elem, sb);
                }
            }
        }
    }

    /**
     * 判断标签是否为块级元素
     */
    private static boolean isBlockLevel(String tagName) {
        switch (tagName) {
            case "p":
            case "div":
            case "h1":
            case "h2":
            case "h3":
            case "h4":
            case "h5":
            case "h6":
            case "ul":
            case "ol":
            case "li":
            case "blockquote":
            case "pre":
            case "hr":
            case "table":
                return true;
            default:
                return false;
        }
    }

    /**
     * 格式化SKC系统支持的HTML格式
     * <p>
     * 该方法会将表格单元格(td)的CSS样式属性转换为SKC系统支持的数据属性：
     * - 将 style="vertical-align:xxx" 转换为 data-vertical-align="xxx"
     * - 将 style="text-align:xxx" 转换为 data-text-align="xxx"
     * </p>
     * <p>
     * 例如：
     * 转换前：<td style="vertical-align:middle;text-align:center">内容</td>
     * 转换后：<td style="vertical-align:middle;text-align:center" data-vertical-align="middle" data-text-align="center">内容</td>
     * </p>
     *
     * @param parse Jsoup解析后的Document对象
     * @return 处理后的Document对象（原对象引用）
     */
    public static Element formatSkcHtml(Document parse) {
        // 获取所有td元素
        Elements tdElements = parse.select("td");
        for (Element td : tdElements) {
            String style = td.attr("style");
            if (StringUtils.isNotBlank(style)) {
                // 处理 vertical-align 垂直对齐方式
                String verticalAlign = extractStyleValue(style, "vertical-align");
                if (StringUtils.isNotBlank(verticalAlign)) {
                    td.attr("data-vertical-align", verticalAlign);
                }

                // 处理 text-align 水平对齐方式
                String textAlign = extractStyleValue(style, "text-align");
                if (StringUtils.isNotBlank(textAlign)) {
                    td.attr("data-text-align", textAlign);
                }
            }
        }
        
        return parse;
    }
    
    /**
     * 从CSS样式字符串中提取指定属性的值
     * @param style CSS样式字符串
     * @param property 要提取的属性名
     * @return 属性值，如果不存在则返回null
     */
    private static String extractStyleValue(String style, String property) {
        if (StringUtils.isBlank(style) || StringUtils.isBlank(property)) {
            return null;
        }
        
        // 查找属性名（支持大小写）
        int startIndex = -1;
        String lowerStyle = style.toLowerCase();
        String lowerProperty = property.toLowerCase();
        
        // 尝试找到属性名的位置
        int pos = lowerStyle.indexOf(lowerProperty);
        if (pos != -1) {
            // 检查是否是完整的单词边界
            boolean isWordBoundary = true;
            if (pos > 0 && Character.isLetterOrDigit(lowerStyle.charAt(pos - 1))) {
                isWordBoundary = false;
            }
            if (isWordBoundary) {
                int afterPos = pos + lowerProperty.length();
                if (afterPos < lowerStyle.length() && Character.isLetterOrDigit(lowerStyle.charAt(afterPos))) {
                    isWordBoundary = false;
                }
            }
            
            if (isWordBoundary) {
                startIndex = pos;
            }
        }
        
        if (startIndex == -1) {
            return null;
        }
        
        // 找到冒号
        int colonIndex = style.indexOf(':', startIndex);
        if (colonIndex == -1) {
            return null;
        }
        
        // 找到分号或结尾
        int endIndex = style.indexOf(';', colonIndex);
        if (endIndex == -1) {
            endIndex = style.length();
        }
        
        // 提取值并去除空白
        String value = style.substring(colonIndex + 1, endIndex).trim();
        return value.isEmpty() ? null : value;
    }

    // ======================= Markdown 转 HTML =======================
    // 说明：系统底层为 HTML 富文本格式，外部接口传入 md 正文时需先转成 html 再入库。
    // 与前端 farmHtmlUtils.getHtmlByMarkDown（marked 库，CommonMark/GFM 语义）保持一致，
    // 故这里启用 GFM 常用扩展（表格、删除线、任务列表、自动链接）。
    // flexmark 的 Parser / HtmlRenderer 为不可变对象，线程安全，静态复用即可。
    private static final Parser MARKDOWN_PARSER;
    private static final HtmlRenderer MARKDOWN_RENDERER;

    static {
        MutableDataSet options = new MutableDataSet();
        options.set(Parser.EXTENSIONS, java.util.List.of(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                TaskListExtension.create(),
                AutolinkExtension.create()
        ));
        // 软换行渲染为 <br>，贴近 marked 的 breaks 行为
        options.set(HtmlRenderer.SOFT_BREAK, "<br />\n");
        MARKDOWN_PARSER = Parser.builder(options).build();
        MARKDOWN_RENDERER = HtmlRenderer.builder(options).build();
    }

    /**
     * Markdown 文本转 HTML。
     * <p>
     * 系统底层富文本为 HTML，外部接口以 md 格式提交正文时用本方法转换后再保存。
     * 与前端 {@code farmHtmlUtils.getHtmlByMarkDown} 行为对齐（CommonMark + GFM 扩展）。
     *
     * @param markdown markdown 文本，为空时原样返回
     * @return 转换后的 html 字符串
     */
    public static String getHtmlByMarkDown(String markdown) {
        if (StringUtils.isBlank(markdown)) {
            return markdown;
        }
        return MARKDOWN_RENDERER.render(MARKDOWN_PARSER.parse(markdown));
    }
}
