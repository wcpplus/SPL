package org.farm2.perf.domain;

import lombok.Data;

/**
 * 战略目标（四级树：1企业、2部门、3岗位、4个人，可跳层挂载）
 * 对应表 perf_target；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 *
 * @author farm2-perf
 */
@Data
public class PerfTarget {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    private String parentid;
    private String treecode;
    private Integer sortcode;
    /** 目标名称 */
    private String name;
    /** 层级：1企业、2部门、3岗位、4个人 */
    private String tgtlevel;
    /** 部门级绑定机构，其他层级填NONE */
    private String orgid;
    /** 岗位级绑定HR岗位，其他层级填NONE */
    private String postid;
    /** 个人级绑定人（loginname），其他层级填NONE */
    private String ownerkey;
    /** 建议考核节奏：1月、2季、3半年、4年、5不限，仅作默认提示 */
    private String cycletype;
    /** 目标有效期起 */
    private String begindate;
    /** 目标有效期止 */
    private String enddate;
    /** 可见范围：1全员公开、2按数据权限 */
    private String visrange;
    /** 目标标签（perf_ttag.TAGKEY逗号串，FIND_IN_SET匹配） */
    private String tags;
    /** 目标描述（富文本，不含图片附件） */
    private String content;
    /** 当前版本号，业务字段变更+1 */
    private Integer version;
}
