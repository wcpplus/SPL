package org.farm2.luser.enums;

import java.util.Arrays;

/**
 * 联系方式类型枚举（v0.17.0 从 farm2-external 归位 IAM 域）。
 * <p>
 * 用于 {@code FARM2_LOCAL_CONTACTS.MODEL} 字段。同一登录名可拥有多条同类型联系方式（1:N），
 * 其中至多一条首选（ISPRIMARY='1'）。各类型的值格式校验正则以前端 v0.4.1 实现为唯一口径，
 * v0.17.0 收口到本枚举，前后端共用同一判据。
 *
 * @author SPL
 */
public enum ContactType {
    /** 座机：区号-号码（如 010-12345678） */
    TELEPHONE("座机", "^0\\d{2,3}-?\\d{7,8}$"),
    /** 手机：11 位，1 开头 */
    MOBILE("手机", "^1[3-9]\\d{9}$"),
    /** 邮箱 */
    EMAIL("邮箱", "^[\\w.+-]+@[\\w-]+\\.[\\w.-]+$"),
    /** QQ 号：5-10 位数字 */
    QQ("QQ", "^[1-9]\\d{4,9}$"),
    /** 微信号：6-20 位，字母开头 */
    WECHAT("微信", "^[a-zA-Z][a-zA-Z0-9_-]{5,19}$"),
    /** 钉钉号：纯数字 */
    DINGTALK("钉钉", "^\\d+$");

    /** 中文名称（列表/详情展示） */
    private final String label;
    /** 值格式正则 */
    private final String pattern;

    ContactType(String label, String pattern) {
        this.label = label;
        this.pattern = pattern;
    }

    public String getLabel() {
        return label;
    }

    public String getPattern() {
        return pattern;
    }

    /**
     * 从字符串 code 解析（大小写敏感）。
     *
     * @param code 类型字符串
     * @return 解析成功返回枚举值，code 为 null/空白返回 null
     * @throws IllegalArgumentException code 不在枚举值范围内
     */
    public static ContactType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(e -> e.name().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知联系方式类型: " + code));
    }

    /**
     * 按类型校验联系方式值（非空 + 长度兜底 + 类型正则）。
     *
     * @param value 联系方式值
     * @return 合法返回 true
     */
    public boolean isValid(String value) {
        if (value == null || value.isBlank() || value.length() > 255) {
            return false;
        }
        return value.trim().matches(pattern);
    }
}
