package org.farm2.base.event.dto;

import lombok.Data;

/**
 * 事件自定义参数元数据（模板插入变量用）
 */
@Data
public class EventParamMetaDto {
    /**
     * 参数名（模板占位符 {p:参数名}）
     */
    private String key;
    /**
     * 参数中文名
     */
    private String title;
    /**
     * 参数类型（F2EParamT：INT/LONG/DECIMAL/TEXT/BOOL/DATETIME）
     */
    private String type;

    public EventParamMetaDto(String key, String title, String type) {
        this.key = key;
        this.title = title;
        this.type = type;
    }
}
