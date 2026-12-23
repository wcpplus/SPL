package org.farm2.base.event;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

/**
 * 事件总线与 Spring 生命周期的桥接：容器关闭时优雅停止 dispatcher 与车道池，
 * 等待已提交的事件处理任务限时完成。
 */
@Component
public class EventBusLifecycle {

    @PreDestroy
    public void onShutdown() {
        Farm2EventRunner.shutdown();
    }
}
