package org.farm2.service.impl;

import org.farm2.search.lucene.result.DocumentResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.*;

/**
 * 处理知识浏览时html中dom数据
 */
@Component
@Slf4j
public class WebKnowDomService {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcKnowFileServiceInter skcKnowFileServiceImpl;

    /**
     * 加载知识内附件的图标
     *
     *
     * <div class="skc-file" style="text-align: center;" fileid="4f7124e62510496885469259140fa63c">
     *    <img src="/icon/file.png">
     *    <div style="text-align: center;">
     *     光海（陕西）实业有限公司_19946.00(1).pdf
     *    </div>
     *   </div>
     *
     * @param text
     * @return
     */
    public String getOnlyInnerFile(String text) {
        Document htmldoc = Jsoup.parse(text);
        String fileId = "";
        Elements fileDoms = htmldoc.getElementsByClass("skc-file");
        if (fileDoms.size() == 1) {
            fileId = fileDoms.get(0).attr("fileid");
            fileDoms.get(0).remove();
        }

        Elements elements = htmldoc.getElementsByTag("body");
        if (elements.size() > 0) {
            String html = elements.get(0).html();
            String otherText = Farm2HtmlUtils.getTextByHtml(html).trim();

            // 判断是否存在 img、video 或 audio 标签
            boolean hasImg = htmldoc.getElementsByTag("img").size() > 0;
            boolean hasVideo = htmldoc.getElementsByTag("video").size() > 0;
            boolean hasAudio = htmldoc.getElementsByTag("audio").size() > 0;

            if ((StringUtils.isBlank(otherText) && StringUtils.isNotBlank(fileId))
                    && !(hasImg || hasVideo || hasAudio)) {  // 如果没有媒体文件才返回 fileId
                WdapExtendFile exFile = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(fileId, "IMGS_FILE", "TEXT_FILE", "HTML_FILE", "THUMBNAIL_FILE", "VIDEO_MP4_FILE");
                if (exFile != null) {
                    return fileId;
                }
            }
        }
        return null;
    }


    /**
     * 加载知识的预览图
     *
     * @param result
     * @return
     */
    public DocumentResult loadViewImg(DocumentResult result) {
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row = loadViewImg(row);
            }
        });
        return result;
    }

    public Map<String, Object> loadViewImg(Map<String, Object> row) {
        String knowid = (String) row.get(DocumentTitleEnum.knowId.name());
        String model = (String) row.get(DocumentTitleEnum.model.name());
        if (model != null && model.equals(IndexModelEnum.KNOW_DOC.name())) {
            if (knowid != null) {
                // 获取知识内容中的图片
                List<String> imgids = skcKnowServiceImpl.getImgView(knowid);
                Set<String> imgIdSet = new LinkedHashSet<>(imgids);

                // 查找附件中已经转换为图片册的文档（PDF/PPT/PPTX/DOC/DOCX），将首图放到fileIcons
                Set<String> fileIconIdSet = new LinkedHashSet<>();
                org.farm2.tools.db.DataQuery query = org.farm2.tools.db.DataQuery.getInstance();
                query.addRules(DBRuleList.getInstance()
                        .add(new DBRule("KNOWID", knowid, "="))
                        .add(new DBRule("TYPE", "2", "=")) // 2 表示附件
                        .toList());
                List<SkcKnowFile> allFiles = skcKnowFileServiceImpl.getSkcKnowFiles(query);

                for (SkcKnowFile knowFile : allFiles) {
                    // 单条附件异常不能拖垮整次搜索结果（图片册目录缺失、权限不足等历史曾出现 NPE 拖垮 search 接口）
                    try {
                        String fileId = knowFile.getFileid();
                        // 检查该附件是否已经生成图片册扩展
                        WdapExtendFile imgsExt = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(fileId, "IMGS_FILE");
                        if (imgsExt != null && "1".equals(imgsExt.getState())) {
                            ResourceFile resourceFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
                            if (resourceFile != null) {
                                // 获取图片册的第一页图片
                                ImgsFileMode imgsFileMode = new ImgsFileMode();
                                File firstPage = imgsFileMode.getFile(resourceFile, resourceFileServiceImpl);
                                if (firstPage != null && firstPage.exists()) {
                                    // 附件文件预览放到fileIcons，需要传入扩展文件ID（URL: /api/exfiles/download/imgs1/0/{extendFileId}）
                                    fileIconIdSet.add(imgsExt.getId());
                                }
                            }
                        }
                    } catch (Exception ex) {
                        // knowFile 理论上不会为 null（DAO 不返回 null 元素），此处兜底避免日志语句二次 NPE
                        // 逃出循环保护、再次拖垮整条搜索结果。
                        log.error("loadViewImg 处理附件失败, fileId={}",
                                knowFile == null ? null : knowFile.getFileid(), ex);
                    }
                }

                // 内容图片放入imgs
                List<String> finalImgs = new ArrayList<>(imgIdSet);
                if (!finalImgs.isEmpty()) {
                    if (finalImgs.size() > 5) {
                        row.put(DocumentTitleEnum.imgs.name(), String.join(",", finalImgs.subList(0, 5)));
                    } else {
                        row.put(DocumentTitleEnum.imgs.name(), String.join(",", finalImgs));
                    }
                }
                // 附件文件预览放入fileIcons
                List<String> finalFileIcons = new ArrayList<>(fileIconIdSet);
                if (!finalFileIcons.isEmpty()) {
                    if (finalFileIcons.size() > 5) {
                        row.put(DocumentTitleEnum.fileIcons.name(), String.join(",", finalFileIcons.subList(0, 5)));
                    } else {
                        row.put(DocumentTitleEnum.fileIcons.name(), String.join(",", finalFileIcons));
                    }
                }
            }
        }
        return row;
    }
}
