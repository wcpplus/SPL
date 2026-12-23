package org.farm2.service.event.utils;


import org.farm2.base.domain.FarmUserContext;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.lucene.doc.KnowIndexDocument;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.web.IndexTagsDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class KnowIndexDocumentBuilder {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;

    public KnowIndexDocument getKnowDoc(String knowId) {
        SkcKnow skcKnow = skcKnowServiceImpl.getSkcKnowById(knowId);
        String text = skcKnowServiceImpl.getKnowText(skcKnow, true);
        FarmUserContext user = farmUserService.getUserByLoginName(skcKnow.getCuserkey(), true);
        IndexTagsDto tags = skcKnowServiceImpl.getKnowIndexTags(skcKnow, false);
        text = Farm2HtmlUtils.getTextByHtml(text);
        KnowIndexDocument doc = new KnowIndexDocument(knowId, IndexModelEnum.KNOW_DOC, knowId, Farm2HtmlUtils.getTextByHtml(skcKnow.getTitle()), text);
        doc.setUser(user);
        doc.setTag(tags.getKeys(), tags.getTitles());
        doc.setTime(skcKnow.getEtime());
        doc.setTypes(skcTypeServiceImpl.getKnowViewTypes(knowId, true, false));
        return doc;
    }

    public KnowIndexDocument getFileDoc(String knowId, String fileId) throws IOException {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId);
        IndexTagsDto tags = skcKnowServiceImpl.getKnowIndexTags(know, false);
        ResourceFile rFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
        if (Farm2FileUtils.isImg(rFile.getExname())) {
            //图片不做附件索引
            return null;
        }
        File textFile = new TextFileMode().getFile(rFile, resourceFileServiceImpl);
        if (!textFile.exists()) {
            return null;
        }
        String text = Farm2FileUtils.readText(textFile);
        FarmUserContext user = farmUserService.getUserByLoginName(rFile.getCuserkey());
        if (textFile.exists() && knowId != null && !rFile.getExname().equals("html")) {
            KnowIndexDocument doc = new KnowIndexDocument(fileId, IndexModelEnum.FILE, knowId, rFile.getTitle(), text, fileId);
            doc.setUser(user);
            doc.setTime(rFile.getCtime());
            doc.setTag(tags.getKeys(), tags.getTitles());
            doc.setTypes(skcTypeServiceImpl.getKnowViewTypes(knowId, true, false));
            return doc;
        } else {
            return null;
        }
    }
}
