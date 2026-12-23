package org.farm2.perf.dto.rrun;

import lombok.Data;

/**
 * 结果规则执行记录只读视图（P5-R4b，GET /api/perfrrule/runs 响应行）。
 *
 * <p>白名单 DTO，字段集合有反射断言钉死，禁止内嵌 PerfRrun 实体：rrun 表无姓名/周期名列，
 * 这两列由 Service 从 JOIN PERF_SHEET/PERF_CYCLE 的大写列 Map 转译；不暴露骨架 STATE/NOTE 等内部列。
 *
 * @author farm2-perf
 */
@Data
public class PerfRuleRunView {
    /** 执行记录 ID */
    private String id;
    private String cycleId;
    /** JOIN PERF_CYCLE 取的周期名 */
    private String cycleName;
    private String sheetId;
    /** JOIN PERF_SHEET 取的被考核人姓名 */
    private String objName;
    /** JOIN PERF_SHEET 取的机构名快照 */
    private String orgName;
    /** 命中的快照规则 ID */
    private String ruleId;
    /** 幂等键 RULEID:CYCLEID:SHEETID */
    private String execKey;
    /** 目标事件身份（对象.动作） */
    private String actionType;
    /** 0待发射/1发射中/2已发射/3待人工核对 */
    private String rState;
    /** 派发次数 */
    private Integer attempts;
    /** 命中证据 JSON（连续窗口/累计计数/摘要哈希） */
    private String matchJson;
    /** 事件参数快照 JSON */
    private String parasJson;
    /** 认领时刻 */
    private String claimTime;
    /** 成功发射时刻 */
    private String emitTime;
    /** 最近异常摘要 */
    private String lastError;
    /** 记录创建时刻 */
    private String ctime;
}
