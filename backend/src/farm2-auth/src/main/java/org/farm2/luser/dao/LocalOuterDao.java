package org.farm2.luser.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.luser.domain.LocalOuter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 外部系统用户映射表 Dao
 * <p>
 * 承载企微/钉钉/飞书等渠道的用户与本地账号绑定关系。
 * <p>
 * v0.0.6 归位：由 {@code org.farm2.external.dao} 迁至 {@code org.farm2.luser.dao}。
 *
 * @author wecom-integration 2026-08-29
 */
@Repository
public class LocalOuterDao extends SuperDao {
    @Autowired
    private LocalOuterMapper localOuterMapper;
    private static String TABLE_NAME = "FARM2_LOCAL_OUTER";
    private static String PRIMARY_KEY = "ID";

    public LocalOuter findById(String id) {
        return localOuterMapper.findById(TABLE_NAME, id);
    }

    public List<LocalOuter> findAll() {
        return localOuterMapper.findAll(TABLE_NAME);
    }

    public List<LocalOuter> find(List<QueryRule> rules) {
        return localOuterMapper.find(TABLE_NAME, rules);
    }

    /**
     * 按渠道+外部用户ID查唯一记录
     * <p>
     * 用于同步时去重判断：同一渠道同一外部账号不应被多次插入。
     */
    public LocalOuter findBySourceAndExuserid(String source, String exuserid) {
        return localOuterMapper.findBySourceAndExuserid(TABLE_NAME, source, exuserid);
    }

    /**
     * 按本地登录名查该账号绑定的所有外部映射
     */
    public List<LocalOuter> findByLoginname(String loginname) {
        return localOuterMapper.findByLoginname(TABLE_NAME, loginname);
    }

    /**
     * v0.4.3：查某渠道下所有正常（STATE='1'）记录（同步结束时做失效差集标记用）
     */
    public List<LocalOuter> findActiveBySource(String source) {
        return localOuterMapper.findActiveBySource(TABLE_NAME, source);
    }

    /**
     * v0.0.6：查某渠道下所有记录（不限状态）
     * <p>
     * 全量比对用：远端已无的账号需要软删，必须把历史状态（已软删/已失效）一并纳入差集，
     * 否则"本地有、远端无"的判断会遗漏非正常状态记录。
     *
     * @param source 渠道
     * @return 记录列表
     */
    public List<LocalOuter> findBySource(String source) {
        return localOuterMapper.findBySource(TABLE_NAME, source);
    }

    /**
     * v0.0.6：批量软删（离职/远端已无）
     *
     * @param ids      待软删主键集合
     * @param etime    更新时间（yyyyMMddHHmmss）
     * @param euserkey 操作人 loginname（审计）
     * @return 影响行数
     */
    public int disableByIds(List<String> ids, String etime, String euserkey) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return localOuterMapper.disableByIds(TABLE_NAME, ids, etime, euserkey);
    }

    /**
     * v0.4.3：解绑——把 LOGINNAME 置 NULL（通用 update 跳过 null 字段，必须走专用 SQL）
     *
     * @param id        LOCAL_OUTER 主键
     * @param etime     更新时间（yyyyMMddHHmmss）
     * @param euserkey  操作人 loginname（审计）
     */
    public void clearLoginname(String id, String etime, String euserkey) {
        localOuterMapper.clearLoginname(TABLE_NAME, id, etime, euserkey);
    }

    public void insert(LocalOuter entity) {
        insert(localOuterMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(LocalOuter entity) {
        update(localOuterMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        localOuterMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        localOuterMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(localOuterMapper, query, generateSelectFields(LocalOuter.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public LocalOuter queryOne(List<QueryRule> rules) {
        return queryOne(localOuterMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(LocalOuter.class, "A").getTitles(), addAlias(TABLE_NAME, "A"), LocalOuter.class);
    }

    public int countData(DataQuery query) {
        return countData(localOuterMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 字段唯一性校验（排除自身ID）
     */
    public boolean isExist(String excludeId, String fieldName, String value) {
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        int n = localOuterMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
}