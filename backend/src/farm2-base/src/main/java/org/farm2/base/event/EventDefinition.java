package org.farm2.base.event;

import lombok.Getter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 事件定义：事件身份的元数据（事件目录条目）。
 * <p>
 * 枚举（F2EObjectT/F2EActionT）只承载稳定身份码；标题默认值、默认描述、
 * 参数规格等元数据登记在本定义中。emit 时按参数规格校验，
 * 启动期对账用于发现无定义的僵尸枚举值。
 */
@Getter
public class EventDefinition {
    private final EventKey key;
    private final EventLevel level;
    /**
     * 默认主题（可空，缺省由"对象类型标题·动作标题"生成）
     */
    private final String defaultSubject;
    /**
     * 默认描述（可空）
     */
    private final String defaultContent;
    /**
     * 参数规格：参数名 → 规格（中文名/类型）
     */
    private final Map<String, EventParamSpec> paramSpecs;

    public EventDefinition(EventKey key, EventLevel level, String defaultSubject, String defaultContent,
                           Map<String, EventParamSpec> paramSpecs) {
        this.key = key;
        this.level = level;
        this.defaultSubject = defaultSubject;
        this.defaultContent = defaultContent;
        this.paramSpecs = paramSpecs == null ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(paramSpecs));
    }

    public EventDefinition(EventKey key, EventLevel level) {
        this(key, level, null, null, null);
    }
}
