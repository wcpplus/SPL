package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiUserDto;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.web.FarmResponseResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 开放用户接口控制器单测：重点守护 /user/del 的空指针修复——
 * 用户不存在时返回明确中文错误，而非 NPE 被全局异常兜底成通用报错。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1UserControllerTest {

    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private LocalOrgServiceInter localOrgService;
    @Mock
    private HttpServletRequest request;

    private WebApiV1UserController controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1UserController();
        ReflectionTestUtils.setField(controller, "localUserServiceImpl", localUserService);
        ReflectionTestUtils.setField(controller, "localOrgServiceImpl", localOrgService);
    }

    private LocalUser apiUser() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        return user;
    }

    private ApiUserDto body(String loginName) {
        ApiUserDto dto = new ApiUserDto();
        dto.setLoginName(loginName);
        return dto;
    }

    @Test
    void del_userNotFound_explicitErrorInsteadOfNpe() {
        when(localUserService.getLocalUserByLoginName("ghost")).thenReturn(null);
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.del(body("ghost"), request);

            assertEquals(0, resp.getCode());
            assertTrue(resp.getMsg().contains("用户不存在"));
            verify(localUserService, never()).delLocalUserBylogic(anyString());
        }
    }

    @Test
    void del_ownerMismatch_permissionError() {
        LocalUser dbUser = new LocalUser();
        dbUser.setId("id-1");
        dbUser.setEuserkey("other-creator");
        when(localUserService.getLocalUserByLoginName("zhangsan")).thenReturn(dbUser);
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.del(body("zhangsan"), request);

            assertEquals(0, resp.getCode());
            assertEquals("无权限删除该用户", resp.getMsg());
            verify(localUserService, never()).delLocalUserBylogic(anyString());
        }
    }

    @Test
    void del_ownerMatch_logicDelete() {
        LocalUser dbUser = new LocalUser();
        dbUser.setId("id-1");
        dbUser.setEuserkey("api001");
        when(localUserService.getLocalUserByLoginName("zhangsan")).thenReturn(dbUser);
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.del(body("zhangsan"), request);

            assertEquals(1, resp.getCode());
            verify(localUserService).delLocalUserBylogic("id-1");
        }
    }
}
