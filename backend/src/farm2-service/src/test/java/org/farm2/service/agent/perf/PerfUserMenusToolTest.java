package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.dto.MenusDto;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.service.inter.FarmUserServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 菜单工具：全部 FRAME /system 菜单、祖先名称命中、keyword 与 markdown 输出。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfUserMenusToolTest {

    @Mock
    private FarmUserServiceInter userService;

    private PerfUserMenusTool tool;
    private FarmUserContext user;
    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        tool = new PerfUserMenusTool(userService);
        user = new FarmUserContext();
        user.setLoginname("alice");
        ctx = new AiAgentToolContext(user, null);
    }

    @Test
    void keywordUser_matchesAncestorAndReturnsUserManagement() {
        MenusDto orgRoot = menu("用户机构", null,
                menu("用户管理", "/system/localuser"),
                menu("机构管理", "/system/localorg"));
        MenusDto perfRoot = menu("绩效管理", null,
                menu("目标确认", "/system/perfconfirm"));
        when(userService.getUserMenus(user, "FRAME")).thenReturn(List.of(orgRoot, perfRoot));

        String out = tool.execute("{\"keyword\":\"用户\"}", ctx);

        assertTrue(out.contains("[用户机构 / 用户管理](/system/localuser)"));
        assertTrue(out.contains("[用户机构 / 机构管理](/system/localorg)"));
        assertFalse(out.contains("/system/perfconfirm"));
        verify(userService).getUserMenus(user, "FRAME");
    }

    @Test
    void keywordAppeal_filtersAcrossAllDomains() {
        MenusDto root = menu("绩效管理", null,
                menu("目标确认", "/system/perfconfirm"),
                menu("申诉受理", "/system/perfappealreceipt"));
        when(userService.getUserMenus(user, "FRAME")).thenReturn(List.of(root));

        String out = tool.execute("{\"keyword\":\"申诉\"}", ctx);
        assertTrue(out.contains("申诉受理"));
        assertFalse(out.contains("目标确认"));
    }

    @Test
    void blankKeyword_listsAllSystemMenus() {
        MenusDto root = menu("系统设置", null,
                menu("角色管理", "/system/role"),
                menu("流程中心", "/system/flowcenter/flowmine"));
        when(userService.getUserMenus(user, "FRAME")).thenReturn(List.of(root));

        String out = tool.execute("{}", ctx);
        assertTrue(out.contains("/system/role"));
        assertTrue(out.contains("/system/flowcenter/flowmine"));
    }

    @Test
    void noMenus_returnsEmptyState() {
        when(userService.getUserMenus(user, "FRAME")).thenReturn(List.of());
        assertTrue(tool.execute("{}", ctx).contains("未查询到"));
    }

    private static MenusDto menu(String name, String key, MenusDto... children) {
        MenusDto dto = new MenusDto();
        dto.setName(name);
        dto.setMenukey(key);
        dto.setChildren(List.of(children));
        return dto;
    }
}
