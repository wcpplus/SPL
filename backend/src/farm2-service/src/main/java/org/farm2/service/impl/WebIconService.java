package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.utils.FileModelUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * 处理前台图标icon
 */
@Component
@Slf4j
public class WebIconService {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;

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
    public String loadFileViewIcon(String text) {
        Document htmldoc = Jsoup.parse(text);
        Elements fileViews = htmldoc.getElementsByClass("skc-file");
        String[] iconExname = {"PDF", "DOC", "DOCX", "MP4", "ZIP", "RAR", "PPT", "PPTX", "XLS", "XLSX", "TXT", "JPG", "PNG", "GIF", "JPEG"};
        String[] imgExname = {"JPG", "PNG", "GIF", "JPEG"};
        for (Element fileView : fileViews) {
            String fileid = fileView.attr("fileid");
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileid, true);
            String exName = rfile.getExname();
            Elements imgs = fileView.getElementsByTag("img");
            for (Element img : imgs) {
                boolean isHasContentImg = false;
                if (Arrays.stream(imgExname).toList().contains(exName.toUpperCase())) {
                    //加载图片的缩略图
                    WdapExtendFile exFile = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(fileid, "THUMBNAIL_FILE");
                    if (exFile != null) {
                        isHasContentImg = true;
                        img.before("<img class='content_icon' src='[FARM2_BASEPATH_FLAG]api/exfiles/download/thumbnail0/" + exFile.getId() + "'>");
                    }
                } else {
                    //加载可预览附件的缩略图
                    WdapExtendFile exFile = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(fileid, "IMGS_FILE");
                    if (exFile != null) {
                        ImgsFileMode filemodel = (ImgsFileMode) FileModelUtils.getModel(exFile.getFilemodel());
                        List<File> files = filemodel.getFiles(rfile, resourceFileServiceImpl, "0");
                        if (files != null && files.size() > 0) {
                            isHasContentImg = true;
                            img.before("<img class='content_icon' src='[FARM2_BASEPATH_FLAG]api/exfiles/download/imgs1/0/" + exFile.getId() + "'>");
                        }
                    }
                }
                if (Arrays.stream(iconExname).toList().contains(exName.toUpperCase())) {
                    //加载类型图标
                    img.attr("src", "/fileicon/" + exName.toUpperCase() + ".png");
                    if(isHasContentImg){
                        img.addClass("min_icon");
                    }
                }
            }
        }
        return htmldoc.html();
    }

    /**
     * 加载图片的缩略图（生成）
     *
     * @param html
     * @param isLazyload 是否延迟加载
     * @return
     */
    public String loadImgThumbnail(String html, boolean isLazyload) {
        Document htmldoc = Jsoup.parse(html);
        Elements imgs = htmldoc.getElementsByTag("img");
        for (Element img : imgs) {
            String src = img.attr("src");
            img.attr("data-src", src);
            String fileid = FarmStringUtils.getFileIdByUrl(src);
            if (fileid != null) {
                img.attr("data-fileid", fileid);
                WdapExtendFile exFile = wdapExtendFileServiceImpl.getWdapExtendFileByResourceFileId(fileid, "THUMBNAIL_FILE");
                if (isLazyload) {
                    img.attr("src", "/icon/imgSit.png");
                    if (exFile != null) {
                        //延迟加载   0:小图,1:中图,2:大图
                        img.attr("data-lazy", "[FARM2_BASEPATH_FLAG]api/exfiles/download/thumbnail2/" + exFile.getId());
                        img.attr("data-min-src", "[FARM2_BASEPATH_FLAG]api/exfiles/download/thumbnail0/" + exFile.getId());
                    } else {
                        img.attr("data-lazy", src);
                    }
                } else {
                    if (exFile != null) {
                        //直接加载   0:小图,1:中图,2:大图
                        img.attr("src", "[FARM2_BASEPATH_FLAG]api/exfiles/download/thumbnail2/" + exFile.getId());
                        img.attr("data-min-src", "[FARM2_BASEPATH_FLAG]api/exfiles/download/thumbnail0/" + exFile.getId());
                    }
                }
            }
        }
        return htmldoc.html();
    }
}
