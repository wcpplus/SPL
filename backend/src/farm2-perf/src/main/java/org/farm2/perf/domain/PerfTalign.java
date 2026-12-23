package org.farm2.perf.domain;

import lombok.Data;

/**
 * 目标对齐关系：树表达不了的两种关系——1纵向承接（跨树补充）、2横向协同（联合署名，自动双向两行）
 * 对应表 perf_talign；字段名小驼峰转大写即为列名。
 *
 * @author farm2-perf
 */
@Data
public class PerfTalign {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    private String state;
    private String note;
    /** 源目标ID（对齐方/承接者） */
    private String srcid;
    /** 被对齐目标ID */
    private String dstid;
    /** 1纵向承接（跨树补充）、2横向协同（联合署名） */
    private String aligntype;
}
