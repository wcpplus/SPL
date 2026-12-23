import { onBeforeUnmount, ref, watch, type Ref } from 'vue';

/**
 * 数字滚动动画（驾驶舱 KPI 用）：监听源数值变化，用 easeOutCubic 从当前显示值过渡到目标值。
 * 必须在组件 setup 同步上下文调用（内部注册 onBeforeUnmount 清理 raf）。
 *
 * @param source 目标数值的 getter（如 () => summary.confirmRate）
 * @param duration 动画时长毫秒，默认 900
 */
export function useCountUp(source: () => number, duration = 900): Ref<number> {
  const display = ref(0);
  let raf = 0;
  let current = 0;
  const easeOutCubic = (t: number) => 1 - Math.pow(1 - t, 3);

  const animate = (to: number) => {
    cancelAnimationFrame(raf);
    const start = performance.now();
    const from = current;
    const step = (now: number) => {
      const p = Math.min(1, (now - start) / duration);
      current = Math.round(from + (to - from) * easeOutCubic(p));
      display.value = current;
      if (p < 1) {
        raf = requestAnimationFrame(step);
      } else {
        current = to;
        display.value = to;
      }
    };
    raf = requestAnimationFrame(step);
  };

  watch(source, (to) => animate(Number(to) || 0), { immediate: true });
  onBeforeUnmount(() => cancelAnimationFrame(raf));
  return display;
}
