package org.farm2.flow.enums;

/**
 * 上下文变量值类型（flow_variable.VTYPE）
 *
 * @author SPL
 */
public class FlowVariableType {
    /** 字符串（明细行数组也以 S 存 JSON 文本） */
    public static final String STRING = "S";
    /** 数字 */
    public static final String NUMBER = "N";
    /** 布尔 */
    public static final String BOOLEAN = "B";
    /** 用户（值=登录名；人员选择字段产出，元数据可识别） */
    public static final String USER = "U";
    /** 岗位（值=岗位编码；岗位选择字段产出） */
    public static final String POSITION = "P";
    /** 组织机构（值=机构 ID；组织机构选择字段产出，v0.13.0） */
    public static final String ORG = "O";
}
