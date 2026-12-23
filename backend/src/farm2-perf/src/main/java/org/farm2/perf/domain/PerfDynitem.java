package org.farm2.perf.domain;

import lombok.Data;

/**
 * 动态指标行：动态添加指标（挂接 DYNAMICADD=1）在运行期的行定义。
 * 对应表 perf_dynitem；精简骨架。只存行自定义字段值，不存分——
 * 行评分统一走 perf_score（DYNID 关联本行）。
 *
 * @author farm2-perf
 */
@Data
public class PerfDynitem {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1） */
    private String state;
    /** 所属周期 */
    private String cycleid;
    /** 所属考核表 */
    private String sheetid;
    /** 评价分组 */
    private String groupid;
    /** 动态添加指标 key */
    private String indkey;
    /** 行自定义字段值（列元定义=挂接指标 perf_ivalue 值定义快照） */
    private String valuesjson;
    /** 位次（作用域=(SHEETID,GROUPID,INDKEY)，FarmSortUtils） */
    private Integer sortcode;
    /** F3 行状态：1=草稿（仅属主评价人取票可见）、2=正式（提交转正式，他单元只读可见） */
    private String rowstate;
    /** F3 行属主评价人 loginname（动态行仅本人单元可增删，改派时随票换属主）；NONE=历史/系统行 */
    private String raterkey;
}
