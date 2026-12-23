package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**知识附件 
 * @author cbtg自动生成  2025-2-4 12:19:26 
 */
@Repository
public class SkcKnowFileDao extends SuperDao {
    @Autowired
    private SkcKnowFileMapper skcKnowFileMapper;
    private static String TABLE_NAME = "SKC_KNOW_FILE";
    private static String PRIMARY_KEY = "ID";


    public SkcKnowFile findById(String id) {
        return skcKnowFileMapper.findById(TABLE_NAME, id);
    }

    public List<SkcKnowFile> findAll() {
        return skcKnowFileMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcKnowFile skcKnowFile) {
        insert(skcKnowFileMapper, skcKnowFile, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcKnowFile skcKnowFile) {
        update(skcKnowFileMapper, skcKnowFile, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcKnowFileMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcKnowFileMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcKnowFileMapper, query, generateSelectFields(SkcKnowFile.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcKnowFile queryOne(List<QueryRule> rules) {
        return queryOne(skcKnowFileMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcKnowFile.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcKnowFile.class);
    }
    public int countData(DataQuery query) {
        return countData(skcKnowFileMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcKnowFile.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcKnowFileMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcKnowFileMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcKnowFile> find(List<QueryRule> rules) {
        return skcKnowFileMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcKnowFile> findSubNodes(String id) {
        return skcKnowFileMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcKnowFile> findByParentId(String parentId) {
        return skcKnowFileMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
