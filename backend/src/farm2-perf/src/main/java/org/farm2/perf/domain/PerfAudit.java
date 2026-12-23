package org.farm2.perf.domain;

import lombok.Data;

/**
 * 统一审计日志（只追加不删除不修改）：评分/校准/调整/目标变更全留痕
 * 对应表 perf_audit；字段名小驼峰转大写即为列名。
 *
 * @author farm2-perf
 */
@Data
public class PerfAudit {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    /** 操作人姓名冗余 */
    private String cusername;
    /** 对象类型：TARGET目标/SCORE评分/SHEET考核表/GRADE等次/CYCLE周期 */
    private String objtype;
    /** 对象ID */
    private String objid;
    /** 动作（EDIT/DISABLE/ENABLE/DELETE/ALIGN_DEL等） */
    private String action;
    /** 变更前值（变更字段JSON） */
    private String beforeval;
    /** 变更后值（变更字段JSON） */
    private String afterval;
    /** 变更原因 */
    private String reason;
    /** 业务意义操作人loginname（兼容代录） */
    private String operkey;
    /** 业务意义操作人姓名 */
    private String opername;
    /** 操作时间 yyyyMMddHHmmss */
    private String optime;
    /** 产生审计时固化的周期归属；全局对象或无法识别的历史记录为 null */
    private String cycleid;
}
