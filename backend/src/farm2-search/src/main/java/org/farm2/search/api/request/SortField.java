package org.farm2.search.api.request;

/**
 * 排序字段。
 *
 * @param field 字段名；score 表示相关度
 * @param desc  是否降序
 * @param type  排序类型
 */
public record SortField(String field, boolean desc, Type type) {

    public enum Type {
        /** 按相关度打分排序。field 忽略。 */
        SCORE,
        /** 字符串/词项字典序排序（如 14 位 etime 时间串）。 */
        STRING,
        /** 整型排序。 */
        INT,
        /** 长整型排序。 */
        LONG,
        /** 浮点排序。 */
        DOUBLE
    }

    public static SortField score(boolean desc) {
        return new SortField(null, desc, Type.SCORE);
    }

    public static SortField string(String field, boolean desc) {
        return new SortField(field, desc, Type.STRING);
    }
}
