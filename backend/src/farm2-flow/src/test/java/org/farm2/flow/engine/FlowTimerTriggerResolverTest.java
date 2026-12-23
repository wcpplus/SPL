package org.farm2.flow.engine;

import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * FlowTimerTriggerResolver 测试：四种模式的渲染/校验/计算
 * （DELAY 单位换算、DATETIME 14 位 STRICT、DAILY 下一次、TEMPLATE 渲染后校验）。
 */
class FlowTimerTriggerResolverTest {

    private final FlowTitleRenderer renderer = mock(FlowTitleRenderer.class);
    private final FlowTimerTriggerResolver resolver = new FlowTimerTriggerResolver(renderer);

    private FlowGraphNode timerNode(NodeParas paras) {
        FlowGraphNode node = new FlowGraphNode();
        node.setId("n1");
        node.setType("TIMER");
        node.setTitle("定时等待 1");
        node.setParas(paras);
        return node;
    }

    // ---------------- DELAY ----------------

    @Test
    void delayTpl() {
        when(renderer.render("5", Map.of())).thenReturn("5");
        String trigger = resolver.resolveTriggerTime(timerNode(delayParas("5", "M")), Map.of());
        String expect = LocalDateTime.now().plusMinutes(5).format(FlowTimerTriggerResolver.TIME14_FMT);
        assertNear(expect, trigger, 60);
    }

    @Test
    void delayHoursAndDays() {
        when(renderer.render("2", Map.of())).thenReturn("2");
        assertNear(LocalDateTime.now().plusHours(2).format(FlowTimerTriggerResolver.TIME14_FMT),
                resolver.resolveTriggerTime(timerNode(delayParas("2", "H")), Map.of()), 60);

        when(renderer.render("3", Map.of())).thenReturn("3");
        assertNear(LocalDateTime.now().plusDays(3).format(FlowTimerTriggerResolver.TIME14_FMT),
                resolver.resolveTriggerTime(timerNode(delayParas("3", "D")), Map.of()), 60);
    }

    @Test
    void delaySeconds() {
        //秒单位（仅试运行）：now + 30 秒
        when(renderer.render("30", Map.of())).thenReturn("30");
        String expect = LocalDateTime.now().plusSeconds(30)
                .format(FlowTimerTriggerResolver.TIME14_FMT);
        assertNear(expect,
                resolver.resolveTriggerTime(timerNode(delayParas("30", "S")), Map.of()), 5);
    }

    @Test
    void delayFromTemplateVariable() {
        //模板渲染未命中→空串→未配置
        when(renderer.render("{form.days}", Map.of())).thenReturn("");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(delayParas("{form.days}", "D")), Map.of()));
        assertTrue(ex.getMessage().contains("delayTpl"));
    }

    @Test
    void delayZeroNegativeAndNonNumber() {
        when(renderer.render("0", Map.of())).thenReturn("0");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(delayParas("0", "M")), Map.of()))
                .getMessage().contains("正数"));

        when(renderer.render("-3", Map.of())).thenReturn("-3");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(delayParas("-3", "M")), Map.of()))
                .getMessage().contains("正数"));

        when(renderer.render("abc", Map.of())).thenReturn("abc");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(delayParas("abc", "M")), Map.of()))
                .getMessage().contains("整数"));
    }

    @Test
    void delayBadUnit() {
        when(renderer.render("5", Map.of())).thenReturn("5");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(delayParas("5", "X")), Map.of()))
                .getMessage().contains("延时单位"));
    }

    // ---------------- DATETIME ----------------

    @Test
    void dateTimeValidLiteral() {
        String t = "20261231235959";
        assertEquals(t, resolver.resolveTriggerTime(timerNode(dateTimeParas(t)), Map.of()));
    }

    @Test
    void dateTimePastAllowed() {
        String t = "20200101000000";
        assertEquals(t, resolver.resolveTriggerTime(timerNode(dateTimeParas(t)), Map.of()));
    }

    @Test
    void dateTimeWrongLengthNonDigitsAndOutOfRange() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dateTimeParas("20261231")), Map.of()))
                .getMessage().contains("14 位数字"));

        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dateTimeParas("2026123123595x")), Map.of()))
                .getMessage().contains("14 位数字"));

        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dateTimeParas("20260230120000")), Map.of()))
                .getMessage().contains("不可解析"));
    }

    @Test
    void dateTimeBlank() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dateTimeParas("")), Map.of()))
                .getMessage().contains("日期时间"));
    }

    // ---------------- DAILY ----------------

    @Test
    void dailyFutureTimeToday() {
        //今天 23:59 必然未到（测试在任意时刻运行）→ 今天
        String trigger = resolver.resolveTriggerTime(timerNode(dailyParas("2359")), Map.of());
        String expect = LocalDateTime.now().withHour(23).withMinute(59).withSecond(0).withNano(0)
                .format(FlowTimerTriggerResolver.TIME14_FMT);
        assertEquals(expect, trigger);
    }

    @Test
    void dailyPastTimeTomorrow() {
        //00:00 必然已过（除恰为 0 点的极端边界，测试本身有耗时）→ 明天 00:00
        String trigger = resolver.resolveTriggerTime(timerNode(dailyParas("0000")), Map.of());
        String expect = LocalDateTime.now().plusDays(1).withHour(0).withMinute(0).withSecond(0).withNano(0)
                .format(FlowTimerTriggerResolver.TIME14_FMT);
        assertEquals(expect, trigger);
    }

    @Test
    void dailyBadFormat() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dailyParas("2400")), Map.of()))
                .getMessage().contains("HHmm"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dailyParas("900")), Map.of()))
                .getMessage().contains("HHmm"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(dailyParas("")), Map.of()))
                .getMessage().contains("每日时刻"));
    }

    // ---------------- TEMPLATE ----------------

    @Test
    void templateLiteralValid() {
        String t = "20261231235959";
        when(renderer.render(t, Map.of())).thenReturn(t);
        assertEquals(t, resolver.resolveTriggerTime(timerNode(templateParas(t)), Map.of()));
    }

    @Test
    void templateRenderedInvalid() {
        //渲染结果非 14 位 → 失败
        when(renderer.render("2026", Map.of())).thenReturn("2026");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(templateParas("2026")), Map.of()))
                .getMessage().contains("timeTemplate"));
    }

    @Test
    void templateRenderedBlank() {
        //含 {变量} 但渲染为空 → 失败
        when(renderer.render("{form.date}", Map.of())).thenReturn("");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(templateParas("{form.date}")), Map.of()));
        assertTrue(ex.getMessage().contains("渲染结果为空"));
    }

    @Test
    void templateBlankConfig() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(templateParas("")), Map.of()))
                .getMessage().contains("timeTemplate"));
    }

    // ---------------- 模式缺失 ----------------

    @Test
    void modeMissing() {
        NodeParas paras = delayParas("5", "M");
        paras.setTimerMode(null);
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> resolver.resolveTriggerTime(timerNode(paras), Map.of()))
                .getMessage().contains("定时模式"));
    }

    // ---------------- paras 构造 ----------------

    private NodeParas delayParas(String tpl, String unit) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DELAY");
        paras.setDelayTpl(tpl);
        paras.setDelayUnit(unit);
        return paras;
    }

    private NodeParas dateTimeParas(String value) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DATETIME");
        paras.setAtTimeTpl(value);
        return paras;
    }

    private NodeParas dailyParas(String hhmm) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("DAILY");
        paras.setDailyTime(hhmm);
        return paras;
    }

    private NodeParas templateParas(String tpl) {
        NodeParas paras = new NodeParas();
        paras.setTimerMode("TEMPLATE");
        paras.setTimeTemplate(tpl);
        return paras;
    }

    /** 断言两个 yyyyMMddHHmmss 相差不超过 toleranceSeconds */
    private void assertNear(String expected, String actual, long toleranceSeconds) {
        long seconds = Math.abs(java.time.Duration.between(
                LocalDateTime.parse(expected, FlowTimerTriggerResolver.TIME14_FMT),
                LocalDateTime.parse(actual, FlowTimerTriggerResolver.TIME14_FMT)).getSeconds());
        assertTrue(seconds <= toleranceSeconds, "expected ~" + expected + " but " + actual);
    }
}
