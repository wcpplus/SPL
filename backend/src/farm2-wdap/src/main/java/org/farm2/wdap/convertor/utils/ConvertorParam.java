package org.farm2.wdap.convertor.utils;


import lombok.Data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 转换器参数封装类
 *
 * <p>{@link #type} 描述参数的 UI/语义类型，前台据此决定用何种控件展示：
 * <ul>
 *   <li>{@link #TYPE_STRING}（默认，向后兼容） → 文本框</li>
 *   <li>{@link #TYPE_NUMBER} → 数字输入</li>
 *   <li>{@link #TYPE_ENUM}   → 下拉框，候选项来自 {@link #options}</li>
 *   <li>{@link #TYPE_BOOLEAN}→ 开关；value 序列化为 "1"/"0" 字符串，与既有布尔字段（如 state）保持一致</li>
 * </ul>
 * <p><b>为什么保留字符串 value？</b>转换器参数最终以 JSON 存表、以 Map&lt;String,ConvertorParam&gt; 传入
 * {@code runConvert}，历史所有实现类都按 String 解析——统一保留字符串形式避免破坏契约，
 * 类型信息只用于前台展示和后端 {@link #valideParams} 校验。</p>
 *
 * @author Wd
 */
@Data
public class ConvertorParam {
    public static final String TYPE_STRING = "string";
    public static final String TYPE_NUMBER = "number";
    public static final String TYPE_ENUM = "enum";
    public static final String TYPE_BOOLEAN = "boolean";

    private String field;
    private String title;
    private String note;
    private String value;
    /** UI/语义类型；null 或空视为 {@link #TYPE_STRING}，用于兼容存量数据反序列化 */
    private String type;
    /** enum 类型的候选项；仅 {@link #TYPE_ENUM} 使用，其它类型可为 null */
    private List<Option> options;

    /**
     * 无参构造：Jackson 走 property-based Creator 反序列化时必须。
     * 显式声明多参构造后 Java 不再自动合成无参构造，缺失会导致
     * {@code Cannot construct instance of ConvertorParam (no Creators...)}。
     */
    public ConvertorParam() {
    }

    /** 兼容历史构造：默认 type=string，不指定 options */
    public ConvertorParam(String field, String title, String note, String val) {
        this(field, title, note, val, TYPE_STRING, null);
    }

    /** 数字/布尔等无候选项的类型使用此构造 */
    public ConvertorParam(String field, String title, String note, String val, String type) {
        this(field, title, note, val, type, null);
    }

    /** 枚举类型使用此构造：显式提供候选项 */
    public ConvertorParam(String field, String title, String note, String val, String type, List<Option> options) {
        super();
        this.field = field;
        this.title = title;
        this.note = note;
        this.value = val;
        this.type = type;
        this.options = options;
    }

    /** 便捷构造枚举候选项列表 */
    public static List<Option> enumOptions(Option... options) {
        return new ArrayList<>(Arrays.asList(options));
    }

    /** 枚举候选项 label + value 结构；label 用于展示、value 是实际存入 {@link ConvertorParam#value} 的字符串 */
    @Data
    public static class Option {
        private String label;
        private String value;

        public Option() {
        }

        public Option(String label, String value) {
            this.label = label;
            this.value = value;
        }

        public static Option of(String label, String value) {
            return new Option(label, value);
        }
    }
}
