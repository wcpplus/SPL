package org.farm2.search.api.response;

/**
 * 标签聚合结果项。
 *
 * <p>引擎无关的标签聚合 DTO，两个检索实现（Lucene/ES）的标签聚合都产出此类型；
 * 业务返回壳 {@code DocumentResult} 直接持有它的列表。
 *
 * @param title   标签/分类显示名
 * @param key     标签 key（tagKey/typeId），用于结构化下钻；可为空
 * @param knowNum 命中数量
 */
public record ResultTag(String title, String key, int knowNum) {
}
