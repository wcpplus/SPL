package org.farm2.skc.service.impl;

import org.farm2.aiflow.app.face.ChunkKnowFace;
import org.farm2.aiflow.app.face.FaceKnow;
import org.farm2.aiflow.app.face.FaceTag;
import org.farm2.aiflow.app.face.FaceType;
import org.farm2.skc.dao.SkcKnowTypeDao;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@link ChunkKnowFace} 的 know 模块实现：把 ai-flow 分块管道所需的知识域数据
 * 从 skc 领域类转换为 face 层 DTO。ai-flow 经此接口消费知识数据，不直接依赖本模块
 * （依赖方向：farm2-know → farm2-ai）。
 */
@Service
public class SkcChunkKnowFaceImpl implements ChunkKnowFace {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private SkcKnowTypeDao skcKnowTypeDao;

    // ---------- 知识本体 ----------

    @Override
    public FaceKnow getKnow(String knowId) {
        return toFace(skcKnowServiceImpl.getSkcKnowById(knowId));
    }

    @Override
    public String getKnowText(String knowId) {
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowId);
        return know == null ? null : skcKnowServiceImpl.getKnowText(know, true);
    }

    @Override
    public List<String> getKnowFileIds(String knowId) {
        return skcKnowServiceImpl.getKnowFiles(knowId, null);
    }

    // ---------- 重建索引分页 ----------

    @Override
    public DataResult searchKnows(DataQuery query) {
        return skcKnowServiceImpl.searchSkcKnow(query);
    }

    @Override
    public List<FaceKnow> listKnows(DataQuery query) {
        return skcKnowServiceImpl.getSkcKnows(query).stream().map(SkcChunkKnowFaceImpl::toFace)
                .collect(Collectors.toList());
    }

    // ---------- 分类 ----------

    @Override
    public List<FaceType> getKnowTypes(String knowId, boolean byCache) {
        return toFaceTypes(skcTypeServiceImpl.getKnowViewTypes(knowId, true, byCache));
    }

    @Override
    public List<FaceType> getAllTypesFullPath() {
        return toFaceTypes(skcTypeServiceImpl.getAllFullPath());
    }

    @Override
    public List<FaceType> getSubTypes(String typeid) {
        return skcTypeServiceImpl.getSubTypes(typeid).stream()
                .map(type -> new FaceType(type.getId(), type.getName()))
                .collect(Collectors.toList());
    }

    @Override
    public FaceType getType(String typeid) {
        return toFaceType(skcTypeServiceImpl.getWebTypeDto(typeid));
    }

    @Override
    public Set<String> getKnowIdsByTypeids(Set<String> typeids) {
        List<SkcKnowType> relations = skcKnowTypeDao.find(
                DBRuleList.getInstance().add(new WhereInRule("TYPEID", typeids)).toList());
        return relations.stream().map(SkcKnowType::getKnowid).collect(Collectors.toSet());
    }

    // ---------- 标签 ----------

    @Override
    public List<FaceTag> getKnowTags(String knowId) {
        return toFaceTags(skcKnowServiceImpl.getKnowTagDtos(knowId, true));
    }

    @Override
    public List<FaceTag> getTypeTags(String typeid) {
        return toFaceTags(skcTypeServiceImpl.getTypeTags(typeid));
    }

    @Override
    public Set<String> getTagTypeids(String tagId) {
        return skcTagServiceImpl.getTagTypeids(tagId, true);
    }

    @Override
    public FaceTag getTagByKey(String tagKey) {
        return toFaceTag(skcTagServiceImpl.getTagByKey(tagKey, true));
    }

    @Override
    public FaceTag getTagById(String tagId) {
        return toFaceTag(skcTagServiceImpl.getSkcTagById(tagId));
    }

    @Override
    public String resolveTagLevelTitle(String tagId) {
        FarmTagLevelEnum level = skcTagServiceImpl.resolveTagLevel(tagId, true);
        return level == null ? null : level.getTitle();
    }

    @Override
    public DataResult searchTags(DataQuery query) {
        return skcTagServiceImpl.searchSkcTag(query);
    }

    // ---------- 权限 ----------

    @Override
    public Set<String> getUserReadKnowIds(String userKey) {
        return skcPermissionServiceImpl.getUserReadKnowids(userKey, true);
    }

    @Override
    public Set<String> getUserReadTypeids(String userKey) {
        return skcPermissionServiceImpl.getUserReadTypeids(userKey, true);
    }

    // ---------- 转换器 ----------

    private static FaceKnow toFace(SkcKnow know) {
        if (know == null) {
            return null;
        }
        FaceKnow face = new FaceKnow();
        face.setId(know.getId());
        face.setTitle(know.getTitle());
        face.setEtime(know.getEtime());
        face.setState(know.getState());
        return face;
    }

    private static List<FaceType> toFaceTypes(List<WebTypeDto> types) {
        if (types == null) {
            return List.of();
        }
        List<FaceType> faceTypes = new ArrayList<>(types.size());
        for (WebTypeDto type : types) {
            faceTypes.add(toFaceType(type));
        }
        return faceTypes;
    }

    private static FaceType toFaceType(WebTypeDto type) {
        if (type == null) {
            return null;
        }
        FaceType faceType = new FaceType(type.getId(), type.getName());
        faceType.setAllPath(toFaceTypes(type.getAllPath()));
        return faceType;
    }

    private static List<FaceTag> toFaceTags(List<WebTagDto> tags) {
        if (tags == null) {
            return List.of();
        }
        List<FaceTag> faceTags = new ArrayList<>(tags.size());
        for (WebTagDto tag : tags) {
            FaceTag faceTag = new FaceTag();
            faceTag.setId(tag.getId());
            faceTag.setTagkey(tag.getTagkey());
            faceTag.setName(tag.getName());
            faceTags.add(faceTag);
        }
        return faceTags;
    }

    private static FaceTag toFaceTag(SkcTag tag) {
        if (tag == null) {
            return null;
        }
        FaceTag faceTag = new FaceTag();
        faceTag.setId(tag.getId());
        faceTag.setTagkey(tag.getTagkey());
        faceTag.setName(tag.getName());
        faceTag.setNote(tag.getNote());
        return faceTag;
    }
}
