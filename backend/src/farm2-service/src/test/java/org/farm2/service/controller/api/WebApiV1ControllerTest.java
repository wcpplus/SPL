package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.utils.FarmIpUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.dto.api.ApiTicketDto;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 开放令牌/票据控制器单测：重点守护 SSO 票据接口的空指针修复——
 * 目标用户不存在时给明确中文错误，而非 NPE 被全局异常兜底。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1ControllerTest {

    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private HttpServletRequest request;
    @Mock
    private FarmCaches cache;

    private WebApiV1Controller controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1Controller();
        ReflectionTestUtils.setField(controller, "localUserServiceImpl", localUserService);
    }

    private LocalUser apiCaller() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        user.setIps("");
        return user;
    }

    /** 统一搭好令牌缓存与静态依赖（FarmIpUtils 静态 mock 默认空实现即放行 IP 校验） */
    private void mockTokenChain(MockedStatic<FarmSkcApiUtils> skc,
                                MockedStatic<FarmCaches> caches,
                                MockedStatic<FarmIpUtils> ip) {
        skc.when(() -> FarmSkcApiUtils.getBearerToken(request)).thenReturn("TOKEN-x");
        caches.when(FarmCaches::getInstance).thenReturn(cache);
        when(cache.getCacheData(anyString(), any(FarmCacheKeys.class))).thenReturn(apiCaller());
    }

    @Test
    void ticket_targetUserNotFound_explicitErrorInsteadOfNpe() {
        when(localUserService.getLocalUserByLoginName("ghost")).thenReturn(null);
        KeyValueDto body = new KeyValueDto();
        body.setKey("ghost");
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmCaches> caches = mockStatic(FarmCaches.class);
             MockedStatic<FarmIpUtils> ip = mockStatic(FarmIpUtils.class)) {
            mockTokenChain(skc, caches, ip);

            RuntimeException ex = assertThrows(RuntimeException.class, () -> controller.ticket(body, request));
            assertTrue(ex.getMessage().contains("目标用户不存在"));
            //未签发任何票据
            verify(cache, never()).putCacheData(anyString(), any(), any(FarmCacheKeys.class));
        }
    }

    @Test
    void ticket_targetUserBadState_stateError() {
        LocalUser target = new LocalUser();
        target.setLoginname("frozen");
        target.setState("8");
        target.setType("1");
        when(localUserService.getLocalUserByLoginName("frozen")).thenReturn(target);
        KeyValueDto body = new KeyValueDto();
        body.setKey("frozen");
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmCaches> caches = mockStatic(FarmCaches.class);
             MockedStatic<FarmIpUtils> ip = mockStatic(FarmIpUtils.class)) {
            mockTokenChain(skc, caches, ip);

            RuntimeException ex = assertThrows(RuntimeException.class, () -> controller.ticket(body, request));
            assertTrue(ex.getMessage().contains("登录用户状态异常"));
        }
    }

    @Test
    void ticket_validUser_issuesOneTimeTicket() {
        LocalUser target = new LocalUser();
        target.setLoginname("zhangsan");
        target.setState("1");
        target.setType("1");
        when(localUserService.getLocalUserByLoginName("zhangsan")).thenReturn(target);
        KeyValueDto body = new KeyValueDto();
        body.setKey("zhangsan");
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmCaches> caches = mockStatic(FarmCaches.class);
             MockedStatic<FarmIpUtils> ip = mockStatic(FarmIpUtils.class)) {
            mockTokenChain(skc, caches, ip);

            FarmResponseResult resp = controller.ticket(body, request);

            assertEquals(1, resp.getCode());
            ApiTicketDto data = assertInstanceOf(ApiTicketDto.class, resp.getData());
            assertTrue(data.getTicket().startsWith("TICKET-"));
            assertEquals(300, data.getExpiresIn());
            assertEquals("zhangsan", data.getUserKey());
        }
    }
}
