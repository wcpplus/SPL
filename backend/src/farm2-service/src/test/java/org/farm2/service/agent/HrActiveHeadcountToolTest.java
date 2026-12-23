package org.farm2.service.agent;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link HrActiveHeadcountTool} 单测：在职计数口径与回灌文本。
 * 快照加载依赖 Spring/DB，留测试面板联调（与门户 HR 卡数字对账）。
 */
class HrActiveHeadcountToolTest {

    @Test
    void 在职计数只算试用与正式() {
        Map<String, String> codes = Map.of(
                "u1", HrEmpStatusClassifier.STATUS_PROBATION,   // 1 试用 ✓
                "u2", HrEmpStatusClassifier.STATUS_REGULAR,     // 2 正式 ✓
                "u3", HrEmpStatusClassifier.STATUS_LEAVE,       // 3 离职 ✗
                "u4", HrEmpStatusClassifier.STATUS_RETIRE,      // 4 退休 ✗
                "u5", HrEmpStatusClassifier.STATUS_REGULAR);    // 2 正式（推定同码）✓
        assertEquals(3, HrActiveHeadcountTool.countActive(codes));
    }

    @Test
    void 空快照计数为零() {
        assertEquals(0, HrActiveHeadcountTool.countActive(Map.of()));
    }

    @Test
    void 回灌文本带数字与完整口径() {
        String text = HrActiveHeadcountTool.render(42, LocalDate.of(2026, 10, 16));
        assertTrue(text.contains("42 人"));
        assertTrue(text.contains("2026-10-16"));
        assertTrue(text.contains("口径"));
        assertTrue(text.contains("试用"));
        assertTrue(text.contains("正式推定"));
        assertTrue(text.contains("不含未入职、离职、退休"));
    }

    @Test
    void 无参工具schema为空object() {
        String schema = new HrActiveHeadcountTool(null).parametersJsonSchema();
        assertTrue(schema.contains("\"type\":\"object\""));
    }
}
