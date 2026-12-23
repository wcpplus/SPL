package org.farm2.skc.service;

import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcTypeTreeNode;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 10:04:12
 */
public interface SkcTypeServiceInter {

    public SkcType insertSkcTypeEntity(SkcType skcType);

    public SkcType editSkcTypeEntity(SkcType skcType);

    public void delSkcType(String id);

    public SkcType getSkcTypeById(String id);

    public List<SkcType> getSkcTypes(DataQuery query);

    public DataResult searchSkcType(DataQuery query);

    public int getSkcTypeNum(DataQuery query);

    public int getNum(DataQuery query);

    /*[tree：树形结构使用]*/
    public void moveTreeNode(List<String> ids, String id);

    public void autoSort(List<String> ids);

    /**
     * 获得知识分类信息，用于在线预览和知识编辑
     *
     * @param knowid
     * @return
     */
    public List<WebTypeDto> getKnowViewTypes(String knowid, boolean loadPath, boolean byCache);

    /**
     * 批量获得知识的分类名称（Excel导出等批量场景用，一次IN查询替代逐行查询，避免N+1）
     *
     * @param knowids
     * @return knowid -> 分类名称列表（口径与getKnowViewTypes一致：按分类id去重）
     */
    public Map<String, List<String>> getKnowTypeNames(List<String> knowids);

    /**
     * 获得分类的s所有子分类
     *
     * @param typeid
     * @return
     */
    public List<SkcType> getSubTypes(String typeid);

    /**
     * 获得下级子分类
     *
     * @param parentId
     * @return
     */
    public List<SkcType> getTypeByParentId(String parentId, boolean isCache);

    /**
     * 刷新分类下的知识数量
     *
     * @param typeid
     */
    public void reLoadKnowNum(String typeid);

    /**
     * 获得分类所有知识数量（含子分类）
     *
     * @param typeid
     * @param typeidDic 从dic中匹配分类（用于权限过滤）
     * @return
     */
    public int getAllKnowNum(String typeid, Set<String> typeidDic);

    /**
     * 获得分类所有知识数量（含子分类）
     *
     * @param typeid
     * @return
     */
    public int getAllKnowNum(String typeid);

    /**
     * 加载当前分类下的知识id，仅包含当前分类，不包含子分类
     *
     * @param typeid
     * @return
     */
    public List<String> getTypeKnowIds(String typeid);

    /**
     * 获得分类下知识"实际使用"的标签（标签云）。
     * 与 {@link #getTypeTags(String)}（分类绑定的标签字典）不同：本方法聚合 SKC_KNOW_TAG 中
     * 该分类知识真实挂载的标签，含每个标签的知识数（WebTagDto.knowNum），按数量降序。
     * 口径与知识列表一致：仅当前分类直接知识、仅有效知识，不含子分类。
     *
     * @param typeid 分类id
     * @return 标签列表（knowNum 为该标签在本分类下的知识数）
     */
    public List<WebTagDto> getTypeKnowTags(String typeid);

    /**
     * 获得分类绑定的标签
     *
     * @param typeids
     * @return
     */
    public List<WebTagDto> getTypeTags(List<String> typeids);

    /**
     * 获得分类绑定的标签(会查询所有上级分类)
     *
     * @param typeid
     * @return
     */
    public List<WebTagDto> getTypeTags(String typeid);

    /**
     * 获得分类的标签数量
     *
     * @param typeid
     * @return
     */
    public int getTagsNum(String typeid);

    /**
     * 获得知识的分类ids
     *
     * @param knowid
     * @return
     */
    public List<String> getKnowTypeIds(String knowid);

    /**
     * 获得所有上级节点
     *
     * @param typeid
     * @return
     */
    public List<SkcType> getParents(String typeid);

    /**
     * 获得分类
     *
     * @param typeids
     * @return
     */
    public List<WebTypeDto> getKnowViewTypes(List<String> typeids, boolean loadPath);

    public List<WebTypeDto> getWebTypes(String typeids);

    /**
     * 根据分类名称和父ID查找分类（用于目录结构自动建分类）
     *
     * @param name     分类名称
     * @param parentId 父分类ID，null 表示根节点
     * @return 找到的 SkcType，未找到返回 null
     */
    public SkcType findSkcTypeByNameAndParent(String name, String parentId);

    /**
     * 一次查询types返回
     *
     * @param typeIds
     * @return
     */
    public List<SkcType> getTypes(List<String> typeIds);

    /**
     * 获得所有完整路径的分类（凡是父节点都不要，只要叶子节点）
     *
     * @return
     */
    public List<WebTypeDto> getAllFullPath();

    /**
     * 获得代理完整路径的 分类
     *
     * @param id
     * @return
     */
    public WebTypeDto getWebTypeDto(String id);

    /**
     * 排序指定节点
     * 1.指定节点id的排序位置在sort位置
     * 2.所有参与排序的节点在parentId父节点之下
     * 3.可以考虑取出所有parentId的下层节点，然后先按sort排序，然后把id节点插入第sort位置，然后重新设置所有节点排序
     *
     * @param id
     * @param parentId
     * @param sort
     */
    public void doSort(String id, String parentId, Integer sort);

    /**
     * 幂等批量创建分类树（供开放 API / 外部智能体一次性建立分类体系）。
     * <p>
     * 以 {@code baseParentId} 为根，递归创建 {@code nodes} 描述的整棵树：<b>同 parentId 下按 name 判重</b>，
     * 已存在的节点直接复用其 id（不更新已有节点的其他字段），不存在的节点调用
     * {@link #insertSkcTypeEntity(SkcType)} 创建（自动生成 treecode/sortcode、复制父级权限）。
     * <p>
     * 整棵树在一个事务内创建，任一节点失败整体回滚。
     *
     * @param baseParentId 树根挂载的父分类 id；根分类传 "NONE"
     * @param nodes        待创建的节点列表（每个节点可携带 children）
     * @return 创建/复用的所有节点（含其最终 id、parentid），父子均平铺返回，顺序为前序遍历
     */
    public List<SkcType> createTypeTree(String baseParentId, List<SkcTypeTreeNode> nodes);

    /**
     * 统计绑定到指定分类的知识关联行数（SKC_KNOW_TYPE），删除分类前用于告知影响面。
     */
    public int countKnowTypeRefs(String typeid);
}
