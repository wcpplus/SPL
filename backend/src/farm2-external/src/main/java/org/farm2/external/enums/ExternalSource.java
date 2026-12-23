package org.farm2.external.enums;

import java.util.Arrays;

/**
 * 外部系统类型枚举
 * <p>
 * 用于 {@code FARM2_LOCAL_ORG.SOURCE} 与 {@code FARM2_LOCAL_OUTER.SOURCE} 字段：
 * <ul>
 *     <li>{@code FARM2_LOCAL_ORG.SOURCE}：可空（NULL = 手工创建）</li>
 *     <li>{@code FARM2_LOCAL_OUTER.SOURCE}：NOT NULL（无 MANUAL 语义）</li>
 * </ul>
 * 未来新增钉钉/飞书等渠道时只需在本枚举追加值，DDL 与应用层无需改字段类型。
 */
public enum ExternalSource {
    WECOM,
    DINGTALK,
    FEISHU;

    /**
     * 从字符串 code 解析（大小写敏感，与 SKC 现有 SQL 字段风格一致）
     *
     * @param code 渠道字符串
     * @return 解析成功返回枚举值，code 为 null 时返回 null（用于 LOCAL_ORG.SOURCE NULL 语义）
     * @throws IllegalArgumentException code 不在枚举值范围内
     */
    public static ExternalSource fromCode(String code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.name().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown external source: " + code));
    }
}
