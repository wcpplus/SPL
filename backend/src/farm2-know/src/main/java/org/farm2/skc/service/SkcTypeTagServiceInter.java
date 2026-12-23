package org.farm2.skc.service;

import org.farm2.skc.domain.SkcTypeTag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 分类标签
 *
 * @author cbtg自动生成  2025-4-1 11:25:35
 */
public interface SkcTypeTagServiceInter {

    public SkcTypeTag insertSkcTypeTagEntity(SkcTypeTag skcTypeTag);

    public SkcTypeTag editSkcTypeTagEntity(SkcTypeTag skcTypeTag);

    public void delSkcTypeTag(String id);

    public SkcTypeTag getSkcTypeTagById(String id);

    public List<SkcTypeTag> getSkcTypeTags(DataQuery query);

    public DataResult searchSkcTypeTag(DataQuery query);

    public int getSkcTypeTagNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 添加系统标签到分类
     *
     * @param typeId
     * @param tagIds
     */
    public void addTag(String typeId, List<String> tagIds);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
