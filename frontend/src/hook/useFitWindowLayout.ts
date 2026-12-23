/**
 * 表格"适配窗口宽度"开关的 composable。
 *
 * 职责范围：只管 fit-window 列宽策略（apply/restore）+ fit-window 模式的 table 标识 class。
 * 不碰 hide-empty-cols 标记、不碰 enhanceTables marker。
 * view_html.vue 的 syncEnhancementState 按 fitWindow 值决定调 apply 还是 restore。
 *
 * 设计要点：
 * - 切回时（restore）不能紧接着跑 enhanceTables——它的 normalizeTableWidth 会清掉
 *   table.style.width，ensureColgroup 会清掉 colgroup width HTML 属性，原始列宽永久丢失。
 *   由 view_html.vue 通过 enhanceMode 状态机控制 enhanceTables 不在 fitWindow 切回时跑。
 * - apply 不强制设 col style.width=0：让 tableLayout:fixed + visibility:collapse 标准行为接管列宽
 *   计算，可见 col 等分容器宽，隐藏 col 塌缩为 0 宽不参与等分（hide-empty-cols 协作）。
 * - apply 给所有 <table> 加 .skc-fit-window-table class，restore 时移除。
 *   class 是 fit-window 模式的 DOM 标识，给用户作为 CSS hook 单独控制表格样式
 *   （v-html 内部元素没有 data-v 属性，scoped CSS 不命中，必须用 :deep() 或全局选择器）。
 *   class 绑在 apply/restore 里——保证 toggle fit-window 时 class 状态必然同步。
 */
import { ref, type Ref } from 'vue';

const DATASET_TABLE_WIDTH = 'skcOrigTableWidth';
const DATASET_TABLE_HTML_WIDTH = 'skcOrigTableHtmlWidth';
const DATASET_COL_WIDTH = 'skcOrigColWidth';
const DATASET_COL_HTML_WIDTH = 'skcOrigColHtmlWidth';
// fit-window 模式下挂在每个 <table> 上的标识 class。CSS 实现由调用方（view_html.vue 或全局）提供。
// 注：v-html 容器内元素没有 scoped data-v，scoped 块里的选择器不命中——CSS 须用 :deep() 或写在非 scoped 块。
const FIT_WINDOW_TABLE_CLASS = 'skc-fit-window-table';

export interface UseFitWindowLayout {
  fitWindow: Ref<boolean>;
  apply: (container: HTMLElement | null) => void;
  restore: (container: HTMLElement | null) => void;
  toggle: (container: HTMLElement | null | undefined) => void;
  /**
   * 单独移除容器内所有 table 的 fit-window 标识 class，不动列宽。
   * 用于"原始样式"模式下强制清掉 class（即使 fitWindow 开关还开着，
   * 原始样式不该有 fit-window 标识污染）。
   * 复用：restore 内部也调它，省重复代码。
   */
  removeTableClass: (container: HTMLElement | null) => void;
}

export const useFitWindowLayout = (): UseFitWindowLayout => {
  const fitWindow = ref(false);

  /**
   * 移除容器内所有 table 的 fit-window 标识 class。
   * 与 apply 加 class 对称——保证 class 状态可独立于列宽被清掉（用于"原始样式"场景）。
   */
  const removeTableClass = (container: HTMLElement | null) => {
    if (!container) return;
    container.querySelectorAll('table').forEach((t) => {
      t.classList.remove(FIT_WINDOW_TABLE_CLASS);
    });
  };

  const apply = (container: HTMLElement | null) => {
    if (!container) return;
    const tables = container.querySelectorAll('table');
    tables.forEach((t) => {
      const table = t as HTMLElement;
      // 1. 保存原始 inline 样式 + HTML 属性到 dataset
      const inlineWidth = table.style.width;
      if (inlineWidth) table.dataset[DATASET_TABLE_WIDTH] = inlineWidth;
      const htmlWidth = table.getAttribute('width');
      if (htmlWidth) table.dataset[DATASET_TABLE_HTML_WIDTH] = htmlWidth;
      t.querySelectorAll('colgroup, col, th, td').forEach((c) => {
        const el = c as HTMLElement;
        const elInlineWidth = el.style.width;
        if (elInlineWidth) el.dataset[DATASET_COL_WIDTH] = elInlineWidth;
        const elHtmlWidth = el.getAttribute('width');
        if (elHtmlWidth) el.dataset[DATASET_COL_HTML_WIDTH] = elHtmlWidth;
      });
      // 2. 表格自身：tableLayout: fixed + max-width: 100%
      //    关键：不用 width: 100%——保留表格按列宽自适配的能力，table 宽度由列宽之和决定（不超过容器）。
      //    tableLayout: fixed 让列宽按 col 测量锁定，不会被 cell 内容撑大；
      //    max-width: 100% 保证长表格不溢出容器。
      table.removeAttribute('width');
      (table.style as CSSStyleDeclaration & { tableLayout?: string }).tableLayout = 'fixed';
      table.style.maxWidth = '100%';
      // 3. colgroup/col：清 HTML width + 清 minWidth + 清 inline style.width
      //    清 inline style.width 关键：Google Sheets 导出的 col 带有 inline style="width: 0px; min-width: 0px;"，
      //    tableLayout:fixed 模式下浏览器优先用 col 的 inline width，width=0 会让所有 col（含隐藏列）参与等分，
      //    剩余可见列被压缩挤在一起。清掉 inline width 后，可见 col 没显式 width，
      //    tableLayout:fixed + visibility:collapse 标准行为接管：可见 col 等分容器宽，
      //    隐藏 col 塌缩为 0 宽不参与等分。
      t.querySelectorAll('colgroup, col').forEach((c) => {
        const el = c as HTMLElement;
        el.removeAttribute('width');
        el.style.width = '';
        el.style.minWidth = '0';
      });
      // 4. th/td：清 inline style.width
      t.querySelectorAll('th, td').forEach((c) => {
        const el = c as HTMLElement;
        el.style.width = '';
        el.style.minWidth = '';
      });
      // 5. 清掉 enhanceTables 增强标记
      table.removeAttribute('data-skc-table-enhanced');
      // 6. 挂 fit-window 标识 class（CSS hook，给调用方单独控制 fit-window 模式下的表格样式）
      table.classList.add(FIT_WINDOW_TABLE_CLASS);
    });
  };

  const restore = (container: HTMLElement | null) => {
    if (!container) return;
    // 先清掉所有 table 的 fit-window 标识 class（与 apply 加 class 对称）
    removeTableClass(container);
    container.querySelectorAll('table').forEach((t) => {
      const table = t as HTMLElement;
      table.style.tableLayout = '';
      table.style.maxWidth = '';
      const origInline = table.dataset[DATASET_TABLE_WIDTH];
      if (origInline !== undefined) {
        table.style.width = origInline;
        delete table.dataset[DATASET_TABLE_WIDTH];
      } else {
        table.style.width = '';
      }
      const origTableHtml = table.dataset[DATASET_TABLE_HTML_WIDTH];
      if (origTableHtml !== undefined) {
        table.setAttribute('width', origTableHtml);
        delete table.dataset[DATASET_TABLE_HTML_WIDTH];
      }
      t.querySelectorAll('colgroup, col, th, td').forEach((c) => {
        const el = c as HTMLElement;
        const origHtml = el.dataset[DATASET_COL_HTML_WIDTH];
        if (origHtml !== undefined) {
          el.setAttribute('width', origHtml);
          delete el.dataset[DATASET_COL_HTML_WIDTH];
        }
      });
      t.querySelectorAll('colgroup, col, th, td').forEach((c) => {
        const el = c as HTMLElement;
        const orig = el.dataset[DATASET_COL_WIDTH];
        if (orig !== undefined) {
          el.style.width = orig;
          delete el.dataset[DATASET_COL_WIDTH];
        } else {
          el.style.width = '';
        }
        el.style.minWidth = '';
      });
    });
  };

  const toggle = (container: HTMLElement | null | undefined) => {
    if (!container) return;
    if (fitWindow.value) apply(container);
    else restore(container);
  };

  return { fitWindow, apply, restore, toggle, removeTableClass };
};

export default useFitWindowLayout;
