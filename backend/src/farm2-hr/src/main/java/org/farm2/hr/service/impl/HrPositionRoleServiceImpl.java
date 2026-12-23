package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dao.HrPositionRoleDao;
import org.farm2.hr.domain.HrPositionRole;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 岗位-默认角色映射
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrPositionRoleServiceImpl implements HrPositionRoleServiceInter {

    @Autowired
    private HrPositionRoleDao hrPositionRoleDao;

    @Override
    public List<HrPositionRole> getByPosition(String positionId) {
        return hrPositionRoleDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("POSITIONID", positionId, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false))
                .getData(HrPositionRole.class);
    }

    @Override
    public java.util.Map<String, Integer> countByPositions(java.util.Collection<String> positionIds) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        if (positionIds == null || positionIds.isEmpty()) {
            return counts;
        }
        for (HrPositionRole mapping : hrPositionRoleDao.queryData(DataQuery.getInstance()
                        .addRule(new org.farm2.tools.db.commons.WhereInRule("POSITIONID",
                                new java.util.HashSet<>(positionIds)))
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(HrPositionRole.class)) {
            counts.merge(mapping.getPositionid(), 1, Integer::sum);
        }
        return counts;
    }

    @Transactional
    @Override
    public void saveMappings(String positionId, List<String> roleIds) {
        List<HrPositionRole> olds = getByPosition(positionId);
        List<String> newIds = roleIds == null ? List.of() : roleIds;
        // 差量逻辑删（不在新列表中的旧映射）
        for (HrPositionRole old : olds) {
            if (!newIds.contains(old.getRoleid())) {
                old.setState("9");
                FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
                hrPositionRoleDao.update(old);
            }
        }
        // 差量插入（新列表中未映射的）
        for (String roleId : newIds) {
            boolean exists = olds.stream().anyMatch(o -> o.getRoleid().equals(roleId));
            if (!exists) {
                HrPositionRole mapping = new HrPositionRole();
                mapping.setPositionid(positionId);
                mapping.setRoleid(roleId);
                mapping.setState("1");
                FarmDbFields.initInsertBean(mapping, FarmUserContextLoader.getCurrentUser());
                hrPositionRoleDao.insert(mapping);
            }
        }
    }

    @Transactional
    @Override
    public void addMappings(String positionId, List<String> roleIds) {
        List<HrPositionRole> olds = getByPosition(positionId);
        List<String> newIds = roleIds == null ? List.of() : roleIds;
        //只差量插入：现有映射全部保留，已存在的角色跳过（幂等，重复执行不产生重复映射）
        for (String roleId : newIds) {
            boolean exists = olds.stream().anyMatch(o -> o.getRoleid().equals(roleId));
            if (!exists) {
                HrPositionRole mapping = new HrPositionRole();
                mapping.setPositionid(positionId);
                mapping.setRoleid(roleId);
                mapping.setState("1");
                FarmDbFields.initInsertBean(mapping, FarmUserContextLoader.getCurrentUser());
                hrPositionRoleDao.insert(mapping);
            }
        }
    }

    @Transactional
    @Override
    public void disableByPosition(String positionId) {
        for (HrPositionRole old : getByPosition(positionId)) {
            old.setState("9");
            FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
            hrPositionRoleDao.update(old);
        }
    }
}
