/**
 * 表格"隐藏空列"开关的 composable。
 *
 * 职责范围：只管 hide 标记（apply/restore），不碰 fit-window 列宽。
 * view_html.vue 的 syncEnhancementState 按 hideEmptyCols 值决定调 apply 还是 restore。
 *
 * 设计：
 * - "空列" = 该列所有"起始 colspan=1 cell"都为空（参考 farmHtmlTableUtils.ts:158-162 判断）。
 *   "空"判定优先读 Google Sheets data-sheets-value 的 "2" 字段（更可靠，识别 &nbsp; / 零宽字符），
 *   回退到 textContent.trim() === ''。
 * - 合并单元格（colspan/rowspan）占据的列不参与判定（无起始 cell 的列不算空列）。
 * - 多 sheet 各自独立判断：querySelectorAll('table') 选所有 sheet pane 内的 table。
 * - 隐藏：col 加 data-skc-hidden-col="1"，cell 加 data-skc-hidden-cell="1"。
 *   实际折叠由 view_html.vue 的 CSS attr selector 兜底（不依赖 inline style），
 *   JS 端设的 style.visibility / style.display 在某些浏览器序列化场景下不可靠。
 * - 恢复：清除 col / cell 标记 + 清 inline style。
 *
 * 兼容：
 * - fit-window 模式：apply 不动 col width，hide 标记独立。fit 模式下 tableLayout:fixed
 *   + visibility:collapse 让隐藏 col 塌缩为 0 宽不参与等分，剩余列重新适配窗口。
 * - fit-window 切回原宽：hide 标记保留在 DOM attr 上，syncEnhancementState 不重置它。
 */
import { ref, type Ref } from 'vue';

const COL_HIDDEN_ATTR = 'data-skc-hidden-col';
const CELL_HIDDEN_ATTR = 'data-skc-hidden-cell';
// col display:none 在 Chrome 不生效；visibility:collapse 是 CSS Table Module Level 3 标准。
const COL_HIDE_STYLE = 'visibility: collapse';
const CELL_HIDE_STYLE = 'display: none';

export interface UseHideEmptyColumns {
  hideEmptyCols: Ref<boolean>;
  /** 扫描容器内所有 table，隐藏空列。已隐藏的列会先 restore 再重新扫描，避免脏状态。 */
  apply: (container: HTMLElement | null) => void;
  /** 清除所有 hide 标记，恢复所有列显示。 */
  restore: (container: HTMLElement | null) => void;
  /** 开关便捷切换。 */
  toggle: (container: HTMLElement | null | undefined) => void;
}

/**
 * 构建表格网格：grid[r][c] 给出占据 (r,c) 位置的单元格。
 * 与 farmHtmlTableUtils.ts:26 的 buildGrid 同样的逻辑，但这里我们只需要判定"空列"，
 * 不复用 farmHtmlTableUtils 的内部函数（避免依赖未导出的 helper）。
 */
function buildGrid(table: HTMLTableElement): (HTMLTableCellElement | null)[][] {
  const grid: (HTMLTableCellElement | null)[][] = [];
  const rows = Array.from(table.rows);
  for (let r = 0; r < rows.length; r++) {
    if (!grid[r]) grid[r] = [];
    let c = 0;
    const cells = Array.from(rows[r].cells);
    for (let i = 0; i < cells.length; i++) {
      // 跳过被上方 rowspan 占据的位置
      while (grid[r][c]) c++;
      const cell = cells[i];
      const colspan = cell.colSpan || 1;
      const rowspan = cell.rowSpan || 1;
      for (let dr = 0; dr < rowspan; dr++) {
        if (!grid[r + dr]) grid[r + dr] = [];
        for (let dc = 0; dc < colspan; dc++) {
          grid[r + dr][c + dc] = cell;
        }
      }
      c += colspan;
    }
  }
  return grid;
}

/**
 * 判定 cell 是否为空。
 *
 * 优先读 Google Sheets 导出的 data-sheets-value 属性（更可靠）：
 *   格式 {"1": 2, "2": "..."}，"2" 字段是实际值；空 cell 标 "2": ""。
 *   这能识别 &nbsp; / 零宽字符 / 不可见 SVG 等 textContent 看不出的"假空 cell"。
 * 属性不存在或解析失败 → 回退到 textContent.trim() === ''。
 */
function isCellEmpty(cell: HTMLTableCellElement): boolean {
  const sheetsValue = cell.getAttribute('data-sheets-value');
  if (sheetsValue) {
    try {
      const normalized = sheetsValue.replace(/&quot;/g, '"');
      const parsed = JSON.parse(normalized);
      if (parsed && typeof parsed === 'object' && '2' in parsed) {
        return String(parsed['2']).trim() === '';
      }
    } catch {
      // JSON 解析失败，回退到 textContent
    }
  }
  return !cell.textContent || cell.textContent.trim() === '';
}

/**
 * 判定表格内"整列都是空"的列索引集合。
 * 规则：列 c 上能找到的所有"起始 colspan=1 cell"都为空 → 空列。
 * 没有任何起始 cell 的列（被合并单元格整列覆盖）→ 不算空列。
 * "为空"判定见 isCellEmpty。
 */
function findEmptyColumns(table: HTMLTableElement): number[] {
  const grid = buildGrid(table);
  if (grid.length === 0) return [];
  const colCount = grid.reduce((max, row) => Math.max(max, row.length), 0);
  const empty: number[] = [];
  for (let c = 0; c < colCount; c++) {
    let isEmpty = true;
    let hasStartingCell = false;
    for (let r = 0; r < grid.length; r++) {
      const cell = grid[r][c];
      if (!cell) continue;
      // cell 起始列不是 c（被左侧合并过来）
      if (c > 0 && grid[r][c - 1] === cell) continue;
      // 跨多列的 cell 不作为"该列的起始 cell"
      if ((cell.colSpan || 1) !== 1) continue;
      hasStartingCell = true;
      if (!isCellEmpty(cell)) {
        isEmpty = false;
        break;
      }
    }
    if (isEmpty && hasStartingCell) {
      empty.push(c);
    }
  }
  return empty;
}

/** 收集表格内属于"列 c"的所有 cell（无论主格/被覆盖位置） */
function collectCellsOfColumn(table: HTMLTableElement, colIndex: number): HTMLTableCellElement[] {
  const grid = buildGrid(table);
  const result: HTMLTableCellElement[] = [];
  const seen = new Set<HTMLTableCellElement>();
  for (let r = 0; r < grid.length; r++) {
    const cell = grid[r][colIndex];
    if (cell && !seen.has(cell)) {
      seen.add(cell);
      result.push(cell);
    }
  }
  return result;
}

export const useHideEmptyColumns = (): UseHideEmptyColumns => {
  const hideEmptyCols = ref(false);

  /** 先清掉容器内所有 hide 标记，避免重复 hide 漏 cell */
  const clearAllHidden = (container: HTMLElement | null) => {
    if (!container) return;
    container.querySelectorAll(`[${COL_HIDDEN_ATTR}]`).forEach((el) => {
      el.removeAttribute(COL_HIDDEN_ATTR);
      (el as HTMLElement).style.visibility = '';
    });
    container.querySelectorAll(`[${CELL_HIDDEN_ATTR}]`).forEach((el) => {
      el.removeAttribute(CELL_HIDDEN_ATTR);
      (el as HTMLElement).style.display = '';
    });
  };

  const apply = (container: HTMLElement | null) => {
    if (!container) return;
    const tables = Array.from(container.querySelectorAll('table'));
    tables.forEach((t) => {
      const table = t as HTMLTableElement;
      // 先清掉该表上之前的 hide 标记，保证幂等
      const cols = Array.from(table.querySelectorAll(':scope > colgroup > col')) as HTMLElement[];
      cols.forEach((col) => {
        if (col.hasAttribute(COL_HIDDEN_ATTR)) {
          col.removeAttribute(COL_HIDDEN_ATTR);
          col.style.visibility = '';
        }
      });
      table.querySelectorAll(`[${CELL_HIDDEN_ATTR}]`).forEach((el) => {
        el.removeAttribute(CELL_HIDDEN_ATTR);
        (el as HTMLElement).style.display = '';
      });

      const emptyCols = findEmptyColumns(table);
      if (emptyCols.length === 0) return;

      emptyCols.forEach((c) => {
        if (cols[c]) {
          cols[c].setAttribute(COL_HIDDEN_ATTR, '1');
          cols[c].style.visibility = COL_HIDE_STYLE;
          // 关键：table-layout:fixed 下 visibility:collapse 不塌缩 col width，
          // 隐藏 col 仍按原 width 占空间，可见列挤在一起。
          // 这里额外设 col.style.width = '0' 强制 0 宽（dataset 步骤 1 已存原值，restore 时还原）。
          cols[c].style.width = '0';
        }
        collectCellsOfColumn(table, c).forEach((cell) => {
          cell.setAttribute(CELL_HIDDEN_ATTR, '1');
          cell.style.display = CELL_HIDE_STYLE;
        });
      });
    });
  };

  const restore = (container: HTMLElement | null) => {
    clearAllHidden(container);
  };

  const toggle = (container: HTMLElement | null | undefined) => {
    if (!container) return;
    if (hideEmptyCols.value) apply(container);
    else restore(container);
  };

  return { hideEmptyCols, apply, restore, toggle };
};

export default useHideEmptyColumns;
