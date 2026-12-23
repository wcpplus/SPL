package org.farm2.perf.utils;

import org.farm2.perf.constant.PerfDataSubjectEnum;

/**
 * F6-2 注册 key 生成器：把注册行坐标（主体类型+INDKEY+VALUEKEY）压成单一稳定标识。
 *
 * <p>形态：<code>{主体前缀}-{INDKEY}-{VALUEKEY}</code>，如 {@code P-i011-value}。
 * 主体前缀 P=人(Person)/O=机构(Org)/C=公司(Company)。坐标段在注册后锁定不可变，
 * 故 regKey 永久稳定；物理 uk(SUBJECTTYPE,INDID,VALUEKEY) 已保证坐标唯一，拼接结果天然唯一，
 * 数据库另有 REGKEY 唯一索引兜底。
 *
 * <p>字符规整：INDKEY/VALUEKEY 中非白名单字符（字母数字、下划线、中划线、点）统一替换为下划线，
 * 保证 regKey 可安全出现在 URL、Excel 单元格与 HTTP 报文中。
 *
 * @author farm2-perf
 */
public final class PerfRegKeyUtils {

    private PerfRegKeyUtils() {
    }

    /** 主体类型→单字母前缀 */
    public static String subjectPrefix(String subjectType) {
        PerfDataSubjectEnum subject = PerfDataSubjectEnum.of(subjectType);
        return switch (subject) {
            case PERSON -> "P";
            case ORG -> "O";
            case COMPANY -> "C";
        };
    }

    /** 生成注册 key，如 P-i011-value */
    public static String build(String subjectType, String indkey, String valuekey) {
        if (isBlank(indkey) || isBlank(valuekey)) {
            throw new IllegalArgumentException("生成注册 key 要求 INDKEY/VALUEKEY 均非空");
        }
        return subjectPrefix(subjectType) + "-" + sanitize(indkey) + "-" + sanitize(valuekey);
    }

    /** 白名单清洗：保留字母数字、下划线、中划线、点，其余替换为下划线 */
    private static String sanitize(String raw) {
        return raw.trim().replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
