package org.farm2.form.service.impl;

/**
 * 表单字段类型编码
 *
 * @author SPL
 */
public class FormFieldType {
    public static final String TEXT = "1";
    public static final String TEXTAREA = "2";
    public static final String NUMBER = "3";
    public static final String DATE = "4";
    public static final String DIC_SINGLE = "5";
    public static final String DIC_MULTI = "6";
    public static final String FILE = "7";
    /** 静态文本（无值/无校验，CONTENT 纯展示，支持 {变量key} 占位符插值） */
    public static final String STATIC_TEXT = "8";
    /** 人员选择（弹窗选人，值=登录名；业务选择类） */
    public static final String USER_PICK = "9";
    /** 岗位选择（弹窗选岗位，值=岗位编码；业务选择类） */
    public static final String POSITION_PICK = "10";
    /** 内置选项单选（OPTIONS 存选项清单 JSON [{label,value}]；值=value，校验/翻译与字典单选同口径） */
    public static final String OPTION_SINGLE = "11";
    /** 内置选项多选（值=逗号分隔 value；校验/翻译与字典多选同口径） */
    public static final String OPTION_MULTI = "12";
    /** 用户详情按钮（绑定值为用户登录名的变量，点击弹窗查看用户只读详情；无值/不提交，不用于明细） */
    public static final String USER_DETAIL = "13";
    /** 时间（时分秒选择器，值=6 位字符串 HHmmss，如 093000；校验拒绝越界时分秒） */
    public static final String TIME = "14";
    /** 组织机构选择（弹窗选机构树，值=机构 ID；业务选择类，不用于明细） */
    public static final String ORG_PICK = "15";
    /**
     * 登录名（账号字段，渲染同单行文本）：流程表单提交前由 FlowFormValidator 同步验重，
     * farm2_local_user 命中（含禁用/预建号，不分 STATE）即判占用；格式/长度走通用 VALIDREG/VALIDLEN。
     * 不用于明细；HR 档案场景不验重（落入文本口径）。
     */
    public static final String LOGIN_NAME = "16";
    /** 身份证号（档案语义文本）：18 位 GB 11643 校验位+出生日期真实日历，见 FormIdCardRule */
    public static final String ID_CARD = "17";
    /** 性别（档案语义单选）：选项内禀于 FormBuiltinOptions（MALE/FEMALE），不绑字典/OPTIONS */
    public static final String GENDER = "18";
    /** 学历（档案语义单选）：选项内禀于 FormBuiltinOptions（GB 实务精简集 7 项短码） */
    public static final String EDUCATION = "19";
    /**
     * 生日（档案语义日期）：渲染/校验/存储与日期 4 同口径（yyyyMMdd 真实日历日）；
     * 生日提醒扫描器按本类型锚定发布模板中的首个该类型字段（无需约定 FIELDKEY）
     */
    public static final String BIRTHDAY = "20";
    /** 籍贯（档案语义单选）：选项内禀于 FormBuiltinOptions（GB/T 2260 省级 34 项 2 位码），不绑字典/OPTIONS */
    public static final String NATIVE_PLACE = "21";

    /** 是否内置选项类（11/12）：OPTIONS 列携带选项清单 */
    public static boolean isOptionType(String type) {
        return OPTION_SINGLE.equals(type) || OPTION_MULTI.equals(type);
    }

    /** 是否日期族（4 日期/20 生日）：值=yyyyMMdd 8 位真实日历日，渲染/校验/筛选同口径 */
    public static boolean isDateLike(String type) {
        return DATE.equals(type) || BIRTHDAY.equals(type);
    }

    /** 是否内禀固定选项类（18 性别/19 学历/21 籍贯）：选项由代码内置（FormBuiltinOptions），不绑字典、不占 OPTIONS 列 */
    public static boolean isBuiltinOptionType(String type) {
        return GENDER.equals(type) || EDUCATION.equals(type) || NATIVE_PLACE.equals(type);
    }
}
