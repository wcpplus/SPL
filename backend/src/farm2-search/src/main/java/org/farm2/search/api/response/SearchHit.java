package org.farm2.search.api.response;

import java.util.Map;

/**
 * 一条命中记录。
 *
 * @param fields 字段名 -> 字段值（高亮字段的值已包裹 pre/role tag）
 * @param score  引擎相关度得分
 */
public record SearchHit(Map<String, Object> fields, float score) {
}
