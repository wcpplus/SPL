package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 人才盘点项目主表（perf_treview，P6-1）。
 * 通用 STATE 恒 '1'，业务态走 TSTATE（0草稿/1盘点中/2已定稿/9作废）；
 * 两轴配置以 JSON 字符串存 AXISXJSON/AXISYJSON（大 JSON 列方案，不建独立轴档表）。
 * 字段名小驼峰转大写即为物理列名，框架不做驼峰转下划线；业务常量不得放进本实体。
 *
 * @author farm2-perf
 */
@Data
public class PerfTreview {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态恒 1；作废走 TSTATE=9 */
    private String state;
    private String note;
    /** 盘点项目名称（必填，自描述含年度/期次，故不单设年度期次字段） */
    private String name;
    /** 业务态：0草稿、1盘点中、2已定稿、9作废 */
    private String tstate;
    /** 横轴绑定周期 ID，不绑=NONE */
    private String cyclexid;
    /** 纵轴绑定周期 ID，不绑=NONE */
    private String cycleyid;
    /** 横轴配置快照（档/绑定等次/配额 JSON） */
    private String axisxjson;
    /** 纵轴配置快照（结构同 AXISXJSON） */
    private String axisyjson;
    /** 圈人条件快照 {orgs,posts,managers:[{managerKey,directOnly}],users} */
    private String scopesnapjson;
    /** 格子配额（key=横档位次,纵档位次；0不限/1人数/2比例；位次随档锁定，复制自然跟随） */
    private String quotajson;
    /** 项目级乐观锁版本 */
    private Integer revision;
}
