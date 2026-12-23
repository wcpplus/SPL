package org.farm2.files.utils;

import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ex.FarmFile;
import org.farm2.files.dto.ResourceFileDto;
import org.farm2.files.utils.domain.ResourceHtmlFileInfo;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.Farm2HtmlUtilsHandleInter;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class FarmResourceHtmlUtils {
    public static String FARM2_BASEPATH_FLAG = "[FARM2_BASEPATH_FLAG]";

    /**
     * 解析富文本中的附件
     *
     * @param doc 富文本内容（业务中必须存储改内容，因为有替换富文本标签的路径）
     * @return
     */
    public static ResourceHtmlFileInfo getFilesByHtml(Document doc) {
        List<FarmFile> sfiles = new ArrayList<>();
        {
            Farm2HtmlUtils.getAttrs(doc, "img", "src", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String url) {
                    String id = FarmStringUtils.getFileIdByUrl(url);
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new FarmFile(id, FarmFileTypeEnum.KNOW_IMG));
                        node.attr("src", FARM2_BASEPATH_FLAG + "api/files/download/" + id);
                    }
                }
            });
        }

        {
            Farm2HtmlUtils.getAttrs(doc, "video", "src", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String url) {
                    String id = FarmStringUtils.getFileIdByUrl(url);
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new FarmFile(id, FarmFileTypeEnum.KNOW_MEDIA));
                        node.attr("src", FARM2_BASEPATH_FLAG + "api/files/media/" + id);
                    }
                }
            });
        }
        {
            Farm2HtmlUtils.getAttrs(doc, "audio", "src", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String url) {
                    String id = FarmStringUtils.getFileIdByUrl(url);
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new FarmFile(id, FarmFileTypeEnum.KNOW_MEDIA));
                        node.attr("src", FARM2_BASEPATH_FLAG + "api/files/download/" + id);
                    }
                }
            });
        }
        {
            Farm2HtmlUtils.getAttrs(doc, "div", "fileid", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String id) {
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new FarmFile(id, FarmFileTypeEnum.KNOW_FILE));
                    }
                }
            });
        }
        ResourceHtmlFileInfo fileInfo = new ResourceHtmlFileInfo();
        Element body = doc.body();
        if (body != null) {
            fileInfo.setHtml(body.html());
        } else {
            fileInfo.setHtml(doc.html());
        }
        fileInfo.setFiles(sfiles);
        return fileInfo;
    }

    public static String getHtmlExName() {
        return ".html";
    }


    public static String clearHtmlByBody(String html) {
        Element body = Jsoup.parse(html).body();
        if (body != null) {
            return (body.html());
        } else {
            return (html);
        }
    }

    public static ResourceHtmlFileInfo updateFilesByHtml(Document newHtml, Document oldHtml) {
        ResourceHtmlFileInfo newFiles = getFilesByHtml(newHtml);
        ResourceHtmlFileInfo oldFiles = getFilesByHtml(oldHtml);
        // 安全获取文件列表
        List<FarmFile> newFileList = safeGetFiles(newFiles);
        List<FarmFile> oldFileList = safeGetFiles(oldFiles);
        // 提取 fileId 集合
        Set<String> newFileIds = newFileList.stream()
                .map(FarmFile::getFileid)
                .collect(Collectors.toSet());
        Set<String> oldFileIds = oldFileList.stream()
                .map(FarmFile::getFileid)
                .collect(Collectors.toSet());
        // 计算差异
        List<FarmFile> delFiles = oldFileList.stream()
                .filter(file -> !newFileIds.contains(file.getFileid()))
                .toList();
        List<FarmFile> addFiles = newFileList.stream()
                .filter(file -> !oldFileIds.contains(file.getFileid()))
                .toList();
        // 构造返回对象
        ResourceHtmlFileInfo result = new ResourceHtmlFileInfo();
        result.setHtml(newFiles.getHtml());
        result.setDelFiles(delFiles);
        result.setFiles(addFiles);
        return result;
    }

    // 辅助方法：安全获取文件列表，避免空指针
    private static List<FarmFile> safeGetFiles(ResourceHtmlFileInfo info) {
        return info != null && info.getFiles() != null ? info.getFiles() : List.of();
    }
}
