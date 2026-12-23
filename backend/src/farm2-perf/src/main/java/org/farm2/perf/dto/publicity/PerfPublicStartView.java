package org.farm2.perf.dto.publicity;

import lombok.Data;

/**
 * 开始公示的响应视图：回显冻结的双期限与考核表迁移结果。
 * 白名单 DTO，不内嵌周期/考核表实体，防实体扩列意外泄漏（详设 §12.5）。
 */
@Data
public class PerfPublicStartView {
    private String cycleId;
    /** 迁移后的周期态，恒为 6 公示中 */
    private String cstate;
    /** 本人反馈与公示开始时刻 yyyyMMddHHmmss */
    private String publishBegin;
    /** 公示截止时刻 yyyyMMddHHmmss（=最短公示等待与名单编辑截止） */
    private String publishEnd;
    /** 新申诉受理截止时刻 yyyyMMddHHmmss */
    private String appealEnd;
    /** 本场冻结的公示工作日（来源 CONFJSON，仅回显审计口径） */
    private Integer publishDays;
    /** 本场冻结的申诉受理工作日 */
    private Integer appealDays;
    /** 考核表 5→6 实际迁移数（特殊处理表保持 9 不计；0 合法） */
    private Integer migratedCount;
}
