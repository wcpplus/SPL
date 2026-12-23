package org.farm2.perf.utils;

/**
 * 指标分类相关常量（不放 PerfItype 实体：框架 DataSelectFields 反射实体字段不过滤 static，
 * 实体上的常量会被翻译成不存在的 SQL 列，2026-12-09 踩坑）。
 *
 * @author farm2-perf
 */
public final class PerfItypeConstants {

    private PerfItypeConstants() {
    }

    /**
     * 「未分类」虚拟树节点 ID（不落地 perf_itype，仅树接口下发/列表 TYPEID 规则识别）。
     * 命中语义=指标在 perf_itype_rel 无任何有效归属行。
     */
    public static final String UNCATEGORIZED_ID = "UNCATEGORIZED";
}
