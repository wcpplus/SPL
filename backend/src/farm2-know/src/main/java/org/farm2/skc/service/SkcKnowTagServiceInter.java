package org.farm2.skc.service;

import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**知识标签 
 * @author cbtg自动生成  2025-2-11 15:16:30 
 */
public interface SkcKnowTagServiceInter {

    public SkcKnowTag insertSkcKnowTagEntity(SkcKnowTag skcKnowTag);

    public SkcKnowTag editSkcKnowTagEntity(SkcKnowTag skcKnowTag);

    public void delSkcKnowTag(String id);

    public SkcKnowTag getSkcKnowTagById(String id);

    public List<SkcKnowTag> getSkcKnowTags(DataQuery query);

    public DataResult searchSkcKnowTag(DataQuery query);

    public int getSkcKnowTagNum(DataQuery query);
    
    public int getNum(DataQuery query);

    /**
     * 获得知识的标签
     *
     * @param knowId
     * @return
     */
    public List<SkcKnowTag> getSkcKnowTagByKnowId(String knowId);

    /**
     * 绑定标签知识到标签自定义分类上
     *
     * @param knowid
     * @param typeid
     * @param tagkey
     */
    public void bindKnowType(String knowid, String typeid, String tagkey);

    /**
     * 设置分类排序
     *
     * @param knowid
     * @param isUpSort true是为向上移动，false为向下移动
     * @param tagKey
     */
    public void sortKnow(String knowid, Boolean isUpSort, String tagKey);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
