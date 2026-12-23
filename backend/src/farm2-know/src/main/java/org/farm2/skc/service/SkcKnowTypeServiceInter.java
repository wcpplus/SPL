package org.farm2.skc.service;

import org.farm2.skc.domain.SkcKnowType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 16:11:08
 */
public interface SkcKnowTypeServiceInter {

    public SkcKnowType insertSkcTypeKnowEntity(SkcKnowType skcTypeKnow);

    public SkcKnowType editSkcTypeKnowEntity(SkcKnowType skcTypeKnow);

    public void delSkcTypeKnow(String id);

    public SkcKnowType getSkcTypeKnowById(String id);

    public List<SkcKnowType> getSkcTypeKnows(DataQuery query);

    public DataResult searchSkcTypeKnow(DataQuery query);

    public int getSkcTypeKnowNum(DataQuery query);

    public int getNum(DataQuery query);

    public void delKnowType(String knowId);

    public void bindKnowTypes(String knowId, List<String> typeids);

    /**
     * 获得知识的分类ids
     *
     * @param knowId
     * @return
     */
    public List<String> getKnowTypeIds(String knowId);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
