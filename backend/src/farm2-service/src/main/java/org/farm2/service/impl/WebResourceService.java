package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLvl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STNumberFormat;
import org.farm2.auth.domain.Role;
import org.farm2.auth.dto.MenusDto;
import org.farm2.auth.service.ActionsServiceInter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.inter.WebResourceServiceInter;
import org.farm2.skc.utils.SkcFileMarkUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.Farm2HttpUtils;
import org.farm2.tools.web.domain.WebDoc;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用戶信息读取的实现类，将来可以替换为第三方实现
 */
@Component
@Slf4j
public class WebResourceService implements WebResourceServiceInter {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private ActionsServiceInter actionsServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    @Override
    public WebDoc downloadWebPage(String url, String processKey, Boolean isOnlyContent) {
        WebDoc doc = Farm2HttpUtils.getWebPageByUrl(url, isOnlyContent);
        Document document = Jsoup.parse(doc.getHtml());
        Elements imgs = document.getElementsByTag("img");
        int n = 0;
        for (Element img : imgs) {
            n++;
            FarmProcessUtils.setProcess(processKey, FarmProcessTypeEnum.WEBPAGE_DOWNLOAD, 100 * n / imgs.size(), "下载图片");
            try {
                String src = Farm2HtmlUtils.getSrc(img);
                if (StringUtils.isNotBlank(src)) {
                    String eurl = Farm2HttpUtils.getImgUrl(src, doc.getBaseUrl());
                    String nsrc = downLoadImg(eurl);
                    img.attr("src", SkcFileMarkUtils.FARM2_BASEPATH_FLAG + nsrc);
                    img.removeAttr("data-src");
                }
            } catch (Exception e) {
                log.error(e.getMessage());
            }
        }
        // 设置输出格式，prettyPrint=false 可以压缩HTML但保留pre/code内的格式
        document.outputSettings()
                .prettyPrint(false)  // 禁用美化打印
                .indentAmount(0)     // 缩进量为0
                .outline(false);     // 禁用outline模式，避免在标签间添加多余空格
        removeWhitespaceTextNodes(document);
        doc.setHtml(document.html());
        FarmProcessUtils.setProcessEnd(processKey, FarmProcessTypeEnum.WEBPAGE_DOWNLOAD, "完成");
        return doc;
    }

    private void removeWhitespaceTextNodes(Node node) {
        List<Node> toRemove = new ArrayList<>();

        for (Node child : node.childNodes()) {
            if (child instanceof TextNode) {
                TextNode textNode = (TextNode) child;
                String text = textNode.text();

                // 如果不在 <pre>/<code> 内，则清理多余的空白字符
                if (!isInsidePreOrCode(child)) {
                    // 如果文本只包含空白字符（换行、空格、制表符等），直接删除
                    if (text.trim().isEmpty()) {
                        toRemove.add(child);
                    } else {
                        // 如果有实际内容，去除首尾空白，并将中间多个连续的空白字符替换为单个空格
                        String cleanedText = text.trim().replaceAll("\\s+", " ");
                        textNode.text(cleanedText);
                    }
                }
            } else {
                removeWhitespaceTextNodes(child);
            }
        }

        // 批量移除（避免 ConcurrentModificationException）
        for (Node n : toRemove) {
            n.remove();
        }
    }

    private boolean isInsidePreOrCode(Node node) {
        Node parent = node.parent();
        while (parent != null) {
            if (parent instanceof Element) {
                String tagName = ((Element) parent).tagName();
                if ("pre".equalsIgnoreCase(tagName) || "code".equalsIgnoreCase(tagName)) {
                    return true;
                }
            }
            parent = parent.parent();
        }
        return false;
    }

    public String downLoadImg(String eurl) throws IOException {
        // eurl=http://img.baidu.com/img/baike/logo-baike.png
        log.info("html img from:" + eurl);
        // [localUrl,webUrl,title,exname,state,message]
        Map<String, Object> backObj = new HashMap<>();
        backObj.put("webUrl", eurl);
        String exname = null;
        try {
            if (eurl.lastIndexOf("?") > 0) {
                exname = eurl.substring(0, eurl.lastIndexOf("?"));
            } else {
                exname = eurl;
            }
            if (eurl.lastIndexOf(".") > 0) {
                exname = exname.substring(exname.lastIndexOf(".") + 1);
            } else {
                exname = eurl;
            }
            if (exname == null || exname.length() > 10) {
                exname = "gif";
            }
        } catch (Exception e) {
            exname = "gif";
        }
        try {
            try {
                //编码url中的中午字符
                eurl = Farm2HttpUtils.encodeChinese(eurl, "utf-8");
            } catch (Exception e) {
                throw e;
            }
            
            // 【安全修复】验证URL是否安全，防止SSRF攻击
            validateUrlForSSRF(eurl);
            
            URL innerurl = new URL(eurl);
            // 创建连接的地址
            HttpURLConnection connection = (HttpURLConnection) innerurl.openConnection();
            connection.setRequestProperty("User-Agent", Farm2HttpUtils.getAgent());
            connection.setConnectTimeout(5 * 1000);
            connection.setReadTimeout(5 * 1000);
            // 返回Http的响应状态码
            InputStream input = null;
            OutputStream fos = null;
            ResourceFile rfile = null;
            try {
                input = connection.getInputStream();
                if (!exname.toUpperCase().equals("PNG") && !exname.toUpperCase().equals("JPG") && !exname.toUpperCase().equals("JPEG") && !exname.toUpperCase().equals("GIF")) {
                    exname = "jpg";
                }
                rfile = resourceFileServiceImpl.creatNullFile(FarmUUID.getUUID32() + "." + exname);
                fos = new FileOutputStream(resourceFileServiceImpl.getFilePath(rfile).getFile());
                // 获取输入流
                int bytesRead = 0;
                byte[] buffer = new byte[8192];
                while ((bytesRead = input.read(buffer, 0, 8192)) != -1) {
                    fos.write(buffer, 0, bytesRead);
                }
            } finally {
                if (input != null) {
                    input.close();
                }
                if (fos != null) {
                    fos.close();
                }
            }
            // config.file.client.html.resource.url
            eurl = "api/files/download/" + rfile.getId();
            return eurl;
        } catch (Exception e) {
            throw e;
        }
    }

    @Override
    public WebDoc wordParseToHtml(String fileId) {
        try {
            // 获取文件
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileId, true);
            if (rfile == null) {
                throw new RuntimeException("文件不存在: " + fileId);
            }

            // 检查文件格式，只支持 .docx
            String fileName = rfile.getTitle();
            if (fileName != null && fileName.toLowerCase().endsWith(".doc")) {
                throw new RuntimeException("不支持 .doc 格式文件，请将文件转换为 .docx 格式后再上传");
            }

            File docxFile = resourceFileServiceImpl.getFile(rfile);
            if (!docxFile.exists()) {
                throw new RuntimeException("文件物理路径不存在: " + docxFile.getAbsolutePath());
            }

            // 使用 Apache POI 解析 docx
            // 注意：必须用 File 方式打开而非 InputStream。InputStream 方式下 POI 会把每个 zip
            // 条目整体读入内存(ZipArchiveFakeEntry)，受 100MB 硬上限限制，超大文档会抛
            // "Tried to allocate an array of length ..." 异常；File 方式为随机访问、按需惰性读取。
            StringBuilder htmlBuilder = new StringBuilder();
            try (OPCPackage pkg = OPCPackage.open(docxFile, PackageAccess.READ);
                 XWPFDocument document = new XWPFDocument(pkg)) {
                htmlBuilder.append("<div class='word-content'>");

                // 按顺序处理段落和表格（保持原文档顺序）
                List<XWPFParagraph> paragraphs = document.getParagraphs();
                List<XWPFTable> tables = document.getTables();

                // 按顺序处理所有内容
                int tableIndex = 0;
                for (int i = 0; i < paragraphs.size(); i++) {
                    XWPFParagraph paragraph = paragraphs.get(i);

                    // 检查当前位置是否有表格需要先输出
                    while (tableIndex < tables.size()) {
                        XWPFTable currentTable = tables.get(tableIndex);
                        int tablePos = document.getPosOfTable(currentTable);

                        // 如果表格位置在当前段落之前，先输出表格
                        if (tablePos < i) {
                            String tableHtml = processTable(currentTable);
                            if (StringUtils.isNotBlank(tableHtml)) {
                                htmlBuilder.append(tableHtml);
                            }
                            tableIndex++;
                        } else {
                            break;
                        }
                    }

                    // 处理段落
                    String paragraphHtml = processParagraph(paragraph, document, tables);
                    if (StringUtils.isNotBlank(paragraphHtml)) {
                        htmlBuilder.append(paragraphHtml);
                    }
                }

                // 处理剩余的表格
                while (tableIndex < tables.size()) {
                    String tableHtml = processTable(tables.get(tableIndex));
                    if (StringUtils.isNotBlank(tableHtml)) {
                        htmlBuilder.append(tableHtml);
                    }
                    tableIndex++;
                }

                htmlBuilder.append("</div>");
            }

            // 创建 WebDoc 对象
            WebDoc webDoc = new WebDoc();
            webDoc.setHtml(htmlBuilder.toString());

            return webDoc;
        } catch (Exception e) {
            log.error("解析Word文档失败: " + e.getMessage(), e);
            throw new RuntimeException("解析Word文档失败: " + e.getMessage(), e);
        }
    }

    /**
     * 处理段落，转换为HTML
     */
    private String processParagraph(XWPFParagraph paragraph, XWPFDocument document, List<XWPFTable> tables) {
        StringBuilder html = new StringBuilder();

        // 获取段落样式
        String styleId = paragraph.getStyle();
        
        // 检查是否为列表（通过NumID判断）
        BigInteger numID = paragraph.getNumID();
        if (numID != null) {
            // 是列表项，需要判断是有序还是无序
            return processListItem(paragraph, numID);
        }
        
        int headingLevel = getHeadingLevel(styleId, paragraph);

        // 处理段落中的runs（文本片段）
        List<XWPFRun> runs = paragraph.getRuns();
        if (runs == null || runs.isEmpty()) {
            // 空段落，返回换行
            return "<br/>";
        }

        StringBuilder contentBuilder = new StringBuilder();

        for (XWPFRun run : runs) {
            // 检查是否是图片
            List<XWPFPicture> pictures = run.getEmbeddedPictures();
            if (pictures != null && !pictures.isEmpty()) {
                for (XWPFPicture picture : pictures) {
                    String imgHtml = processPicture(picture);
                    if (StringUtils.isNotBlank(imgHtml)) {
                        contentBuilder.append(imgHtml);
                    }
                }
            } else {
                // 处理文本
                String text = run.getText(0);
                if (text != null) {
                    String formattedText = formatRunText(run, text);
                    contentBuilder.append(formattedText);
                }
            }
        }

        String content = contentBuilder.toString();

        // 根据标题级别生成对应的HTML标签
        if (headingLevel > 0) {
            html.append("<h").append(headingLevel).append(">").append(content).append("</h").append(headingLevel).append(">");
        } else {
            // 普通段落
            html.append("<p>").append(content).append("</p>");
        }

        return html.toString();
    }
    
    /**
     * 处理列表项
     */
    private String processListItem(XWPFParagraph paragraph, BigInteger numID) {
        StringBuilder html = new StringBuilder();
        
        // 获取列表的编号格式
        XWPFNumbering numbering = paragraph.getDocument().getNumbering();
        if (numbering == null) {
            // 如果没有编号信息，当作普通段落处理
            return processNormalParagraph(paragraph);
        }
        
        // 尝试获取列表类型
        String listTag = "ul"; // 默认为无序列表
        
        // 通过NumID获取编号定义
        XWPFNum num = numbering.getNum(numID);
        if (num != null) {
            // 获取抽象编号定义
            XWPFAbstractNum abstractNum = numbering.getAbstractNum(num.getCTNum().getAbstractNumId().getVal());
            if (abstractNum != null) {
                // 检查是否为有序列表
                CTAbstractNum ctAbstractNum = abstractNum.getCTAbstractNum();
                if (ctAbstractNum != null) {
                    try {
                        CTLvl lvl = ctAbstractNum.getLvlArray(0);
                        if (lvl != null && lvl.isSetNumFmt()) {
                            STNumberFormat.Enum numFmt = lvl.getNumFmt().getVal();
                            // decimal, lowerLetter, upperLetter, lowerRoman, upperRoman 等都是有序列表
                            if (numFmt != STNumberFormat.BULLET) {
                                listTag = "ol";
                            }
                        }
                    } catch (Exception e) {
                        // 如果获取失败，保持默认为无序列表
                        log.debug("获取列表格式失败: {}", e.getMessage());
                    }
                }
            }
        }
        
        // 处理列表项内容
        List<XWPFRun> runs = paragraph.getRuns();
        StringBuilder contentBuilder = new StringBuilder();
        
        if (runs != null) {
            for (XWPFRun run : runs) {
                // 检查是否是图片
                List<XWPFPicture> pictures = run.getEmbeddedPictures();
                if (pictures != null && !pictures.isEmpty()) {
                    for (XWPFPicture picture : pictures) {
                        String imgHtml = processPicture(picture);
                        if (StringUtils.isNotBlank(imgHtml)) {
                            contentBuilder.append(imgHtml);
                        }
                    }
                } else {
                    // 处理文本
                    String text = run.getText(0);
                    if (text != null) {
                        String formattedText = formatRunText(run, text);
                        contentBuilder.append(formattedText);
                    }
                }
            }
        }
        
        String content = contentBuilder.toString();
        html.append("<").append(listTag).append(">");
        html.append("<li>").append(content).append("</li>");
        html.append("</").append(listTag).append(">");
        
        return html.toString();
    }
    
    /**
     * 处理普通段落（用于列表降级处理）
     */
    private String processNormalParagraph(XWPFParagraph paragraph) {
        StringBuilder html = new StringBuilder();
        List<XWPFRun> runs = paragraph.getRuns();
        
        if (runs == null || runs.isEmpty()) {
            return "<br/>";
        }
        
        StringBuilder contentBuilder = new StringBuilder();
        for (XWPFRun run : runs) {
            // 检查是否是图片
            List<XWPFPicture> pictures = run.getEmbeddedPictures();
            if (pictures != null && !pictures.isEmpty()) {
                for (XWPFPicture picture : pictures) {
                    String imgHtml = processPicture(picture);
                    if (StringUtils.isNotBlank(imgHtml)) {
                        contentBuilder.append(imgHtml);
                    }
                }
            } else {
                // 处理文本
                String text = run.getText(0);
                if (text != null) {
                    String formattedText = formatRunText(run, text);
                    contentBuilder.append(formattedText);
                }
            }
        }
        
        html.append("<p>").append(contentBuilder.toString()).append("</p>");
        return html.toString();
    }

    /**
     * 获取标题级别
     */
    private int getHeadingLevel(String styleId, XWPFParagraph paragraph) {
        if (styleId == null) {
            return 0;
        }

        String styleLower = styleId.toLowerCase();
        if (styleLower.contains("heading1") || styleLower.contains("title1") || styleLower.equals("1")) {
            return 1;
        } else if (styleLower.contains("heading2") || styleLower.contains("title2") || styleLower.equals("2")) {
            return 2;
        } else if (styleLower.contains("heading3") || styleLower.contains("title3") || styleLower.equals("3")) {
            return 3;
        } else if (styleLower.contains("heading4") || styleLower.contains("title4") || styleLower.equals("4")) {
            return 4;
        } else if (styleLower.contains("heading5") || styleLower.contains("title5") || styleLower.equals("5")) {
            return 5;
        } else if (styleLower.contains("heading6") || styleLower.contains("title6") || styleLower.equals("6")) {
            return 6;
        }

        return 0;
    }

    /**
     * 格式化run文本，应用样式
     */
    private String formatRunText(XWPFRun run, String text) {
        if (StringUtils.isBlank(text)) {
            return "";
        }

        // HTML转义
        String escapedText = org.jsoup.nodes.Entities.escape(text);

        StringBuilder styledText = new StringBuilder(escapedText);

        // 检查字体大小
        int fontSize = run.getFontSize();
        if (fontSize > 0) {
            // POI返回的是磅(points)，需要转换为像素(px)
            // 1 point = 1.333px (在96 DPI标准屏幕下)
            // 例如：Word中12pt = 16px（常见正文字体大小）
            int fontSizePx = (int) Math.round(fontSize * 4.0 / 3.0);
            styledText.insert(0, "<span style='font-size: " + fontSizePx + "px'>").append("</span>");
        }

        // 检查粗体
        if (run.isBold()) {
            styledText.insert(0, "<strong>").append("</strong>");
        }

        // 检查斜体
        if (run.isItalic()) {
            styledText.insert(0, "<em>").append("</em>");
        }

        // 检查删除线
        if (run.isStrike()) {
            styledText.insert(0, "<del>").append("</del>");
        }

        // 检查下划线
        if (run.getUnderline() != UnderlinePatterns.NONE) {
            styledText.insert(0, "<u>").append("</u>");
        }

        // 检查字体颜色
        String color = run.getColor();
        if (StringUtils.isNotBlank(color)) {
            String hexColor = Farm2HtmlUtils.normalizeToHex(color);
            if (hexColor != null) {
                styledText.insert(0, "<span style='color:" + hexColor + "'>").append("</span>");
            }
        }

        return styledText.toString();
    }

    /**
     * 处理图片
     */
    private String processPicture(XWPFPicture picture) {
        try {
            XWPFPictureData pictureData = picture.getPictureData();
            if (pictureData == null) {
                return "";
            }

            byte[] imageBytes = pictureData.getData();
            String fileName = pictureData.getFileName();

            // 保存图片到文件系统
            String exname = getFileExtension(fileName);
            if (StringUtils.isBlank(exname)) {
                exname = "png";
            }

            // 创建资源文件
            ResourceFile rfile = resourceFileServiceImpl.creatNullFile(FarmUUID.getUUID32() + "." + exname);
            File targetFile = resourceFileServiceImpl.getFilePath(rfile).getFile();

            // 写入图片数据
            FileOutputStream fos = new FileOutputStream(targetFile);
            fos.write(imageBytes);
            fos.close();

            // 返回img标签
            String imgUrl = SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/download/" + rfile.getId();
            return "<img src='" + imgUrl + "' alt='" + fileName + "'/>";
        } catch (Exception e) {
            log.error("处理图片失败: " + e.getMessage(), e);
            return "";
        }
    }

    /**
     * 获取文件扩展名
     */
    private String getFileExtension(String fileName) {
        if (StringUtils.isBlank(fileName)) {
            return "";
        }
        int lastDotIndex = fileName.lastIndexOf(".");
        if (lastDotIndex > 0 && lastDotIndex < fileName.length() - 1) {
            return fileName.substring(lastDotIndex + 1);
        }
        return "";
    }

    /**
     * 处理表格，转换为HTML
     */
    private String processTable(XWPFTable table) {
        StringBuilder html = new StringBuilder();
        html.append("<table border='1' cellpadding='5' cellspacing='0' style='border-collapse: collapse;'>");

        List<XWPFTableRow> rows = table.getRows();
        for (XWPFTableRow row : rows) {
            html.append("<tr>");

            List<XWPFTableCell> cells = row.getTableCells();
            for (XWPFTableCell cell : cells) {
                // 判断是否为表头（第一行或样式指示）
                boolean isHeader = row == rows.get(0);

                if (isHeader) {
                    html.append("<th style='background-color: #f0f0f0; font-weight: bold;'>");
                } else {
                    html.append("<td>");
                }

                // 处理单元格中的段落
                List<XWPFParagraph> paragraphs = cell.getParagraphs();
                for (XWPFParagraph paragraph : paragraphs) {
                    String paragraphHtml = processParagraph(paragraph, null, new ArrayList<>());
                    // 移除<p>标签，因为在表格单元格中不需要
                    if (paragraphHtml != null) {
                        String cellContent = paragraphHtml.replace("<p>", "").replace("</p>", "");
                        html.append(cellContent);
                    }
                }

                if (isHeader) {
                    html.append("</th>");
                } else {
                    html.append("</td>");
                }
            }

            html.append("</tr>");
        }

        html.append("</table>");
        return html.toString();
    }

    /**
     * 【安全修复】验证URL是否安全，防止SSRF攻击
     * 
     * @param urlString 要验证的URL
     * @throws IOException 如果URL不安全
     */
    private void validateUrlForSSRF(String urlString) throws IOException {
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
    private boolean isPrivateOrReservedIP(String ip) {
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


}
