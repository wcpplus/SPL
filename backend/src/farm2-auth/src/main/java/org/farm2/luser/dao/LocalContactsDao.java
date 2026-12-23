package org.farm2.luser.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.luser.domain.LocalContacts;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 用户联系方式 Dao（FARM2_LOCAL_CONTACTS）。只暴露业务实际使用的方法（照 HrContractDao 惯例，
 * 不保留 SuperMapper 通用脚手架包装）。
 *
 * @author SPL
 */
@Repository
public class LocalContactsDao extends SuperDao {
    @Autowired
    private LocalContactsMapper localContactsMapper;

    private static final String TABLE_NAME = "FARM2_LOCAL_CONTACTS";
    private static final String PRIMARY_KEY = "ID";

    public LocalContacts findById(String id) {
        return localContactsMapper.findById(TABLE_NAME, id);
    }

    /** 按登录名查全部有效联系方式（首选在前） */
    public List<LocalContacts> findActiveByLoginname(String loginname) {
        return localContactsMapper.findActiveByLoginname(TABLE_NAME, loginname);
    }

    /** 同人同类型同值的有效行（excludeId 排除自身） */
    public LocalContacts findDup(String loginname, String model, String contact, String excludeId) {
        return localContactsMapper.findDup(TABLE_NAME, loginname, model, contact,
                StringUtils.defaultIfBlank(excludeId, FarmUUID.getUUID32()));
    }

    /** 同组其他首选行降格，返回受影响行数 */
    public int demotePrimary(String loginname, String model, String excludeId) {
        return localContactsMapper.demotePrimary(TABLE_NAME, loginname, model,
                StringUtils.defaultIfBlank(excludeId, FarmUUID.getUUID32()));
    }

    /** 按来源键查有效行（流程动作幂等） */
    public List<LocalContacts> findBySrckey(String srckey) {
        return localContactsMapper.findBySrckey(TABLE_NAME, srckey);
    }

    public void insert(LocalContacts entity) {
        insert(localContactsMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(LocalContacts entity) {
        update(localContactsMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 按规则物理删除（用户物理删除级联用） */
    public void delete(List<QueryRule> rules) {
        localContactsMapper.delete(TABLE_NAME, rules);
    }

    /** 账号逻辑删除改名时联系方式归属跟随 */
    public int reassignLoginname(String oldLoginname, String newLoginname) {
        return localContactsMapper.reassignLoginname(TABLE_NAME, oldLoginname, newLoginname);
    }

    /** 台账分页：A 表全字段 + B.NAME 用户姓名（仅有效行强排由 Service 加规则） */
    public DataResult searchPage(DataQuery query) {
        String select = generateSelectFields(LocalContacts.class, "A").getTitles()
                + ", B.NAME AS USERNAME";
        String from = addAlias(TABLE_NAME, "A")
                + " LEFT JOIN FARM2_LOCAL_USER B ON A.LOGINNAME = B.LOGINNAME";
        return queryData(localContactsMapper, query, select, from);
    }
}
