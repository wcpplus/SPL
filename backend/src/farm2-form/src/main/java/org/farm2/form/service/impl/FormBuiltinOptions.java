package org.farm2.form.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 内禀固定选项字段（18 性别 / 19 学历）的标准选项集。
 *
 * <p>与字典型(5/6)、字段内置选项型(11/12)的区别：选项由代码内置、全系统统一，
 * 管理员不可改、不占 OPTIONS 列，业务统计可按 fieldtype 可靠识别语义字段
 * （不用依赖配置约定或字典 key）。值存 code（英文短码），label 仅用于展示。
 *
 * @author SPL
 */
public final class FormBuiltinOptions {

    /** 选项项（值与展示名；与 11/12 的 {label,value} JSON 同构，便于各消费方复用） */
    public record OptionItem(String value, String label) {
        public Map<String, String> toMap() {
            return Map.of("value", value, "label", label);
        }
    }

    /** 性别（两项，GB/T 2261.1 取实务子集；未采集=字段留空，不设"未知"项） */
    public static final List<OptionItem> GENDER_OPTIONS = List.of(
            new OptionItem("MALE", "男"),
            new OptionItem("FEMALE", "女"));

    /** 学历（GB/T 4658 实务精简集：只取毕业层级，不含结业/肄业，短码自洽） */
    public static final List<OptionItem> EDUCATION_OPTIONS = List.of(
            new OptionItem("DOCTOR", "博士研究生"),
            new OptionItem("MASTER", "硕士研究生"),
            new OptionItem("BACHELOR", "大学本科"),
            new OptionItem("COLLEGE", "大学专科"),
            new OptionItem("POLYTECH", "中专/中技"),
            new OptionItem("HIGH", "高中"),
            new OptionItem("JUNIOR", "初中及以下"));

    /** 籍贯（GB/T 2260 省级区划 34 项，取前两位数字码，定义序=国标序；粒度拍板：一期只到省级） */
    public static final List<OptionItem> NATIVE_PLACE_OPTIONS = List.of(
            new OptionItem("11", "北京市"), new OptionItem("12", "天津市"),
            new OptionItem("13", "河北省"), new OptionItem("14", "山西省"),
            new OptionItem("15", "内蒙古自治区"),
            new OptionItem("21", "辽宁省"), new OptionItem("22", "吉林省"),
            new OptionItem("23", "黑龙江省"),
            new OptionItem("31", "上海市"), new OptionItem("32", "江苏省"),
            new OptionItem("33", "浙江省"), new OptionItem("34", "安徽省"),
            new OptionItem("35", "福建省"), new OptionItem("36", "江西省"),
            new OptionItem("37", "山东省"),
            new OptionItem("41", "河南省"), new OptionItem("42", "湖北省"),
            new OptionItem("43", "湖南省"), new OptionItem("44", "广东省"),
            new OptionItem("45", "广西壮族自治区"), new OptionItem("46", "海南省"),
            new OptionItem("50", "重庆市"), new OptionItem("51", "四川省"),
            new OptionItem("52", "贵州省"), new OptionItem("53", "云南省"),
            new OptionItem("54", "西藏自治区"),
            new OptionItem("61", "陕西省"), new OptionItem("62", "甘肃省"),
            new OptionItem("63", "青海省"), new OptionItem("64", "宁夏回族自治区"),
            new OptionItem("65", "新疆维吾尔自治区"),
            new OptionItem("71", "台湾省"),
            new OptionItem("81", "香港特别行政区"), new OptionItem("82", "澳门特别行政区"));

    private static final Map<String, List<OptionItem>> BY_TYPE = Map.of(
            FormFieldType.GENDER, GENDER_OPTIONS,
            FormFieldType.EDUCATION, EDUCATION_OPTIONS,
            FormFieldType.NATIVE_PLACE, NATIVE_PLACE_OPTIONS);

    private FormBuiltinOptions() {
    }

    /** 类型是否为内禀选项类型（18/19/21） */
    public static boolean supports(String fieldtype) {
        return BY_TYPE.containsKey(fieldtype);
    }

    /** 选项清单（类型非内禀返回空表） */
    public static List<OptionItem> getOptions(String fieldtype) {
        return BY_TYPE.getOrDefault(fieldtype, List.of());
    }

    /** 合法 code 集合 */
    public static Set<String> validCodes(String fieldtype) {
        return getOptions(fieldtype).stream().map(OptionItem::value).collect(Collectors.toSet());
    }

    /** 值是否合法 code */
    public static boolean isValidCode(String fieldtype, String code) {
        return code != null && validCodes(fieldtype).contains(code);
    }

    /** code → 展示名（查不到回退 code 本身） */
    public static String labelOf(String fieldtype, String code) {
        return getOptions(fieldtype).stream()
                .filter(o -> o.value().equals(code))
                .map(OptionItem::label)
                .findFirst()
                .orElse(code);
    }
}
