package org.farm2.base.event;

import lombok.Getter;
import org.farm2.base.event.enums.F2EParamT;

/**
 * 事件参数规格：参数名 + 中文名 + 类型（不可变）。
 *
 * @author SPL
 */
@Getter
public class EventParamSpec {
    /**
     * 参数名（模板占位符 {p:参数名}）
     */
    private final String name;
    /**
     * 参数中文名（模板插入变量等界面展示）
     */
    private final String title;
    /**
     * 参数类型
     */
    private final F2EParamT type;

    public EventParamSpec(String name, String title, F2EParamT type) {
        this.name = name;
        this.title = title;
        this.type = type;
    }
}
