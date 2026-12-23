package org.farm2.base.event.dto;

import lombok.Data;

import java.util.List;

/**
 * 事件级联对象：对象类型与其绑定的动作列表
 */
@Data
public class EventCascadeObjectDto {
    /**
     * 对象类型码（F2EObjectT.name()）
     */
    private String key;
    /**
     * 对象类型标题
     */
    private String title;
    /**
     * 该对象绑定的动作（标题+动作码+自定义参数）
     */
    private List<EventCascadeActionDto> actions;

    public EventCascadeObjectDto(String key, String title, List<EventCascadeActionDto> actions) {
        this.key = key;
        this.title = title;
        this.actions = actions;
    }
}
