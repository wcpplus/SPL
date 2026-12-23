package org.farm2.hr.controller;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.hr.dto.profile.ProfileValueSaveDto;
import org.farm2.hr.dto.profile.ProfileViewDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.dto.LocalContactDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 档案端点内嵌联系方式的条件鉴权（v0.17.0）：
 * 读——无 localContacts.query 则剥离 contacts；写——contacts 非 null 需任一维护权限；
 * contacts=null（流程档案动作/Excel 导入）不额外要求；Face 缺席（模块级场景）不阻断。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HrEmpProfileControllerPermissionTest {

    @Mock private HrEmpProfileServiceInter profileService;
    @Mock private ActionPermissionFace face;

    private HrEmpProfileController controller;

    @BeforeEach
    void setUp() {
        controller = new HrEmpProfileController(profileService);
        ProfileViewDto view = new ProfileViewDto();
        view.setContacts(List.of(new LocalContactDto()));
        when(profileService.getProfile(anyString())).thenReturn(view);
    }

    @Test
    void getStripsContactsWithoutQueryPermission() {
        ReflectionTestUtils.setField(controller, "actionPermissionFace", face);
        //自助门控：本用例测联系方式剥离，给 HR 查询权放行（无登录上下文，否则先抛"只能查看本人档案"）
        when(face.has("hrEmpProfile.query")).thenReturn(true);
        when(face.has("localContacts.query")).thenReturn(false);
        ProfileViewDto view = (ProfileViewDto) controller.getProfile("qa01").getData();
        assertNull(view.getContacts(), "无联系方式查询权限不应下发 contacts");
    }

    @Test
    void getKeepsContactsWithPermission() {
        ReflectionTestUtils.setField(controller, "actionPermissionFace", face);
        when(face.has("hrEmpProfile.query")).thenReturn(true);
        when(face.has("localContacts.query")).thenReturn(true);
        ProfileViewDto view = (ProfileViewDto) controller.getProfile("qa01").getData();
        assertEquals(1, view.getContacts().size());
    }

    @Test
    void getWithoutFaceImplementationKeepsContacts() {
        //无 main 模块（Face 缺席）时不阻断，保持模块自治可用
        ProfileViewDto view = (ProfileViewDto) controller.getProfile("qa01").getData();
        assertEquals(1, view.getContacts().size());
    }

    @Test
    void saveWithContactsRequiresManagePermission() {
        ReflectionTestUtils.setField(controller, "actionPermissionFace", face);
        when(face.has(anyString())).thenReturn(false);
        ProfileValueSaveDto dto = new ProfileValueSaveDto();
        dto.setUserkey("qa01");
        dto.setContacts(List.of());
        assertThrows(RuntimeException.class, () -> controller.saveProfile(dto));
        verify(profileService, never()).saveProfile(any());
    }

    @Test
    void saveWithContactsAllowedWhenAnyManagePermission() {
        ReflectionTestUtils.setField(controller, "actionPermissionFace", face);
        when(face.has("hrEmpProfile.edit")).thenReturn(true);
        when(face.has(anyString(), anyString(), anyString())).thenReturn(true);
        ProfileValueSaveDto dto = new ProfileValueSaveDto();
        dto.setUserkey("qa01");
        dto.setContacts(List.of());
        assertDoesNotThrow(() -> controller.saveProfile(dto));
        verify(profileService).saveProfile(dto);
    }

    @Test
    void saveWithoutContactsSkipsPermissionCheck() {
        ReflectionTestUtils.setField(controller, "actionPermissionFace", face);
        //给 HR 编辑权过自助门控；三参（联系方式维护）一律拒绝：contacts=null 时不应检查维护权限（流程动作/Excel 导入路径）
        when(face.has("hrEmpProfile.edit")).thenReturn(true);
        when(face.has(anyString(), anyString(), anyString())).thenReturn(false);
        ProfileValueSaveDto dto = new ProfileValueSaveDto();
        dto.setUserkey("qa01");
        dto.setContacts(null);
        assertDoesNotThrow(() -> controller.saveProfile(dto));
        verify(profileService).saveProfile(dto);
    }
}
