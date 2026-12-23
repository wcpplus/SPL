package org.farm2.aiflow.app.face;

import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 知识域分块素材源（依赖倒置接口，由 farm2-know 实现并注入）。
 *
 * <p>ai-flow 的 RAG 分块管道需要知识/分类/标签/权限数据，但 ai-flow 作为基础模块不依赖
 * farm2-know；知识模块实现本接口，Spring 装配时注入。所有返回类型均为 face 层 DTO
 * （{@link FaceKnow}/{@link FaceType}/{@link FaceTag}）或 tools 层通用对象。</p>
 */
public interface ChunkKnowFace {

    // ---------- 知识本体 ----------

    /** 按 id 取知识（不存在返回 null） */
    FaceKnow getKnow(String knowId);

    /** 知识正文（含附件拼接文本），对应 SkcKnowServiceInter.getKnowText(know, true) */
    String getKnowText(String knowId);

    /** 知识的全部附件 id（不区分类型） */
    List<String> getKnowFileIds(String knowId);

    // ---------- 重建索引分页 ----------

    /** 分页查询知识（重建索引进度页数取自返回结果的 totalPage） */
    DataResult searchKnows(DataQuery query);

    /** 按分页条件取知识列表 */
    List<FaceKnow> listKnows(DataQuery query);

    // ---------- 分类 ----------

    /**
     * 知识的全部分类（含上级路径展开，loadPath=true）。
     *
     * @param byCache 是否走缓存；知识分类刚变更的场景（事件触发）应传 false 避免读到旧值
     */
    List<FaceType> getKnowTypes(String knowId, boolean byCache);

    /** 全部分类的全路径列表（分类全量重建分块用） */
    List<FaceType> getAllTypesFullPath();

    /** 子分类列表（TREECODE 前缀匹配，含自身） */
    List<FaceType> getSubTypes(String typeid);

    /** 单个分类（含上级路径），不存在返回 null */
    FaceType getType(String typeid);

    /** 反查这些分类下绑定的知识 id（绑定关系只存最具体分类，靠子分类集合覆盖下层知识） */
    Set<String> getKnowIdsByTypeids(Set<String> typeids);

    // ---------- 标签 ----------

    /** 知识的标签列表 */
    List<FaceTag> getKnowTags(String knowId);

    /** 分类的标签列表 */
    List<FaceTag> getTypeTags(String typeid);

    /** 标签挂接的分类 id 集合 */
    Set<String> getTagTypeids(String tagId);

    /** 按 tagkey 取标签（不存在返回 null） */
    FaceTag getTagByKey(String tagKey);

    /** 按 id 取标签（不存在返回 null） */
    FaceTag getTagById(String tagId);

    /** 标签分级标题（未分级返回 null） */
    String resolveTagLevelTitle(String tagId);

    /** 分页查询标签（标签全量重建分块用） */
    DataResult searchTags(DataQuery query);

    // ---------- 权限 ----------

    /** 用户可读的知识 id 集合（含授权继承） */
    Set<String> getUserReadKnowIds(String userKey);

    /** 用户可读的分类 id 集合（含授权继承） */
    Set<String> getUserReadTypeids(String userKey);
}
