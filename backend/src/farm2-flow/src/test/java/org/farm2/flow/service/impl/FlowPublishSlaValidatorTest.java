package org.farm2.flow.service.impl;

import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.engine.FlowConditionEvaluator;
import org.farm2.flow.engine.FlowExpressionEngine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 发布校验之 SLA 时长规则（v0.18.0）：
 * 双配要求 预警≤超期；负数拦截；两档独立可单配；未配置放行。
 */
class FlowPublishSlaValidatorTest {

    private static final FlowConditionEvaluator EVALUATOR =
            new FlowConditionEvaluator(new FlowExpressionEngine());

    private static void validate(FlowNodeDto... dtos) {
        FlowPublishValidator.validate(validJson(), EVALUATOR, List.of(dtos), null,
                new org.farm2.flow.node.FlowBizActionRegistry(List.of()),
                new org.farm2.flow.node.FlowDynamicFieldRegistry(List.of()),
                Map.of(), false);
    }

    /** START → USER_FORM → END 最小合法图（USER_FORM 单出线无需兜底） */
    private static String validJson() {
        return """
                {"nodes":[
                  {"id":"n1","type":"START","data":{"label":"启动"}},
                  {"id":"n2","type":"USER_FORM","data":{"label":"审批"}},
                  {"id":"n3","type":"END","data":{"label":"结束"}}],
                 "edges":[
                  {"id":"e1","source":"n1","target":"n2"},
                  {"id":"e2","source":"n2","target":"n3"}]}
                """;
    }

    private static FlowNodeDto slaDto(String parasJson) {
        FlowNodeDto dto = new FlowNodeDto();
        dto.setNodeid("n2");
        dto.setParas(parasJson);
        return dto;
    }

    @Test
    void bothTiersWarnGreaterThanDueRejected() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> validate(slaDto("{\"warnHours\":24,\"dueHours\":2}")));
        assertTrue(ex.getMessage().contains("不能大于"));
        assertTrue(ex.getMessage().contains("审批"));
    }

    @Test
    void negativeHoursRejected() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> validate(slaDto("{\"warnHours\":-1,\"dueHours\":2}")));
        assertTrue(ex.getMessage().contains("负数"));
    }

    @Test
    void validConfigsPass() {
        //双配 warn≤due（相等也合法：同一时刻既临期又超期）
        assertDoesNotThrow(() -> validate(slaDto("{\"warnHours\":2,\"dueHours\":24}")));
        assertDoesNotThrow(() -> validate(slaDto("{\"warnHours\":2,\"dueHours\":2}")));
        //仅超期档 / 仅临期档（两档独立）
        assertDoesNotThrow(() -> validate(slaDto("{\"dueHours\":48}")));
        assertDoesNotThrow(() -> validate(slaDto("{\"warnHours\":1}")));
        //小数时长（测试快进口径：0.01h≈36s）
        assertDoesNotThrow(() -> validate(slaDto("{\"warnHours\":0.01,\"dueHours\":0.5}")));
    }

    @Test
    void noParasPassesAndIllegalJsonCaughtByExistingRule() {
        //无节点参数清单：SLA 检查跳过
        assertDoesNotThrow(() -> validate());
        //PARAS 非法 JSON 由既有"业务参数不是合法 JSON"口径拦截
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> validate(slaDto("not-json")));
        assertTrue(ex.getMessage().contains("不是合法 JSON"));
    }
}
