package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.AuthDataPerm;
import org.farm2.base.db.SuperDao;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 数据级授权信息
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
@Repository
public class AuthDataPermDao extends SuperDao {
    @Autowired
    private AuthDataPermMapper authDataPermMapper;
    private static String TABLE_NAME = "FARM2_AUTH_DATAPERM";
    private static String PRIMARY_KEY = "ID";


    public AuthDataPerm findById(String id) {
        return authDataPermMapper.findById(TABLE_NAME, id);
    }

    public List<AuthDataPerm> findAll() {
        return authDataPermMapper.findAll(TABLE_NAME);
    }

    public void insert(AuthDataPerm authDataPerm) {
        insert(authDataPermMapper, authDataPerm, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AuthDataPerm authDataPerm) {
        update(authDataPermMapper, authDataPerm, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        authDataPermMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        authDataPermMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(authDataPermMapper, query, generateSelectFields(AuthDataPerm.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AuthDataPerm queryOne(List<QueryRule> rules) {
        return queryOne(authDataPermMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AuthDataPerm.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AuthDataPerm.class);
    }

    public int countData(DataQuery query) {
        return countData(authDataPermMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AuthDataPerm.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(authDataPermMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = authDataPermMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }


    public List<AuthDataPerm> find(List<QueryRule> rules) {
        return authDataPermMapper.find(TABLE_NAME, rules);
    }
}
