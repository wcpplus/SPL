package org.farm2.auth.service.impl;

import org.farm2.auth.dao.ActionsDao;
import org.farm2.auth.dao.RoleActionsDao;
import org.farm2.auth.dao.RoleDao;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.domain.Actions;
import org.farm2.auth.domain.Role;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * farm2.config.permission.default.roles 虚拟默认角色：
 * 仅在权限装配时合并默认角色授权的菜单动作，不写 user_role。
 */
@ExtendWith(MockitoExtension.class)
class ActionsDefaultRolesTest {

    @Mock private RoleActionsDao roleActionsDao;
    @Mock private UserRoleDao userRoleDao;
    @Mock private ActionsDao actionsDao;
    @Mock private RoleDao roleDao;
    @Mock private FarmParameter farmParameter;

    @InjectMocks private ActionsServiceImpl actionsService;

    private Actions actionNode(String id, String actions) {
        Actions node = new Actions();
        node.setId(id);
        node.setActions(actions);
        return node;
    }

    @Test
    void defaultRoleActionsAreMergedForUser() {
        when(userRoleDao.findRoleIdsByUserKey("u1")).thenReturn(List.of("r1"));
        when(farmParameter.getStringListParameter("farm2.config.permission.default.roles"))
                .thenReturn(List.of("ROLE-DEF"));
        when(farmParameter.getStringListParameter("farm2.config.permission.default.menus"))
                .thenReturn(List.of());
        Role defaultRole = new Role();
        defaultRole.setId("rDef");
        when(roleDao.findByKeyid("ROLE-DEF")).thenReturn(List.of(defaultRole));
        //含默认角色 rDef 时多返回其菜单授权 aDef
        when(roleActionsDao.findByRoleIds(any())).thenAnswer(inv -> {
            List<String> ids = inv.getArgument(0);
            return new java.util.ArrayList<>(ids.contains("rDef") ? List.of("a1", "aDef") : List.of("a1"));
        });
        when(actionsDao.findByMenuKeys(any())).thenReturn(new java.util.ArrayList<>());
        when(actionsDao.findByActionIds(any())).thenReturn(List.of(
                actionNode("a1", "ACT_A"), actionNode("aDef", "ACT_DEF")));

        List<String> keys = actionsService.getActionsKeysByUserKey("u1");

        assertTrue(keys.contains("ACT_A"));
        assertTrue(keys.contains("ACT_DEF"), "默认角色授权的动作应合并给所有用户");
    }

    @Test
    void noneOrInvalidDefaultRoleIsIgnored() {
        when(userRoleDao.findRoleIdsByUserKey("u1")).thenReturn(List.of("r1"));
        when(farmParameter.getStringListParameter("farm2.config.permission.default.roles"))
                .thenReturn(List.of("NONE", "ROLE-GHOST"));
        when(farmParameter.getStringListParameter("farm2.config.permission.default.menus"))
                .thenReturn(List.of());
        when(roleDao.findByKeyid("ROLE-GHOST")).thenReturn(List.of());
        when(roleActionsDao.findByRoleIds(any())).thenReturn(new java.util.ArrayList<>(List.of("a1")));
        when(actionsDao.findByMenuKeys(any())).thenReturn(new java.util.ArrayList<>());
        when(actionsDao.findByActionIds(any())).thenReturn(List.of(actionNode("a1", "ACT_A")));

        List<String> keys = actionsService.getActionsKeysByUserKey("u1");

        assertTrue(keys.contains("ACT_A"));
        assertFalse(keys.contains("ACT_DEF"));
    }

    @Test
    void virtualDefaultRolesExcludeOwnedAndInvalidAndDuplicates() {
        when(userRoleDao.findRoleIdsByUserKey("u1")).thenReturn(List.of("rDirect"));
        when(farmParameter.getStringListParameter("farm2.config.permission.default.roles"))
                .thenReturn(List.of("ROLE-DIRECT", "ROLE-VIRT", "NONE", "ROLE-GHOST", "ROLE-VIRT"));
        //默认角色里用户已直接拥有的角色
        Role directRole = new Role();
        directRole.setId("rDirect");
        directRole.setKeyid("ROLE-DIRECT");
        directRole.setName("已直接授予");
        when(roleDao.findByKeyid("ROLE-DIRECT")).thenReturn(List.of(directRole));
        //仅虚拟合并的角色（参数里重复两次，须去重）
        Role virtRole = new Role();
        virtRole.setId("rVirt");
        virtRole.setKeyid("ROLE-VIRT");
        virtRole.setName("全员默认");
        when(roleDao.findByKeyid("ROLE-VIRT")).thenReturn(List.of(virtRole));
        //无效 KEYID
        when(roleDao.findByKeyid("ROLE-GHOST")).thenReturn(List.of());

        List<FarmRole> virtual = actionsService.getVirtualDefaultRoles("u1");

        assertEquals(1, virtual.size(), "已拥有/NONE/无效/重复项均不计入，应恰好 1 个虚拟角色");
        assertEquals("rVirt", virtual.get(0).getId());
        assertEquals("ROLE-VIRT", virtual.get(0).getKey());
        assertEquals("全员默认", virtual.get(0).getName());
    }
}
