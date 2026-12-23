package org.farm2.flow.engine;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模板函数测试（经 FlowExpressionEngine.renderTemplate 集成验证 8 个函数与失败兜底）。
 */
class FlowFunctionsTest {

    private final FlowExpressionEngine engine = new FlowExpressionEngine();

    private String render(String expr) {
        return engine.renderTemplate(expr, Map.of());
    }

    @Test
    void dateNowReturnsCurrentTime14() {
        String out = render("{dateNow()}");
        assertTrue(out.matches("^\\d{14}$"), out);
        long delta = Math.abs(java.time.Duration.between(
                LocalDateTime.now(),
                LocalDateTime.parse(out, FlowTimerTriggerResolver.TIME14_FMT)).getSeconds());
        assertTrue(delta <= 5);
    }

    @Test
    void dateAddDaysHoursMinutes() {
        assertEquals("20261011120000",
                render("{dateAdd('20261008120000', 3, 'd')}"));
        //负数 = 减
        assertEquals("20261007120000",
                render("{dateAdd('20261008120000', -1, 'd')}"));
        assertEquals("20261008150000",
                render("{dateAdd('20261008120000', 3, 'h')}"));
        assertEquals("20261008123000",
                render("{dateAdd('20261008120000', 30, 'm')}"));
    }

    @Test
    void dateAddAccepts8DigitDate() {
        assertEquals("20261011000000",
                render("{dateAdd('20261008', 3, 'd')}"));
    }

    @Test
    void dateFmtFormatsForDisplay() {
        assertEquals("2026/10/08 12:00",
                render("{dateFmt('20261008120000', 'yyyy/MM/dd HH:mm')}"));
    }

    @Test
    void daysBetweenReturnsDayDifference() {
        assertEquals("7",
                render("{daysBetween('20261001000000', '20261008000000')}"));
        //反向负数
        assertEquals("-7",
                render("{daysBetween('20261008000000', '20261001000000')}"));
    }

    @Test
    void concatJoinsValues() {
        //变量参与拼接，未绑定变量按空串
        assertEquals("第3次申请",
                engine.renderTemplate("{concat('第', form.n, '次申请')}",
                        Map.of("form", Map.of("n", 3L))));
        assertEquals("ab", render("{concat('a', 'b')}"));
    }

    @Test
    void substrWithAndWithoutEnd() {
        assertEquals("el", render("{substr('hello', 1, 3)}"));
        assertEquals("llo", render("{substr('hello', 2)}"));
    }

    @Test
    void lenReturnsStringLength() {
        assertEquals("5", render("{len('hello')}"));
    }

    @Test
    void numFmtFormatsNumber() {
        assertEquals("3.14", render("{numFmt(3.14159, '0.00')}"));
    }

    @Test
    void invalidExpressionIsPreserved() {
        //不存在的函数 / 参数错误：占位段原样保留
        assertEquals("{noSuchFn('x')}", render("{noSuchFn('x')}"));
        assertEquals("{dateAdd('20261008120000', 3, 'x')}",
                render("{dateAdd('20261008120000', 3, 'x')}"));
    }
}
