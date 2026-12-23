package org.farm2.aiflow.app.events;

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
import org.farm2.aiflow.service.FarmChunkFaceInter;
import org.farm2.aiflow.service.FarmChunkIndexInter;
import org.farm2.aiflow.service.FarmReChunkInter;
import org.farm2.base.event.EventInternalKeys;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.tools.files.Farm2FileUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.List;

@Slf4j
@Service
public class EventChunkHandle implements Farm2EventHandle {
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private FileDownloadUtils fileDownloadUtils;
    /**
     * 知识域素材源（依赖倒置：farm2-know 实现并注入，ai-flow 不直接依赖知识模块）
     */
    @Autowired
    private ChunkKnowFace chunkKnowFace;
    /**
     * 附件文本抽取（依赖倒置：farm2-wdap 实现并注入）
     */
    @Autowired
    private ChunkFileTextFace chunkFileTextFace;
    @Autowired
    private FarmChunkFaceInter farmChunkFaceImpl;
    @Autowired
    private FarmChunkIndexInter farmChunkIndexImpl;
    @Autowired
    private FarmReChunkInter farmReChunkFaceImpl;

    private void createKnowChunks(FaceKnow know) {
        // 取出知识的全部分类并展开上级分类：分块策略按分类选举时，知识挂在子分类也要能命中绑定父分类的策略；
        // 不走缓存（byCache=false），避免知识分类刚变更后读到旧值
        List<SkcAppType> types = SkcAppType.getSkcAppTypeWithPath(
                chunkKnowFace.getKnowTypes(know.getId(), false));
        farmChunkFaceImpl.genateChunk(chunkKnowFace.getKnowText(know.getId()),
                new SkcChunkApp(
                        F2EObjectT.KNOW,
                        know.getId(),
                        know.getTitle(),
                        know.getEtime(),
                        types)
        );
        List<String> files = chunkKnowFace.getKnowFileIds(know.getId());
        for (String fileId : files) {
            ResourceFile rFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
            if (rFile == null || Farm2FileUtils.isImg(rFile.getExname())) {
                continue;
            }
            File textFile = chunkFileTextFace.toTextFile(rFile);
            if (!textFile.exists() || rFile.getExname().equalsIgnoreCase("HTML")) {
                continue;
            }
            try {
                String text = Farm2FileUtils.readText(textFile);
                farmChunkFaceImpl.genateChunk(text,
                        new SkcChunkApp(
                                F2EObjectT.KNOW,
                                know.getId(),
                                rFile.getTitle() + "-" + know.getTitle(),
                                know.getEtime(),
                                types,
                                fileId,
                                rFile.getExname())
                );
            } catch (Exception e) {
                log.error(e.getMessage(), e);
            }
        }
    }

    @Override
    public void handle(F2Event event) {
        /**
         * 处理知识切片------------------------------------------------------
         */
        if (event.getObj().getType().equals(F2EObjectT.KNOW)) {
            if (event.getAction().getType().equals(F2EActionT.ADD)) {
                String knowId = event.getObj().getId();
                FaceKnow know = chunkKnowFace.getKnow(knowId);
                // 传入知识真实分类（含上级分类展开），否则按分类过滤的分块策略永远匹配不到，见 createKnowChunks
                List<SkcAppType> types = SkcAppType.getSkcAppTypeWithPath(
                        chunkKnowFace.getKnowTypes(knowId, false));
                farmChunkFaceImpl.genateChunk(chunkKnowFace.getKnowText(knowId),
                        new SkcChunkApp(
                                F2EObjectT.KNOW,
                                knowId,
                                know.getTitle(),
                                know.getEtime(),
                                types)
                );
            }
            if (event.getAction().getType().equals(F2EActionT.UPDATE)) {
                String knowId = event.getObj().getId();
                FaceKnow know = chunkKnowFace.getKnow(knowId);
                farmChunkFaceImpl.deleteChunkByAppId(knowId);
                createKnowChunks(know);
            }
            if (event.getAction().getType().equals(F2EActionT.DELETE)) {
                //处理删除知识
                String knowId = event.getObj().getId();
                farmChunkFaceImpl.deleteChunkByAppId(knowId);
            }
        }
        /**
         * 处理处理附件------------------------------------------------------
         */
        if (event.getAction().getType().equals(F2EActionT.EXTEND_FILE)) {
            try {
                String fileId = event.getObj().getId();
                ResourceFile rFile = resourceFileServiceImpl.getResourceFileById(fileId, true);
                if (Farm2FileUtils.isImg(rFile.getExname())) {
                    return;
                }
                String knowId = resourceFileServiceImpl.getBindAppId(rFile.getId(), Farm2RegisteTypeEnum.SKC_KNOW);
                if (knowId != null) {
                    FaceKnow know = chunkKnowFace.getKnow(knowId);
                    File textFile = chunkFileTextFace.toTextFile(rFile);
                    if (!textFile.exists() || rFile.getExname().equalsIgnoreCase("HTML")) {
                        return;
                    }
                    String text = Farm2FileUtils.readText(textFile);
                    // 附件分块同样需要知识分类（含上级展开），否则按分类过滤的策略对附件不生效
                    List<SkcAppType> types = SkcAppType.getSkcAppTypeWithPath(
                            chunkKnowFace.getKnowTypes(knowId, false));
                    farmChunkFaceImpl.genateChunk(text,
                            new SkcChunkApp(
                                    F2EObjectT.KNOW,
                                    knowId,
                                    rFile.getTitle() + "-" + know.getTitle(),
                                    know.getEtime(), types,
                                    fileId,
                                    rFile.getExname())
                    );
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
            }
        }
        /**
         * 处理分类-----------------------------------------------------------------------------------------------------------
         */
        if (event.getObj().getType().equals(F2EObjectT.TYPE)) {
            if (List.of(F2EActionT.UPDATE, F2EActionT.ADD).contains(event.getAction().getType())) {
                farmChunkFaceImpl.deleteChunkByAppId(event.getObj().getId());
                //创建切片
                FaceType type = chunkKnowFace.getType(event.getObj().getId());
                AppChunkDto appchunkDto = farmReChunkFaceImpl.getAppChunkByType(type);
                farmChunkFaceImpl.genateChunk(appchunkDto.getText(), appchunkDto.getApp());
            }
            if (event.getAction().getType().equals(F2EActionT.DELETE)) {
                //删除切片
                farmChunkFaceImpl.deleteChunkByAppId(event.getObj().getId());
            }
        }
        /**
         * 处理标签-----------------------------------------------------------------------------------------------------------
         */
        if (event.getObj().getType().equals(F2EObjectT.TAG)) {
            if (List.of(F2EActionT.UPDATE, F2EActionT.ADD).contains(event.getAction().getType())) {
                //标签分块以 tagkey 为 appid 存储（见 FarmReChunkFaceImpl#getAppChunkByTag），删除旧分块必须按 tagkey，不能按事件里的标签id
                FaceTag chunkTag = chunkKnowFace.getTagById(event.getObj().getId());
                farmChunkFaceImpl.deleteChunkByAppId(chunkTag.getTagkey());
                AppChunkDto appchunkDto = farmReChunkFaceImpl.getAppChunkByTag(event.getObj().getId());
                farmChunkFaceImpl.genateChunk(appchunkDto.getText(), appchunkDto.getApp());
            }
            if (event.getAction().getType().equals(F2EActionT.DELETE)) {
                //标签行已删无法反查tagkey，删除事件以 internal 技术属性携带tagkey
                //（见 SkcTagServiceImpl#delSkcTag 与 EventInternalKeys.TAGKEY）
                String tagAppid = event.getInternal(EventInternalKeys.TAGKEY);
                if (StringUtils.isBlank(tagAppid)) {
                    tagAppid = event.getObj().getId();
                }
                farmChunkFaceImpl.deleteChunkByAppId(tagAppid);
            }
        }
        //（原“处理练习题”分块逻辑：考试模块已移除，WTS_ROOM_PRACTICE 事件不再产生）
    }
}
