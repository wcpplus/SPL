package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.web.WebKnowDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowImportServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.files.Farm2FileHandle;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.files.domain.FilesNum;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.Farm2HttpUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 知识附件
 *
 * @author cbtg自动生成  2025-2-4 12:19:26
 */
@Service
@Slf4j
public class SkcKnowImportServiceImpl implements SkcKnowImportServiceInter {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;

    private static String PROCESS_KEY = "SKC_KNOW_IMPORT_PROCESS_KEY";
    private static boolean isRun = false;

    @Override
    public Path getKnowImportPath() {
        String pathStr = farmParameter.getStringParameter("farm2.config.file.export.dir");
        Path path = Path.of(pathStr).resolve("knowsImport");
        return path;
    }

    @Override
    public String startScanImportFiles() {
        if (!isRun) {
            new Thread(() -> {
                Integer allnum = 0;
                try {
                    isRun = true;
                    Path path = getKnowImportPath();
                    //开始扫描导入文件目录（主要获取文件数量）
                    allnum = Farm2FileUtils.runFileHandleByDir(path.toFile(), new Farm2FileHandle() {
                        @Override
                        public void handle(File file, FilesNum fileNum) {
                            if (file.isDirectory() && file.getName().indexOf("DOC-") == 0) {
                                FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, "扫描到知识" + fileNum.add(1) + "条");
                            }
                        }
                    });
                } finally {
                    isRun = false;
                    FarmProcessUtils.setProcessEnd(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, "扫描到知识" + allnum + "条");
                }
            }).start();
        }
        FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, 0, "");
        return PROCESS_KEY;
    }

    @Override
    public String startImportFiles() {
        if (!isRun) {
            FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, 0, "" + 0);
            FarmUserContext user = FarmUserContextLoader.getCurrentUser();
            new Thread(() -> {
                int allNum = 0;
                //完成导入数量
                final Integer[] completeNum = {0};
                //错误导入数量
                final Integer[] errorNum = {0};
                final List<String> errorFiles = new ArrayList<>();
                FilesNum creatNum = new FilesNum();
                try {
                    FarmUserContextLoader.put(user);
                    isRun = true;
                    Path path = getKnowImportPath();
                    //开始扫描导入文件目录（主要获取文件数量）
                    int fAllNum = Farm2FileUtils.runFileHandleByDir(path.toFile(), new Farm2FileHandle() {
                        @Override
                        public void handle(File file, FilesNum fileNum) {
                            if (file.isDirectory() && file.getName().indexOf("DOC-") == 0) {
                                fileNum.add(1);
                            }
                        }
                    });
                    allNum = fAllNum;
                    List<String> importKnowIds = new ArrayList<>();
                    //处理导入所有文件
                    Farm2FileUtils.runFileHandleByDir(path.toFile(), new Farm2FileHandle() {
                        @Override
                        public void handle(File file, FilesNum fileNum) {
                            if (file.isDirectory() && file.getName().indexOf("DOC-") == 0) {
                                FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, (fileNum.add(1) * 100) / (fAllNum + 1), "导入知识" + creatNum.getNum() + "条");
                                try {
                                    WebKnowDto knowDto = analysisHtmlToKnow(file);
                                    if (knowDto != null &&
                                            (StringUtils.isBlank(knowDto.getSyncid()) ||
                                                    skcKnowServiceImpl.getSkcKnowBySyncId(knowDto.getSyncid()) == null)) {
                                        SkcKnow know = skcKnowServiceImpl.creatKnow(knowDto, false);
                                        skcKnowServiceImpl.initSNO(know);
                                        FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, (fileNum.getNum() * 100) / (fAllNum + 1), "导入知识" + (creatNum.add(1)) + "条");
                                        importKnowIds.add(know.getId());
                                        completeNum[0]++;
                                    }
                                } catch (Exception e) {
                                    errorNum[0]++;
                                    errorFiles.add(file.getPath() + "(" + file.getName() + ")");
                                    log.error(e.getMessage(), e);
                                }
                            }
                        }
                    });
                    //回填和改写本地知识超链接
                    for (String knowId : importKnowIds) {
                        skcKnowServiceImpl.reWriteKnowLinkByImportWcp(knowId);
                    }
                } finally {
                    isRun = false;
                    FarmProcessUtils.setProcessEnd(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, "导入知识" + completeNum[0] + "条，失败" + errorNum[0] + "条:" + String.join(",", errorFiles));
                }
            }).start();
        }
        FarmProcessUtils.setProcess(PROCESS_KEY, FarmProcessTypeEnum.IMPORT_KNOW, 0, "");
        return PROCESS_KEY;
    }


    /**
     * 解析html知识
     *
     * @param docFile
     * @return
     */
    private WebKnowDto analysisHtmlToKnow(File docFile) {
        File[] htmlFiles = docFile.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                if (name.indexOf("-DOCFILE") > 0) {
                    return true;
                } else {
                    return false;
                }
            }
        });
        if (htmlFiles.length <= 0) {
            return null;
        }
        //知识html文件
        File htmlFile = htmlFiles[0];
        WebKnowDto knowDto = new WebKnowDto();
        try {
            Document knowJsoup = Jsoup.parse(htmlFile);
            String title = getHtmlbyTagId(knowJsoup, "DOC_TITLE");
            String id = getHtmlbyTagId(knowJsoup, "DOC_ID");
            String pubTime = getHtmlbyTagId(knowJsoup, "DOC_PUBTIME");
            String viewImg = getViewImgFile(knowJsoup);
            knowDto.setTitle(title);
            knowDto.setSyncid(id);
            knowDto.setPubtime(pubTime);
            knowDto.setTypes(List.of(Objects.requireNonNull(initKnowType(docFile))));
            List<String> tags = new ArrayList<>(Arrays.stream(("" + getHtmlbyTagId(knowJsoup, "DOC_TAGS")).replace("，", ",").replace(" ", ",").split(",")).toList());
            List<WebTagDto> webTags = new ArrayList<>();
            for (String tag : tags) {
                if (StringUtils.isNotBlank(tag.trim())) {
                    SkcTag systag = skcTagServiceImpl.getTagsByName(tag);
                    if (systag == null) {
                        //1系统绑定，2系统可选，3自定义,0特殊标签
                        webTags.add(new WebTagDto("3", tag, tag));
                    } else {
                        webTags.add(new WebTagDto("2", systag.getName(), systag.getTagkey()));
                    }
                }
            }
            knowDto.setTags(webTags);
            Elements fileHtmls = knowJsoup.getElementById("DOC_FILES").getElementsByTag("a");
            Map<String, ResourceFile> fileDic = new HashMap<>();
            for (Element fileHtml : fileHtmls) {
                //<a id="2c94830b8fb7fdb4018fb872de300334" target="_blank" href="file/2024/05/27/13/《WTS在线答题系统》v1.3.9用户手册 .doc">《WTS在线答题系统》v1.3.9用户手册 .doc</a>
                File file = new File(docFile.getPath() + File.separator + fileHtml.attr("href"));
                ResourceFile rfile = resourceFileServiceImpl.saveFile(fileHtml.html(), file);
                fileDic.put(fileHtml.attr("href"), rfile);
            }
            String domType = knowJsoup.getElementById("DOC_DOMTYPE").html();
            StringBuffer text = new StringBuffer();

            {
                String html = knowJsoup.getElementById("DOC_TEXT").html();
                Document textdoc = Jsoup.parse(html);
                {
                    /*
                      删除不支持的样式属性
                     */
                    clearUnsupportedTags(textdoc);
                }
                {
                    //处理表格
                    formatTable(textdoc);
                }
                {
                    //处理超链接
                    // 为所有 <a> 标签设置 target="_self"（如果没有 target 的话）
                    for (Element a : textdoc.getElementsByTag("a")) {
                        if (!a.hasAttr("target") || a.attr("target").trim().isEmpty()) {
                            a.attr("target", "_self");
                        }
                    }
                }
                {
                    //插入预览图
                    if (StringUtils.isNotBlank(viewImg)) {
                        ResourceFile file = fileDic.get(viewImg);
                        text.append(Farm2HtmlUtils.generateSkcFileCard(file.getId(), "[预览图]" + file.getTitle()));
                    }
                }
                //提取图片
                for (Element img : textdoc.getElementsByTag("img")) {
                    String src = img.attr("src");
                    ResourceFile file = fileDic.get(src);
                    if (file != null) {
                        img.attr("src", Farm2HttpUtils.getSkcImgUrl(file.getId()));
                    }
                }
                //提取附件
                for (Element fileDiv : textdoc.getElementsByClass("ke-wcp-file")) {
                    Elements fileliinks = fileDiv.getElementsByClass("wcp-export-filelink");
                    if (fileliinks.size() >= 0) {
                        String fileSrc = fileliinks.get(0).attr("href");
                        ResourceFile file = fileDic.get(fileSrc);
                        if (file != null) {
                            fileDiv.after(getInnerFileDom(file.getId(), file.getTitle()));
                            fileDiv.remove();
                        }
                    }
                }
                text.append(textdoc.getElementsByTag("body"));
            }
            //1.文档知识，
            if (domType.equals("1")) {
                knowDto.setKnowModel("1");
            }
            //6引用知识
            if (domType.equals("6")) {
                String source = getHtmlbyTagId(knowJsoup, "DOC_SOURCE");
                knowDto.setKnowModel("3");
                //插入卡片知识
                text.insert(0, Farm2HtmlUtils.generateSkcLinkCard(title, source, "_self"));
            }
            //  5资源知识
            if (domType.equals("5")) {
                knowDto.setKnowModel("2");
                for (ResourceFile rfile : fileDic.values()) {
                    text.insert(0, getInnerFileDom(rfile.getId(), rfile.getTitle()));
                }
            }
            knowDto.setText(text.toString());
            return knowDto;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 从目录结构解析知识分类，并自动创建缺失的分类
     *
     * @param docFile 知识 HTML 所在的 DOC-xxx 目录
     * @return 返回当前分类，即最后一级分类
     */
    private WebTypeDto initKnowType(File docFile) {
        // 1. 提取路径中的 TYPE-xxx 节点（按目录层级顺序）
        String[] pathParts = docFile.getPath().split(Pattern.quote(File.separator));
        List<String> typeNames = new ArrayList<>();
        for (String part : pathParts) {
            if (part.startsWith("TYPE-")) {
                String typeName = part.substring("TYPE-".length()).trim();
                if (!typeName.isEmpty()) {
                    typeNames.add(typeName);
                }
            }
        }
        if (typeNames.isEmpty()) {
            return null;
        }
        // 2. 逐级创建或获取分类
        WebTypeDto backType = new WebTypeDto();
        String currentParentId = null; // 根节点 parentId 为 null

        for (String typeName : typeNames) {
            // 查询当前层级是否已存在（同名 + 同父）
            SkcType existing = skcTypeServiceImpl.findSkcTypeByNameAndParent(typeName, currentParentId == null ? "NONE" : currentParentId);
            SkcType savedType;
            if (existing != null) {
                savedType = existing;
            } else {
                // 创建新分类
                savedType = new SkcType();
                savedType.setName(typeName);
                savedType.setParentid(currentParentId == null ? "NONE" : currentParentId); // null 表示根
                savedType.setSortcode(1);
                savedType = skcTypeServiceImpl.insertSkcTypeEntity(savedType);
            }
            // 构造 WebTypeDto
            WebTypeDto dto = new WebTypeDto();
            dto.setId(savedType.getId());
            dto.setName(savedType.getName());
            backType = dto;
            // 更新 parentId 为下一级的父
            currentParentId = savedType.getId();
        }
        return backType;
    }

    /**
     * 从导入的html中抓取预览图
     *
     * @param knowJsoup
     * @return
     */
    private String getViewImgFile(Document knowJsoup) {
        Element imgDiv = knowJsoup.getElementById("DOC_IMGID");
        if (imgDiv == null) {
            return null;
        }
        Element imgLink = imgDiv.selectFirst("a[href]");
        if (imgLink == null) {
            return null;
        }
        String href = imgLink.attr("href");
        if (StringUtils.isBlank(href)) {
            return null;
        }
        return href;
    }

    /**
     * 原地格式化 Document 中的所有表格，适配 Tiptap EnhancedTable 扩展要求。
     * <p>
     * 转换规则：
     * 1. 将 style="width: N.px" 转为 colwidth="N"（四舍五入取整），并从 style 中移除 width。
     * 2. 若 style 包含 background-color，则添加 data-background-color="#999999"，并移除 background-color。
     * 3. 保留其他未处理的样式（如 text-align、color 等）。
     *
     * @param textdoc 要处理的 Jsoup Document 对象（会被原地修改）
     */
    public static void formatTable(Document textdoc) {
        if (textdoc == null) {
            return;
        }

        // 预编译正则表达式，提升性能
        Pattern widthPattern = Pattern.compile("(?i)\\bwidth\\s*:\\s*(\\d+(?:\\.\\d*)?)\\s*px");
        Pattern bgColorPattern = Pattern.compile("(?i)\\bbackground-color\\s*:\\s*([^;]+)");
        Pattern textAlignPattern = Pattern.compile("(?i)\\btext-align\\s*:\\s*([^;]+)");
        // 查找文档中所有 <table> 元素
        Elements tables = textdoc.select("table");
        for (Element table : tables) {
            // 遍历表中的所有单元格（<td> 和 <th>）
            Elements cells = table.select("td, th");
            for (Element cell : cells) {
                String originalStyle = cell.attr("style").trim();
                // 1. 处理 width: xxx.px → 提取并转为 colwidth 属性
                if (!originalStyle.isEmpty()) {
                    Matcher widthMatcher = widthPattern.matcher(originalStyle);
                    if (widthMatcher.find()) {
                        try {
                            float widthPx = Float.parseFloat(widthMatcher.group(1));
                            int colwidth = Math.round(widthPx); // 四舍五入
                            cell.attr("colwidth", String.valueOf(colwidth));
                        } catch (NumberFormatException ignored) {
                            // 忽略非法数值，保留原样
                        }
                    }
                }

                // 2. 处理 background-color → 提取并转为 hex，设为 data-background-color
                if (!originalStyle.isEmpty()) {
                    Matcher bgMatcher = bgColorPattern.matcher(originalStyle);
                    if (bgMatcher.find()) {
                        String colorValue = bgMatcher.group(1).trim();
                        String hexColor = Farm2HtmlUtils.normalizeToHex(colorValue);
                        if (hexColor != null) {
                            cell.attr("data-background-color", hexColor);
                        }
                    }
                }

                // 3. 处理 text-align → 提取其值 → 设置 data-text-align
                if (!originalStyle.isEmpty()) {
                    Matcher textAlignMatcher = textAlignPattern.matcher(originalStyle);
                    if (textAlignMatcher.find()) {
                        String textAlignValue = textAlignMatcher.group(1).trim().toLowerCase();
                        cell.attr("data-text-align", textAlignValue);
                    }
                }
            }
        }
    }


    /**
     * 清理不支持的属性和样式
     * 1.下划线
     * 2.字体大小
     *
     * @param textdoc
     */
    private void clearUnsupportedTags(Document textdoc) {
        //删除字体
        // 遍历所有有 style 属性的元素
        for (Element el : textdoc.select("[style]")) {
            String style = el.attr("style");
            // 移除 font-size  相关样式
            style = style.replaceAll("(?i)font-size\\s*:\\s*[^;]+;?", ""); // 忽略大小写
            style = style.replaceAll("(?i)text-align\\s*:\\s*center\\s*;?", ""); // 删除排列方向
            style = style.replaceAll("(?i)text-decoration\\s*:\\s*[^;]+;?", "");//删除下划线
            // 清理多余分号和空格
            style = style.replaceAll("\\s*;\\s*", ";").replaceAll("^;|;$", "").trim();

            if (style.isEmpty()) {
                el.removeAttr("style");
            } else {
                el.attr("style", style);
            }
        }
        //删除下划线
        for (Element u : textdoc.getElementsByTag("u")) {
            u.unwrap(); // 变成纯文本，去掉下划线
        }
        // >>> 新增：移除 align="center" 属性 <<<
        textdoc.select("*").removeAttr("align");

    }

    /**
     * 构造文档内附件
     *
     * @param rfileId
     * @return
     */
    private String getInnerFileDom(String rfileId, String fileTitle) {
        return "<p></p>" +
                "<div class=\"skc-file\" style=\"text-align: center;\" fileid=\"" + rfileId + "\"> " +
                "<img src=\"/icon/file.png\">" +
                "<div style=\"text-align: center;\">" + fileTitle + "</div>" +
                "</div><p></p>";
    }


    private String getHtmlbyTagId(Document knowJsoup, String id) {
        Element elm = knowJsoup.getElementById(id);
        if (elm == null) {
            return null;
        } else {
            return elm.html();
        }
    }

}
