package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcTagType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 系统标签分类
 *
 * @author cbtg自动生成  2025-4-15 11:36:41
 */
@Repository
public class SkcTagTypeDao extends SuperDao {
    @Autowired
    private SkcTagTypeMapper skcTagTypeMapper;
    private static String TABLE_NAME = "SKC_TAG_TYPE";
    private static String PRIMARY_KEY = "ID";


    public SkcTagType findById(String id) {
        return skcTagTypeMapper.findById(TABLE_NAME, id);
    }

    public List<SkcTagType> findAll() {
        return skcTagTypeMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcTagType skcTagType) {
        insert(skcTagTypeMapper, skcTagType, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcTagType skcTagType) {
        update(skcTagTypeMapper, skcTagType, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTagTypeMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        skcTagTypeMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTagTypeMapper, query, generateSelectFields(SkcTagType.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcTagType queryOne(List<QueryRule> rules) {
        return queryOne(skcTagTypeMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcTagType.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcTagType.class);
    }

    public int countData(DataQuery query) {
        return countData(skcTagTypeMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcTagType.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTagTypeMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTagTypeMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }


    public List<SkcTagType> find(List<QueryRule> rules) {
        return skcTagTypeMapper.find(TABLE_NAME, rules);
    }


    /**
     * [tree：树形结构使用]
     */
    public List<SkcTagType> findSubNodes(String id) {
        return skcTagTypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /**
     * [tree：树形结构使用]
     */
    public List<SkcTagType> findByParentId(String parentId) {
        return skcTagTypeMapper.findByParentId(TABLE_NAME, parentId);
    }

}
