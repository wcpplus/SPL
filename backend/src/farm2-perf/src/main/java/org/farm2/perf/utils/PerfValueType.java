package org.farm2.perf.utils;

import java.util.Set;

/**
 * 指标值类型（R23）。
 * <p>
 * 编码与 farm2-form {@code FormFieldType} 同一空间（perf 不依赖 form 模块，见 R8，
 * 故本地登记同源常量，新增类型时两边对照）：本批白名单 6 种——
 * 3 数字 / 11 选项单选 / 1 文本 / 2 长文本 / 4 日期 / 7 附件。
 * 后续放开 12 选项多选 / 5 字典单选 / 14 时间时只改白名单与渲染器，perf_ivalue 表结构不变。
 *
 * @author farm2-perf
 */
public final class PerfValueType {
    /** 单行文本（FormFieldType.TEXT） */
    public static final String TEXT = "1";
    /** 多行文本（FormFieldType.TEXTAREA） */
    public static final String TEXTAREA = "2";
    /** 数字（FormFieldType.NUMBER） */
    public static final String NUMBER = "3";
    /** 日期（FormFieldType.DATE） */
    public static final String DATE = "4";
    /** 附件（FormFieldType.FILE） */
    public static final String FILE = "7";
    /** 选项单选（FormFieldType.OPTION_SINGLE）：选项+默认档分在指标层定义，P2 挂接可覆盖档分 */
    public static final String OPTION_SINGLE = "11";

    /** 本批合法值类型白名单 */
    public static final Set<String> ALL = Set.of(TEXT, TEXTAREA, NUMBER, DATE, FILE, OPTION_SINGLE);
    /** 可计分类型（数字/选项）：参与得分四态判定 */
    public static final Set<String> SCORABLE = Set.of(NUMBER, OPTION_SINGLE);
    /** 文本族（挂 VALIDLEN） */
    public static final Set<String> TEXT_LIKE = Set.of(TEXT, TEXTAREA);
    /** 得分公式中数字型值可引用的目标值与单位属性 */
    public static final Set<String> NUMBER_VALUE_ATTRS = Set.of("targetval", "baseval", "stretchval", "unit");

    private PerfValueType() {
    }

    public static boolean isNumber(String t) {
        return NUMBER.equals(t);
    }

    public static boolean isOption(String t) {
        return OPTION_SINGLE.equals(t);
    }
}
