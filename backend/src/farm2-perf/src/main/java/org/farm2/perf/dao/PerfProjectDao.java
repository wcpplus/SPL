package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.Collection;

/**
 * 考核项目
 *
 * @author farm2-perf
 */
@Repository
public class PerfProjectDao extends SuperDao {
    @Autowired
    private PerfProjectMapper perfProjectMapper;
    private static String TABLE_NAME = "PERF_PROJECT";
    private static String PRIMARY_KEY = "ID";

    public PerfProject findById(String id) {
        return perfProjectMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfProject entity) {
        insert(perfProjectMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfProject entity) {
        update(perfProjectMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfProjectMapper.deleteById(TABLE_NAME, id);
    }

    public PerfProject findByProkey(String prokey) {
        return perfProjectMapper.findByProkey(prokey);
    }

    /** 按 ID 批量取有效项目窄行（门户方案名富化）；空集合短路免非法 IN ()，软删项目自然落空 */
    public java.util.List<PerfProject> findBriefByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfProjectMapper.findBriefByIds(ids);
    }

    /** 启用岗位存在数（POSTSCOPE/SCOPEJSON 批量反查）；空 id 列表返回 0，调用方自行短路 */
    public int countEnabledPositions(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return perfProjectMapper.countEnabledPositions(ids);
    }

    /** 启用机构存在数（空列表返回 0） */
    public int countEnabledOrgs(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return perfProjectMapper.countEnabledOrgs(ids);
    }

    /** 启用角色存在数（空列表返回 0） */
    public int countEnabledRoles(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return perfProjectMapper.countEnabledRoles(ids);
    }

    /** 启用真实人员账号数（空列表返回 0） */
    public int countEnabledUsers(Collection<String> logins) {
        if (logins == null || logins.isEmpty()) {
            return 0;
        }
        return perfProjectMapper.countEnabledUsers(logins);
    }

    /** R4F：按登录名取启用真人账号；不存在/停用返null。 */
    public org.farm2.perf.domain.NameRow findEnabledUser(String login) {
        if (login == null || login.isBlank()) {
            return null;
        }
        return perfProjectMapper.findEnabledUser(login.trim());
    }

    public java.util.List<org.farm2.perf.domain.NameRow> findEnabledUsersByLogins(Collection<String> logins) {
        if (logins == null || logins.isEmpty()) {
            return java.util.List.of();
        }
        return perfProjectMapper.findEnabledUsersByLogins(logins);
    }

    public void clearInterviewAssignee(String id) {
        perfProjectMapper.clearInterviewAssignee(id);
    }

    /** 显式清空适用岗位（全员=NULL） */
    public void clearPostscope(String id) {
        perfProjectMapper.clearPostscope(id);
    }

    /** 显式清空备注 */
    public void clearNote(String id) {
        perfProjectMapper.clearNote(id);
    }

    /** 显式清空周期锚点（NULL=默认锚） */
    public void clearCycleanchor(String id) {
        perfProjectMapper.clearCycleanchor(id);
    }

    /** 显式清空目标确认期限（免确认/不限期） */
    public void clearConfirmdays(String id) {
        perfProjectMapper.clearConfirmdays(id);
    }

    /** F5 显式清空催办配置（windowRemindDays=0） */
    public void clearWarnjson(String id) {
        perfProjectMapper.clearWarnjson(id);
    }

    /** 方案配置写口回草稿（条件更新，已草稿零行影响，幂等） */
    public int touchDraft(String id) {
        return perfProjectMapper.touchDraft(id);
    }

    /** 发布/撤回专用状态翻转 */
    public int updatePubstate(String id, String state) {
        return perfProjectMapper.updatePubstate(id, state);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfProjectMapper, query,
                generateSelectFields(PerfProject.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfProjectMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * R48：归属给定分类集（含各子分类）的启用项目 ID。
     * 分类 ID 由服务端从分类表查出（FarmUUID 主键），IN 列表不经前端直传。
     * 注意：DBRule 比较符白名单（FarmSqls.wipeVirus_compara）不含 IN，
     * 故 IN 列表必须走参数化 SqlRule（占位符绑参，无注入面），不能用 new DBRule(...,"IN")。
     */
    public java.util.List<String> findIdsByCategories(Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return java.util.List.of();
        }
        DataQuery query = DataQuery.getInstance()
                .addRule(categoryInRule(categoryIds))
                .addRule(new org.farm2.tools.db.commons.DBRule("STATE", "1", "="))
                .setCount(false).setPageSizeAll();
        return queryData(query).getData(PerfProject.class).stream()
                .map(PerfProject::getId).toList();
    }

    /**
     * R48：分类集 IN 规则（参数化 SqlRule）。抽静态纯函数便于单测——
     * DBRule 比较符白名单（FarmSqls.wipeVirus_compara）不含 IN，真机曾因
     * new DBRule(...,"IN") 抛"非法比较操作符"（mock 测试覆盖不到 DAO 内部构造）。
     */
    public static org.farm2.tools.db.commons.SqlRule categoryInRule(Collection<String> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            throw new IllegalArgumentException("分类 ID 集合不能为空");
        }
        String placeholders = String.join(",",
                categoryIds.stream().map(x -> "?").toList());
        return new org.farm2.tools.db.commons.SqlRule(
                " and A.CATEGORYID IN (" + placeholders + ")",
                categoryIds.toArray(new String[0]));
    }
}
