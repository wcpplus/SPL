package org.farm2.perf.domain;

import lombok.Data;

/**
 * 360 评价人组（项目级定义）：6 型评分单元按 ID 引用（EVALREF={raterGroupId,name}）。
 * 对应表 perf_rater_group；人数模型于 2026-11-04 拍板收敛：
 * 评价人数 RATERCOUNT（N 空=全员；直接发卷候选&gt;N 确定性随机取 N、≤N 全员；HR圈定为建议人数）
 * +最少有效票 MINRATER（算分闸，空=不限）+圈人模式 PICKMODE；不再有随机开关/人数上限。
 * SCOPEJSON 与 POSTSCOPE 同构：{posts,orgs,roles,users[]} 四维并集去重。
 *
 * @author farm2-perf
 */
@Data
public class PerfRaterGroup {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1开放、0禁用、9删除 */
    private String state;
    private String note;
    /** 所属考核项目（组为项目级资源） */
    private String projectid;
    /** 组名（项目内唯一） */
    private String name;
    /** 候选范围 {posts:[],orgs:[],roles:[],users:[]} */
    private String scopejson;
    /** 圈人模式：1直接发卷、2HR圈定 */
    private String pickmode;
    /** 评价人数 N：空=全员；直接发卷候选>N 确定性随机取 N；HR圈定为建议人数 */
    private Integer ratercount;
    /** 最少有效票（算分闸：有效票少于此数挂起不出分；空=不限） */
    private Integer minrater;
    /** 位次（作用域=PROJECTID，FarmSortUtils） */
    private Integer sortcode;
}
