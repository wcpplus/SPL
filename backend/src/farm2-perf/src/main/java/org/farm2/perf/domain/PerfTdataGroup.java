package org.farm2.perf.domain;

import lombok.Data;

/**
 * 测试数据组级行（P3-F6a，详设 §2.3）：一套×一组一行（uk TDATAID+GROUPID，冗余 PROJECTID 便于级联）。
 * DATAJSON 形状按目标组类型：
 * 评价组={"skippedUnitIds":[],"tickets":[{objkey,groupId,unitId,raterKey,items:[…]}]}
 *   ——票元素形状=引擎 RawTicket+objkey（多人存储视角；字段名大小写对齐 RawTicket）；
 * 引用组={"refScores":{objkey:{prokey:[分,…]}}}——数组序=实例时序，空数组=实例缺失模拟。
 *
 * @author farm2-perf
 */
@Data
public class PerfTdataGroup {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属测试数据套 perf_tdata.ID（删套级联） */
    private String tdataid;
    /** 组ID（评价组/引用组；删组级联） */
    private String groupid;
    /** 所属项目（冗余自套，删项目直查级联） */
    private String projectid;
    /** 组级测试数据 JSON（形状见类注释；解析共用 RawTicket，禁止两套解析） */
    private String datajson;
}
