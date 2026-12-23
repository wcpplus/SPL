package org.farm2.perf.dto.extract;

import org.farm2.perf.constant.PerfMissingPolicyEnum;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * EVALREF v3 值级提取配置的类型化模型（F6-4）。
 *
 * <p>存储形态（{@code perf_eunit.EVALREF}，evaltype=7）：
 * <pre>{@code
 * { "name": "ERP 月度推送",
 *   "items": {
 *     "gitemId-1": { "values": {
 *       "value":     { "aggr": "sum", "missing": "block", "defval": null },
 *       "qty_score": { "aggr": "sum", "missing": "defval", "defval": 0 } } } } }
 * }</pre>
 * 本类只做形状承载，语义校验（注册行存在性/值类型相容/区间/默认值）由保存链与启动校验器负责。
 *
 * @param name  规则名称（F6-5 起设计器隐藏采集，前端自动取单元名称；空白由归一化兜底"数据提取"，≤128 字）
 * @param items gitemId →（valuekey → 值级配置），保持插入序
 */
public record PerfExtractConfig(String name, Map<String, Map<String, ValueConf>> items) {

    /**
     * @param aggr    池级聚合规范存储串（裸词或带参 JSON，见 PerfAggrEnum）
     * @param missing 零行/上溯无数据策略
     * @param defval  默认值原始串（仅 missing=defval 非空；数字为数字形、选项为 opt_ 值）
     */
    public record ValueConf(String aggr, PerfMissingPolicyEnum missing, String defval) {
    }

    public PerfExtractConfig {
        items = Collections.unmodifiableMap(items);
    }

    /** 被接管的挂接指标 ID 集（取数器定位与刷新 bean 内存匹配用；D-12 互斥放开后允许多单元共评） */
    public Set<String> gitemIds() {
        return items.keySet();
    }

    /** 全部值级配置条目数（"至少接管一个计分值"判定用） */
    public int valueCount() {
        return items.values().stream().mapToInt(Map::size).sum();
    }

    /** 某挂接下的全部值级配置（无配置返空 Map） */
    public Map<String, ValueConf> valuesOf(String gitemId) {
        return items.getOrDefault(gitemId, Map.of());
    }

    /** 构造器（保持插入序的不可变副本） */
    public static PerfExtractConfig of(String name, Map<String, Map<String, ValueConf>> items) {
        Map<String, Map<String, ValueConf>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, ValueConf>> e : items.entrySet()) {
            copy.put(e.getKey(), Collections.unmodifiableMap(new LinkedHashMap<>(e.getValue())));
        }
        return new PerfExtractConfig(name, copy);
    }
}
