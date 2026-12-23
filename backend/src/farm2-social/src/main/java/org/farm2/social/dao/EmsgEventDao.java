package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.EmsgEvent;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**事件消息规则 
 * @author cbtg自动生成  2026-5-12 21:35:52 
 */
@Repository
public class EmsgEventDao extends SuperDao {
    @Autowired
    private EmsgEventMapper emsgEventMapper;
    private static String TABLE_NAME = "USER_EMSG_EVENT";
    private static String PRIMARY_KEY = "ID";


    public EmsgEvent findById(String id) {
        return emsgEventMapper.findById(TABLE_NAME, id);
    }

    public List<EmsgEvent> findAll() {
        return emsgEventMapper.findAll(TABLE_NAME);
    }

    public void insert(EmsgEvent emsgEvent) {
        insert(emsgEventMapper, emsgEvent, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(EmsgEvent emsgEvent) {
        update(emsgEventMapper, emsgEvent, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        emsgEventMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        emsgEventMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(emsgEventMapper, query, generateSelectFields(EmsgEvent.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public EmsgEvent queryOne(List<QueryRule> rules) {
        return queryOne(emsgEventMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(EmsgEvent.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), EmsgEvent.class);
    }
    public int countData(DataQuery query) {
        return countData(emsgEventMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(EmsgEvent.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(emsgEventMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = emsgEventMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<EmsgEvent> find(List<QueryRule> rules) {
        return emsgEventMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<EmsgEvent> findSubNodes(String id) {
        return emsgEventMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<EmsgEvent> findByParentId(String parentId) {
        return emsgEventMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
