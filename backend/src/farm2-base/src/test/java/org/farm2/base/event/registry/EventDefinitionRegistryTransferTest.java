package org.farm2.base.event.registry;

import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventGroup;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.dto.EventCascadeGroupDto;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * USER.TRANSFER（v0.18.0 调岗）事件目录登记验证：
 * 定义存在、AUDIT 级、四参数规格齐全、级联可见（事件消息规则配置页的数据源）。
 */
class EventDefinitionRegistryTransferTest {

    @Test
    void transferDefinitionRegisteredWithFourParams() {
        EventDefinition def = EventDefinitionRegistry.get(new EventKey(F2EObjectT.USER, F2EActionT.TRANSFER));
        assertNotNull(def);
        assertEquals(EventLevel.AUDIT, def.getLevel());
        assertEquals(4, def.getParamSpecs().size());
        assertTrue(def.getParamSpecs().containsKey("emp_name"));
        assertTrue(def.getParamSpecs().containsKey("from_position"));
        assertTrue(def.getParamSpecs().containsKey("to_position"));
        assertTrue(def.getParamSpecs().containsKey("start_date"));
    }

    @Test
    void transferVisibleInCascadeForMessageRuleConfig() {
        List<EventCascadeGroupDto> cascade = EventDefinitionRegistry.cascade();
        boolean found = cascade.stream()
                .flatMap(group -> group.getObjects().stream())
                .filter(object -> "USER".equals(object.getKey()))
                .flatMap(object -> object.getActions().stream())
                .anyMatch(action -> "TRANSFER".equals(action.getKey()));
        assertTrue(found, "级联目录应包含 用户→调岗（USER.TRANSFER）");
    }

    @Test
    void flowTaskWarnAndDueRegisteredWithAlignedSpecs() {
        //v0.18.0 SLA：FLOW_TASK.WARN/DUE 双事件，同一参数规格（9 参数，类型与扫描器 emit 钉死）
        for (F2EActionT action : new F2EActionT[]{F2EActionT.WARN, F2EActionT.DUE}) {
            EventDefinition def = EventDefinitionRegistry.get(new EventKey(F2EObjectT.FLOW_TASK, action));
            assertNotNull(def, "FLOW_TASK." + action + " 应已登记");
            assertEquals(EventLevel.NORMAL, def.getLevel());
            assertEquals(9, def.getParamSpecs().size());
        }
        //级联可见（事件消息规则配置页可选）
        boolean warnVisible = EventDefinitionRegistry.cascade().stream()
                .flatMap(group -> group.getObjects().stream())
                .filter(object -> "FLOW_TASK".equals(object.getKey()))
                .flatMap(object -> object.getActions().stream())
                .anyMatch(action -> "WARN".equals(action.getKey())
                        || "DUE".equals(action.getKey()));
        assertTrue(warnVisible, "级联目录应包含 流程任务→临期/超期");
    }

    @Test
    void perfScannerEventsRegisteredWithLevelsAndSpecs() {
        //F5 扫描器五身份（D-79/D-80）：审计级两条、普通级三条，参数规格与 emit 调用同版钉死
        EventDefinition start = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.START));
        assertNotNull(start, "PERF_CYCLE.START 应已登记");
        assertEquals(EventLevel.AUDIT, start.getLevel());
        assertEquals(3, start.getParamSpecs().size());

        EventDefinition terminate = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.TERMINATE));
        assertNotNull(terminate, "PERF_CYCLE.TERMINATE 应已登记");
        assertEquals(EventLevel.AUDIT, terminate.getLevel());
        assertEquals(2, terminate.getParamSpecs().size());

        EventDefinition windowOpen = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.WINDOW_OPEN));
        assertNotNull(windowOpen, "PERF_CYCLE.WINDOW_OPEN 应已登记");
        assertEquals(EventLevel.NORMAL, windowOpen.getLevel());
        //P8-3：撤 rater_key/rater_name 逐人参数，加 source（6 参）
        assertEquals(6, windowOpen.getParamSpecs().size());
        assertFalse(windowOpen.getParamSpecs().containsKey("rater_key"));
        assertFalse(windowOpen.getParamSpecs().containsKey("rater_name"));
        assertTrue(windowOpen.getParamSpecs().containsKey("source"));

        EventDefinition warn = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_TASK, F2EActionT.WARN));
        assertNotNull(warn, "PERF_TASK.WARN 应已登记");
        assertEquals(EventLevel.NORMAL, warn.getLevel());
        //P8-3：撤 obj_name，剩 4 参
        assertEquals(4, warn.getParamSpecs().size());
        assertFalse(warn.getParamSpecs().containsKey("obj_name"));

        EventDefinition close = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_TASK, F2EActionT.CLOSE));
        assertNotNull(close, "PERF_TASK.CLOSE 应已登记");
        assertEquals(EventLevel.NORMAL, close.getLevel());
        //P8-3：撤 obj_name，剩 3 参
        assertEquals(3, close.getParamSpecs().size());
        assertFalse(close.getParamSpecs().containsKey("obj_name"));
    }

    @Test
    void perfCycleStageEnterEventsRegisteredAsNormal() {
        //P8-2：六个阶段进入事件全部登记为 NORMAL 级广播，参数只留公共款
        record StageCase(F2EActionT action, int paramSize, String keyParam) {
        }
        List<StageCase> cases = List.of(
                new StageCase(F2EActionT.CONFIRM_ENTER, 2, "confirm_deadline"),
                new StageCase(F2EActionT.EXECUTION_ENTER, 3, "begin_date"),
                new StageCase(F2EActionT.EVAL_ENTER, 1, "cycle_name"),
                new StageCase(F2EActionT.CALIBRATION_ENTER, 1, "cycle_name"),
                new StageCase(F2EActionT.PUBLICITY_ENTER, 3, "appeal_end"),
                new StageCase(F2EActionT.CYCLE_PUBLISH, 2, "publish_time"));
        for (StageCase c : cases) {
            EventDefinition def = EventDefinitionRegistry.get(
                    new EventKey(F2EObjectT.PERF_CYCLE, c.action()));
            assertNotNull(def, "PERF_CYCLE." + c.action() + " 应已登记");
            assertEquals(EventLevel.NORMAL, def.getLevel(), c.action() + " 应为 NORMAL 级");
            assertEquals(c.paramSize(), def.getParamSpecs().size(), c.action() + " 参数数不符");
            assertTrue(def.getParamSpecs().containsKey(c.keyParam()), c.action() + " 缺关键参数");
            assertTrue(def.getParamSpecs().containsKey("cycle_name"), c.action() + " 必带 cycle_name");
        }
    }

    @Test
    void p84ConfirmTaskAndInterviewEventsRegisteredAndGrouped() {
        //P8-4 确认任务事件
        EventDefinition confirmTask = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_CYCLE, F2EActionT.CONFIRM_TASK));
        assertNotNull(confirmTask, "PERF_CYCLE.CONFIRM_TASK 应已登记");
        assertEquals(EventLevel.NORMAL, confirmTask.getLevel());
        assertEquals(2, confirmTask.getParamSpecs().size());
        assertTrue(confirmTask.getParamSpecs().containsKey("confirm_deadline"));

        //P8-4 点评面谈新对象两事件
        EventDefinition assign = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_INTERVIEW, F2EActionT.ASSIGN));
        assertNotNull(assign, "PERF_INTERVIEW.ASSIGN 应已登记");
        assertEquals(EventLevel.NORMAL, assign.getLevel());
        assertTrue(assign.getParamSpecs().containsKey("source"));
        EventDefinition finish = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_INTERVIEW, F2EActionT.FINISH));
        assertNotNull(finish, "PERF_INTERVIEW.FINISH 应已登记");
        assertEquals(EventLevel.NORMAL, finish.getLevel());

        //三件套之归组：漏归组会致消息规则配置页静默不可见（TARGET/APPEAL 前科）
        assertEquals(EventGroup.PAY_PERF, EventObjectGroups.groupOf(F2EObjectT.PERF_INTERVIEW));
    }

    @Test
    void perfAppealAssignAndFinishRegisteredWithAlignedSpecs() {
        //R3c：ASSIGN 补登（R3b 发送点先行）、FINISH 与端点 18 同批；参数规格与 PerfEventEmitter 发射同版钉死
        EventDefinition assign = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.ASSIGN));
        assertNotNull(assign, "PERF_APPEAL.ASSIGN 应已登记");
        assertEquals(EventLevel.NORMAL, assign.getLevel());
        //P8-5：撤 obj_name/resolver_name 人名参数，剩 3 参
        assertEquals(3, assign.getParamSpecs().size());
        assertFalse(assign.getParamSpecs().containsKey("resolver_name"));
        assertFalse(assign.getParamSpecs().containsKey("obj_name"));
        assertTrue(assign.getParamSpecs().containsKey("reassigned"));

        EventDefinition finish = EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.FINISH));
        assertNotNull(finish, "PERF_APPEAL.FINISH 应已登记");
        assertEquals(EventLevel.NORMAL, finish.getLevel());
        //参数只带周期/工单号/时间，不带他人申诉内容（详设 §20.7）
        assertEquals(3, finish.getParamSpecs().size());
        assertTrue(finish.getParamSpecs().containsKey("cycle_name"));
        assertTrue(finish.getParamSpecs().containsKey("appeal_id"));
        assertTrue(finish.getParamSpecs().containsKey("finish_time"));

        //P8-5：SUBMIT/PROXY/TERMINATE 去人名化后的参数数（3 参）
        assertEquals(3, EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.SUBMIT)).getParamSpecs().size());
        assertEquals(3, EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.PROXY)).getParamSpecs().size());
        assertEquals(3, EventDefinitionRegistry.get(
                new EventKey(F2EObjectT.PERF_APPEAL, F2EActionT.TERMINATE)).getParamSpecs().size());
        for (F2EActionT a : List.of(F2EActionT.SUBMIT, F2EActionT.PROXY,
                F2EActionT.TERMINATE, F2EActionT.ASSIGN)) {
            assertFalse(EventDefinitionRegistry.get(new EventKey(F2EObjectT.PERF_APPEAL, a))
                    .getParamSpecs().containsKey("obj_name"), a + " 不应再含 obj_name 人名参数");
        }

        List<EventCascadeGroupDto> cascade = EventDefinitionRegistry.cascade();
        List<String> appealActions = cascade.stream()
                .flatMap(group -> group.getObjects().stream())
                .filter(object -> "PERF_APPEAL".equals(object.getKey()))
                .flatMap(object -> object.getActions().stream())
                .map(action -> action.getKey())
                .toList();
        assertTrue(appealActions.containsAll(java.util.List.of("SUBMIT", "PROXY", "ASSIGN", "TERMINATE", "FINISH")),
                "级联目录应包含申诉五身份，否则消息规则配置页不可选");
    }

    @Test
    void perfObjectsVisibleInCascadeUnderPayPerfGroup() {
        //归组验证（TARGET.UPDATE 漏归组前科）：两新对象必须进级联目录，否则消息规则配置页静默不可选
        List<EventCascadeGroupDto> cascade = EventDefinitionRegistry.cascade();
        for (String objectKey : new String[]{"PERF_CYCLE", "PERF_TASK"}) {
            boolean found = cascade.stream()
                    .flatMap(group -> group.getObjects().stream())
                    .anyMatch(object -> objectKey.equals(object.getKey()));
            assertTrue(found, "级联目录应包含绩效对象 " + objectKey);
        }
        //五动作均出现在对应对象下
        boolean actionsVisible = cascade.stream()
                .flatMap(group -> group.getObjects().stream())
                .filter(object -> "PERF_CYCLE".equals(object.getKey())
                        || "PERF_TASK".equals(object.getKey()))
                .flatMap(object -> object.getActions().stream())
                .map(action -> action.getKey())
                .toList()
                .containsAll(java.util.List.of("START", "TERMINATE", "WINDOW_OPEN", "WARN", "CLOSE"));
        assertTrue(actionsVisible, "级联目录应包含 F5 五身份全部动作");
    }

    @Test
    void perfResultSevenEventsRegisteredAuditWithSharedSpecs() {
        //R4c 七身份四件套之注册验证：全部 AUDIT 级、公共参数规格同版（11 个参数）
        for (F2EActionT action : new F2EActionT[]{
                F2EActionT.BONUS_COEF, F2EActionT.SALARY_STEP, F2EActionT.PROMO_FREEZE,
                F2EActionT.PIP, F2EActionT.DEMOTE, F2EActionT.DISMISS, F2EActionT.HONOR}) {
            EventDefinition def = EventDefinitionRegistry.get(
                    new EventKey(F2EObjectT.PERF_RESULT, action));
            assertNotNull(def, "PERF_RESULT." + action + " 应已登记");
            assertEquals(EventLevel.AUDIT, def.getLevel());
            assertEquals(11, def.getParamSpecs().size(), "七事件共享 11 个公共参数: " + action);
            assertTrue(def.getParamSpecs().containsKey("exec_key"));
            assertTrue(def.getParamSpecs().containsKey("publish_time"));
        }
    }

    @Test
    void perfResultVisibleInCascadeUnderPayPerfGroup() {
        //归组验证（TARGET.UPDATE/漏归组前科）：PERF_RESULT 七动作必须进级联目录，否则消息规则页不可选
        List<String> actions = EventDefinitionRegistry.cascade().stream()
                .flatMap(group -> group.getObjects().stream())
                .filter(object -> "PERF_RESULT".equals(object.getKey()))
                .flatMap(object -> object.getActions().stream())
                .map(action -> action.getKey())
                .toList();
        assertEquals(7, actions.size(), "PERF_RESULT 应恰好暴露 7 个动作");
        assertTrue(actions.containsAll(java.util.List.of(
                "BONUS_COEF", "SALARY_STEP", "PROMO_FREEZE", "PIP", "DEMOTE", "DISMISS", "HONOR")));
    }
}