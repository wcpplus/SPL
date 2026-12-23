package org.farm2.perf.domain;

import lombok.Data;

/**
 * 指标分类（树形）：指标库的归类维度，指标经 perf_itype_rel 与分类多对多挂接
 * 对应表 perf_itype；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 *
 * @author farm2-perf
 */
@Data
public class PerfItype {
    //注意：本类只允许声明表字段。框架 DataSelectFields 反射 getDeclaredFields 不过滤 static，
    //在实体里放常量会被翻译成不存在的 SQL 列（2026-12-09 踩坑，常量见 PerfItypeConstants）。
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 父分类 ID，顶级填 NONE */
    private String parentid;
    /** 树路径码（祖先ID链拼接） */
    private String treecode;
    /** 位次（同级从 1 连续编号） */
    private Integer sortcode;
    /** 分类名称 */
    private String name;
}
