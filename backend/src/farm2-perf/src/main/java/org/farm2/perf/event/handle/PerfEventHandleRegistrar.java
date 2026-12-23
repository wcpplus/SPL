package org.farm2.perf.event.handle;

import jakarta.annotation.PostConstruct;
import org.farm2.base.event.EventLane;
import org.farm2.base.event.face.Farm2Events;
import org.springframework.stereotype.Component;

/**
 * F6-3 绩效事件处理器注册。
 *
 * <p>farm2-main 不依赖 farm2-perf，无法在 InitTask 集中登记，故由 perf 模块在
 * Spring 初始化期自注册到默认车道。{@link Farm2Events#register} 仅向内存列表追加处理器，
 * 而 dispatcher 阻塞等待事件，注册必然早于首个业务事件分发，无时序风险。
 *
 * @author farm2-perf
 */
@Component
public class PerfEventHandleRegistrar {

    private final PerfDataInjectHandle perfDataInjectHandle;

    public PerfEventHandleRegistrar(PerfDataInjectHandle perfDataInjectHandle) {
        this.perfDataInjectHandle = perfDataInjectHandle;
    }

    @PostConstruct
    void register() {
        Farm2Events.register(perfDataInjectHandle, EventLane.DEFAULT);
    }
}
