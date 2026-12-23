package org.farm2.service.impl;

import org.farm2.base.event.F2EAction;
import org.farm2.base.event.F2EObject;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.service.dto.AppInfoDto;
import org.farm2.social.dto.EmsgUserDto;
import org.farm2.social.enums.SkcEmsgReceiverTypeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WebUserMsgService.getMsgUserKeys 接收人解析单测（v0.20 接收人类型扩展）：
 * 指定岗位、触发者的直接领导、对象作者的直接领导，及对象作者解析重构后的回归。
 * 静默口径：岗位无人任职/被删、当事人无汇报关系、managerkey 落空('NONE') 均解析为 0 人不报错。
 */
@ExtendWith(MockitoExtension.class)
class WebUserMsgServiceTest {

    @Mock
    private HrEmpPositionDao hrEmpPositionDao;
    @Mock
    private HrEmpManagerServiceInter hrEmpManagerService;
    @Mock
    private WebEventService webEventService;

    private WebUserMsgService service;

    @BeforeEach
    void setUp() {
        service = new WebUserMsgService();
        ReflectionTestUtils.setField(service, "hrEmpPositionDao", hrEmpPositionDao);
        ReflectionTestUtils.setField(service, "hrEmpManagerService", hrEmpManagerService);
        ReflectionTestUtils.setField(service, "webEventService", webEventService);
    }

    // ============================== 工具 ==============================

    private EmsgUserDto rule(SkcEmsgReceiverTypeEnum type, String receiverkey, String skipself) {
        EmsgUserDto dto = new EmsgUserDto();
        dto.setReceivertype(type.name());
        dto.setReceiverkey(receiverkey);
        dto.setSkipself(skipself);
        return dto;
    }

    /** 事件：obj 属主=objOwner（null 则走 appInfo 补全路径），action 操作人=actor */
    private F2Event event(String objOwner, String actor) {
        F2EObject obj = new F2EObject(F2EObjectT.USER, "obj-1", objOwner);
        F2EAction action = new F2EAction(F2EActionT.UPDATE, actor);
        return new F2Event(obj, action, "主题", "正文", null, null);
    }

    /** 事件：携带接收人名单（7 参构造器），obj 属主固定 owner，action 操作人=actor */
    private F2Event eventWithReceivers(String actor, List<String> receivers) {
        F2EObject obj = new F2EObject(F2EObjectT.USER, "obj-1", "owner");
        F2EAction action = new F2EAction(F2EActionT.UPDATE, actor);
        return new F2Event(obj, action, "主题", "正文", null, null, receivers);
    }

    private HrEmpManager managerLine(String managerkey) {
        HrEmpManager line = new HrEmpManager();
        line.setManagerkey(managerkey);
        return line;
    }

    @SuppressWarnings("unchecked")
    private List<String> resolve(EmsgUserDto user, F2Event event) {
        return (List<String>) ReflectionTestUtils.invokeMethod(service, "getMsgUserKeys", user, event);
    }

    // ============================== 模板占位符：事件描述 {CONTENT} ==============================

    @Test
    void 事件描述占位符_注入并展开内嵌参数() {
        //{CONTENT} 提前注入：描述内嵌 {p:x} 由参数轮次照常展开（与兜底正文同一管线）
        F2Event ev = new F2Event(
                new F2EObject(F2EObjectT.USER, "obj-1"),
                new F2EAction(F2EActionT.UPDATE),
                "主题", "请假 {p:days} 天",
                List.of(new org.farm2.base.event.F2EParam("days",
                        org.farm2.base.event.enums.F2EParamT.INT, "3")), null);
        String out = ReflectionTestUtils.invokeMethod(service, "replaceTemplateFlag", "审批:{CONTENT}", ev);
        assertEquals("审批:请假 3 天", out);
    }

    @Test
    void 事件描述占位符_描述缺席置空串() {
        F2Event ev = new F2Event(
                new F2EObject(F2EObjectT.USER, "obj-1"),
                new F2EAction(F2EActionT.UPDATE),
                "主题", null, null, null);
        String out = ReflectionTestUtils.invokeMethod(service, "replaceTemplateFlag", "[{CONTENT}]", ev);
        assertEquals("[]", out);
    }

    // ============================== 指定岗位 ==============================

    @Test
    void 指定岗位_命中在岗人员() {
        when(hrEmpPositionDao.findUserKeysByPositionId("pos-1")).thenReturn(List.of("u2", "u5"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.SPECIFIED_POSITION, "pos-1", null),
                event("owner", "actor"));
        assertEquals(List.of("u2", "u5"), users);
    }

    @Test
    void 指定岗位_无人任职静默为空() {
        when(hrEmpPositionDao.findUserKeysByPositionId("pos-9")).thenReturn(List.of());
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.SPECIFIED_POSITION, "pos-9", null),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
    }

    @Test
    void 指定岗位_岗位ID空缺不查库() {
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.SPECIFIED_POSITION, " ", null),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
        verify(hrEmpPositionDao, never()).findUserKeysByPositionId(org.mockito.ArgumentMatchers.anyString());
    }

    // ============================== 触发者的直接领导 ==============================

    @Test
    void 触发者领导_命中当前汇报关系上级() {
        when(hrEmpManagerService.getCurrentManager("actor")).thenReturn(managerLine("boss-1"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.ACTION_USER_MANAGER, null, null),
                event("owner", "actor"));
        assertEquals(List.of("boss-1"), users);
    }

    @Test
    void 触发者领导_无汇报关系静默为空() {
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.ACTION_USER_MANAGER, null, null),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
    }

    @Test
    void 触发者领导_推导落空NONE静默为空() {
        when(hrEmpManagerService.getCurrentManager("actor")).thenReturn(managerLine("NONE"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.ACTION_USER_MANAGER, null, null),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
    }

    @Test
    void 触发者领导_跳过操作人时领导即操作人被剔除() {
        when(hrEmpManagerService.getCurrentManager("actor")).thenReturn(managerLine("actor"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.ACTION_USER_MANAGER, null, "1"),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
    }

    // ============================== 对象作者的直接领导 ==============================

    @Test
    void 对象作者领导_事件自带属主直接命中() {
        when(hrEmpManagerService.getCurrentManager("owner")).thenReturn(managerLine("boss-2"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER_MANAGER, null, null),
                event("owner", "actor"));
        assertEquals(List.of("boss-2"), users);
        verify(webEventService, never()).getAppInfo(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void 对象作者领导_属主缺席经appInfo补全后命中() {
        AppInfoDto info = new AppInfoDto();
        info.setUserKey("owner-x");
        when(webEventService.getAppInfo("USER", "obj-1")).thenReturn(info);
        when(hrEmpManagerService.getCurrentManager("owner-x")).thenReturn(managerLine("boss-3"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER_MANAGER, null, null),
                event(null, "actor"));
        assertEquals(List.of("boss-3"), users);
    }

    @Test
    void 对象作者领导_属主与appInfo均无静默为空() {
        when(webEventService.getAppInfo("USER", "obj-1")).thenReturn(null);
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER_MANAGER, null, null),
                event(null, "actor"));
        assertTrue(users.isEmpty());
        verify(hrEmpManagerService, never()).getCurrentManager(org.mockito.ArgumentMatchers.anyString());
    }

    // ============================== 对象作者解析重构回归 ==============================

    @Test
    void 对象作者_自带属主回归() {
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER, null, null),
                event("owner", "actor"));
        assertEquals(List.of("owner"), users);
    }

    @Test
    void 对象作者_appInfo补全回归() {
        AppInfoDto info = new AppInfoDto();
        info.setUserKey("owner-y");
        when(webEventService.getAppInfo("USER", "obj-1")).thenReturn(info);
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER, null, null),
                event(null, "actor"));
        assertEquals(List.of("owner-y"), users);
    }

    // ============================== 事件携带接收人群（P8-1 第八种接收人） ==============================

    @Test
    void 事件携带接收人群_带名单全量解析() {
        F2Event ev = eventWithReceivers("actor", List.of("u1", "u2", "u3"));
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, null), ev);
        assertEquals(List.of("u1", "u2", "u3"), users);
    }

    @Test
    void 事件携带接收人群_事件未带名单静默为空不抛异常() {
        //6 参构造器产出的旧形态事件 receiverKeys=null，与"岗位无人在岗"同口径
        List<String> users = resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, null),
                event("owner", "actor"));
        assertTrue(users.isEmpty());
    }

    @Test
    void 事件携带接收人群_跳过操作人开关双向生效() {
        F2Event ev = eventWithReceivers("u1", List.of("u1", "u2"));
        //skipself='1'：操作人 u1 本人被剔除
        assertEquals(List.of("u2"),
                resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, "1"), ev));
        //skipself='0'：保留全部
        assertEquals(List.of("u1", "u2"),
                resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, "0"), ev));
    }

    @Test
    void 事件携带接收人群_与对象作者旧类型同事件各自独立解析() {
        F2Event ev = eventWithReceivers("actor", List.of("u1", "u2"));
        assertEquals(List.of("u1", "u2"),
                resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, null), ev));
        assertEquals(List.of("owner"),
                resolve(rule(SkcEmsgReceiverTypeEnum.OBJECT_USER, null, null), ev));
    }

    @Test
    void 事件携带接收人群_两条规则行解析一致_跨行人由上层去重兜底() {
        F2Event ev = eventWithReceivers("actor", List.of("u1", "u2"));
        List<String> first = resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, null), ev);
        List<String> second = resolve(rule(SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS, null, null), ev);
        assertEquals(List.of("u1", "u2"), first);
        assertEquals(first, second);
        //责任分层：getMsgUserKeys 不跨接收人行去重，同一人被多行规则解析出来时，
        //由 getEventMsgs 的 5 秒哈希去重（shouldSendMessage）兜底，不产生重复消息
    }
}
