/**
 * 表格增强状态机 composable。
 *
 * 背景：view_html.vue 之前用 `isFitWindowSwitchingBack` 这个临时 ref 在 watch(fitWindow) 里短暂置 true，
 * 在 applyDomEnhancements 里读后立即清掉——本质是用 ref 模拟一次性的"事件标记"，可读性差且跨函数传递状态。
 *
 * 设计：
 * - 用一个稳定的 enhanceMode ref 替代 hack：
 *   - 'pending' = 需要跑一次 enhanceTables（DOM 重建或增强开关刚切到 true）
 *   - 'done' = 已经跑过 enhanceTables（幂等 marker 在 DOM 上），再调 sync 不重跑
 * - 状态转换由 view_html.vue 的 sync 函数显式管理：
 *   - 首次加载 / 切文件 / 切增强开关：markPending() → sync 跑 enhanceTables → markDone()
 *   - 切 fitWindow / hideEmptyCols / sheet：调 sync 但不重置 enhanceMode（不跑 enhanceTables，避免破坏列宽）
 *
 * 与 useFitWindowLayout / useHideEmptyColumns 的关系：
 * - 三个 composable 职责正交：fitWindow 管列宽、hideEmptyCols 管隐藏标记、enhancementState 管 enhanceTables 时机
 * - view_html.vue 的 syncEnhancementState 按需串联三者
 */
import { ref, type Ref } from 'vue';

export type EnhanceMode = 'pending' | 'done';

export interface UseEnhancementState {
  enhanceMode: Ref<EnhanceMode>;
  /** 标记"下次 sync 时需要跑一次 enhanceTables"——首次加载/切文件/切增强开关时调 */
  markPending: () => void;
  /** 标记"enhanceTables 已跑完"——sync 内 enhanceTables 跑过后调 */
  markDone: () => void;
}

export const useEnhancementState = (): UseEnhancementState => {
  const enhanceMode = ref<EnhanceMode>('pending');
  return {
    enhanceMode,
    markPending: () => {
      enhanceMode.value = 'pending';
    },
    markDone: () => {
      enhanceMode.value = 'done';
    },
  };
};

export default useEnhancementState;
