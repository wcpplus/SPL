package org.farm2.hr.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.auth.domain.Role;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.domain.HrPositionRole;
import org.farm2.hr.dto.PositionSyncResultDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HrPositionServiceImpl.copyPositions 复制语义：
 * 新 ID/新编码（POS- 前缀）、挂目标机构、状态一律启用、SORTCODE 追加末尾、默认角色随岗复制；
 * 目标机构/源岗位不存在时整批报错（事务回滚）。
 */
@ExtendWith(MockitoExtension.class)
class HrPositionServiceImplTest {

    @Mock private HrPositionDao hrPositionDao;
    @Mock private HrPositionRoleServiceInter hrPositionRoleServiceImpl;
    @Mock private org.farm2.auth.service.RoleServiceInter roleServiceImpl;
    @Mock private UserRoleServiceInter userRoleServiceImpl;
    @Mock private HrEmpPositionServiceInter hrEmpPositionServiceImpl;
    @Mock private org.farm2.luser.service.LocalUserServiceInter localUserServiceImpl;
    @Mock private LocalOrgServiceInter localOrgServiceImpl;
    @InjectMocks private HrPositionServiceImpl service;

    @BeforeEach
    void setUp() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("admin");
        user.setName("管理员");
        FarmUserContextLoader.put(user);
    }

    /** 源岗位（停用态，验证复制后一律启用；全 NONE 关联避开维度 DAO 桩） */
    private HrPosition source(String id) {
        HrPosition p = new HrPosition();
        p.setId(id);
        p.setName("人事专员");
        p.setCode("SRC-" + id);
        p.setOrgid("orgSrc");
        p.setSeriesid("NONE");
        p.setLevelid("NONE");
        p.setDutyid("NONE");
        p.setHeadcount(3);
        p.setState("0");
        p.setNote("岗位职责");
        return p;
    }

    /** 公共桩：编码唯一校验放行 + insert 捕获新岗位（模拟 SuperDao.insert 的主键生成；findByOrgId 排序作用域需含新岗位） */
    private List<HrPosition> stubInsertPath() {
        when(hrPositionDao.countData(any())).thenReturn(0);
        List<HrPosition> inserted = new ArrayList<>();
        doAnswer(inv -> {
            HrPosition entity = inv.getArgument(0);
            FarmUUID.to(entity, "ID");
            inserted.add(entity);
            return null;
        }).when(hrPositionDao).insert(any(HrPosition.class));
        when(hrPositionDao.findByOrgId("orgTarget")).thenReturn(inserted);
        return inserted;
    }

    @Test
    void copyGeneratesNewPositionAndClonesRoles() {
        when(localOrgServiceImpl.getLocalOrgById("orgTarget")).thenReturn(new LocalOrg());
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));
        stubInsertPath();
        //源岗位默认角色
        HrPositionRole r1 = new HrPositionRole();
        r1.setRoleid("role1");
        HrPositionRole r2 = new HrPositionRole();
        r2.setRoleid("role2");
        when(hrPositionRoleServiceImpl.getByPosition("pos1")).thenReturn(List.of(r1, r2));

        List<HrPosition> news = service.copyPositions(List.of("pos1"), "orgTarget");

        assertEquals(1, news.size());
        HrPosition copied = news.get(0);
        assertNotEquals("pos1", copied.getId());
        assertTrue(copied.getCode().startsWith("POS-"), "复制生成新编码");
        assertEquals(20, copied.getCode().length());
        assertEquals("orgTarget", copied.getOrgid());
        assertEquals("1", copied.getState());//源岗位停用，复制后一律启用
        assertEquals("人事专员", copied.getName());
        assertEquals(3, copied.getHeadcount());
        assertEquals("NONE", copied.getSeriesid());
        assertEquals("NONE", copied.getGradeid());//NONE 职级派生 NONE 职等
        //默认角色随岗复制
        verify(hrPositionRoleServiceImpl).saveMappings(eq(copied.getId()), eq(List.of("role1", "role2")));
    }

    @Test
    void copySkipsRoleMappingWhenSourceHasNone() {
        when(localOrgServiceImpl.getLocalOrgById("orgTarget")).thenReturn(new LocalOrg());
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));
        stubInsertPath();
        when(hrPositionRoleServiceImpl.getByPosition("pos1")).thenReturn(List.of());

        service.copyPositions(List.of("pos1"), "orgTarget");

        verify(hrPositionRoleServiceImpl, never()).saveMappings(any(), any());
    }

    @Test
    void copyFailsWhenTargetOrgMissing() {
        when(localOrgServiceImpl.getLocalOrgById("badOrg")).thenReturn(null);

        assertThrows(RuntimeException.class, () -> service.copyPositions(List.of("pos1"), "badOrg"));

        verify(hrPositionDao, never()).insert(any(HrPosition.class));
    }

    @Test
    void copyFailsWhenSourcePositionMissing() {
        when(localOrgServiceImpl.getLocalOrgById("orgTarget")).thenReturn(new LocalOrg());
        when(hrPositionDao.findById("gone")).thenReturn(null);

        assertThrows(RuntimeException.class, () -> service.copyPositions(List.of("gone"), "orgTarget"));

        verify(hrPositionDao, never()).insert(any(HrPosition.class));
    }

    //---------------- syncRolesToEmps ----------------

    /** 公共桩：岗位默认角色 A/B，在岗用户 u1（已有 B、多余 C） */
    private void stubSyncPath() {
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));
        HrPositionRole a = new HrPositionRole();
        a.setRoleid("roleA");
        HrPositionRole b = new HrPositionRole();
        b.setRoleid("roleB");
        when(hrPositionRoleServiceImpl.getByPosition("pos1")).thenReturn(List.of(a, b));
        HrEmpPosition emp = new HrEmpPosition();
        emp.setUserkey("u1");
        when(hrEmpPositionServiceImpl.getCurrentByPosition("pos1")).thenReturn(List.of(emp));
        when(roleServiceImpl.getUserRoleIds("u1")).thenReturn(List.of("roleB", "roleC"));
        Role roleA = new Role();
        roleA.setName("角色A");
        when(roleServiceImpl.getRoleById("roleA")).thenReturn(roleA);
        //角色C 仅 replace 模式清理时富化（fill 用例不触达，lenient）
        Role roleC = new Role();
        roleC.setName("角色C");
        org.mockito.Mockito.lenient().when(roleServiceImpl.getRoleById("roleC")).thenReturn(roleC);
        org.mockito.Mockito.lenient().when(localUserServiceImpl.getLocalUserByLoginName("u1")).thenReturn(null);
    }

    @Test
    void syncFillAddsMissingOnly() {
        stubSyncPath();

        PositionSyncResultDto r = service.syncRolesToEmps(List.of("pos1"), "fill", false);

        assertEquals(1, r.getUserNum());
        assertEquals(1, r.getAddCount());//只缺 roleA
        assertEquals(0, r.getRemoveCount());//fill 不清理
        verify(userRoleServiceImpl).insertUserRoleEntity(
                argThat(ur -> "u1".equals(ur.getUserkey()) && "roleA".equals(ur.getRoleid())));
        verify(userRoleServiceImpl, never()).delUserRole(any());
    }

    @Test
    void syncAggregatesUserAcrossPositions() {
        //两个岗位（人事专员默认 A/B、招聘专员默认 C），同一用户 u1 均在岗（已有 B、多余 D）
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));//人事专员
        HrPosition pos2 = source("pos2");
        pos2.setName("招聘专员");
        when(hrPositionDao.findById("pos2")).thenReturn(pos2);
        HrPositionRole a = new HrPositionRole();
        a.setRoleid("roleA");
        HrPositionRole b = new HrPositionRole();
        b.setRoleid("roleB");
        when(hrPositionRoleServiceImpl.getByPosition("pos1")).thenReturn(List.of(a, b));
        HrPositionRole c = new HrPositionRole();
        c.setRoleid("roleC");
        when(hrPositionRoleServiceImpl.getByPosition("pos2")).thenReturn(List.of(c));
        HrEmpPosition emp = new HrEmpPosition();
        emp.setUserkey("u1");
        when(hrEmpPositionServiceImpl.getCurrentByPosition("pos1")).thenReturn(List.of(emp));
        when(hrEmpPositionServiceImpl.getCurrentByPosition("pos2")).thenReturn(List.of(emp));
        when(roleServiceImpl.getUserRoleIds("u1")).thenReturn(List.of("roleB", "roleD"));
        Role roleA = new Role();
        roleA.setName("角色A");
        when(roleServiceImpl.getRoleById("roleA")).thenReturn(roleA);
        Role roleC = new Role();
        roleC.setName("角色C");
        when(roleServiceImpl.getRoleById("roleC")).thenReturn(roleC);
        Role roleD = new Role();
        roleD.setName("角色D");
        when(roleServiceImpl.getRoleById("roleD")).thenReturn(roleD);
        when(localUserServiceImpl.getLocalUserByLoginName("u1")).thenReturn(null);

        PositionSyncResultDto r = service.syncRolesToEmps(List.of("pos1", "pos2"), "replace", false);

        //同一用户只处理一次，应得=并集 A/B/C：补 A、C，清 D
        assertEquals(1, r.getUserNum());
        assertEquals(2, r.getAddCount());
        assertEquals(1, r.getRemoveCount());
        PositionSyncResultDto.UserSyncDetail d = r.getDetails().get(0);
        assertEquals(List.of("人事专员", "招聘专员"), d.getPositionNames());
        assertEquals("u1", d.getUsername());
        verify(userRoleServiceImpl).insertUserRoleEntity(argThat(ur -> "roleA".equals(ur.getRoleid())));
        verify(userRoleServiceImpl).insertUserRoleEntity(argThat(ur -> "roleC".equals(ur.getRoleid())));
        verify(userRoleServiceImpl, never()).insertUserRoleEntity(argThat(ur -> "roleB".equals(ur.getRoleid())));//已有不重插
    }

    @Test
    void syncReplaceClearsExtras() {
        stubSyncPath();
        UserRole rowC = new UserRole();
        rowC.setId("urC");
        when(userRoleServiceImpl.getUserRoles(any(DataQuery.class))).thenReturn(List.of(rowC));

        PositionSyncResultDto r = service.syncRolesToEmps(List.of("pos1"), "replace", false);

        assertEquals(1, r.getUserNum());
        assertEquals(1, r.getAddCount());//补 roleA
        assertEquals(1, r.getRemoveCount());//清 roleC
        assertEquals("角色C", r.getDetails().get(0).getRemoveRoles().get(0).getName());
        assertEquals("u1", r.getDetails().get(0).getUsername());//本地用户不存在回退账号
        verify(userRoleServiceImpl).delUserRole("urC");
        verify(userRoleServiceImpl).insertUserRoleEntity(argThat(ur -> "roleA".equals(ur.getRoleid())));
    }

    @Test
    void syncDryRunWritesNothing() {
        stubSyncPath();

        PositionSyncResultDto r = service.syncRolesToEmps(List.of("pos1"), "replace", true);

        assertTrue(r.isDryRun());
        assertEquals(1, r.getAddCount());
        assertEquals(1, r.getRemoveCount());
        verify(userRoleServiceImpl, never()).insertUserRoleEntity(any());
        verify(userRoleServiceImpl, never()).delUserRole(any());
    }

    @Test
    void syncRejectsInvalidMode() {
        assertThrows(RuntimeException.class, () -> service.syncRolesToEmps(List.of("pos1"), "xxx", false));

        verify(userRoleServiceImpl, never()).insertUserRoleEntity(any());
    }

    @Test
    void syncFailsWhenPositionMissing() {
        when(hrPositionDao.findById("gone")).thenReturn(null);

        assertThrows(RuntimeException.class, () -> service.syncRolesToEmps(List.of("gone"), "fill", false));
    }

    @Test
    void batchFillAppendsMappingsWithoutReplace() {
        Role role = new Role();
        role.setId("rid1");
        when(roleServiceImpl.getRoleByKey("K1")).thenReturn(role);
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));

        int n = service.batchSaveDefaultRoles(List.of("pos1"), List.of("K1"), "fill");

        assertEquals(1, n);
        verify(hrPositionRoleServiceImpl).addMappings("pos1", List.of("rid1"));
        verify(hrPositionRoleServiceImpl, never()).saveMappings(any(), any());
    }

    @Test
    void batchFillRejectsEmptyRoleList() {
        assertThrows(RuntimeException.class,
                () -> service.batchSaveDefaultRoles(List.of("pos1"), List.of(), "fill"));

        verify(hrPositionRoleServiceImpl, never()).addMappings(any(), any());
        verify(hrPositionRoleServiceImpl, never()).saveMappings(any(), any());
    }

    @Test
    void batchNullModeDefaultsToReplaceAndAllowsEmpty() {
        when(hrPositionDao.findById("pos1")).thenReturn(source("pos1"));

        int n = service.batchSaveDefaultRoles(List.of("pos1"), List.of(), null);

        assertEquals(1, n);
        verify(hrPositionRoleServiceImpl).saveMappings("pos1", List.of());
        verify(hrPositionRoleServiceImpl, never()).addMappings(any(), any());
    }

    @Test
    void batchRejectsInvalidMode() {
        assertThrows(RuntimeException.class,
                () -> service.batchSaveDefaultRoles(List.of("pos1"), List.of("K1"), "xxx"));

        verify(hrPositionRoleServiceImpl, never()).addMappings(any(), any());
        verify(hrPositionRoleServiceImpl, never()).saveMappings(any(), any());
    }

    //------------ F2a-1 批量岗位查询：Map 装配/缺失键缺席/空入参短路 ------------

    @Test
    void findPositionsByIds_mapsAndAbsentKeySkipped() {
        when(hrPositionDao.findByIds(any())).thenReturn(List.of(source("p1"), source("p2")));

        Map<String, HrPosition> r = service.findPositionsByIds(List.of("p1", "p2", "p3"));

        assertEquals(2, r.size());
        assertEquals("p1", r.get("p1").getId());
        assertNull(r.get("p3"), "缺失/已删 ID 不在 Map 中");
    }

    @Test
    void findPositionsByIds_emptyInputShortCircuit() {
        assertTrue(service.findPositionsByIds(List.of()).isEmpty());
        verify(hrPositionDao, never()).findByIds(any());
    }
}
