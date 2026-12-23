package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiOrgQueryDto;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 开放机构查询控制器单测：code 精确/全量分页两态、逻辑删除排除规则、
 * 响应字段裁剪（不外露 TREECODE/审计账号/备注）、鉴权异常安全收口。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1OrgControllerTest {

    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private LocalOrgServiceInter localOrgService;
    @Mock
    private HttpServletRequest request;

    private WebApiV1OrgController controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1OrgController();
        ReflectionTestUtils.setField(controller, "localUserServiceImpl", localUserService);
        ReflectionTestUtils.setField(controller, "localOrgServiceImpl", localOrgService);
    }

    private LocalUser apiUser() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        return user;
    }

    /** 模拟 dao 返回的大写列 Map，故意带足应被裁剪的内部列 */
    private Map<String, Object> rawOrgRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", "org-id-1");
        row.put("CODE", "D001");
        row.put("NAME", "总部");
        row.put("STATE", "1");
        row.put("PARENTID", "NONE");
        row.put("SOURCE", "WECOM");
        row.put("SORTCODE", 1);
        row.put("TREECODE", "001/002");
        row.put("CUSERKEY", "api002");
        row.put("EUSERKEY", "api002");
        row.put("NOTE", "内部备注");
        return row;
    }

    private DBRule findRule(DataQuery query, String key) {
        return query.getRules().stream()
                .filter(r -> r instanceof DBRule d && d.getKey().equals(key))
                .map(r -> (DBRule) r)
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少查询规则:" + key));
    }

    @Test
    void query_withCode_appliesExactCodeAndSoftDeleteRule_andStripsInternalColumns() {
        when(localOrgService.searchLocalOrg(any())).thenAnswer(inv -> {
            DataQuery q = inv.getArgument(0);
            return new DataResult(List.of(rawOrgRow()), q.getPage(), q.getPageSize(), 1);
        });
        ApiOrgQueryDto dto = new ApiOrgQueryDto();
        dto.setCode(" D001 ");
        dto.setPage(2);
        dto.setPagesize(50);

        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.query(dto, request);

            assertEquals(1, resp.getCode());
            DataResult data = (DataResult) resp.getData();
            assertEquals(1, data.getTotalSize());
            Map<String, Object> view = data.getData().get(0);
            //白名单最小字段集，内部列全部裁掉
            assertEquals(Set.of("id", "code", "name", "state", "parentId", "source", "sortcode"),
                    view.keySet());
            assertEquals("org-id-1", view.get("id"));
            assertEquals("D001", view.get("code"));
            assertEquals("NONE", view.get("parentId"));

            ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
            org.mockito.Mockito.verify(localOrgService).searchLocalOrg(captor.capture());
            DataQuery q = captor.getValue();
            //code 去空白精确匹配；逻辑删除硬排除；分页透传
            assertEquals("D001", findRule(q, "CODE").getValue());
            DBRule stateRule = findRule(q, "STATE");
            assertEquals("9", stateRule.getValue());
            assertEquals("!=", stateRule.getCompara());
            assertEquals(2, q.getPage());
            assertEquals(50, q.getPageSize());
        }
    }

    @Test
    void query_noCodeAndOversizedPage_fullScanWithCappedPageSize() {
        when(localOrgService.searchLocalOrg(any())).thenAnswer(inv -> {
            DataQuery q = inv.getArgument(0);
            return new DataResult(List.of(), q.getPage(), q.getPageSize(), 0);
        });

        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            ApiOrgQueryDto dto = new ApiOrgQueryDto();
            dto.setPagesize(9999);

            FarmResponseResult resp = controller.query(dto, request);

            assertEquals(1, resp.getCode());
            ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
            org.mockito.Mockito.verify(localOrgService).searchLocalOrg(captor.capture());
            DataQuery q = captor.getValue();
            //无 code 规则；页码兜底 1；页大小截断 200
            assertTrue(q.getRules().stream().noneMatch(r -> r instanceof DBRule d && d.getKey().equals("CODE")));
            assertEquals(1, q.getPage());
            assertEquals(200, q.getPageSize());
            assertEquals("9", findRule(q, "STATE").getValue());
        }
    }

    @Test
    void query_nullBody_safeDefaultWithoutError() {
        when(localOrgService.searchLocalOrg(any())).thenAnswer(inv -> {
            DataQuery q = inv.getArgument(0);
            return new DataResult(List.of(), q.getPage(), q.getPageSize(), 0);
        });

        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.query(null, request);

            //空请求体=全量分页查询，不是请求级失败
            assertEquals(1, resp.getCode());
            assertTrue(((DataResult) resp.getData()).getData().isEmpty());
        }
    }

    @Test
    void query_ipDenied_safeEnvelopeWithErrorCodeWithoutLeakingIp() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            FarmResponseResult resp = controller.query(new ApiOrgQueryDto(), request);

            assertEquals(0, resp.getCode());
            assertEquals("IP_DENIED", ((Map<?, ?>) resp.getData()).get("errorCode"));
            assertFalse(resp.getMsg().contains("10.0.0.99"));
        }
    }

    @Test
    void query_badTokenAndUnexpectedException_safeEnvelopesWithErrorCodes() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid token:TOKEN-secret123"));

            FarmResponseResult tokenResp = controller.query(new ApiOrgQueryDto(), request);
            assertEquals(0, tokenResp.getCode());
            assertEquals("AUTH_FAILED", ((Map<?, ?>) tokenResp.getData()).get("errorCode"));
            assertFalse(tokenResp.getMsg().contains("TOKEN-secret123"));
        }
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            when(localOrgService.searchLocalOrg(any()))
                    .thenThrow(new RuntimeException("db password=root leaked"));

            FarmResponseResult genericResp = controller.query(new ApiOrgQueryDto(), request);
            assertEquals(0, genericResp.getCode());
            assertEquals("INTERNAL_ERROR", ((Map<?, ?>) genericResp.getData()).get("errorCode"));
            assertFalse(genericResp.getMsg().contains("password"));
        }
    }

    @Test
    void query_messageCarryingIpSubstring_notMisclassifiedAsIpDenied() {
        //"multiple" 含 "ip" 子串：旧 contains("ip") 嗅探会误报 IP 拒绝；精确短语分类后必须归通用错误
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            when(localOrgService.searchLocalOrg(any()))
                    .thenThrow(new RuntimeException("Result had multiple rows for code"));

            FarmResponseResult resp = controller.query(new ApiOrgQueryDto(), request);

            assertEquals("INTERNAL_ERROR", ((Map<?, ?>) resp.getData()).get("errorCode"));
            assertFalse(resp.getMsg().contains("IP"));
        }
    }

    @Test
    void query_missingAuthorizationHeader_classifiedAsAuthFailed() {
        //无 Authorization 头的真实措辞不含 "token"，旧嗅探会滑落到通用错误，现应正确归鉴权失败
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Missing or invalid Authorization header"));

            FarmResponseResult resp = controller.query(new ApiOrgQueryDto(), request);

            assertEquals("AUTH_FAILED", ((Map<?, ?>) resp.getData()).get("errorCode"));
        }
    }

    @Test
    void query_appliesSortAndKeepsDisabledOrgAndDuplicateCodes() {
        Map<String, Object> disabled = rawOrgRow();
        disabled.put("ID", "org-disabled");
        disabled.put("CODE", "DUP");
        disabled.put("STATE", "0");
        Map<String, Object> duplicate = rawOrgRow();
        duplicate.put("ID", "org-dup-2");
        duplicate.put("CODE", "DUP");
        when(localOrgService.searchLocalOrg(any())).thenAnswer(inv -> {
            DataQuery q = inv.getArgument(0);
            return new DataResult(List.of(disabled, duplicate), q.getPage(), q.getPageSize(), 2);
        });
        ApiOrgQueryDto dto = new ApiOrgQueryDto();
        dto.setCode("DUP");

        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.query(dto, request);

            DataResult data = (DataResult) resp.getData();
            //同 code 多行全部返回、停用行保留并回显 state=0（软删 9 才由 SQL 规则排除）
            assertEquals(2, data.getTotalSize());
            assertEquals("0", data.getData().get(0).get("state"));
            assertEquals(Set.of("org-disabled", "org-dup-2"),
                    data.getData().stream().map(r -> r.get("id")).collect(java.util.stream.Collectors.toSet()));

            ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
            org.mockito.Mockito.verify(localOrgService).searchLocalOrg(captor.capture());
            DataQuery q = captor.getValue();
            //SORTCODE 升序排序已下推
            assertEquals(1, q.getSorts().size());
            DBSort sort = q.getSorts().get(0);
            assertEquals("SORTCODE", sort.getField());
            assertEquals(DBSort.SORT_TYPE.ASC, sort.getSort_type());
        }
    }
}
