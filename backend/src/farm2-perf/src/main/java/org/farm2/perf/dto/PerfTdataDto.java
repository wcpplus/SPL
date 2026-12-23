package org.farm2.perf.dto;

import lombok.Data;

/**
 * 测试数据域写请求体（P3-F6a）：不同端点复用同一 DTO，按端点取用字段（套名/人档案 JSON/
 * 参数值 JSON/组级 DATAJSON）。
 *
 * @author farm2-perf
 */
@Data
public class PerfTdataDto {
    /** 建套：所属项目 */
    private String projectId;
    /** 建套/改套名 */
    private String setName;
    /** 人档案 JSON（{persons:[…]}，形状校验在 Service） */
    private String personsJson;
    /** 单人改名场景：原被评人名（其票与引用分键跟随迁移到新名；空=普通整档保存） */
    private String renameFrom;
    /** 参数值 JSON（{paramKey:分}） */
    private String paramValsJson;
    /** 组级 DATAJSON（评价组 tickets/引用组 refScores 形状） */
    private String dataJson;
}
