package org.farm2.base.event;

/**
 * 事件 internal 技术属性的键登记：技术路由数据不进业务参数、不渲染、不进管理界面。
 * 新增技术属性必须在此常量类登记。
 */
public final class EventInternalKeys {

    /**
     * 标签删除时携带的标签 key：标签行删除后无法反查 tagkey，
     * RAG 切片按 tagkey 作为 appid 存储，删除切片必须用到（原 note 硬契约）。
     */
    public static final String TAGKEY = "tagkey";

    private EventInternalKeys() {
    }
}
