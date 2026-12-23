package org.farm2.skc.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.farm2.skc.domain.SkcTagType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 系统标签分类
 *
 * @author cbtg自动生成  2025-4-15 11:36:41
 */
public interface SkcTagTypeServiceInter {

    //public SkcTagType insertSkcTagTypeEntity(SkcTagType skcTagType);

    public SkcTagType editSkcTagTypeEntity(SkcTagType skcTagType);

    public void delSkcTagType(String id);

    public SkcTagType getSkcTagTypeById(String id);

    public List<SkcTagType> getSkcTagTypes(DataQuery query);

    public DataResult searchSkcTagType(DataQuery query);

    public int getSkcTagTypeNum(DataQuery query);

    public int getNum(DataQuery query);

    /*[tree：树形结构使用]*/
    public void moveTreeNode(List<String> ids, String id);

    public void autoSort(List<String> ids);

    public void insertType(String parentid, String name, String tagkey);

    /**
     * 查询tag下的所有分类
     *
     * @param tagkey
     * @return
     */
    public List<SkcTagType> getTypesByTagKey(String tagkey);

    /**
     * 修改分类名称
     *
     * @param typeid
     * @param name
     */
    public void editType(String typeid, String name);

    /**
     * 删除分类
     *
     * @param typeid
     */
    public void delType(String typeid);

    /**
     * 设置分类排序
     *
     * @param typeid
     * @param isUpSort true是为向上移动，false为向下移动
     */
    public void sortType(String typeid, Boolean isUpSort,String tagKey);
}
