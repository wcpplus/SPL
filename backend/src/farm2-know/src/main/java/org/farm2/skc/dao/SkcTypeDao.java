package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcType;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 10:04:12
 */
@Repository
public class SkcTypeDao extends SuperDao {
    @Autowired
    private SkcTypeMapper skcTypeMapper;
    private static String TABLE_NAME = "SKC_TYPE";
    private static String PRIMARY_KEY = "ID";
    @Autowired
    private FarmParameter farmParameter;

    public SkcType findById(String id) {
        return skcTypeMapper.findById(TABLE_NAME, id);
    }

    public List<SkcType> findAll() {
        return skcTypeMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcType skcType) {
        if (farmParameter.getIntParameter("farm2.config.data.knowtype.size") < countData(DataQuery.getInstance())) {
            throw new RuntimeException("分类数量超过限制:" + farmParameter.getIntParameter("farm2.config.data.knowtype.size"));
        }
        insert(skcTypeMapper, skcType, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcType skcType) {
        update(skcTypeMapper, skcType, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTypeMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        skcTypeMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTypeMapper, query, generateSelectFields(SkcType.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcType queryOne(List<QueryRule> rules) {
        return queryOne(skcTypeMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcType.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcType.class);
    }

    public int countData(DataQuery query) {
        return countData(skcTypeMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcType.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTypeMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTypeMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }


    public List<SkcType> find(List<QueryRule> rules) {
        return skcTypeMapper.find(TABLE_NAME, rules);
    }


    /**
     * [tree：树形结构使用]
     */
    public List<SkcType> findSubNodes(String id) {
        return skcTypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /**
     * [tree：树形结构使用]
     */
    public List<SkcType> findByParentId(String parentId) {
        return skcTypeMapper.findByParentId(TABLE_NAME, parentId);
    }

    public List<SkcType> getParents(String typeid) {
        SkcType type = findById(typeid);
        List<SkcType> types = new ArrayList<>();
        for (String ptypeid : FarmStringUtils.splitStringByLength(type.getTreecode(), 32)) {
            SkcType ptype = findById(ptypeid);
            if (!ptype.getId().equals(typeid)) {
                types.add(ptype);
            }
        }
        return types;
    }

    public List<SkcType> getSubTypes(String typeid) {
        return find(DBRuleList.getInstance()
                .add(new DBRule("TREECODE", typeid, "like"))
                .add(new DBRule("STATE", "1", "="))
                .toList());
    }
}
