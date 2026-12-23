package org.farm2.perf.utils;

import org.farm2.base.event.EventDefinition;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PerfRruleUtils 单测（P2-F7）：事件身份串/触发勾稽/等次/PARASJSON 规格校验。
 * 事件注册表为静态目录，测试直接引用已登记事件：
 * SYSTEM.NOTIFY（零参数）、USER.TRANSFER（4 参数含 DATETIME）、KNOW.EVALU（point INT）。
 *
 * @author farm2-perf
 */
class PerfRruleUtilsTest {

    /*--------------------------------- 事件身份串 ---------------------------------*/

    @Test
    void requireEvent_knownZeroParamEvent_ok() {
        EventDefinition def = PerfRruleUtils.requireEvent("SYSTEM.NOTIFY");
        assertNotNull(def);
        assertTrue(def.getParamSpecs().isEmpty());
    }

    @Test
    void requireEvent_trimToken_ok() {
        assertNotNull(PerfRruleUtils.requireEvent("  USER.TRANSFER "));
    }

    @Test
    void requireEvent_badShape_throws() {
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.requireEvent("NOTIFY"));
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.requireEvent("SYSTEM.notify"));
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.requireEvent("A.B.C"));
    }

    @Test
    void requireEvent_unknownEnum_throws() {
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.requireEvent("USER.NO_SUCH_ACTION"));
    }

    @Test
    void requireEvent_enumPairButNotRegistered_throws() {
        //SHARE 动作登记在 KNOW 下；USER.SHARE 枚举可构造但注册表无此定义
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.requireEvent("USER.SHARE"));
    }

    /*--------------------------------- 触发类型/次数 ---------------------------------*/

    @Test
    void normalizeTrigNum_type1_alwaysNull() {
        assertNull(PerfRruleUtils.normalizeTrigNum("1", null));
        assertNull(PerfRruleUtils.normalizeTrigNum("1", 5), "当次型即便误传次数也归一 null");
    }

    @Test
    void normalizeTrigNum_type2and3_keepNum() {
        assertEquals(2, PerfRruleUtils.normalizeTrigNum("2", 2));
        assertEquals(3, PerfRruleUtils.normalizeTrigNum("3", 3));
    }

    @Test
    void normalizeTrigNum_type2WithoutNum_throws() {
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.normalizeTrigNum("2", null));
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.normalizeTrigNum("2", 0));
    }

    @Test
    void normalizeTrigNum_badType_throws() {
        assertThrows(RuntimeException.class, () -> PerfRruleUtils.normalizeTrigNum("9", 1));
    }

    /*--------------------------------- 等次 ---------------------------------*/

    @Test
    void checkGrade_inKeysOrExempt_ok() {
        Set<String> keys = Set.of("A", "D");
        assertDoesNotThrow(() -> PerfRruleUtils.checkGrade("A", keys));
        assertDoesNotThrow(() -> PerfRruleUtils.checkGrade("EXEMPT", keys));
        assertDoesNotThrow(() -> PerfRruleUtils.checkGrade(" EXEMPT ", keys));
    }

    @Test
    void checkGrade_notInKeys_throws() {
        assertThrows(RuntimeException.class,
                () -> PerfRruleUtils.checkGrade("B", Set.of("A", "D")));
    }

    @Test
    void gradeKeysOf_parsesEnvelope() {
        String envelope = "{\"grades\":["
                + "{\"key\":\"A\",\"name\":\"优\",\"sort\":1},"
                + "{\"key\":\"D\",\"name\":\"差\",\"sort\":2}],\"distScope\":\"1\"}";
        Set<String> keys = PerfRruleUtils.gradeKeysOf(envelope);
        assertEquals(Set.of("A", "D"), keys);
    }

    @Test
    void gradeKeysOf_badJson_returnsEmpty() {
        assertTrue(PerfRruleUtils.gradeKeysOf("not-json").isEmpty());
        assertTrue(PerfRruleUtils.gradeKeysOf(null).isEmpty());
    }

    /*--------------------------------- PARASJSON ---------------------------------*/

    @Test
    void parasJson_blankOrEmpty_null() {
        EventDefinition notify = PerfRruleUtils.requireEvent("SYSTEM.NOTIFY");
        assertNull(PerfRruleUtils.normalizeParasJson(null, notify));
        assertNull(PerfRruleUtils.normalizeParasJson("  ", notify));
        assertNull(PerfRruleUtils.normalizeParasJson("{}", notify));
    }

    @Test
    void parasJson_textParams_ok() {
        //USER.TRANSFER 三个 TEXT 参数
        EventDefinition transfer = PerfRruleUtils.requireEvent("USER.TRANSFER");
        String json = "{\"emp_name\":\"张三\",\"from_position\":\"开发\",\"to_position\":\"测试\"}";
        String out = PerfRruleUtils.normalizeParasJson(json, transfer);
        assertTrue(out.contains("张三"));
    }

    @Test
    void parasJson_intTypeValidates() {
        //KNOW.EVALU 参数 point INT
        EventDefinition evalu = PerfRruleUtils.requireEvent("KNOW.EVALU");
        assertEquals("{\"point\":\"5\"}", PerfRruleUtils.normalizeParasJson("{\"point\":5}", evalu));
        assertThrows(RuntimeException.class,
                () -> PerfRruleUtils.normalizeParasJson("{\"point\":\"abc\"}", evalu));
    }

    @Test
    void parasJson_dateTimeTypeValidates() {
        EventDefinition transfer = PerfRruleUtils.requireEvent("USER.TRANSFER");
        assertDoesNotThrow(() -> PerfRruleUtils.normalizeParasJson(
                "{\"start_date\":\"20261101000000\"}", transfer));
        assertThrows(RuntimeException.class,
                () -> PerfRruleUtils.normalizeParasJson("{\"start_date\":\"2026-11-01\"}", transfer));
    }

    @Test
    void parasJson_unknownKey_throws() {
        EventDefinition notify = PerfRruleUtils.requireEvent("SYSTEM.NOTIFY");
        //零参数事件：任何键都是规格外键（发射时也会被 F2EventBuilder 拦）
        assertThrows(RuntimeException.class,
                () -> PerfRruleUtils.normalizeParasJson("{\"subject\":\"x\"}", notify));
    }

    @Test
    void parasJson_badJson_throws() {
        EventDefinition transfer = PerfRruleUtils.requireEvent("USER.TRANSFER");
        assertThrows(RuntimeException.class,
                () -> PerfRruleUtils.normalizeParasJson("{broken", transfer));
    }
}
