/**
 * HTML 表格预览增强工具
 *
 * 对 v-html 渲染后的表格做非侵入式增强：
 * - 外层包裹横向滚动容器，避免超宽表格撑破页面
 * - 确保 colgroup/<col> 存在，统一控制列宽
 * - 列宽拖拽（兼容含 colspan/rowspan 的不规则表格）
 * - 规则表格支持点表头排序（含合并单元格的表格安全降级，不挂排序）
 *
 * 设计原则：
 * - 不修改后端返回的 HTML 源字符串，仅在渲染后的 DOM 上操作
 * - 不引入新依赖
 * - 幂等：已增强的表格通过 data-skc-table-enhanced 标记跳过
 * - 嵌套表格只增强最外层，内层保持原样
 */

/** 列宽上限（px）：初始渲染与拖拽均不超过此值，超长内容在列内换行 */
const MAX_COL_WIDTH = 500;
/** 列宽下限（px） */
const MIN_COL_WIDTH = 32;

/**
 * 构建表格的网格矩阵，处理 colspan/rowspan 占位。
 * grid[r][c] 给出占据 (r,c) 位置的单元格；同一单元格会出现在它跨越的所有格子中。
 */
function buildGrid(table: HTMLTableElement): HTMLTableCellElement[][] {
  const grid: HTMLTableCellElement[][] = [];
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

/** 表格总列数 = 网格中任意行的最大列数 */
function getColumnCount(grid: HTMLTableCellElement[][]): number {
  let max = 0;
  for (const row of grid) {
    if (row.length > max) max = row.length;
  }
  return max;
}

/**
 * 清理并确保表格拥有唯一的 <colgroup>，返回 <col> 元素数组。
 *
 * Word/WPS/表格工具导出的 HTML 可能产生多个空 <colgroup width="...">
 * （每个默认 span=1 并带固定宽度），它们会被累加进表格总宽，
 * 导致最后一列右侧出现大片空白。这里只保留第一个含 <col> 的 colgroup，
 * 移除其余异常 colgroup，并清除 colgroup 自身的 width。
 */
function ensureColgroup(
  table: HTMLTableElement,
  colCount: number,
): HTMLTableColElement[] {
  // 移除所有多余 colgroup，只保留第一个（含实际 <col> 定义的那个）
  const allColgroups = Array.from(
    table.querySelectorAll(':scope > colgroup'),
  ) as HTMLTableColElement[];
  for (let i = 1; i < allColgroups.length; i++) {
    allColgroups[i].remove();
  }

  let colgroup = allColgroups[0] || null;
  if (!colgroup) {
    colgroup = document.createElement('colgroup');
    // 按 HTML 规范，colgroup 必须排在 caption 之后
    const caption = table.querySelector(':scope > caption');
    if (caption && caption.nextSibling) {
      table.insertBefore(colgroup, caption.nextSibling);
    } else if (caption) {
      table.appendChild(colgroup);
    } else {
      table.insertBefore(colgroup, table.firstChild);
    }
  }
  // 清除 colgroup 自身的固定宽度（Word 导出常带 width="98" 等）
  colgroup.removeAttribute('width');
  colgroup.style.width = '';

  const cols = Array.from(
    colgroup.querySelectorAll(':scope > col'),
  ) as HTMLTableColElement[];
  while (cols.length < colCount) {
    const col = document.createElement('col');
    colgroup.appendChild(col);
    cols.push(col);
  }
  return cols;
}

/** 表头行：优先 <thead> 最后一行，否则表体第一行 */
function getHeaderRow(table: HTMLTableElement): HTMLTableRowElement | null {
  const thead = table.querySelector(
    ':scope > thead',
  ) as HTMLTableSectionElement | null;
  if (thead && thead.rows.length > 0) {
    return thead.rows[thead.rows.length - 1];
  }
  if (table.rows.length > 0) {
    return table.rows[0];
  }
  return null;
}

/**
 * 判定表格是否"规则"：所有单元格无 colspan/rowspan，且每行列数一致。
 * 规则表格才挂排序，避免破坏合并结构。
 */
function isRegularTable(table: HTMLTableElement): boolean {
  const cells = table.querySelectorAll('th, td');
  for (let i = 0; i < cells.length; i++) {
    const c = cells[i] as HTMLTableCellElement;
    if (c.colSpan > 1 || c.rowSpan > 1) return false;
  }
  const rows = Array.from(table.rows);
  if (rows.length < 2) return false;
  const firstCount = rows[0].cells.length;
  for (let i = 1; i < rows.length; i++) {
    if (rows[i].cells.length !== firstCount) return false;
  }
  return true;
}

/**
 * 测量每列当前的真实渲染宽度（不封顶）。
 * 对每列寻找一个 colspan=1 且在该列起始的单元格测宽；
 * 若该列全由合并单元格覆盖（极端情况），给一个默认宽度。
 * 注意：这里必须返回真实宽度，供调用方判断是否超过 MAX_COL_WIDTH；
 * 封顶逻辑只在 applyFixedWidths 写入 <col> 时进行。
 */
function measureColumnWidths(
  grid: HTMLTableCellElement[][],
  colCount: number,
): number[] {
  const widths: number[] = new Array(colCount).fill(0);
  for (let c = 0; c < colCount; c++) {
    for (let r = 0; r < grid.length; r++) {
      const cell = grid[r][c];
      if (!cell) continue;
      // 必须是在本列起始的单元格（左边一格不是同一个 cell）
      if (c > 0 && grid[r][c - 1] === cell) continue;
      if ((cell.colSpan || 1) === 1) {
        widths[c] = cell.getBoundingClientRect().width;
        break;
      }
    }
    if (!widths[c]) widths[c] = 100;
  }
  return widths;
}

/**
 * 把当前 auto 布局下的列渲染宽度测量出来，封顶 MAX_COL_WIDTH 后写入 <col>，
 * 并锁定表格总宽、切到 fixed 布局。返回测量后的各列宽度。
 * 用于：① 初始就有超宽列时主动封顶；② 首次拖拽时锁定列宽。
 */
function applyFixedWidths(
  table: HTMLTableElement,
  grid: HTMLTableCellElement[][],
  cols: HTMLTableColElement[],
): number[] {
  const rawWidths = measureColumnWidths(grid, cols.length);
  let totalWidth = 0;
  const finalWidths: number[] = [];
  for (let i = 0; i < cols.length; i++) {
    // 写入 <col> 时封顶 MAX_COL_WIDTH
    const w = Math.min(rawWidths[i], MAX_COL_WIDTH);
    cols[i].style.width = w + 'px';
    totalWidth += w;
    finalWidths.push(w);
  }
  table.style.width = totalWidth + 'px';
  table.classList.add('skc-col-resizable');
  return finalWidths;
}

/**
 * 为表头行挂列宽拖拽把手。
 * 只对"在表头行起始、且 colspan=1"的单元格挂把手——
 * 跨列的合并表头无法确定拖的是哪一列，不挂把手（但仍可通过相邻把手间接调整）。
 */
function attachColumnResize(
  table: HTMLTableElement,
  headerRow: HTMLTableRowElement,
  grid: HTMLTableCellElement[][],
  cols: HTMLTableColElement[],
): void {
  const headerRowIndex = Array.prototype.indexOf.call(
    table.rows,
    headerRow,
  );
  const gridRow = grid[headerRowIndex] || [];

  for (let c = 0; c < gridRow.length; c++) {
    const cell = gridRow[c];
    if (!cell) continue;
    // 被 colspan 带过来的位置，不是 cell 起始列
    if (c > 0 && gridRow[c - 1] === cell) continue;
    // 被上方 rowspan 压下来的位置，cell 不在本行起始
    if (
      headerRowIndex > 0 &&
      grid[headerRowIndex - 1] &&
      grid[headerRowIndex - 1][c] === cell
    ) {
      continue;
    }
    if ((cell.colSpan || 1) !== 1) continue;
    // 已经挂过把手的单元格（理论上 grid 每列只走一次起始 cell，防御一下）
    if (cell.querySelector(':scope > .skc-col-resize-handle')) continue;

    const handle = document.createElement('div');
    handle.className = 'skc-col-resize-handle';
    handle.title = '拖动调整列宽';
    cell.style.position = 'relative';
    cell.appendChild(handle);

    let startX = 0;
    let startWidth = 0;
    let startTableWidth = 0;
    let targetCol: HTMLTableColElement | null = null;

    const onMouseMove = (e: MouseEvent) => {
      if (!targetCol) return;
      const dx = e.clientX - startX;
      const newWidth = Math.min(
        MAX_COL_WIDTH,
        Math.max(MIN_COL_WIDTH, startWidth + dx),
      );
      const actualDx = newWidth - startWidth;
      targetCol.style.width = newWidth + 'px';
      // 同步调整表格总宽，让列边缘 1:1 跟随鼠标，避免被父容器约束
      table.style.width = startTableWidth + actualDx + 'px';
    };

    const onMouseUp = () => {
      document.removeEventListener('mousemove', onMouseMove);
      document.removeEventListener('mouseup', onMouseUp);
      document.body.classList.remove('skc-col-resizing');
      targetCol = null;
    };

    handle.addEventListener('mousedown', (e: MouseEvent) => {
      e.preventDefault();
      e.stopPropagation();

      // 首次拖拽：在 auto 布局下测量各列实际渲染宽度并写入 <col>，
      // 同时锁定表格总宽为各列宽之和，再切到 fixed 布局（由 .skc-col-resizable 类控制）。
      // 这样切换瞬间表格宽度/列宽保持不变，不会"缩一截"。
      if (!table.classList.contains('skc-col-resizable')) {
        applyFixedWidths(table, grid, cols);
      }

      targetCol = cols[c];
      startX = e.clientX;
      startWidth = parseFloat(targetCol.style.width) || 100;
      // 各列当前 width 之和即为表格总宽
      startTableWidth = cols.reduce(
        (sum, col) => sum + (parseFloat(col.style.width) || 0),
        0,
      );

      document.body.classList.add('skc-col-resizing');
      document.addEventListener('mousemove', onMouseMove);
      document.addEventListener('mouseup', onMouseUp);
    });
  }
}

/** 比较两个单元格文本：空值靠后，数字按数值，其余按中文 locale 含数字感知 */
function compareCellValues(a: string, b: string): number {
  if (!a && !b) return 0;
  if (!a) return 1;
  if (!b) return -1;
  const numA = Number(a.replace(/[,，\s]/g, ''));
  const numB = Number(b.replace(/[,，\s]/g, ''));
  if (!isNaN(numA) && !isNaN(numB)) return numA - numB;
  return a.localeCompare(b, 'zh-CN', {
    numeric: true,
    sensitivity: 'base',
  });
}

/**
 * 为规则表格挂列排序。
 * 点击表头循环：无 → 升序 ↑ → 降序 ↓ → 无；同时只有一列激活。
 */
function attachSorting(
  table: HTMLTableElement,
  headerRow: HTMLTableRowElement,
): void {
  const tbody =
    (table.querySelector(':scope > tbody') as HTMLTableSectionElement | null) ||
    table.tBodies[0];
  if (!tbody) return;
  // 排除表头行：无 <thead> 时表头行可能就在 <tbody> 第一行
  const bodyRows = (Array.from(tbody.rows) as HTMLTableRowElement[]).filter(
    (r) => r !== headerRow,
  );
  if (bodyRows.length === 0) return;

  // 缓存原始行序，用于还原
  bodyRows.forEach((tr, idx) => {
    if (!tr.hasAttribute('data-skc-row-index')) {
      tr.setAttribute('data-skc-row-index', String(idx));
    }
  });

  let activeCol = -1;
  let activeDir: 'asc' | 'desc' | null = null;

  // 标记表头行，便于 TD 表头也获得表头样式（Word 导出表格常无 <th>）
  headerRow.classList.add('skc-thead-row');

  const headerCells = Array.from(headerRow.cells) as HTMLTableCellElement[];
  headerCells.forEach((th, colIdx) => {
    th.classList.add('skc-sortable');

    const indicator = document.createElement('span');
    indicator.className = 'skc-sort-indicator';
    indicator.textContent = '⇅';
    th.appendChild(indicator);

    th.addEventListener('click', (e: MouseEvent) => {
      // 点在拖拽把手上不触发排序
      if ((e.target as HTMLElement).classList.contains('skc-col-resize-handle')) {
        return;
      }

      // 状态循环
      if (activeCol !== colIdx) {
        activeCol = colIdx;
        activeDir = 'asc';
      } else if (activeDir === 'asc') {
        activeDir = 'desc';
      } else if (activeDir === 'desc') {
        activeDir = null;
      } else {
        activeDir = 'asc';
      }

      // 更新所有表头视觉
      headerCells.forEach((h, i) => {
        h.classList.remove('skc-sort-asc', 'skc-sort-desc');
        const ind = h.querySelector(
          ':scope > .skc-sort-indicator',
        ) as HTMLSpanElement | null;
        if (i === activeCol && activeDir) {
          h.classList.add(
            activeDir === 'asc' ? 'skc-sort-asc' : 'skc-sort-desc',
          );
          if (ind) ind.textContent = activeDir === 'asc' ? '↑' : '↓';
        } else if (ind) {
          ind.textContent = '⇅';
        }
      });

      // 重排
      if (activeDir === null) {
        bodyRows.sort((ra, rb) => {
          const ia = parseInt(
            ra.getAttribute('data-skc-row-index') || '0',
            10,
          );
          const ib = parseInt(
            rb.getAttribute('data-skc-row-index') || '0',
            10,
          );
          return ia - ib;
        });
      } else {
        const dir = activeDir === 'asc' ? 1 : -1;
        bodyRows.sort((ra, rb) => {
          const va = ra.cells[colIdx]?.textContent?.trim() || '';
          const vb = rb.cells[colIdx]?.textContent?.trim() || '';
          return dir * compareCellValues(va, vb);
        });
      }
      bodyRows.forEach((tr) => tbody.appendChild(tr));
    });
  });
}

/** 用横向滚动容器包裹表格 */
function wrapTable(table: HTMLTableElement): void {
  if (table.parentElement?.classList.contains('skc-table-wrap')) return;
  const wrapper = document.createElement('div');
  wrapper.className = 'skc-table-wrap';
  table.parentNode?.insertBefore(wrapper, table);
  wrapper.appendChild(table);
}

/**
 * 规范化表格宽度：Word/WPS 导出的表格常带 style="width:100%" / width="100%" 或
 * 固定宽度（如 width:595pt），会让表格宽度大于列宽之和，最后一列右侧空出一块留白。
 * 强制把表格宽度重置为 auto，让表格收缩贴合列内容/列宽（与拖动列宽后的效果一致）；
 * 列（<col>）上的宽度保留，因为它定义各列布局；只清列上的百分比宽度（会导致拉伸）。
 */
function normalizeTableWidth(table: HTMLTableElement): void {
  table.style.width = '';
  table.removeAttribute('width');
  const cols = table.querySelectorAll(':scope > colgroup > col');
  cols.forEach((col) => {
    const colEl = col as HTMLTableColElement;
    if (colEl.style.width && /%$/.test(colEl.style.width)) {
      colEl.style.width = '';
    }
    const cw = colEl.getAttribute('width');
    if (cw && /%$/.test(cw)) {
      colEl.removeAttribute('width');
    }
  });
}

/**
 * 检测表格是否自带视觉样式（Excel/Word/WPS 导出的表格通常给每个单元格设了内联
 * border/background/color，或设了 border 属性）。
 * 返回 true 时认为是"有原生样式的表格"，增强时只加交互（拖拽/排序），不覆盖它的
 * 边框、底色、对齐、padding，避免破坏 Excel 原本的排版。
 */
function hasNativeTableStyle(table: HTMLTableElement): boolean {
  // 表格自身带 border 属性（<table border="1">）
  if (table.hasAttribute('border')) {
    const b = table.getAttribute('border');
    if (b && b !== '0') return true;
  }
  if (table.hasAttribute('cellpadding')) return true;
  if (table.hasAttribute('bgcolor')) return true;
  if (table.hasAttribute('background')) return true;
  if (table.style.border || table.style.backgroundColor) return true;

  // 采样前若干单元格，看是否有内联 border/background
  const cells = table.querySelectorAll('td, th');
  const sample = Math.min(cells.length, 20);
  let styledCells = 0;
  for (let i = 0; i < sample; i++) {
    const cell = cells[i] as HTMLTableCellElement;
    const s = cell.style;
    if (
      s.borderTop ||
      s.borderBottom ||
      s.borderLeft ||
      s.borderRight ||
      s.border ||
      s.backgroundColor ||
      s.background ||
      cell.hasAttribute('bgcolor')
    ) {
      styledCells++;
    }
  }
  // 超过一半采样单元格有样式，即认为是原生样式表格
  return styledCells > sample / 2;
}

/**
 * 增强容器内所有顶层表格。
 * @param container v-html 渲染后的根容器
 */
const enhanceTables = (container: HTMLElement | null): void => {
  if (!container) return;
  const tables = container.querySelectorAll('table');
  for (let i = 0; i < tables.length; i++) {
    const table = tables[i] as HTMLTableElement;
    // 跳过已增强
    if (table.getAttribute('data-skc-table-enhanced') === '1') continue;
    // 跳过嵌套表格：存在 <table> 祖先即嵌套
    const ancestorTable = table.parentElement?.closest('table');
    if (ancestorTable) continue;

    wrapTable(table);
    normalizeTableWidth(table);

    // 原生样式表格（Excel/Word）只加交互，不套用美化皮肤
    if (hasNativeTableStyle(table)) {
      table.classList.add('skc-table-native');
    }

    const grid = buildGrid(table);
    const colCount = getColumnCount(grid);
    const cols = ensureColgroup(table, colCount);

    // 初始即有列超过上限时，主动测量并锁定列宽（封顶 500），让超长内容换行，
    // 而不是撑出超宽表格。测量需在 auto/nowrap 布局下进行，所以放在 ensureColgroup 之后。
    const initialWidths = measureColumnWidths(grid, colCount);
    if (initialWidths.some((w) => w > MAX_COL_WIDTH)) {
      applyFixedWidths(table, grid, cols);
    }

    const headerRow = getHeaderRow(table);
    if (headerRow) {
      attachColumnResize(table, headerRow, grid, cols);
      // 仅规则表格挂排序
      if (isRegularTable(table)) {
        attachSorting(table, headerRow);
      }
    }

    table.classList.add('skc-table-enhanced');
    table.setAttribute('data-skc-table-enhanced', '1');
  }
};

export default { enhanceTables };
