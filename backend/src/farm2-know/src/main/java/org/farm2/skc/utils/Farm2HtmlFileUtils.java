package org.farm2.skc.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.service.impl.ResourceFileServiceImpl;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.enums.KnowFileTypeEnum;
import org.farm2.skc.utils.domain.FarmHtmlFileInfo;
import org.farm2.skc.utils.domain.FarmUpdateHtmlFileInfo;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.tools.web.Farm2HtmlUtilsHandleInter;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.impl.WdapExtendFileServiceImpl;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 处理html富文本中的附件相关
 */
@Slf4j
public class Farm2HtmlFileUtils {
    /**
     * 解析富文本中的附件
     *
     * @param doc 富文本内容（业务中必须存储改内容，因为有替换富文本标签的路径）
     * @return
     */
    public static FarmHtmlFileInfo getFilesByHtml(Document doc) {
        List<SkcKnowFile> sfiles = new ArrayList<>();
        {
            Farm2HtmlUtils.getAttrs(doc, "img", "src", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String url) {
                    String id = FarmStringUtils.getFileIdByUrl(url);
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new SkcKnowFile(id, KnowFileTypeEnum.KNOW_IMG));
                        node.attr("src", SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/download/" + id);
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
                        sfiles.add(new SkcKnowFile(id, KnowFileTypeEnum.KNOW_MEDIA));
                        node.attr("src", SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/media/" + id);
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
                        sfiles.add(new SkcKnowFile(id, KnowFileTypeEnum.KNOW_MEDIA));
                        node.attr("src", SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/download/" + id);
                    }
                }
            });
        }
        {
            Farm2HtmlUtils.getAttrs(doc, "div", "fileid", new Farm2HtmlUtilsHandleInter() {
                @Override
                public void handle(Element node, String id) {
                    if (StringUtils.isNotBlank(id)) {
                        sfiles.add(new SkcKnowFile(id, KnowFileTypeEnum.KNOW_FILE));
                    }
                }
            });
        }
        FarmHtmlFileInfo fileInfo = new FarmHtmlFileInfo();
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

    public static FarmUpdateHtmlFileInfo updateFilesByHtml(Document newHtml, Document oldHtml) {
        FarmHtmlFileInfo newFiles = getFilesByHtml(newHtml);
        FarmHtmlFileInfo oldFiles = getFilesByHtml(oldHtml);
        // 安全获取文件列表
        List<SkcKnowFile> newFileList = safeGetFiles(newFiles);
        List<SkcKnowFile> oldFileList = safeGetFiles(oldFiles);
        // 提取 fileId 集合
        Set<String> newFileIds = newFileList.stream()
                .map(SkcKnowFile::getFileid)
                .collect(Collectors.toSet());
        Set<String> oldFileIds = oldFileList.stream()
                .map(SkcKnowFile::getFileid)
                .collect(Collectors.toSet());
        // 计算差异
        List<SkcKnowFile> delFiles = oldFileList.stream()
                .filter(file -> !newFileIds.contains(file.getFileid()))
                .toList();
        List<SkcKnowFile> addFiles = newFileList.stream()
                .filter(file -> !oldFileIds.contains(file.getFileid()))
                .toList();
        // 构造返回对象
        FarmUpdateHtmlFileInfo result = new FarmUpdateHtmlFileInfo();
        result.setHtml(newFiles.getHtml());
        result.setDelfiles(delFiles);
        result.setAddfiles(addFiles);
        return result;
    }

    // 辅助方法：安全获取文件列表，避免空指针
    private static List<SkcKnowFile> safeGetFiles(FarmHtmlFileInfo info) {
        return info != null && info.getFiles() != null ? info.getFiles() : List.of();
    }

    /**
     * 将不规范的图片地址转为合规地址（比如从预览文件中提取图片地址）
     * 解决用户从页面拷贝图片时，图片地址是预览图地址导致的问题
     *
     * @param doc HTML文档
     */
    public static void convertSysImgUrl(Document doc) {
        // 预览图地址格式: http://192.168.31.43:8080/farm2/api/exfiles/download/thumbnail2/019dcdc822497cbc9a3bb6c6594284ed
        // 正常图片地址格式: http://192.168.31.43:8080/farm2/api/files/download/019dcdc7cd9377168f9f0c324f1150d2
        // 正则表达式匹配预览图URL
        String thumbnailPattern = ".*/api/exfiles/download/thumbnail\\d+/([a-zA-Z0-9]+)$";
        Farm2HtmlUtils.getAttrs(doc, "img", "src", new Farm2HtmlUtilsHandleInter() {
            @Override
            public void handle(Element node, String url) {
                if (StringUtils.isBlank(url)) {
                    return;
                }
                // 检查是否是预览图地址
                Pattern pattern = Pattern.compile(thumbnailPattern);
                Matcher matcher = pattern.matcher(url);
                if (matcher.find()) {
                    String extendFileId = matcher.group(1);
                    try {
                        // 获取扩展文件服务
                        WdapExtendFileServiceInter extendFileService = (WdapExtendFileServiceInter) Farm2BeanFactory.getBean(WdapExtendFileServiceImpl.class);
                        ResourceFileServiceInter resourceFileService = (ResourceFileServiceInter) Farm2BeanFactory.getBean(ResourceFileServiceImpl.class);
                        // 通过预览图ID查询扩展文件，获取原文件ID
                        WdapExtendFile extendFile = extendFileService.getWdapExtendFileByResourceFileId(extendFileId, "THUMBNAIL_FILE");
                        if (extendFile == null) {
                            extendFile = extendFileService.getWdapExtendFileById(extendFileId);
                        }
                        if (extendFile != null && StringUtils.isNotBlank(extendFile.getFileid())) {
                            // 替换为正常的文件下载地址
                            String normalUrl = SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/download/" + extendFile.getFileid();
                            node.attr("src", normalUrl);
                        } else {
                            // 如果找不到扩展文件，尝试直接将extendFileId作为原文件ID
                            // 某些情况下预览图ID可能就是原文件ID
                            ResourceFile rfile = resourceFileService.getResourceFileById(extendFileId, true);
                            if (rfile != null) {
                                String normalUrl = SkcFileMarkUtils.FARM2_BASEPATH_FLAG + "api/files/download/" + extendFileId;
                                node.attr("src", normalUrl);
                            }
                        }
                    } catch (Exception e) {
                        // 记录错误但不中断处理，保持原有URL
                        log.error("转换预览图地址失败: {}, 错误: {}", url, e.getMessage(), e);
                    }
                }
            }
        });
    }
}
