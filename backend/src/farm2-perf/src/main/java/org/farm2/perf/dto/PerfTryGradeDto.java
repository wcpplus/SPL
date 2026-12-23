package org.farm2.perf.dto;

import lombok.Data;

/**
 * trygrade 请求体（P3-F4，详设 §2.3）：{tdataId, gradeOverride?, force?}。
 *
 * @author farm2-perf
 */
@Data
public class PerfTryGradeDto {
    /** 测试数据套（锁定卡内当前显示套） */
    private String tdataId;
    /**
     * 临编覆盖：整封 GRADEJSON 字符串（schema 同分档树保存）。
     * 非空=先过保存闸再按草稿树重跑定档，不改已保存配置；空=用项目已保存配置。
     */
    private String gradeOverride;
    /** 强制运算逃生门（R17）：跳过全项目叶子完整性预检，缺值者 pending 不进 R0 分母 */
    private Boolean force;
}
