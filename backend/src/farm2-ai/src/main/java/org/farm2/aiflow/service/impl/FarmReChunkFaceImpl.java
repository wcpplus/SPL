package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.face.ChunkFileTextFace;
import org.farm2.aiflow.app.face.ChunkKnowFace;
import org.farm2.aiflow.app.face.FaceKnow;
import org.farm2.aiflow.app.face.FaceTag;
import org.farm2.aiflow.app.face.FaceType;
import org.farm2.aiflow.app.model.SkcAppType;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.dto.AppChunkDto;
import org.farm2.aiflow.service.*;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 分块重建服务。知识域数据经 {@link ChunkKnowFace}（farm2-know 实现）、附件文本经
 * {@link ChunkFileTextFace}（farm2-wdap 实现）依赖倒置获取，本模块不直接依赖知识/转换模块。
 */
@Service
@Slf4j
public class FarmReChunkFaceImpl implements FarmReChunkInter {
    @Autowired
    private ChunkKnowFace chunkKnowFace;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private ChunkFileTextFace chunkFileTextFace;
    @Autowired
    private FarmChunkFaceInter farmChunkFaceImpl;

    @Override
    public void reChunkByKnowAll(FarmProcessKey reRagChunk) {
        FarmProcessUtils.setProcess(reRagChunk, 1, "开始重建RAG切片");
        DataQuery query = DataQuery.getInstance();
        query.addRule(new WhereInRule("A.STATE", Set.of("1", "3")));
        query.addSort(new DBSort("A.ID", DBSort.SORT_TYPE.ASC));
        DataResult result = chunkKnowFace.searchKnows(query);
        int error = 0;
        int allnum = 0;
        for (int n = 1; n <= result.getTotalPage(); n++) {
            query.setPage(n);
            List<FaceKnow> knows = chunkKnowFace.listKnows(query);
            FarmProcessUtils.setProcess(reRagChunk, n * 100 / result.getTotalPage(), "开始重建RAG切片:其中失败" + error);
            for (FaceKnow know : knows) {
                try {
                    generateKnowChunks(know);
                    allnum++;
                } catch (Exception e) {
                    log.error(e.getMessage(), e);
                    error++;
                }
            }
        }
        FarmProcessUtils.setProcessEnd(reRagChunk, "已添加数据到切片处理流程，共添加 " + allnum + " 条");
    }

    @Override
    public void reChunkByKnowTypes(FarmProcessKey processKey, String typeid) {
        //含全部子分类（TREECODE前缀匹配，含自身），与分块策略"父分类命中子分类"的选举语义一致
        List<FaceType> types = chunkKnowFace.getSubTypes(typeid);
        if (types.isEmpty()) {
            FarmProcessUtils.setProcessEnd(processKey, "分类不存在或已停用:" + typeid);
            return;
        }
        Set<String> typeids = types.stream().map(FaceType::getId).collect(Collectors.toSet());
        //反查这些分类下绑定的知识（绑定关系只存最具体的分类，靠子分类集合覆盖下层知识）
        Set<String> knowids = chunkKnowFace.getKnowIdsByTypeids(typeids);
        if (knowids.isEmpty()) {
            FarmProcessUtils.setProcessEnd(processKey, "该分类（含子分类）下无知识");
            return;
        }
        int error = 0;
        int num = 0;
        int all = knowids.size();
        for (String knowid : knowids) {
            num++;
            FarmProcessUtils.setProcess(processKey, num * 100 / all, "已处理 " + num + "/" + all + " 条(其中失败" + error + ")");
            try {
                FaceKnow know = chunkKnowFace.getKnow(knowid);
                if (know == null || !Set.of("1", "3").contains(know.getState())) {
                    continue;
                }
                //按分类重建采用"先清后切"语义：不再命中策略的知识，旧分块一并清除，保证重建结果可预期
                farmChunkFaceImpl.deleteChunkByAppId(knowid);
                generateKnowChunks(know);
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                error++;
            }
        }
        FarmProcessUtils.setProcessEnd(processKey, "已添加数据到切片处理流程，共添加 " + (num - error) + " 条");
    }

    /**
     * 生成单条知识的切片任务（正文+全部可文本化附件）
     * loadPath=true：分类信息展开全部上级，与实时事件路径(EventChunkHandle)的策略选举行为保持一致
     */
    private void generateKnowChunks(FaceKnow know) throws IOException {
        List<FaceType> types = chunkKnowFace.getKnowTypes(know.getId(), true);

        String text = chunkKnowFace.getKnowText(know.getId());
        farmChunkFaceImpl.genateChunk(text, new SkcChunkApp(
                F2EObjectT.KNOW,
                know.getId(),
                know.getTitle(),
                know.getEtime(), SkcAppType.getSkcAppTypeWithPath(types)));
        List<String> files = chunkKnowFace.getKnowFileIds(know.getId());
        for (String fileid : files) {
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileid, true);
            if (Farm2FileUtils.isImg(rfile.getExname())) {
                //图片不做附件索引
                continue;
            }
            File textFile = chunkFileTextFace.toTextFile(rfile);
            //html已经通过知识传入了，不需要在单独处理附件
            if (!textFile.exists() || rfile.getExname().equalsIgnoreCase("HTML")) {
                continue;
            }
            farmChunkFaceImpl.genateChunk(Farm2FileUtils.readText(textFile), new SkcChunkApp(
                    F2EObjectT.KNOW,
                    know.getId(),
                    rfile.getTitle() + "-" + know.getTitle(),
                    know.getEtime(),
                    SkcAppType.getSkcAppTypeWithPath(types),
                    fileid, rfile.getExname()));
        }
    }

    @Override
    public void reChunkByKnowTypeAll(FarmProcessKey processKey) {
        List<FaceType> types = chunkKnowFace.getAllTypesFullPath();
        int num = 0;
        for (FaceType type : types) {
            FarmProcessUtils.setProcess(processKey, num * 100 / types.size(), "已处理 " + (num++) + " 条");
            AppChunkDto chunkDto = getAppChunkByType(type);
            farmChunkFaceImpl.genateChunk(chunkDto.getText(), chunkDto.getApp());
        }
        FarmProcessUtils.setProcessEnd(processKey, "已添加知识分类到切片处理流程，共添加 " + types.size() + " 条");
    }

    @Override
    public AppChunkDto getAppChunkByType(FaceType type) {
        String fullTitle = type.getAllPath().stream().map(FaceType::getName).collect(Collectors.joining("/"));
        AppChunkDto appChunkDto = new AppChunkDto();
        appChunkDto.setText(fullTitle);
        appChunkDto.setApp(new SkcChunkApp(
                F2EObjectT.TYPE,
                type.getId(),
                fullTitle,
                FarmTimeTool.getTimeDate14(),
                List.of()
        ));
        return appChunkDto;
    }


    @Override
    public void reChunkByTagAll(FarmProcessKey processKey) {
        DataQuery query = new DataQuery();
        query.setPageSize(100);
        final int[] indexAllNum = {0};
        int page = 1;
        while (true) {
            query.setPage(page);
            page++;
            DataResult result = chunkKnowFace.searchTags(query);
            if (result.getData().size() <= 0) {
                break;
            } else {
                final Integer[] n = {0};
                result.runDataHandle(new ResultDataHandle() {
                    @Override
                    public void handle(Map<String, Object> row) {
                        //缓存处理进度
                        FarmProcessUtils.setProcess(processKey, result.getPage() * 100 / result.getTotalPage() - 1, result.getPage() + "/" + result.getTotalPage() + "(当前处理:" + (++n[0]) + "/" + result.getData().size() + ")");
                        indexAllNum[0]++;
                        AppChunkDto appChunk = getAppChunkByTag((String) row.get("ID"));
                        farmChunkFaceImpl.genateChunk(appChunk.getText(), appChunk.getApp());
                    }
                });
            }
        }
        FarmProcessUtils.setProcessEnd(processKey, "已添加标签到切片处理流程，共添加 " + indexAllNum[0] + " 条");
    }

    @Override
    public AppChunkDto getAppChunkByTag(String tagId) {
        FaceTag tag = chunkKnowFace.getTagById(tagId);
        AppChunkDto appChunkDto = new AppChunkDto();
        //名称与索引词（同义词，逗号分隔）之间补逗号，避免粘连影响分词与向量语义（如"物流"+"快递,运输"→"物流,快递,运输"）
        appChunkDto.setText(tag.getName() + (StringUtils.isNotBlank(tag.getNote()) ? "," + tag.getNote() : ""));
        appChunkDto.setApp(new SkcChunkApp(
                F2EObjectT.TAG,
                tag.getTagkey(),
                tag.getName(),
                FarmTimeTool.getTimeDate14(),
                List.of()
        ));
        return appChunkDto;
    }

}
