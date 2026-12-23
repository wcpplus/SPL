package org.farm2.skc.service;

import org.farm2.base.process.FarmProcessKey;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.SkcTagCategoryDto;
import org.farm2.skc.dto.SkcTagDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 系统标签
 *
 * @author cbtg自动生成  2025-2-11 15:32:01
 */
public interface SkcTagServiceInter {

    public SkcTag insertSkcTagEntity(SkcTag skcTag);

    public SkcTag editSkcTagEntity(SkcTag skcTag);

    public void delSkcTag(String id);

    public SkcTag getSkcTagById(String id);

    public List<SkcTag> getSkcTags(DataQuery query);

    public DataResult searchSkcTag(DataQuery query);

    public int getSkcTagNum(DataQuery query);

    public int getNum(DataQuery query);

    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
     */
    public void autoSort(List<String> ids);

    /**
     * 查询标签
     *
     * @param key
     * @return
     */
    public List<SkcTag> getTags(String key);

    /**
     * 通过标签名称获得标签列表
     *
     * @return
     */
    public SkcTag getTagsByName(String name);

    /**
     * 将知识的自定义标签转为系统标签
     *
     * @param knowTagIds
     */
    public void toSystag(List<String> knowTagIds);

    /**
     * 批量替换标签
     *
     * @param knowTagIds
     * @param tagTitle
     */
    public void replaceTags(List<String> knowTagIds, String tagTitle);

    /**
     * 格式化全部标签，删除失效的系统标签,转换已经注册的自定义标签为系统标签
     *
     * @return 进度key
     */
    public FarmProcessKey reFormatAllKnow();

    /**
     * 获得所有标签字典
     */
    public Map<String, SkcTag> getTagDic();

    /**
     * 获取标签知识量
     *
     * @param tagTitle
     * @return
     */
    public int getTagKnowNumByTitle(String tagTitle);

    /**
     * 获取标签知识量
     *
     * @param tagTitle
     * @return
     */
    public int getTagKnowNumByKey(String tagTitle);

    /**
     * 获得标签被分类绑定的次数
     *
     * @param tagid
     * @return
     */
    public int getBindTypeNum(String tagid);

    /**
     * 通过标签名称或关键字获取标签
     *
     * @param keyOrName
     * @return
     */
    public SkcTag getTagByNameOrKey(String keyOrName);

    /**
     * 通过关键字查询标签
     *
     * @param tagKey
     * @return
     */
    public SkcTag getTagByKey(String tagKey, boolean isCache);

    public List<WebTagDto> getWebTags(String tagkeys);


    /**
     * 获得标签的分类集合
     *
     * @param tagKey
     * @param isByCache
     * @return
     */
    public Set<String> getTagTypeids(String tagKey, boolean isByCache);

    public List<SkcTag> getCategoryTags(String categoryid);

    /**
     * 获得标签和标签类别的组合
     *
     * @param tagkeys
     * @return （tagkey,tag<catgorys>）
     */
    public Map<String, WebTagDto> getTagAndCatgorys(Set<String> tagkeys);

    /**
     * 通过id获得标签组
     *
     * @param tagIds
     * @return
     */
    public List<WebTagDto> getWebTagsByIds(Set<String> tagIds);

    /**
     * 类别查询全部标签
     *
     * @param categoryIds
     * @return
     */
    public List<SkcTagDto> getTagByCategorys(List<String> categoryIds);

    /**
     * 批量获得标签的归属类别（供列表页展示"标签类别/标签分级"，避免逐行查询）
     *
     * @param tagIds 标签id集合
     * @return key=标签id, value=该标签归属的类别列表（无归属类别的标签不出现在结果中）
     */
    public Map<String, List<SkcTagCategoryDto>> getCategorysByTagIds(Set<String> tagIds);

    /**
     * 解析标签的标签分级类型。
     * <p>查询该标签归属的全部标签类别，取其中已定义分级(taglevel)的类别，
     * 按 领域&gt;实体&gt;场景&gt;管理 优先级取最高者。
     *
     * @param tagId    标签id
     * @param isByCache 是否走缓存
     * @return 分型枚举；若标签未归属任何已分级类别（未分级），返回 null
     */
    public FarmTagLevelEnum resolveTagLevel(String tagId, boolean isByCache);

    /**
     * 幂等批量创建标签（供开放 API / 外部智能体一次性建立标签体系）。
     * <p>
     * 按名称逐个判重：同名标签已存在则直接复用（不改名、不改 tagkey），不存在则创建
     * （tagkey 由名称拼音自动生成）。若指定了 {@code categoryId}，每个标签（无论新建还是复用）
     * 都会与该类别建立绑定（已绑定则幂等跳过）。
     *
     * @param names      标签名称列表（空白项被忽略）
     * @param categoryId 绑定的标签类别 id，可空
     * @return 新建或复用的标签列表，顺序与有效入参一致
     */
    public List<SkcTag> batchCreateTags(List<String> names, String categoryId);

    /**
     * 幂等查找或创建标签（开放 API 标签写入的统一入口）。
     * <p>判重规则：
     * <ul>
     *   <li>指定了类别（{@code categoryIds} 非空）：在这些类别中的<b>任一类别</b>下已存在同名标签即复用，
     *       并把尚不存在的类别绑定补上；所有类别下都没有同名标签才新建。</li>
     *   <li>未指定类别：按名称全局判重（{@link #getTagsByName(String)}），命中即复用，否则新建为无类别标签。</li>
     * </ul>
     * 新建标签的 tagkey 由名称拼音自动生成；改名不会改变已有标签的 tagkey。
     *
     * @param name        标签名称
     * @param categoryIds 绑定的类别 id 列表，可空
     * @return 已存在或新建的标签
     */
    public SkcTag findOrCreateTag(String name, java.util.List<String> categoryIds);

    /**
     * 统计使用了指定标签的知识关联行数（SKC_KNOW_TAG by tagkey），删除标签前用于告知影响面。
     */
    public int countKnowTagRefs(String tagKey);
}
