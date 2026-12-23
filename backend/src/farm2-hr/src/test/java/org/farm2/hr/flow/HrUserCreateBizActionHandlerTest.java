package org.farm2.hr.flow;

import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 创建用户业务动作单测：建停用号+默认密码、
 * 策略A 幂等（停用且未入职才复用，其余占用硬失败）、入参校验、输出声明。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrUserCreateBizActionHandlerTest {

    @Mock private LocalUserServiceInter localUserService;
    @Mock private HrEmpLifecycleServiceInter lifecycleService;
    @Mock private HrPositionServiceInter positionService;

    private HrUserCreateBizActionHandler handler;

    @BeforeEach
    void setUp() {
        handler = new HrUserCreateBizActionHandler(localUserService, lifecycleService);
    }

    private FlowBizActionContext context(Map<String, Object> params) {
        return new FlowBizActionContext("ins1", "FLOW_ONBOARD", "hr01", params, "job:1", List.of());
    }

    private Map<String, Object> params(String loginname, String name) {
        Map<String, Object> p = new HashMap<>();
        p.put("loginname", loginname);
        p.put("name", name);
        return p;
    }

    @Test
    void groupsSplitBetweenPersonnelAndHrManagement() {
        //v0.19 分组拆分：账号/人员主数据归"人员管理"；人事事件与合同留"人事管理"
        assertEquals("人员管理", new HrProfileSaveBizActionHandler(null).getGroup());
        assertEquals("人员管理", new HrContactsCollectBizActionHandler(null).getGroup());
        assertEquals("人员管理", handler.getGroup());
        assertEquals("人事管理",
                new HrOnboardBizActionHandler(lifecycleService, positionService).getGroup());
        assertEquals("人事管理", new HrContractCreateBizActionHandler(null).getGroup());
    }

    @Test
    void declaresKeyGroupParamsAndOutputs() {
        assertEquals("HR_USER_CREATE", handler.getActionKey());
        assertEquals("人员管理", handler.getGroup());
        assertNull(handler.getDynamicSchema(), "固定参数模式不应声明 dynamicSchema");
        List<FlowBizActionParam> ps = handler.getParams();
        assertEquals(4, ps.size());
        assertEquals(List.of("loginname", "name"),
                ps.stream().filter(FlowBizActionParam::isRequired).map(FlowBizActionParam::getName).toList());
        FlowBizActionParam loginname = ps.stream().filter(p -> p.getName().equals("loginname")).findFirst().orElseThrow();
        assertEquals(FlowVariableType.STRING, loginname.getVtype(), "新人不存在，登录名必须是 S 型文本");
        FlowBizActionParam orgid = ps.stream().filter(p -> p.getName().equals("orgid")).findFirst().orElseThrow();
        assertEquals(FlowVariableType.ORG, orgid.getVtype());
        //输出：loginname 为 U 型供下游入职动作员工参数绑定
        List<org.farm2.flow.node.FlowBizActionOutput> outs = handler.getOutputs();
        assertEquals(FlowVariableType.USER,
                outs.stream().filter(o -> o.getName().endsWith(".loginname")).findFirst().orElseThrow().getVtype());
        assertEquals(FlowVariableType.STRING,
                outs.stream().filter(o -> o.getName().endsWith(".userid")).findFirst().orElseThrow().getVtype());
    }

    @Test
    void createsDisabledUserWithDefaultPassword() {
        //0=用户字典"禁用"（待入职预建号），非平台手工停用的 8
        when(localUserService.getLocalUserByLoginName("zhangwei")).thenReturn(null);
        when(localUserService.insertLocalUserEntity(any(LocalUser.class))).thenAnswer(inv -> {
            LocalUser u = inv.getArgument(0);
            u.setId("uid-zw-1");
            return u;
        });
        Map<String, Object> p = params("zhangwei", " 张伟 ");
        p.put("orgid", "org01");
        p.put("note", "入职流程自动建号");

        FlowBizActionResult result = handler.execute(context(p));

        ArgumentCaptor<LocalUser> captor = ArgumentCaptor.forClass(LocalUser.class);
        verify(localUserService).insertLocalUserEntity(captor.capture());
        LocalUser u = captor.getValue();
        assertEquals("zhangwei", u.getLoginname());
        assertEquals("张伟", u.getName(), "姓名 trim 后入库");
        assertEquals("1", u.getType());
        assertEquals("0", u.getState(), "固定建停用号");
        assertNull(u.getPassword(), "密码留空，由 insertLocalUserEntity 落系统默认密码");
        assertEquals("org01", u.getOrgid());
        assertEquals("入职流程自动建号", u.getNote());
        assertEquals("zhangwei", result.getContextUpdates().get(HrUserCreateBizActionHandler.OUT_LOGINNAME));
        assertEquals("uid-zw-1", result.getContextUpdates().get(HrUserCreateBizActionHandler.OUT_USERID));
        assertTrue(result.getMessage().contains("禁用待入职"));
    }

    @Test
    void blankOptionalParamsNormalizedToNull() {
        when(localUserService.getLocalUserByLoginName("lw02")).thenReturn(null);
        when(localUserService.insertLocalUserEntity(any(LocalUser.class))).thenAnswer(inv -> inv.getArgument(0));
        Map<String, Object> p = params("lw02", "李武");
        p.put("orgid", "  ");
        p.put("note", null);

        handler.execute(context(p));

        ArgumentCaptor<LocalUser> captor = ArgumentCaptor.forClass(LocalUser.class);
        verify(localUserService).insertLocalUserEntity(captor.capture());
        assertNull(captor.getValue().getOrgid());
        assertNull(captor.getValue().getNote());
    }

    @Test
    void rejectsIllegalLoginnameBeforeAnyServiceCall() {
        for (String bad : List.of("a", "bad name", "bad!", "中文登录名", "")) {
            Map<String, Object> p = params(bad, "张三");
            assertThrows(RuntimeException.class, () -> handler.execute(context(p)), "非法登录名:" + bad);
        }
        verify(localUserService, never()).insertLocalUserEntity(any());
    }

    @Test
    void rejectsBlankName() {
        assertThrows(RuntimeException.class, () -> handler.execute(context(params("wangwu", "  "))));
        verify(localUserService, never()).insertLocalUserEntity(any());
    }

    @Test
    void rejectsOverLengthFieldsBeforeAnyServiceCall() {
        //超长在动作侧拦成业务话术，不透到 MySQL Data too long
        assertThrows(RuntimeException.class,
                () -> handler.execute(context(params("a".repeat(65), "张三"))), "登录名超 64");
        assertThrows(RuntimeException.class,
                () -> handler.execute(context(params("longname1", "张".repeat(33)))), "姓名超 32");
        Map<String, Object> p = params("longname2", "李四");
        p.put("note", "x".repeat(513));
        assertThrows(RuntimeException.class, () -> handler.execute(context(p)), "备注超 512");
        verify(localUserService, never()).insertLocalUserEntity(any());
    }

    @Test
    void toleratesNullParams() {
        //引擎理论上拦截必填缺失，动作自身对 null params 同样快速失败而非 NPE
        assertThrows(RuntimeException.class,
                () -> handler.execute(new FlowBizActionContext("ins2", "F", "op", null, "t", List.of())));
    }

    @Test
    void idempotentReuseForDisabledNeverOnboardedAccount() {
        //驳回重提同名：停用且无有效入职事件=此前预建号，幂等复用，不重复建行
        LocalUser exist = new LocalUser();
        exist.setId("uid-pre-1");
        exist.setLoginname("zhao6");
        exist.setState("0");
        when(localUserService.getLocalUserByLoginName("zhao6")).thenReturn(exist);
        when(lifecycleService.findActiveEvent("zhao6", "1")).thenReturn(null);

        FlowBizActionResult result = handler.execute(context(params("zhao6", "赵六")));

        verify(localUserService, never()).insertLocalUserEntity(any());
        assertEquals("uid-pre-1", result.getContextUpdates().get(HrUserCreateBizActionHandler.OUT_USERID));
        assertEquals("zhao6", result.getContextUpdates().get(HrUserCreateBizActionHandler.OUT_LOGINNAME));
        assertTrue(result.getMessage().contains("幂等复用"));
    }

    @Test
    void hardFailsWhenLoginnameOccupiedByEnabledAccount() {
        LocalUser exist = new LocalUser();
        exist.setId("uid-oc-1");
        exist.setLoginname("oc01");
        exist.setState("1");
        when(localUserService.getLocalUserByLoginName("oc01")).thenReturn(exist);
        when(lifecycleService.findActiveEvent("oc01", "1")).thenReturn(null);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params("oc01", "占用者"))));
        assertTrue(ex.getMessage().contains("oc01"));
        verify(localUserService, never()).insertLocalUserEntity(any());
    }

    @Test
    void hardFailsWhenDisabledAccountAlreadyOnboarded() {
        LocalUser exist = new LocalUser();
        exist.setId("uid-oc-2");
        exist.setLoginname("oc02");
        exist.setState("0");
        when(localUserService.getLocalUserByLoginName("oc02")).thenReturn(exist);
        when(lifecycleService.findActiveEvent("oc02", "1")).thenReturn(new HrEmpLifecycle());

        assertThrows(RuntimeException.class, () -> handler.execute(context(params("oc02", "已入职"))));
        verify(localUserService, never()).insertLocalUserEntity(any());
    }

    @Test
    void concurrentDuplicateWinnerReusableFallsBackToReuse() {
        //两实例并发：本事务查重为 null、插入撞唯一索引；赢家是停用未入职预建号→按策略A复用
        LocalUser winner = new LocalUser();
        winner.setId("uid-win-1");
        winner.setLoginname("race1");
        winner.setState("0");
        when(localUserService.getLocalUserByLoginName("race1")).thenReturn(null, winner);
        when(lifecycleService.findActiveEvent("race1", "1")).thenReturn(null);
        org.mockito.Mockito.doThrow(new org.springframework.dao.DuplicateKeyException("UK"))
                .when(localUserService).insertLocalUserEntity(any(LocalUser.class));

        FlowBizActionResult result = handler.execute(context(params("race1", "竞态")));

        assertEquals("uid-win-1", result.getContextUpdates().get(HrUserCreateBizActionHandler.OUT_USERID));
        assertTrue(result.getMessage().contains("幂等复用"));
    }

    @Test
    void concurrentDuplicateWinnerOccupiedHardFails() {
        LocalUser winner = new LocalUser();
        winner.setId("uid-win-2");
        winner.setLoginname("race2");
        winner.setState("1");
        when(localUserService.getLocalUserByLoginName("race2")).thenReturn(null, winner);
        when(lifecycleService.findActiveEvent("race2", "1")).thenReturn(null);
        org.mockito.Mockito.doThrow(new org.springframework.dao.DuplicateKeyException("UK"))
                .when(localUserService).insertLocalUserEntity(any(LocalUser.class));

        assertThrows(RuntimeException.class, () -> handler.execute(context(params("race2", "竞态占用"))));
    }
}
