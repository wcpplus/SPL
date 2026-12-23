package org.farm2.tools.web;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.validator.routines.UrlValidator;
import org.farm2.tools.web.domain.WebDoc;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.safety.Safelist;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Farm2HttpUtils {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Farm2HttpUtils.class);

    /**
     * 对url中的中文编码
     *
     * @param url
     * @param chartSet
     * @return
     */
    public static String encodeChinese(String url, String chartSet) {
        try {
            Matcher matcher = Pattern.compile("[\\u4e00-\\u9fa5]").matcher(url);
            while (matcher.find()) {
                String tmp = matcher.group();
                url = url.replaceAll(tmp, java.net.URLEncoder.encode(tmp, chartSet));
            }
        } catch (UnsupportedEncodingException e) {
            log.error("URL中文编码失败", e);
        }
        return url;
    }

    public static boolean isHasIpOrPort(String url) {
        {
            String ip = "([1-9]|[1-9]\\d|1\\d{2}|2[0-4]\\d|25[0-5])(\\.(\\d|[1-9]\\d|1\\d{2}|2[0-4]\\d|25[0-5])){3}";
            Pattern pattern = Pattern.compile(ip);
            Matcher matcher = pattern.matcher(url);
            if (matcher.find()) {
                return true;
            }
        }
        {
            String port = ":([0-9]|[1-9]\\d{1,3}|[1-5]\\d{4}|6[0-4]\\d{3}|65[0-4]\\d{2}|655[0-2]\\d|6553[0-5])";
            Pattern pattern = Pattern.compile(port);
            Matcher matcher = pattern.matcher(url);
            if (matcher.find()) {
                return true;
            }
        }
        return false;
    }


    public static boolean isUrl(String url) {
        return UrlValidator.getInstance().isValid(url);
    }

    /**
     * 获得经过过滤的html
     *
     * @param url 网页URL
     * @return WebDoc对象
     */
    public static WebDoc getWebPageByUrl(String url) {
        return getWebPageByUrl(url, false);
    }

    /**
     * 获得经过过滤的html
     *
     * @param url           网页URL
     * @param isOnlyContent 是否只提取正文内容（排除评论、广告等）
     * @return WebDoc对象
     */
    public static WebDoc getWebPageByUrl(String url, Boolean isOnlyContent) {
        // 【安全修复】在执行请求前验证URL，防止SSRF攻击
        try {
            validateUrlForSSRF(url);
        } catch (IOException e) {
            throw new RuntimeException("URL安全检查失败: " + e.getMessage(), e);
        }
        
        // 【安全修复】使用带有SSRF防护的HTTP客户端
        OkHttpClient client = createSecureHttpClient();
        Request request = new Request.Builder().url(url)
                // 设置User-Agent来模拟浏览器
                .header("User-Agent", getAgent()).build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("Unexpected code " + response);
            String html = response.body().string();

            // 如果只需要提取正文内容，使用智能选择器提取
            if (isOnlyContent != null && isOnlyContent) {
                html = extractMainContent(html);
            }

            //替换标签
            html = replaceTag(html, "section", "p");
            //删除空白段落
            Document doc = Jsoup.parse(Farm2HtmlUtils.removeEmptyPTags(cleanHtml(html)));
            //替换标签
            WebDoc wdoc = new WebDoc();
            //格式化pre中得内容
            Farm2HtmlUtils.formatPre(doc);
            wdoc.setBaseUrl(getBaseUrl(new URL(url), Jsoup.parse(html)));
            wdoc.setHtml(doc.html());
            return wdoc;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 提取网页正文内容（排除评论、广告等无关内容）
     *
     * @param html 原始HTML内容
     * @return 提取后的正文HTML
     */
    public static String extractMainContent(String html) {
        try {
            // 使用Jsoup解析HTML
            Document doc = Jsoup.parse(html);

            // 删除常见的非正文元素（评论、广告、导航等）
            doc.select("script, style, nav, footer, header, aside").remove();
            doc.select(".comment, .comments, #comment, #comments, .advertisement, .ads, .ad, #ads, #sidebar, .sidebar").remove();
            doc.select("[class*=comment], [id*=comment], [class*=advert], [class*=ads], [id*=ads]").remove();
            doc.select("form, iframe, object, embed").remove();

            // 查找可能包含正文的主要容器（按优先级）
            Element mainContent = doc.selectFirst("article");
            if (mainContent == null) {
                mainContent = doc.selectFirst("main");
            }
            if (mainContent == null) {
                mainContent = doc.selectFirst(".article, .content, .role, .entry, .article-content, .role-content");
            }
            if (mainContent == null) {
                mainContent = doc.selectFirst("#content, #main, #article, #role");
            }

            if (mainContent != null) {
                // 如果找到主要内容容器，只保留这个容器内的内容
                return "<html><body>" + mainContent.html() + "</body></html>";
            } else {
                // 如果没有找到明确的主要内容容器，保留body并清理无关元素
                Element body = doc.body();
                if (StringUtils.isBlank(body.html().trim())) {
                    return html;
                }
                // 进一步清理可能的无关内容
                body.select("div[id*=side], div[class*=side], div[id*=widget], div[class*=widget]").remove();
                return "<html><body>" + body.html() + "</body></html>";
            }
        } catch (Exception e) {
            // 如果提取失败，返回原始HTML
            log.warn("正文提取失败，使用原始HTML", e);
        }

        // 提取失败时返回原始HTML
        return html;
    }

    /**
     * 獲得頁面的基準url
     *
     * @return
     * @throws MalformedURLException
     */
    private static URL getBaseUrl(URL url, Element document) throws MalformedURLException {
        String baseurl = null;
        Elements base = document.getElementsByTag("base");
        {
            if (base.size() > 0) {
                if (base.hasAttr("href")) {
                    baseurl = base.attr("href");
                }
            }
            if (baseurl == null) {
                baseurl = url.toString().substring(0, url.toString().indexOf(url.getPath()));
            }
            if (baseurl == null) {
                url.toString().substring(0, url.toString().lastIndexOf("/") + 1);
            }
            if (baseurl.lastIndexOf("/") == (baseurl.length() - 1)) {
                baseurl = baseurl.substring(0, baseurl.length() - 1);
            }
        }
        return new URL(baseurl);
    }

    public static String cleanHtml(String html) {
        Safelist safelist = Safelist.none()
                .addTags("span", "img", "h1", "h2", "h3", "ul", "li", "title", "strong", "p", "pre", "code", "br",
                        "table", "thead", "tbody", "tfoot", "tr", "th", "td"
                ) // 允许的标签
                .addAttributes("img", "src", "width", "height", "data-src") // 允许的 img 标签属性
                .addAttributes("span", "src") // 允许的 span 标签属性（可选）
                .addAttributes("table", "width", "border", "cellpadding", "cellspacing") // 允许的 table 标签属性
                .addAttributes("td", "width", "height", "colspan", "rowspan") // 允许的 td 标签属性
                .addAttributes("th", "width", "height", "colspan", "rowspan") // 允许的 th 标签属性
                .preserveRelativeLinks(true); // 保留相对链接（可选）
        return Jsoup.clean(html, safelist);
    }


    /**
     * 替换标签
     *
     * @param html
     * @param oTagName
     * @param tTagName
     * @return
     */
    public static String replaceTag(String html, String oTagName, String tTagName) {
        Document document = Jsoup.parse(html);
        // 递归调用以确保所有层级的oTagName都被替换
        document = replaceTagRecursively(document, oTagName, tTagName);
        return document.html();
    }

    private static Document replaceTagRecursively(Document document, String oTagName, String tTagName) {
        boolean found = false;
        Elements sections = document.getElementsByTag(oTagName);
        for (Element section : sections) {
            // 创建新的目标标签元素
            Element newElement = document.createElement(tTagName);
            // 将原标签的内容移动到新标签中
            newElement.html(section.html());
            // 替换原标签为新标签
            section.replaceWith(newElement);
            found = true;
        }
        // 如果找到了并替换了标签，则递归调用自身，确保嵌套的标签也被替换
        if (found) {
            return replaceTagRecursively(document, oTagName, tTagName);
        }
        // 如果没有找到更多的oTagName标签，则返回修改后的document对象
        return document;
    }


    public static String getImgUrl(String src, URL baseUrl) {
        if (src.indexOf("//") == 0) {
            src = baseUrl.getProtocol() + ":" + src;
        }
        if (src.toUpperCase().indexOf("HTTP") < 0) {
            if (src.indexOf("/") == 0) {
                src = baseUrl + src;
            } else {
                src = baseUrl + "/" + src;
            }
        }
        // url訪問不到資源或返回404就直接返回空
        if (!isLiveUrl(src)) {
            return null;
        }
        return src;
    }

    public static boolean isLiveUrl(String url) {
        try {
            // 【安全修复】验证URL是否安全，防止SSRF攻击
            validateUrlForSSRF(url);
            
            URL remoteUrl = new URL(url);
            HttpURLConnection uConnection = (HttpURLConnection) remoteUrl.openConnection();
            uConnection.setConnectTimeout(1000);
            uConnection.setReadTimeout(10000);
            uConnection.connect();
            if (uConnection.getResponseCode() == 404) {
                return false;
            }
            return true;
        } catch (Exception e1) {
            return false;
        }
    }

    /**
     * 【安全修复】验证URL是否安全，防止SSRF攻击
     * 
     * @param urlString 要验证的URL
     * @throws IOException 如果URL不安全
     */
    private static void validateUrlForSSRF(String urlString) throws IOException {
        try {
            URL url = new URL(urlString);
            
            // 1. 只允许http和https协议
            String protocol = url.getProtocol().toLowerCase();
            if (!protocol.equals("http") && !protocol.equals("https")) {
                throw new IOException("只允许HTTP/HTTPS协议: " + protocol);
            }
            
            // 2. 获取主机名
            String host = url.getHost();
            if (host == null || host.isEmpty()) {
                throw new IOException("URL主机名为空");
            }
            
            // 3. 检查是否为危险的主机名（如云元数据服务）
            String lowerHost = host.toLowerCase();
            if (lowerHost.equals("localhost") || lowerHost.equals("127.0.0.1") 
                || lowerHost.endsWith(".localhost") || lowerHost.endsWith(".internal")
                || lowerHost.equals("metadata.google.internal") 
                || lowerHost.equals("169.254.169.254")) {
                throw new IOException("禁止访问危险主机: " + host);
            }
            
            // 4. 解析IP地址并检查是否为内网IP或特殊IP
            InetAddress inetAddress = InetAddress.getByName(host);
            String ip = inetAddress.getHostAddress();
            
            if (isPrivateOrReservedIP(ip)) {
                throw new IOException("禁止访问内网或保留IP地址: " + ip);
            }
            
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("URL验证失败: " + e.getMessage(), e);
        }
    }
    
    /**
     * 【安全修复】检查IP是否为私有IP或保留IP
     * 
     * @param ip IP地址字符串
     * @return 如果是私有/保留IP返回true
     */
    private static boolean isPrivateOrReservedIP(String ip) {
        try {
            String[] parts = ip.split("\\.");
            if (parts.length != 4) {
                return true; // IPv6或其他格式，默认拒绝
            }
            
            int first = Integer.parseInt(parts[0]);
            int second = Integer.parseInt(parts[1]);
            
            // 10.0.0.0/8 - 私有网络
            if (first == 10) {
                return true;
            }
            
            // 172.16.0.0/12 - 私有网络
            if (first == 172 && second >= 16 && second <= 31) {
                return true;
            }
            
            // 192.168.0.0/16 - 私有网络
            if (first == 192 && second == 168) {
                return true;
            }
            
            // 127.0.0.0/8 - 本地回环
            if (first == 127) {
                return true;
            }
            
            // 169.254.0.0/16 - 链路本地地址（云元数据服务）
            if (first == 169 && second == 254) {
                return true;
            }
            
            // 0.0.0.0/8 - 当前网络
            if (first == 0) {
                return true;
            }
            
            // 224.0.0.0/4 - 多播地址
            if (first >= 224 && first <= 239) {
                return true;
            }
            
            // 240.0.0.0/4 - 保留地址
            if (first >= 240) {
                return true;
            }
            
            return false;
        } catch (Exception e) {
            return true; // 解析失败，默认拒绝
        }
    }

    /**
     * 【安全修复】创建带有SSRF防护的OkHttpClient
     * 
     * @return 安全的OkHttpClient实例
     */
    private static OkHttpClient createSecureHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)  // 禁用重定向以防止重定向攻击
                .followSslRedirects(false)  // 禁用SSL重定向
                .build();
    }

    public static String getAgent() {
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/58.0.3029.110 Safari/537.3";
    }

    /**
     * 获得知识库中的图片ur
     *
     * @param id
     * @return
     */
    public static String getSkcImgUrl(String id) {
        return "[FARM2_BASEPATH_FLAG]api/files/download/" + id;
    }
}
