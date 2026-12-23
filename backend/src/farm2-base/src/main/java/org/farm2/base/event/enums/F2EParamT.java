package org.farm2.base.event.enums;

/**
 * 事件参数类型：数值类细分为 INT/LONG/DECIMAL，
 * 避免单一 NUMBER 在 int/long/double 取值时产生歧义（如长ID经double精度丢失）。
 */
public enum F2EParamT {
    INT("整数"),
    LONG("长整数"),
    DECIMAL("小数"),
    TEXT("文本"),
    BOOL("布尔"),
    DATETIME("日期时间");

    private final String title;

    F2EParamT(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
