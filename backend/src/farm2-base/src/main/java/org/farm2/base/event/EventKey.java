package org.farm2.base.event;

import lombok.Getter;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;

import java.util.Objects;

/**
 * 事件身份：(对象类型, 动作类型) 对，全局稳定，name() 一经发布不复用、不变更。
 */
@Getter
public class EventKey {
    private final F2EObjectT objectType;
    private final F2EActionT actionType;

    public EventKey(F2EObjectT objectType, F2EActionT actionType) {
        this.objectType = objectType;
        this.actionType = actionType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        EventKey eventKey = (EventKey) o;
        return objectType == eventKey.objectType && actionType == eventKey.actionType;
    }

    @Override
    public int hashCode() {
        return Objects.hash(objectType, actionType);
    }

    @Override
    public String toString() {
        return objectType.name() + "." + actionType.name();
    }
}
