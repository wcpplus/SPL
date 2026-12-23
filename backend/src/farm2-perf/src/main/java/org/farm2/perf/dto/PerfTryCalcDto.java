package org.farm2.perf.dto;

import lombok.Data;

/**
 * trycalc 请求体（P3-F6a，详设 §2.3）：{tdataId, groupId, force?}。
 * force=true=「强制运算（预演缺值场景）」——跳过聚合完整性预检，缺值者逐人标 pending。
 *
 * @author farm2-perf
 */
@Data
public class PerfTryCalcDto {
    /** 测试数据套（锁定卡内当前显示套） */
    private String tdataId;
    /** 目标组（评价组=本组票；聚合组/根组=子树叶子按人汇总） */
    private String groupId;
    /** 强制运算逃生门（R19） */
    private Boolean force;
}
