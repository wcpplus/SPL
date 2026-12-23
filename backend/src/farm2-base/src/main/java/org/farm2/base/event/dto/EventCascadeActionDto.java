package org.farm2.base.event.dto;

import lombok.Data;

import java.util.List;

/**
 * 事件级联动作：动作码 + 该事件定义登记的自定义参数（供模板"插入变量"点选）
 */
@Data
public class EventCascadeActionDto {
    /**
     * 动作标题
     */
    private String title;
    /**
     * 动作类型码（F2EActionT.name()）
     */
    private String key;
    /**
     * 该动作的自定义参数规格（无参数为空列表）
     */
    private List<EventParamMetaDto> params;

    public EventCascadeActionDto(String title, String key, List<EventParamMetaDto> params) {
        this.title = title;
        this.key = key;
        this.params = params;
    }
}
