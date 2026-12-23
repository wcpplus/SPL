package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 员工任职
 * 常规删除一律逻辑删（STATE='9'，规则 9）；deleteAllByUserkey 仅供管理员"清理HR数据"物理删除
 *
 * @author farm2-hr
 */
@Repository
public class HrEmpPositionDao extends SuperDao {
    @Autowired
    private HrEmpPositionMapper hrEmpPositionMapper;
    private static String TABLE_NAME = "HR_EMP_POSITION";
    private static String PRIMARY_KEY = "ID";

    public HrEmpPosition findById(String id) {
        return hrEmpPositionMapper.findById(TABLE_NAME, id);
    }

    /** 按用户物理删除全部任职记录（清理HR数据用，绕过只追加/逻辑删约定） */
    public void deleteAllByUserkey(String userkey) {
        hrEmpPositionMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("USERKEY", userkey, "=")).toList());
    }

    public void insert(HrEmpPosition entity) {
        insert(hrEmpPositionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(HrEmpPosition entity) {
        update(hrEmpPositionMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 用户当前在任主岗的机构 ID；无主岗返回 null */
    public String findMainOrgid(String userkey) {
        return hrEmpPositionMapper.findMainOrgid(TABLE_NAME, userkey);
    }

    /** 指定机构内某职务（dutyid）的在任者；无则 null */
    public String findDutyHolderInOrg(String orgid, String dutyid, String excludeUser) {
        return hrEmpPositionMapper.findDutyHolderInOrg(TABLE_NAME, orgid, dutyid, excludeUser);
    }

    /** 岗位当前主岗在任者 userkey；无在任者返回 null */
    public String findCurrentHolder(String positionId) {
        return hrEmpPositionMapper.findCurrentHolder(TABLE_NAME, positionId);
    }

    /** 多个岗位的全部当前在任者（主岗/兼岗均算）；入参空集合返回空列表（免生成非法 IN ()） */
    public java.util.List<String> findHoldersByPositionIds(java.util.Collection<String> positionIds) {
        if (positionIds == null || positionIds.isEmpty()) {
            return java.util.List.of();
        }
        return hrEmpPositionMapper.findHoldersByPositionIds(TABLE_NAME, positionIds);
    }

    /** 全部当前主岗员工登录名（员工管理状态分类轻量查询） */
    public java.util.List<String> findCurrentMainUserKeys() {
        return hrEmpPositionMapper.findCurrentMainUserKeys(TABLE_NAME);
    }

    /**
     * 批量解析当前主岗职等视野信息（智能体数据权限 M2；行键与口径见 Mapper 注释）。
     * 入参空集合返回空列表（免生成非法 IN ()）；IN 清单超 500 自动分批，防 SQL 过长。
     */
    public java.util.List<java.util.Map<String, Object>> findMainGradeInfos(java.util.Collection<String> userkeys) {
        if (userkeys == null || userkeys.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<String> keys = new java.util.ArrayList<>(userkeys);
        java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        for (int from = 0; from < keys.size(); from += 500) {
            rows.addAll(hrEmpPositionMapper.findMainGradeInfos(TABLE_NAME,
                    keys.subList(from, Math.min(from + 500, keys.size()))));
        }
        return rows;
    }

    /** 当前主岗在指定岗位上的员工登录名 */
    public java.util.List<String> findUserKeysByPositionId(String positionId) {
        return hrEmpPositionMapper.findUserKeysByPositionId(TABLE_NAME, positionId);
    }

    /**
     * 一批员工的当前全部在任任职（主岗兼岗均含；F2a-1 绩效 3/4 型解析批量通道）：
     * null/空入参返空单免非法 IN ()；去空白、去重保序；超 500 自动分批防 SQL 过长。
     */
    public java.util.List<HrEmpPosition> findCurrentPostsByUserKeys(java.util.Collection<String> userkeys) {
        if (userkeys == null || userkeys.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<String> keys = userkeys.stream()
                .filter(uk -> uk != null && !uk.isBlank())
                .distinct()
                .toList();
        if (keys.isEmpty()) {
            return java.util.List.of();
        }
        java.util.List<HrEmpPosition> rows = new java.util.ArrayList<>();
        for (int from = 0; from < keys.size(); from += 500) {
            rows.addAll(hrEmpPositionMapper.findCurrentPostsByUserKeys(TABLE_NAME,
                    keys.subList(from, Math.min(from + 500, keys.size()))));
        }
        return rows;
    }

    /** 当前主岗岗位属于指定序列的员工登录名 */
    public java.util.List<String> findUserKeysBySeriesId(String seriesId) {
        return hrEmpPositionMapper.findUserKeysBySeriesId(TABLE_NAME, seriesId);
    }

    /** 当前主岗岗位属于指定职级的员工登录名 */
    public java.util.List<String> findUserKeysByLevelId(String levelId) {
        return hrEmpPositionMapper.findUserKeysByLevelId(TABLE_NAME, levelId);
    }

    /** 当前主岗岗位属于指定职务的员工登录名 */
    public java.util.List<String> findUserKeysByDutyId(String dutyId) {
        return hrEmpPositionMapper.findUserKeysByDutyId(TABLE_NAME, dutyId);
    }

    /** 区间内发生调岗（CHANGETYPE=2）的去重人数 */
    public int countTransferUsersInRange(String from, String to) {
        return hrEmpPositionMapper.countTransferUsersInRange(TABLE_NAME, from, to);
    }

    /** 当前有效主岗按序列分组计人，行键 SERIESID/SERIESNAME/CNT */
    public java.util.List<java.util.Map<String, Object>> countCurrentMainsGroupBySeries() {
        return hrEmpPositionMapper.countCurrentMainsGroupBySeries(TABLE_NAME);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(hrEmpPositionMapper, query, generateSelectFields(HrEmpPosition.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(hrEmpPositionMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
