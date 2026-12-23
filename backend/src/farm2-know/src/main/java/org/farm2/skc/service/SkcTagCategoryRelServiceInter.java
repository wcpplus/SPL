package org.farm2.skc.service;

import org.farm2.skc.domain.SkcTagCategoryRel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 标签类别多对多
 *
 * @author cbtg自动生成  2025-9-4 19:18:19
 */
public interface SkcTagCategoryRelServiceInter {

    public SkcTagCategoryRel insertSkcTagCategoryRelEntity(SkcTagCategoryRel skcTagCategoryRel);

    public SkcTagCategoryRel editSkcTagCategoryRelEntity(SkcTagCategoryRel skcTagCategoryRel);

    public void delSkcTagCategoryRel(String id);

    public SkcTagCategoryRel getSkcTagCategoryRelById(String id);

    public List<SkcTagCategoryRel> getSkcTagCategoryRels(DataQuery query);

    public DataResult searchSkcTagCategoryRel(DataQuery query);

    public int getSkcTagCategoryRelNum(DataQuery query);

    public int getNum(DataQuery query);

    public Set<String> getCategoryTagIds(String categoryId, int size);

    public void bind(String id, String id1);

    /**
     * 全量覆盖标签的类别归属：先解除该标签与所有类别的绑定，再绑定到 categoryIds。
     * <p>categoryIds 为空时等价于"清空该标签的全部类别归属"。
     *
     * @param tagId       标签 id
     * @param categoryIds 目标类别 id 集合
     */
    public void rebindCategories(String tagId, java.util.Collection<String> categoryIds);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
