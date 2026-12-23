package org.farm2.flow.engine;

import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * TIMER 节点触发时间解析：按模式渲染/校验 → 计算 TRIGERTIME（yyyyMMddHHmmss）。
 *
 * <p>四种模式（平级）：
 * <ul>
 *   <li>DELAY 延时等待：数值 + 单位（分/时/天；秒仅试运行快进测试，发布被拦截），now + N × 单位；</li>
 *   <li>DATETIME 指定日期时间：选择器给出 yyyyMMddHHmmss；</li>
 *   <li>DAILY 每日时刻：选择器给出 HHmm，算该时刻的下一次（今天未到→今天，已过→明天）；</li>
 *   <li>TEMPLATE 时间模板：开放式输入（字面 yyyyMMddHHmmss 或 {变量key}），渲染后严格校验。</li>
 * </ul>
 *
 * <p>纯计算，发布校验与引擎运行期共用同一套格式常量，避免"发布放行、运行期报错"口径漂移。
 *
 * @author SPL
 */
@Component
public class FlowTimerTriggerResolver {

    /** 到点时间编码格式（STRICT：月/日越界直接拒绝） */
    public static final DateTimeFormatter TIME14_FMT =
            DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);

    /** 14 位纯数字（字面量预检；最终以 STRICT parse 为准） */
    public static final Pattern TIME14_PATTERN = Pattern.compile("^\\d{14}$");

    /** 每日时刻 4 位 HHmm */
    public static final Pattern DAILY_TIME_PATTERN = Pattern.compile("^([01]\\d|2[0-3])[0-5]\\d$");

    /** DELAY 延时单位 */
    public static final String UNIT_MINUTES = "M";
    public static final String UNIT_HOURS = "H";
    public static final String UNIT_DAYS = "D";
    /** 秒：仅试运行有效（发布硬校验拦截，供设计器快进测试延时节点） */
    public static final String UNIT_SECONDS = "S";

    /** 模式码 */
    public static final String MODE_DELAY = "DELAY";
    public static final String MODE_DATETIME = "DATETIME";
    public static final String MODE_DAILY = "DAILY";
    public static final String MODE_TEMPLATE = "TEMPLATE";

    private final FlowTitleRenderer titleRenderer;

    @Autowired
    public FlowTimerTriggerResolver(FlowTitleRenderer titleRenderer) {
        this.titleRenderer = titleRenderer;
    }

    /**
     * 计算触发时间。
     *
     * @throws IllegalArgumentException 模式/单位非法或渲染结果不合法（消息含节点名与具体字段名）
     */
    public String resolveTriggerTime(FlowGraphNode node, Map<String, Object> env) {
        NodeParas paras = node.getParas();
        if (paras == null) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」未配置定时模式");
        }
        String mode = paras.getTimerMode();
        if (MODE_DELAY.equals(mode)) {
            return resolveDelay(node, paras, env);
        }
        if (MODE_DATETIME.equals(mode)) {
            return resolveDateTime(node, paras);
        }
        if (MODE_DAILY.equals(mode)) {
            return resolveDaily(node, paras);
        }
        if (MODE_TEMPLATE.equals(mode)) {
            return resolveTemplate(node, paras, env);
        }
        throw new IllegalArgumentException(
                "定时等待节点「" + node.getTitle()
                        + "」未选择有效定时模式（延时等待/指定日期时间/每日时刻/时间模板）");
    }

    /** DELAY：渲染延时数值 → 正整数校验 → now + N × 单位 */
    private String resolveDelay(FlowGraphNode node, NodeParas paras, Map<String, Object> env) {
        String unit = paras.getDelayUnit();
        if (!UNIT_MINUTES.equals(unit) && !UNIT_HOURS.equals(unit)
                && !UNIT_DAYS.equals(unit) && !UNIT_SECONDS.equals(unit)) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle()
                            + "」延时单位无效（支持秒/分/时/天），当前值：" + unit);
        }
        String text = renderText(paras.getDelayTpl(), env);
        if (text.isBlank()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」延时数值(delayTpl)未配置");
        }
        long amount;
        try {
            amount = Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle()
                            + "」延时数值(delayTpl)必须为整数，当前值：" + text);
        }
        if (amount <= 0) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle()
                            + "」延时数值(delayTpl)必须为正数（>0），当前值：" + text);
        }
        LocalDateTime trigger = switch (unit) {
            case UNIT_SECONDS -> LocalDateTime.now().plusSeconds(amount);
            case UNIT_MINUTES -> LocalDateTime.now().plusMinutes(amount);
            case UNIT_HOURS -> LocalDateTime.now().plusHours(amount);
            default -> LocalDateTime.now().plusDays(amount);
        };
        return trigger.format(TIME14_FMT);
    }

    /** DATETIME：14 位 STRICT 校验；过去时间合法（下轮扫描即触发） */
    private String resolveDateTime(FlowGraphNode node, NodeParas paras) {
        String text = paras.getAtTimeTpl() == null ? "" : paras.getAtTimeTpl().trim();
        if (text.isBlank()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」指定日期时间未选择");
        }
        return parseTime14(node, text, "指定日期时间");
    }

    /** DAILY：HHmm 校验 → 该时刻的下一次（含"当前时刻"边界：现在即到则取今天） */
    private String resolveDaily(FlowGraphNode node, NodeParas paras) {
        String text = paras.getDailyTime() == null ? "" : paras.getDailyTime().trim();
        if (text.isBlank()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」每日时刻未选择");
        }
        if (!DAILY_TIME_PATTERN.matcher(text).matches()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle()
                            + "」每日时刻必须为 HHmm（0000~2359），当前值：" + text);
        }
        int hour = Integer.parseInt(text.substring(0, 2));
        int minute = Integer.parseInt(text.substring(2, 4));
        LocalDateTime today = LocalDateTime.now().withHour(hour).withMinute(minute)
                .withSecond(0).withNano(0);
        LocalDateTime trigger = today.isBefore(LocalDateTime.now()) ? today.plusDays(1) : today;
        return trigger.format(TIME14_FMT);
    }

    /** TEMPLATE：渲染开放式模板 → 14 位 STRICT 校验（渲染结果非法即失败） */
    private String resolveTemplate(FlowGraphNode node, NodeParas paras, Map<String, Object> env) {
        String rawTpl = paras.getTimeTemplate() == null ? "" : paras.getTimeTemplate().trim();
        if (rawTpl.isBlank()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」时间模板(timeTemplate)未配置");
        }
        String text = renderText(paras.getTimeTemplate(), env);
        if (text.isBlank()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」时间模板(timeTemplate)渲染结果为空");
        }
        return parseTime14(node, text, "时间模板(timeTemplate)");
    }

    /** 14 位数字 + STRICT 解析；失败消息统一含字段名与当前值 */
    private String parseTime14(FlowGraphNode node, String text, String fieldName) {
        if (!TIME14_PATTERN.matcher(text).matches()) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」" + fieldName
                            + "必须为 14 位数字时间编码 yyyyMMddHHmmss，当前值：" + text);
        }
        try {
            LocalDateTime.parse(text, TIME14_FMT);
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "定时等待节点「" + node.getTitle() + "」" + fieldName
                            + "时间不可解析（年月日时分秒越界），当前值：" + text);
        }
        return text;
    }

    /** 渲染模板并 trim；渲染器未命中变量返回空串 */
    private String renderText(String tpl, Map<String, Object> env) {
        String text = titleRenderer.render(tpl, env);
        return text == null ? "" : text.trim();
    }
}
