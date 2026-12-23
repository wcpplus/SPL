package org.farm2.base.event.dto;

import lombok.Data;

import java.util.List;

/**
 * 事件级联：业务分组 → 分组下对象 → 对象绑定动作
 */
@Data
public class EventCascadeGroupDto {
    /**
     * 分组码（EventGroup.name()）
     */
    private String group;
    /**
     * 分组标题
     */
    private String title;
    /**
     * 分组下可用对象
     */
    private List<EventCascadeObjectDto> objects;

    public EventCascadeGroupDto(String group, String title, List<EventCascadeObjectDto> objects) {
        this.group = group;
        this.title = title;
        this.objects = objects;
    }
}
