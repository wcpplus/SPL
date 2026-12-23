package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 数据池值：外部系统推送的客观数据行（多条；F6 切片消费，P4-F1 只建表与实体）。
 * 对应表 perf_data_value。STATE=9 作废=软删留痕，查询只认 1，物理清理交保留期。
 * 取值排序确定性：first/last 的 ORDER BY = OCCURDATE, RECEIVETIME, ID。
 *
 * @author farm2-perf
 */
@Data
public class PerfDataValue {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1有效、9作废（软删留痕） */
    private String state;
    /** 数据注册 ID */
    private String registerid;
    /** 主体类型：1人、2机构、3公司 */
    private String subjecttype;
    /** 主体：loginname/机构 ID/公司=NONE */
    private String subjectkey;
    /** 指标 key 冗余 */
    private String indkey;
    /** 指标值 key 冗余 */
    private String valuekey;
    /** 业务发生日（yyyyMMdd；区间过滤/折叠排序用） */
    private String occurdate;
    /** 接收时间（保留期清理基准） */
    private String receivetime;
    /** 数字值（VALUETYPE=3） */
    private BigDecimal numval;
    /** 选项原始值（VALUETYPE=11） */
    private String optval;
    /** 来源：1HTTP接口、2EXCEL导入、3事件注入、4手工录入（测试造数） */
    private String source;
    /** 推送批次号（幂等键段） */
    private String batchid;
    /** 批次内行号（幂等键段；first/last 排序段） */
    private Integer lineno;
}
