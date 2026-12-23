package org.farm2.skc.service;

import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**标签类别 
 * @author cbtg自动生成  2025-9-4 19:15:40 
 */
public interface SkcTagCategoryServiceInter {

    public SkcTagCategory insertSkcTagCategoryEntity(SkcTagCategory skcTagCategory);

    public SkcTagCategory editSkcTagCategoryEntity(SkcTagCategory skcTagCategory);

    public void delSkcTagCategory(String id);

    public SkcTagCategory getSkcTagCategoryById(String id);

    public List<SkcTagCategory> getSkcTagCategorys(DataQuery query);

    public DataResult searchSkcTagCategory(DataQuery query);

    public int getSkcTagCategoryNum(DataQuery query);
    
    public int getNum(DataQuery query);

    public List<WebTagDto> getCategoryTags(String categoryId);

    /**
     * 按名称精确查找标签类别（开放 API 幂等创建用）。
     *
     * @param name 类别名称
     * @return 命中的类别；未命中返回 null
     */
    public SkcTagCategory findByName(String name);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
