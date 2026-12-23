package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**知识分类 
 * @author cbtg自动生成  2025-4-1 16:11:08 
 */
@Repository
public class SkcKnowTypeDao extends SuperDao {
    @Autowired
    private SkcTypeKnowMapper skcTypeKnowMapper;
    private static String TABLE_NAME = "SKC_KNOW_TYPE";
    private static String PRIMARY_KEY = "ID";


    public SkcKnowType findById(String id) {
        return skcTypeKnowMapper.findById(TABLE_NAME, id);
    }

    public List<SkcKnowType> findAll() {
        return skcTypeKnowMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcKnowType skcTypeKnow) {
        insert(skcTypeKnowMapper, skcTypeKnow, TABLE_NAME, PRIMARY_KEY);
        Farm2Events.builder(F2EObjectT.TYPE, skcTypeKnow.getTypeid(), F2EActionT.UPDATE_TYPE_KNOW_NUM).emit();
    }

    public void update(SkcKnowType skcTypeKnow) {
        update(skcTypeKnowMapper, skcTypeKnow, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        SkcKnowType ktype = findById(id);
        skcTypeKnowMapper.deleteById(TABLE_NAME,id);
        Farm2Events.builder(F2EObjectT.TYPE, ktype.getTypeid(), F2EActionT.UPDATE_TYPE_KNOW_NUM).emit();
    }

    public void delete(List<QueryRule> rules) {
        List<SkcKnowType> ktypes = find(rules);
        List<String> typeids = ktypes.stream().map((node) -> node.getTypeid()).toList();
        skcTypeKnowMapper.delete(TABLE_NAME, rules);
        for (String typeid : typeids) {
            Farm2Events.builder(F2EObjectT.TYPE, typeid, F2EActionT.UPDATE_TYPE_KNOW_NUM).emit();
        }
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTypeKnowMapper, query, generateSelectFields(SkcKnowType.class, "A").ignore("PASSWORD").getTitles() + ",B.TITLE AS KNOWTITLE,C.NAME AS TYPENAME", addAlias(TABLE_NAME, "A") + " LEFT JOIN SKC_KNOW B on B.ID=A.KNOWID LEFT JOIN SKC_TYPE C ON C.ID=A.TYPEID");
    }

    public SkcKnowType queryOne(List<QueryRule> rules) {
        return queryOne(skcTypeKnowMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcKnowType.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcKnowType.class);
    }
    public int countData(DataQuery query) {
        return countData(skcTypeKnowMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcKnowType.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTypeKnowMapper, query, addAlias(TABLE_NAME, "A"));
    }
    /**
     * 字段field上是否存在值value，id为id的记录除外（可以判断数据库中某个key是否存在的业务）
     *
     * @param excludeId 排除的id
     * @param fieldName
     * @param value
     * @return
     */
    public boolean isExist(String excludeId, String fieldName, String value) {
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        int n = skcTypeKnowMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcKnowType> find(List<QueryRule> rules) {
        return skcTypeKnowMapper.find(TABLE_NAME, rules);
    }

    public List<String> getKnowidsByType(String typeid) {
        return skcTypeKnowMapper.getKnowidsByType(typeid);
    }

    /**
     * 分类下知识实际使用的标签聚合（标签云），按标签知识数降序。
     * 注意：返回 Map 的 key 大小写随数据库不同，消费端需大小写不敏感读取。
     */
    public List<java.util.Map<String, Object>> getKnowTagsByType(String typeid) {
        return skcTypeKnowMapper.getKnowTagsByType(typeid);
    }


    /**[tree：树形结构使用]
    public List<SkcTypeKnow> findSubNodes(String id) {
        return skcTypeKnowMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcTypeKnow> findByParentId(String parentId) {
        return skcTypeKnowMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
