package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.RolePara;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**角色参数 
 * @author cbtg自动生成  2026-4-30 21:28:16 
 */
@Repository
public class RoleParaDao extends SuperDao {
    @Autowired
    private RoleParaMapper roleParaMapper;
    private static String TABLE_NAME = "FARM2_AUTH_ROLEPARA";
    private static String PRIMARY_KEY = "ID";


    public RolePara findById(String id) {
        return roleParaMapper.findById(TABLE_NAME, id);
    }

    public List<RolePara> findAll() {
        return roleParaMapper.findAll(TABLE_NAME);
    }

    public void insert(RolePara rolePara) {
        insert(roleParaMapper, rolePara, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(RolePara rolePara) {
        update(roleParaMapper, rolePara, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        roleParaMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        roleParaMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(roleParaMapper, query, generateSelectFields(RolePara.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public RolePara queryOne(List<QueryRule> rules) {
        return queryOne(roleParaMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(RolePara.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), RolePara.class);
    }
    public int countData(DataQuery query) {
        return countData(roleParaMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(RolePara.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(roleParaMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = roleParaMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<RolePara> find(List<QueryRule> rules) {
        return roleParaMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<RolePara> findSubNodes(String id) {
        return roleParaMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<RolePara> findByParentId(String parentId) {
        return roleParaMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
