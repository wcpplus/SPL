package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.Role;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrJobSeriesDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrJobLevel;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.domain.HrPositionRole;
import org.farm2.hr.dto.PositionSyncResultDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 岗位
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrPositionServiceImpl implements HrPositionServiceInter {

    @Autowired
    private HrPositionDao hrPositionDao;
    @Autowired
    private HrJobSeriesDao hrJobSeriesDao;
    @Autowired
    private HrJobLevelDao hrJobLevelDao;
    @Autowired
    private HrDutyDao hrDutyDao;
    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private HrPositionRoleServiceInter hrPositionRoleServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private HrEmpPositionServiceInter hrEmpPositionServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    @Transactional
    @Override
    public HrPosition insertPositionEntity(HrPosition entity) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode();
        checkCodeUnique(null, entity.getCode());
        normalize(entity);
        checkRefs(entity);
        deriveGrade(entity);
        if (entity.getHeadcount() == null) {
            entity.setHeadcount(0);
        }
        if (StringUtils.isBlank(entity.getState())) {
            entity.setState("1");
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrPositionDao.insert(entity);
        // 同机构内按指定位插入/追加末尾并全员连续重排，避免 SORTCODE 重号（断号/重号顺带自愈）
        int sort = (userSortcode != null && userSortcode >= 1)
                ? userSortcode : hrPositionDao.findByOrgId(entity.getOrgid()).size();
        entity.setSortcode(doSort(entity.getId(), entity.getOrgid(), sort));
        return entity;
    }

    @Transactional
    @Override
    public HrPosition editPositionEntity(HrPosition entity) {
        HrPosition save = getPositionById(entity.getId());
        FarmExceptionUtils.throwNullEx(save, I18n.msg("岗位不存在:?", entity.getId()));
        // 排序变化/机构变化需在白名单复制前记录（决定更新后是否重排及旧机构是否收编）
        String oldOrgid = save.getOrgid();
        boolean needResort = !Objects.equals(save.getSortcode(), entity.getSortcode());
        boolean orgChanged = !Objects.equals(oldOrgid, entity.getOrgid());
        checkCodeUnique(entity.getId(), entity.getCode());
        normalize(entity);
        checkRefs(entity);
        // 白名单复制（GRADEID 不在列——派生字段由 deriveGrade 强制写入，规则 11）
        save.setName(entity.getName());
        save.setCode(entity.getCode());
        save.setOrgid(entity.getOrgid());
        save.setSeriesid(entity.getSeriesid());
        save.setLevelid(entity.getLevelid());
        save.setDutyid(entity.getDutyid());
        save.setHeadcount(entity.getHeadcount());
        save.setSortcode(entity.getSortcode());
        save.setState(entity.getState());
        save.setNote(entity.getNote());
        deriveGrade(save);
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrPositionDao.update(save);
        if (orgChanged) {
            // 调出旧机构：旧机构剩余岗位收编断号；新机构按指定位插入（未指定则追加末尾）
            renumberGroup(oldOrgid);
            Integer targetSort = entity.getSortcode();
            int sort = (targetSort != null && targetSort >= 1)
                    ? targetSort : hrPositionDao.findByOrgId(save.getOrgid()).size();
            save.setSortcode(doSort(save.getId(), save.getOrgid(), sort));
        } else if (needResort && entity.getSortcode() != null) {
            // 同机构排序位变化：同组重排，避免 SORTCODE 重号
            save.setSortcode(doSort(save.getId(), oldOrgid, entity.getSortcode()));
        }
        return save;
    }

    @Transactional
    @Override
    public List<HrPosition> copyPositions(List<String> ids, String orgid) {
        // 目标机构校验（根节点 NONE 非实体机构，查不到自然报错）
        FarmExceptionUtils.throwNullEx(localOrgServiceImpl.getLocalOrgById(orgid), I18n.msg("目标机构不存在:?", orgid));
        List<HrPosition> news = new ArrayList<>();
        for (String id : ids) {
            HrPosition source = getPositionById(id);
            FarmExceptionUtils.throwNullEx(source, I18n.msg("岗位不存在:?", id));
            // 复制体：新编码（CODE 全局唯一不能沿用）、目标机构、状态一律启用；
            // SORTCODE 不带（insertPositionEntity 未指定时追加目标机构末尾）、GRADEID 由插入时按 LEVELID 派生
            HrPosition target = new HrPosition();
            target.setName(source.getName());
            target.setCode(genCopyCode());
            target.setOrgid(orgid);
            target.setSeriesid(source.getSeriesid());
            target.setLevelid(source.getLevelid());
            target.setDutyid(source.getDutyid());
            target.setHeadcount(source.getHeadcount());
            target.setState("1");
            target.setNote(source.getNote());
            news.add(insertPositionEntity(target));
            // 默认角色随岗复制（任职记录不复制）
            List<String> roleIds = new ArrayList<>();
            for (HrPositionRole mapping : hrPositionRoleServiceImpl.getByPosition(source.getId())) {
                roleIds.add(mapping.getRoleid());
            }
            if (!roleIds.isEmpty()) {
                hrPositionRoleServiceImpl.saveMappings(target.getId(), roleIds);
            }
        }
        return news;
    }

    /** 生成岗位编码：POS-+16位随机码（与前端 genCode 规则一致，撞码由 checkCodeUnique 报错整批回滚兜底） */
    private String genCopyCode() {
        return "POS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    @Transactional
    @Override
    public void delPosition(String id) {
        HrPosition save = getPositionById(id);
        FarmExceptionUtils.throwNullEx(save, I18n.msg("岗位不存在:?", id));
        // 引用保护（规则 9）：存在 STATE='1' 的任职记录（含历史，保住留痕链）禁止删除
        if (hrEmpPositionDao.countData(HrJobSeriesServiceImpl.refQuery("POSITIONID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该岗位已存在任职记录，不能删除:?", save.getName()));
        }
        // 逻辑删除岗位 + 同事务级联逻辑删默认角色映射
        save.setState("9");
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrPositionDao.update(save);
        hrPositionRoleServiceImpl.disableByPosition(id);
    }

    /** 空关联统一填 NONE */
    private void normalize(HrPosition entity) {
        if (StringUtils.isBlank(entity.getSeriesid())) {
            entity.setSeriesid("NONE");
        }
        if (StringUtils.isBlank(entity.getLevelid())) {
            entity.setLevelid("NONE");
        }
        if (StringUtils.isBlank(entity.getDutyid())) {
            entity.setDutyid("NONE");
        }
    }

    /** 校验序列/职务引用存在（NONE 放行；职级在 deriveGrade 中校验） */
    private void checkRefs(HrPosition entity) {
        if (!"NONE".equals(entity.getSeriesid())) {
            FarmExceptionUtils.throwNullEx(hrJobSeriesDao.findById(entity.getSeriesid()),
                    I18n.msg("岗位序列不存在:?", entity.getSeriesid()));
        }
        if (!"NONE".equals(entity.getDutyid())) {
            FarmExceptionUtils.throwNullEx(hrDutyDao.findById(entity.getDutyid()),
                    I18n.msg("职务不存在:?", entity.getDutyid()));
        }
    }

    /** 规则 11：GRADEID 派生——由 LEVELID 反查 hr_job_level.GRADEID 强制覆盖 */
    private void deriveGrade(HrPosition entity) {
        if ("NONE".equals(entity.getLevelid())) {
            entity.setGradeid("NONE");
            return;
        }
        HrJobLevel level = hrJobLevelDao.findById(entity.getLevelid());
        FarmExceptionUtils.throwNullEx(level, I18n.msg("默认职级不存在:?", entity.getLevelid()));
        entity.setGradeid(level.getGradeid());
    }

    /** CODE 全局唯一（STATE IN ('0','1') 参与校验，STATE='9' 可复用，规则 3.8） */
    private void checkCodeUnique(String excludeId, String code) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrPositionDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("岗位编码已存在:?", code));
        }
    }

    /**
     * 排序作用域内重排：把目标岗位移到 sort 指定位置（1 起），同机构 SORTCODE 从 1 连续重编号。
     * 重排走统一工具 FarmSortUtils，作用域=ORGID 同机构。
     *
     * @return 目标岗位重排后的 SORTCODE
     */
    private int doSort(String id, String orgId, Integer sort) {
        if (StringUtils.isBlank(id) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        String groupId = StringUtils.isBlank(orgId) ? "NONE" : orgId;
        List<HrPosition> siblings = hrPositionDao.findByOrgId(groupId);
        if (siblings.stream().noneMatch(node -> id.equals(node.getId()))) {
            throw new RuntimeException(I18n.msg("岗位不存在:?", id));
        }
        return FarmSortUtils.doSort(siblings, id, sort, HrPosition::getId, HrPosition::getSortcode,
                HrPosition::setSortcode, hrPositionDao::update);
    }

    /**
     * 同机构岗位按当前顺序从 1 连续重编号（岗位调出机构后收编断号用）
     */
    private void renumberGroup(String orgId) {
        String groupId = StringUtils.isBlank(orgId) ? "NONE" : orgId;
        FarmSortUtils.renumber(hrPositionDao.findByOrgId(groupId), HrPosition::getSortcode,
                HrPosition::setSortcode, hrPositionDao::update);
    }

    @Transactional
    @Override
    public void saveDefaultRoles(String positionId, List<String> roleKeyids) {
        HrPosition position = getPositionById(positionId);
        FarmExceptionUtils.throwNullEx(position, I18n.msg("岗位不存在:?", positionId));
        // KEYID→ROLEID 解析（角色选择器回调的是 KEYID，hr_position_role 存角色 ID）；
        // 解析失败显式报错，不静默跳过，避免"保存成功但实际少配"
        List<String> roleIds = new ArrayList<>();
        for (String keyid : roleKeyids == null ? List.<String>of() : roleKeyids) {
            Role role = roleServiceImpl.getRoleByKey(keyid);
            FarmExceptionUtils.throwNullEx(role, I18n.msg("角色不存在:?", keyid));
            if (!roleIds.contains(role.getId())) {
                roleIds.add(role.getId());
            }
        }
        hrPositionRoleServiceImpl.saveMappings(positionId, roleIds);
    }

    @Transactional
    @Override
    public int batchSaveDefaultRoles(List<String> positionIds, List<String> roleKeyids, String mode) {
        //命名与 roles/sync 对齐：replace=清理后添加（默认）/fill=增量添加
        String normalizedMode = mode == null ? "replace" : mode;
        if (!"replace".equals(normalizedMode) && !"fill".equals(normalizedMode)) {
            throw new RuntimeException(I18n.msg("非法的角色设置模式:?", mode));
        }
        boolean fill = "fill".equals(normalizedMode);
        //增量模式空追加无意义且容易误操作，显式拦截（replace 允许空=批量清空）
        if (fill && (roleKeyids == null || roleKeyids.isEmpty())) {
            throw new RuntimeException(I18n.msg("增量添加时角色列表不能为空"));
        }
        // KEYID→ROLEID 只解析一次（同单岗位保存：解析失败显式报错，不静默跳过）
        List<String> roleIds = new ArrayList<>();
        for (String keyid : roleKeyids == null ? List.<String>of() : roleKeyids) {
            Role role = roleServiceImpl.getRoleByKey(keyid);
            FarmExceptionUtils.throwNullEx(role, I18n.msg("角色不存在:?", keyid));
            if (!roleIds.contains(role.getId())) {
                roleIds.add(role.getId());
            }
        }
        int count = 0;
        //positionIds 去重（重复 id 会导致重复保存并虚增返回计数）
        for (String positionId : new LinkedHashSet<>(positionIds == null ? List.of() : positionIds)) {
            HrPosition position = getPositionById(positionId);
            FarmExceptionUtils.throwNullEx(position, I18n.msg("岗位不存在:?", positionId));
            if (fill) {
                hrPositionRoleServiceImpl.addMappings(positionId, roleIds);
            } else {
                hrPositionRoleServiceImpl.saveMappings(positionId, roleIds);
            }
            count++;
        }
        return count;
    }

    @Override
    public List<Role> getDefaultRoles(String positionId) {
        List<Role> roles = new ArrayList<>();
        for (HrPositionRole mapping : hrPositionRoleServiceImpl.getByPosition(positionId)) {
            Role role = roleServiceImpl.getRoleById(mapping.getRoleid());
            if (role != null) {
                roles.add(role);
            }
        }
        return roles;
    }

    @Transactional
    @Override
    public PositionSyncResultDto syncRolesToEmps(List<String> positionIds, String mode, boolean dryRun) {
        if (!"replace".equals(mode) && !"fill".equals(mode)) {
            throw new RuntimeException(I18n.msg("非法的同步模式:?", mode));
        }
        // 岗位校验 + 各岗位默认角色装载
        Map<String, List<String>> positionDefaultRoles = new HashMap<>();
        for (String positionId : positionIds) {
            HrPosition position = getPositionById(positionId);
            FarmExceptionUtils.throwNullEx(position, I18n.msg("岗位不存在:?", positionId));
            List<String> defaultRoleIds = new ArrayList<>();
            for (HrPositionRole mapping : hrPositionRoleServiceImpl.getByPosition(positionId)) {
                defaultRoleIds.add(mapping.getRoleid());
            }
            positionDefaultRoles.put(positionId, defaultRoleIds);
        }
        // 按用户聚合：同一用户在多个选中岗位任职只处理一次，应得角色=所属选中岗位默认角色并集
        Map<String, PositionSyncResultDto.UserSyncDetail> userAgg = new LinkedHashMap<>();
        Map<String, List<String>> userDefaultRoles = new HashMap<>();
        for (String positionId : positionIds) {
            for (HrEmpPosition emp : hrEmpPositionServiceImpl.getCurrentByPosition(positionId)) {
                String userkey = emp.getUserkey();
                PositionSyncResultDto.UserSyncDetail detail = userAgg.computeIfAbsent(userkey, k -> {
                    PositionSyncResultDto.UserSyncDetail d = new PositionSyncResultDto.UserSyncDetail();
                    d.setUserkey(k);
                    return d;
                });
                HrPosition position = getPositionById(positionId);
                if (!detail.getPositionNames().contains(position.getName())) {
                    detail.getPositionNames().add(position.getName());
                }
                List<String> union = userDefaultRoles.computeIfAbsent(userkey, k -> new ArrayList<>());
                for (String roleId : positionDefaultRoles.get(positionId)) {
                    if (!union.contains(roleId)) {
                        union.add(roleId);
                    }
                }
            }
        }
        PositionSyncResultDto result = new PositionSyncResultDto();
        result.setDryRun(dryRun);
        for (PositionSyncResultDto.UserSyncDetail detail : userAgg.values()) {
            String userkey = detail.getUserkey();
            List<String> existing = roleServiceImpl.getUserRoleIds(userkey);
            List<String> defaults = userDefaultRoles.get(userkey);
            List<String> adds = new ArrayList<>(defaults);
            adds.removeAll(existing);
            // replace=清空用户全部角色后写入默认角色并集（副岗/手工授予的角色一并清，预览明细人工把关）
            List<String> removes = new ArrayList<>();
            if ("replace".equals(mode)) {
                removes.addAll(existing);
                removes.removeAll(defaults);
            }
            if (!dryRun) {
                for (String roleId : removes) {
                    removeUserRole(userkey, roleId);
                }
                for (String roleId : adds) {
                    UserRole userRole = new UserRole();
                    userRole.setUserkey(userkey);
                    userRole.setRoleid(roleId);
                    userRoleServiceImpl.insertUserRoleEntity(userRole);
                }
            }
            result.setUserNum(result.getUserNum() + 1);
            result.setAddCount(result.getAddCount() + adds.size());
            result.setRemoveCount(result.getRemoveCount() + removes.size());
            detail.getAddRoles().addAll(toRoleBriefs(adds));
            detail.getRemoveRoles().addAll(toRoleBriefs(removes));
            LocalUser user = localUserServiceImpl.getLocalUserByLoginName(userkey);
            detail.setUsername(user == null ? userkey : user.getName());
            result.getDetails().add(detail);
        }
        return result;
    }

    /** 删除用户单个角色绑定（按 USERKEY+ROLEID 查行后按 ID 物理删） */
    private void removeUserRole(String userkey, String roleId) {
        for (UserRole row : userRoleServiceImpl.getUserRoles(DataQuery.getInstance()
                .addRule(new DBRule("USERKEY", userkey, "="))
                .addRule(new DBRule("ROLEID", roleId, "="))
                .setCount(false))) {
            userRoleServiceImpl.delUserRole(row.getId());
        }
    }

    private List<PositionSyncResultDto.RoleBrief> toRoleBriefs(List<String> roleIds) {
        List<PositionSyncResultDto.RoleBrief> briefs = new ArrayList<>();
        for (String roleId : roleIds) {
            PositionSyncResultDto.RoleBrief brief = new PositionSyncResultDto.RoleBrief();
            brief.setId(roleId);
            Role role = roleServiceImpl.getRoleById(roleId);
            brief.setName(role == null ? roleId : role.getName());
            briefs.add(brief);
        }
        return briefs;
    }

    private PositionSyncResultDto.RoleBrief roleBrief(String roleId) {
        PositionSyncResultDto.RoleBrief brief = new PositionSyncResultDto.RoleBrief();
        brief.setId(roleId);
        Role role = roleServiceImpl.getRoleById(roleId);
        brief.setName(role == null ? roleId : role.getName());
        return brief;
    }

    @Override
    public HrPosition getPositionById(String id) {
        return hrPositionDao.findById(id);
    }

    /** 批量岗位装配为 ID→实体 Map（缺失/已删 ID 自然缺席）；空入参短路不查库 */
    @Override
    public Map<String, HrPosition> findPositionsByIds(java.util.Collection<String> ids) {
        Map<String, HrPosition> map = new HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return map;
        }
        for (HrPosition p : hrPositionDao.findByIds(ids)) {
            map.put(p.getId(), p);
        }
        return map;
    }

    @Override
    public HrPosition getByCode(String code) {
        if (StringUtils.isBlank(code)) {
            return null;
        }
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code.trim(), "="))
                .addRule(new DBRule("STATE", "1", "="));
        query.setCount(false);
        List<HrPosition> list = hrPositionDao.queryData(query).getData(HrPosition.class);
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public List<HrPosition> getPositionList(DataQuery query) {
        return hrPositionDao.queryData(query.setCount(false)).getData(HrPosition.class);
    }

    @Override
    public DataResult searchPosition(DataQuery query) {
        return hrPositionDao.queryData(query);
    }

    @Override
    public int getPositionNum(DataQuery query) {
        return hrPositionDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrPositionDao.countData(query);
    }

    @Override
    public Map<String, Integer> countPositionsGroupByOrg() {
        return hrPositionDao.countPositionsGroupByOrg();
    }
}
