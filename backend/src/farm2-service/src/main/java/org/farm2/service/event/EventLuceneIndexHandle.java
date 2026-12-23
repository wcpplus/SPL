package org.farm2.service.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.service.event.utils.KnowIndexDocumentBuilder;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.lucene.doc.KnowIndexDocument;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.domain.WdapExtendFile;
import org.farm2.wdap.utils.FileModelUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 创建全文索引。写入统一走注入的 {@link IndexEngine}（主索引），不再 new Lucene 实现，
 * 以避免与常驻 IndexWriter 的锁冲突。
 */
@Slf4j
@Service
public class EventLuceneIndexHandle implements Farm2EventHandle {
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
    private KnowIndexDocumentBuilder knowIndexDocumentBuilder;
    @Autowired
    private SearchEngineManager searchEngineManager;

    private IndexEngine mainIndex() {
        return searchEngineManager.getIndexEngine(SearchEngineManager.INDEX_MAIN);
    }


    @Override
    public void handle(F2Event event) {
        if ((event.getAction().getType().equals(F2EActionT.UPDATE) ||
                event.getAction().getType().equals(F2EActionT.ADD)) &&
                event.getObj().getType().equals(F2EObjectT.TAG)) {
            // 标签的 Lucene 独立索引已在 2026-07 废弃（读取端全部下线），此处不再触发写入。
            // 详见 docs/adr/0010-retire-standalone-tag-lucene-index.md
        }
        if (event.getAction().getType().equals(F2EActionT.DELETE) && event.getObj().getType().equals(F2EObjectT.TAG)) {
            // 标签的 Lucene 独立索引已废弃，此处不再触发删除。
        }

        {//课程学习（学习模块已移除，不再维护课程索引）
        }

        if (event.getAction().getType().equals(F2EActionT.UPDATE) && event.getObj().getType().equals(F2EObjectT.KNOW)) {
            String knowId = event.getObj().getId();
            //删除旧版本知识（按主键 id）
            mainIndex().deleteIndex(List.of(knowId));
            SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId);
            //创建新知识索引
            indexKnow(knowId, know);
            //删除旧版本比新版本多附件索引
            List<String> files = skcKnowServiceImpl.getInvalidVersionFileIds(know);
            if (files != null && !files.isEmpty()) {
                mainIndex().deleteIndex(files);
            }
        }
        if (event.getAction().getType().equals(F2EActionT.DELETE) && event.getObj().getType().equals(F2EObjectT.KNOW)) {
            //处理删除知识（按 knowId 字段，删除知识正文及其全部附件）
            mainIndex().deleteIndex(List.of(event.getObj().getId()), DocumentTitleEnum.knowId.name());
        }
        if (event.getAction().getType().equals(F2EActionT.ADD) && event.getObj().getType().equals(F2EObjectT.KNOW)) {
            //处理创建知识
            String knowId = event.getObj().getId();
            SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId);
            if (know != null) {
                indexKnow(knowId, know);
            }
        }
        //处理附件索引
        if (event.getAction().getType().equals(F2EActionT.EXTEND_FILE)) {
            try {
                String fileId = event.getObj().getId();
                ResourceFile rFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
                if (Farm2FileUtils.isImg(rFile.getExname())) {
                    return;
                }
                String knowId = resourceFileServiceImpl.getBindAppId(rFile.getId(), Farm2RegisteTypeEnum.SKC_KNOW);
                if (knowId != null) {
                    mainIndex().deleteIndex(List.of(fileId));
                    List<IndexDocument> docs = new ArrayList<>();
                    KnowIndexDocument indexDocument = knowIndexDocumentBuilder.getFileDoc(knowId, fileId);
                    if (indexDocument != null) {
                        docs.add(indexDocument.build());
                    }
                    mainIndex().createIndex(docs);
                }
            } catch (IOException e) {
                log.error(e.getMessage(), e);
            }
        }
        //删除附件索引
        if (event.getAction().getType().equals(F2EActionT.CANCEL_FILE)) {
            mainIndex().deleteIndex(List.of(event.getObj().getId()));
        }
    }

    private void indexKnow(String knowId, SkcKnow know) {
        mainIndex().deleteIndex(List.of(knowId));
        List<IndexDocument> docs = new ArrayList<>();
        KnowIndexDocument doc = knowIndexDocumentBuilder.getKnowDoc(knowId);
        if (doc != null) {
            docs.add(doc.build());
        }
        mainIndex().createIndex(docs);
    }

}
