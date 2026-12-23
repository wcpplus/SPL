package org.farm2.perf.domain;

import lombok.Data;

/**
 * 指标×指标分类 关系（多对多）
 * 对应表 perf_itype_rel；有意只声明 8 个实际列（表无 NOTE/SORTCODE，随指标保存删旧插新，见详设 §3.5）。
 *
 * @author farm2-perf
 */
@Data
public class PerfItypeRel {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1开放、0禁用、9删除（随指标重写，恒物理删插，恒为 1） */
    private String state;
    /** 指标 ID */
    private String indid;
    /** 指标分类 ID */
    private String typeid;
}
