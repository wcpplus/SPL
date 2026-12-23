package org.farm2.luser.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class LocalUserDao extends SuperDao {
    @Autowired
    private LocalUserMapper localUseMapper;
    private static String TABLE_NAME = "FARM2_LOCAL_USER";
    private static String PRIMARY_KEY = "ID";


    public LocalUser findById(String id) {
        return localUseMapper.findById(TABLE_NAME, id);
    }

    public LocalUser findByLoginname(String loginname) {
        LocalUser user = localUseMapper.findByLoginname(TABLE_NAME, loginname);
        return user;
    }

    /** 按登录名取行锁（FOR UPDATE；用户数据多写者并发串行化点） */
    public LocalUser lockByLoginname(String loginname) {
        return localUseMapper.lockByLoginname(TABLE_NAME, loginname);
    }

    /**
     * 从一批登录名中筛出当前可用（STATE='1'）者（工作流候选人启用校验用，批量单查询）。
     */
    public java.util.Set<String> findEnabledLoginnames(java.util.Set<String> loginnames) {
        if (loginnames == null || loginnames.isEmpty()) {
            return new java.util.HashSet<>();
        }
        return queryData(DataQuery.getInstance()
                        //queryData 带机构 join（别名 B 也有 STATE/LOGINNAME），字段必须带 A. 前缀，否则列名歧义
                        .addRule(new org.farm2.tools.db.commons.WhereInRule("A.LOGINNAME", loginnames))
                        .addRule(new DBRule("A.STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(LocalUser.class).stream()
                .map(LocalUser::getLoginname)
                .collect(java.util.stream.Collectors.toSet());
    }

    public List<LocalUser> findAll() {
        return localUseMapper.findAll(TABLE_NAME);
    }

    /** 员工名册全集登录名（排除删除账号 STATE=9 与接口账号 TYPE=9） */
    public List<String> findActiveLoginnames() {
        return localUseMapper.findActiveLoginnames(TABLE_NAME);
    }

    /** 全部登录名（含已删除；员工导入预检与写入查重同口径用） */
    public List<String> findAllLoginnames() {
        return localUseMapper.findAllLoginnames(TABLE_NAME);
    }

    /** 管理员（TYPE='3'）登录名集合，排除逻辑删除；门户"未入职"差集用 */
    public List<String> findAdminLoginnames() {
        return localUseMapper.findAdminLoginnames(TABLE_NAME);
    }

    public void insert(LocalUser user) {
        insert(localUseMapper, user, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(LocalUser user) {
        update(localUseMapper, user, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        localUseMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        localUseMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(localUseMapper, query, generateSelectFields(LocalUser.class, "A").ignore("PASSWORD").getTitles() + ", B.TREECODE AS TREECODE, B.NAME AS ORGNAME", addAlias(TABLE_NAME, "A") + " left join FARM2_LOCAL_ORG AS B on a.orgid=b.ID");
    }

    public LocalUser queryOne(List<QueryRule> rules) {
        return queryOne(localUseMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(LocalUser.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), LocalUser.class);
    }

    public int countData(DataQuery query) {
        return countData(localUseMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 按机构分组统计可用用户数（仅 STATE=1；停用/禁用/删除均不计入）
     *
     * @return key=机构ID(ORGID)，value=该机构直属可用用户数
     */
    public Map<String, Integer> countUsersGroupByOrg() {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : localUseMapper.countUsersGroupByOrg(TABLE_NAME)) {
            Object orgid = row.get("ORGID");
            Object cnt = row.get("CNT");
            if (orgid != null && cnt instanceof Number) {
                counts.put(orgid.toString(), ((Number) cnt).intValue());
            }
        }
        return counts;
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
        int n = localUseMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
}
