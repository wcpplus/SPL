import { inject, onUnmounted, provide } from 'vue';
import mitt, { type Emitter } from 'mitt';

/**
 * 页面事件总线（mitt + provide/inject）的组合式封装。
 * 事件契约见 @/types/commons/PageEvent（页面通用事件）与各模块 utils/mittKeys.ts（模块私有事件）。
 * 详细使用规范见 docs/2-开发指南/组件文档/frontend/event_bus.md。
 *
 * 载荷统一按 unknown 处理：emit 任意类型可发，on 的回调里按需 as 收窄（如 `query as DataQuery`）。
 */
type BusEvents = Record<string, unknown>;

/**
 * 页面侧（xxx_page.vue）：创建事件总线并 provide 给子组件，组件卸载时自动清理全部监听。
 * 替代手写 mitt() + provide('eventBus', ...) + onUnmounted(clear) 三件套。
 *
 * 用法（setup 顶层调用）：
 *   const eventBus = provideEventBus();
 *   eventBus.on(PageEvent.data_do_query, (query) => loadData(query as DataQuery));
 */
export function provideEventBus(): Emitter<BusEvents> {
  const eventBus = mitt<BusEvents>();
  provide('eventBus', eventBus);
  onUnmounted(() => eventBus.all.clear());
  return eventBus;
}

/**
 * 子组件侧：注入页面事件总线。
 * 替代 const eventBus: any = inject('eventBus')（拿不到时给警告而不是静默 undefined）。
 *
 * 用法：
 *   const eventBus = useEventBus();
 *   eventBus?.emit(PageEvent.data_form_open, { isOpen: true, type: getCreatType() });
 */
export function useEventBus(): Emitter<BusEvents> | null {
  const eventBus = inject<Emitter<BusEvents> | null>('eventBus', null);
  if (!eventBus) {
    console.warn('[useEventBus] 未注入到页面事件总线，请确认祖先页面调用了 provideEventBus（或 provide(\'eventBus\', ...)）');
  }
  return eventBus;
}
