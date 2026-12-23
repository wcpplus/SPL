import Table from "@tiptap/extension-table";
import TableRow from "@tiptap/extension-table-row";
import { TableHeader as BaseTableHeader } from "@tiptap/extension-table-header";
import { TableCell as BaseTableCell } from "@tiptap/extension-table-cell";
import { mergeAttributes, type NodeConfig, type Command } from "@tiptap/core";
import { CellSelection, TableMap } from "prosemirror-tables";
import { Plugin } from "@tiptap/pm/state";

// ==========================================
// 1. 首先定义 EnhancedTableCell
// ==========================================
export const EnhancedTableCell = BaseTableCell.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      backgroundColor: {
        default: null,
        parseHTML: (element: HTMLElement) =>
          element.getAttribute("data-background-color"),
        renderHTML: (attributes: Record<string, unknown>) => {
          if (!attributes.backgroundColor) return {};
          return {
            "data-background-color": attributes.backgroundColor,
            style: `background-color:${attributes.backgroundColor}`,
          };
        },
      },
      textAlign: {
        default: "left",
        parseHTML: (element: HTMLElement) =>
          element.getAttribute("data-text-align") || "left",
        renderHTML: (attributes: Record<string, unknown>) => {
          const align = (attributes.textAlign as string) || "left";
          return {
            "data-text-align": align,
            style: `text-align:${align}`,
          };
        },
      },
      verticalAlign: {
        default: "top",
        parseHTML: (element: HTMLElement) =>
          element.getAttribute("data-vertical-align") || "top",
        renderHTML: (attributes: Record<string, unknown>) => {
          const valign = (attributes.verticalAlign as string) || "top";
          return {
            "data-vertical-align": valign,
            style: `vertical-align:${valign}`,
          };
        },
      },
      // 保留 colwidth 属性（用于拖动设置宽度）
      // 支持 colspan>1 的多值格式：data-colwidth="100,120"
      colwidth: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          const raw = element.getAttribute("data-colwidth");
          if (!raw) return null;
          const colspan =
            parseInt(element.getAttribute("colspan") || "1", 10) || 1;
          const parts = raw
            .split(",")
            .map((s) => parseInt(s, 10))
            .filter((n) => !Number.isNaN(n) && n > 0);
          if (parts.length === 0) return null;
          // 长度不够则按最后一个值补齐到 colspan 长度
          while (parts.length < colspan) parts.push(parts[parts.length - 1]);
          return parts.slice(0, colspan);
        },
        renderHTML: (attributes: Record<string, unknown>) => {
          if (
            !attributes.colwidth ||
            !Array.isArray(attributes.colwidth) ||
            attributes.colwidth.length === 0
          ) {
            return {};
          }
          return {
            "data-colwidth": (attributes.colwidth as number[]).join(","),
          };
        },
      },
      // 新增：width 属性（用于我们的 setCellWidth 命令）
      width: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          // 优先从 style 获取 width，然后是 data-width
          const styleWidth = element.style.width;
          if (styleWidth) {
            return styleWidth.replace("px", "");
          }
          return element.getAttribute("data-width");
        },
        renderHTML: (attributes: Record<string, unknown>) => {
          if (!attributes.width) {
            return {};
          }
          const width = attributes.width;
          return {
            "data-width": width,
            style: `width:${width}px;`,
          };
        },
      },
    };
  },

  renderHTML({ HTMLAttributes }) {
    return [
      "td",
      mergeAttributes(this.options.HTMLAttributes, HTMLAttributes),
      0,
    ];
  },
});

// ==========================================
// 2. 然后定义 EnhancedTableHeader
// ==========================================
export const EnhancedTableHeader = BaseTableHeader.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      backgroundColor: {
        default: "#f1f3f5",
        parseHTML: (element) =>
          element.getAttribute("data-background-color") || "#f1f3f5",
        renderHTML: (attributes) => {
          const bg = (attributes.backgroundColor as string) || "#f1f3f5";
          return {
            "data-background-color": bg,
            style: `background-color:${bg}; font-weight: bold;`,
          };
        },
      },
      textAlign: {
        default: "left",
        parseHTML: (element) =>
          element.getAttribute("data-text-align") || "left",
        renderHTML: (attributes) => {
          const align = (attributes.textAlign as string) || "left";
          return {
            "data-text-align": align,
            style: `text-align:${align}; font-weight: bold;`,
          };
        },
      },
      verticalAlign: {
        default: "top",
        parseHTML: (element) =>
          element.getAttribute("data-vertical-align") || "top",
        renderHTML: (attributes) => {
          const valign = (attributes.verticalAlign as string) || "top";
          return {
            "data-vertical-align": valign,
            style: `vertical-align:${valign}; font-weight: bold;`,
          };
        },
      },
      // 保留 colwidth 属性（用于拖动设置宽度）
      // 支持 colspan>1 的多值格式：data-colwidth="100,120"
      colwidth: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          const raw = element.getAttribute("data-colwidth");
          if (!raw) return null;
          const colspan =
            parseInt(element.getAttribute("colspan") || "1", 10) || 1;
          const parts = raw
            .split(",")
            .map((s) => parseInt(s, 10))
            .filter((n) => !Number.isNaN(n) && n > 0);
          if (parts.length === 0) return null;
          while (parts.length < colspan) parts.push(parts[parts.length - 1]);
          return parts.slice(0, colspan);
        },
        renderHTML: (attributes: Record<string, unknown>) => {
          if (
            !attributes.colwidth ||
            !Array.isArray(attributes.colwidth) ||
            attributes.colwidth.length === 0
          ) {
            return {};
          }
          return {
            "data-colwidth": (attributes.colwidth as number[]).join(","),
          };
        },
      },
      // 新增：width 属性（用于我们的 setCellWidth 命令）
      width: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          // 优先从 style 获取 width，然后是 data-width
          const styleWidth = element.style.width;
          if (styleWidth) {
            return styleWidth.replace("px", "");
          }
          return element.getAttribute("data-width");
        },
        renderHTML: (attributes: Record<string, unknown>) => {
          if (!attributes.width) {
            return {};
          }
          const width = attributes.width;
          return {
            "data-width": width,
            style: `width:${width}px;`,
          };
        },
      },
    };
  },

  renderHTML({ HTMLAttributes }) {
    return [
      "th",
      mergeAttributes(this.options.HTMLAttributes, HTMLAttributes),
      0,
    ];
  },
});

// ==========================================
// 3. 最后定义 EnhancedTable (此时上面两个已存在)
// ==========================================

/**
 * 计算表格首行的 colwidth 指纹字符串，用于快速比对新旧文档中表格的列宽是否发生变化
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function colwidthFingerprint(tableNode: any): string {
  const firstRow = tableNode.firstChild;
  if (!firstRow) return "";
  const parts: string[] = [];
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  firstRow.forEach((cell: any) => {
    const cw = cell.attrs && cell.attrs.colwidth;
    const colspan = (cell.attrs && cell.attrs.colspan) || 1;
    if (Array.isArray(cw)) {
      parts.push(`${colspan}:${cw.join(",")}`);
    } else {
      parts.push(`${colspan}:null`);
    }
  });
  return parts.join("|");
}

/**
 * 对指定的表格节点，根据当前 DOM 首行单元格的实际宽度，补齐所有 cell 的 colwidth。
 * 在列宽拖拽即将开始前调用，可避免松手后 NodeView 重绘因其他列 colwidth 缺失而让表格整体缩回。
 * 返回是否有实际修改。
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function ensureAllCellsColwidth(view: any, tableNode: any, tablePos: number): boolean {
  const nodeDOM = view.nodeDOM(tablePos) as HTMLElement | null;
  if (!nodeDOM) return false;
  const tableEl: HTMLTableElement | null =
    nodeDOM.tagName === "TABLE"
      ? (nodeDOM as HTMLTableElement)
      : nodeDOM.querySelector("table");
  if (!tableEl) return false;

  // 优先读取 <col> 上已有的 width（用户之前拖/表单设过的精确值）
  const cols = Array.from(tableEl.querySelectorAll("colgroup > col"));
  const colWidthsFromCol: number[] = cols.map((col) => {
    const styleWidth = (col as HTMLElement).style.width;
    const match = styleWidth && styleWidth.match(/^([\d.]+)px$/);
    if (match) return Math.round(parseFloat(match[1]));
    return 0;
  });

  // 首行单元格 DOM 测量（带 colspan 平分），用作 <col> 无 width 时的回退
  const firstRow = tableEl.querySelector("tr");
  if (!firstRow) return false;
  const measuredCells: number[] = [];
  firstRow.querySelectorAll("td,th").forEach((cell) => {
    const rect = (cell as HTMLElement).getBoundingClientRect();
    const colspanAttr =
      parseInt((cell as HTMLElement).getAttribute("colspan") || "1", 10) || 1;
    const avg = Math.round(rect.width / colspanAttr);
    for (let k = 0; k < colspanAttr; k++) {
      measuredCells.push(avg);
    }
  });

  // 合并：优先 <col> width，其次 DOM 测量
  const colCount = Math.max(colWidthsFromCol.length, measuredCells.length);
  const finalWidths: number[] = [];
  for (let i = 0; i < colCount; i++) {
    const fromCol = colWidthsFromCol[i] || 0;
    const fromMeasure = measuredCells[i] || 0;
    const v = fromCol > 0 ? fromCol : fromMeasure;
    if (v <= 0) return false; // 某列实在拿不到宽度，放弃本次补齐
    finalWidths.push(v);
  }
  if (finalWidths.length === 0) return false;

  const tr = view.state.tr
    .setMeta("addToHistory", false)
    .setMeta("tableWidthAutoSync", "skip");
  let changed = false;

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  tableNode.forEach((rowNode: any, rowOffset: number) => {
    if (rowNode.type.name !== "tableRow") return;
    const rowAbsPos = tablePos + 1 + rowOffset;
    let colIdx = 0;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    rowNode.forEach((cellNode: any, cellOffset: number) => {
      if (
        cellNode.type.name !== "tableCell" &&
        cellNode.type.name !== "tableHeader"
      ) return;
      const colspan = cellNode.attrs.colspan || 1;
      const cellAbsPos = rowAbsPos + 1 + cellOffset;
      const nodeAtPos = tr.doc.nodeAt(cellAbsPos);
      if (nodeAtPos) {
        // 优先保留 cell 已有的有效 colwidth
        const existingCw = nodeAtPos.attrs.colwidth;
        const existingValid =
          Array.isArray(existingCw) &&
          existingCw.length === colspan &&
          existingCw.every((v: unknown) => typeof v === "number" && (v as number) > 0);

        let newColwidth: number[];
        if (existingValid) {
          newColwidth = [...(existingCw as number[])];
        } else {
          newColwidth = [];
          for (let k = 0; k < colspan; k++) {
            const w = finalWidths[colIdx + k];
            newColwidth.push(typeof w === "number" && w > 0 ? w : 0);
          }
        }
        const prev = nodeAtPos.attrs.colwidth;
        const same =
          Array.isArray(prev) &&
          prev.length === newColwidth.length &&
          prev.every((v: unknown, i: number) => v === newColwidth[i]);
        if (!same) {
          tr.setNodeMarkup(cellAbsPos, undefined, {
            ...nodeAtPos.attrs,
            colwidth: newColwidth,
            width: null,
          });
          changed = true;
        }
      }
      colIdx += colspan;
    });
  });

  // 清除表格本身的 attrs.width（含 px 和 %），
  // 让 NodeView 重绘时按 sum(colwidth) 自然展开；
  // onTransaction 会在拖动结束后按新 colwidth 合计自动写回。
  const tableCurWidth = tableNode.attrs.width;
  if (
    tableCurWidth !== null &&
    tableCurWidth !== undefined &&
    String(tableCurWidth).trim() !== ""
  ) {
    tr.setNodeMarkup(tablePos, undefined, {
      ...tableNode.attrs,
      width: null,
    });
    changed = true;
  }

  if (changed) view.dispatch(tr);
  return changed;
}

/**
 * 规范化粘贴的表格 HTML：
 *   1) 清除 <table> 上的 data-width 和 style.width（避免锁死总宽与 cell colwidth 不一致）
 *   2) 根据 <colgroup><col style="width:..."> 或单元格自身 style.width，
 *      为每个 <td/th> 补齐 data-colwidth，使粘贴后拖拽和设置列宽立即生效
 *   3) 清除单元格 style.width，避免与 attrs.colwidth 计算总宽时双套数据冲突
 */
function normalizePastedTableHTML(html: string): string {
  if (!html || html.indexOf("<table") === -1) return html;
  try {
    const doc = new DOMParser().parseFromString(
      `<div id="__root__">${html}</div>`,
      "text/html"
    );
    const root = doc.getElementById("__root__");
    if (!root) return html;

    const tables = root.querySelectorAll("table");
    tables.forEach((table) => {
      // 1. 清除 table 上的 data-width 和 style.width
      table.removeAttribute("data-width");
      const ts = (table as HTMLElement).style;
      if (ts && ts.width) ts.width = "";
      if (table.hasAttribute("width")) table.removeAttribute("width");

      // 2. 建立列宽基准：优先从 <colgroup><col> 读取
      const cols = Array.from(
        table.querySelectorAll(":scope > colgroup > col")
      ) as HTMLElement[];
      const colBasis: number[] = cols.map((c) => {
        const raw =
          (c.style && c.style.width) || c.getAttribute("width") || "";
        const m = String(raw).match(/^([\d.]+)/);
        return m ? Math.round(parseFloat(m[1])) : 0;
      });

      // 3. 遍历每一行的 cells，补齐 data-colwidth
      const rows = table.querySelectorAll(
        ":scope > thead > tr, :scope > tbody > tr, :scope > tfoot > tr, :scope > tr"
      );
      rows.forEach((row) => {
        let colIdx = 0;
        const cells = row.querySelectorAll(":scope > td, :scope > th");
        cells.forEach((cell) => {
          const el = cell as HTMLElement;
          const colspan =
            parseInt(el.getAttribute("colspan") || "1", 10) || 1;

          // 已有 data-colwidth 则直接跳过
          const existed = el.getAttribute("data-colwidth");
          if (existed && existed.trim() !== "") {
            colIdx += colspan;
            return;
          }

          let widths: number[] = [];
          // 3.1 单元格自身 style.width / width 属性优先
          const selfRaw =
            (el.style && el.style.width) || el.getAttribute("width") || "";
          const sw = String(selfRaw).match(/^([\d.]+)/);
          if (sw) {
            const w = Math.round(parseFloat(sw[1]));
            if (w > 0) {
              const per = Math.max(1, Math.round(w / colspan));
              widths = new Array(colspan).fill(per);
            }
          }
          // 3.2 否则从 col 基准读对应列
          if (widths.length === 0 && colBasis.length > 0) {
            const pick: number[] = [];
            let valid = true;
            for (let k = 0; k < colspan; k++) {
              const w = colBasis[colIdx + k] || 0;
              if (w <= 0) {
                valid = false;
                break;
              }
              pick.push(w);
            }
            if (valid) widths = pick;
          }

          if (widths.length > 0) {
            el.setAttribute("data-colwidth", widths.join(","));
          }
          // 清理单元格 style 中的 width，避免与 attrs.colwidth 双套数据
          if (el.style && el.style.width) el.style.width = "";
          if (el.hasAttribute("width")) el.removeAttribute("width");

          colIdx += colspan;
        });
      });
    });

    return root.innerHTML;
  } catch (e) {
    console.warn("normalizePastedTableHTML 失败", e);
    return html;
  }
}

export const EnhancedTable = Table.extend<NodeConfig>({
  addExtensions() {
    // 现在这里可以安全地引用 EnhancedTableHeader 和 EnhancedTableCell
    return [TableRow, EnhancedTableHeader, EnhancedTableCell];
  },

  /**
   * 列宽拖拽“回弹”修复：
   *   在用户按下鼠标开始拖拽列宽前（mousedown 到 .column-resize-handle 上时），
   *   立即把所有 cell 的 colwidth 按当前 DOM 实际宽度补齐。
   *   这样松手后 NodeView 重绘时，所有列都具备 colwidth，
   *   走 fixedWidth 分支设置 table.style.width = totalWidth px，
   *   表格整体宽度能忠实保留拖拽后的视觉宽度，不会缩回。
   */
  addProseMirrorPlugins() {
    const parentPlugins = this.parent?.() || [];
    return [
      // 我们的 plugin 必须在 columnResizing 之前注册，
      // 因为 ProseMirror 的 handleDOMEvents 按插件顺序执行，
      // 如果 columnResizing 先执行并返回 true，我们的 mousedown 就不会触发，
      // 导致 attrs.width 无法在拖拽前被清空。
      new Plugin({
        props: {
          // 粘贴表格归一化：移除 table 的 data-width/style.width，
          // 并根据 <col> 或单元格 style.width 补齐 data-colwidth，
          // 使粘贴进来的表格和新建表格表现一致，拖动和设列宽立即生效
          transformPastedHTML: (html: string) => {
            return normalizePastedTableHTML(html);
          },
          handleDOMEvents: {
            mousedown: (view, event) => {
              const target = event.target as HTMLElement | null;
              if (
                !target ||
                !target.classList ||
                !target.classList.contains("column-resize-handle")
              ) {
                return false;
              }
              try {
                // 1. 先定位到当前拖动手柄所在的 table DOM，
                //    无条件清掉该表格的 attrs.width（包括 px 和 %）。
                const handleTable =
                  (target.closest && target.closest("table")) || null;
                const state0 = view.state;
                const clearTr = state0.tr;
                let clearChanged = false;
                state0.doc.descendants((node, pos) => {
                  if (node.type.name !== "table") return;
                  if (handleTable) {
                    // eslint-disable-next-line @typescript-eslint/no-explicit-any
                    const dom = (view as any).nodeDOM(pos) as
                      | HTMLElement
                      | null;
                    const el =
                      dom && dom.tagName === "TABLE"
                        ? (dom as HTMLTableElement)
                        : (dom && dom.querySelector("table")) || null;
                    if (el !== handleTable) return false;
                  }
                  const w = node.attrs.width as string | null;
                  if (w !== null && w !== undefined && String(w).trim() !== "") {
                    clearTr.setNodeMarkup(pos, undefined, {
                      ...node.attrs,
                      width: null,
                    });
                    clearChanged = true;
                  }
                  return false;
                });
                if (clearChanged) {
                  clearTr
                    .setMeta("addToHistory", false)
                    .setMeta("tableWidthAutoSync", "skip");
                  view.dispatch(clearTr);
                }

                // 2. 照旧补齐各 cell 的 colwidth，防止松手回弹
                const state = view.state;
                state.doc.descendants((node, pos) => {
                  if (node.type.name !== "table") return;
                  ensureAllCellsColwidth(view, node, pos);
                  return false;
                });
              } catch (e) {
                console.warn("列宽拖拽前预处理失败", e);
              }
              return false; // 不阻断默认事件，让 columnResizing 继续处理
            },
          },
        },
      }),
      ...parentPlugins,
    ];
  },

  // 在 editor.storage 上缓存自动同步所需的持久数据（rAF id）
  addStorage() {
    return {
      // 表格宽度自动同步：待处理的 rAF id（保证同一帧只测量一次）
      widthSyncRafId: null as number | null,
    };
  },

  /**
   * 表格宽度自动同步：
   *   - 触发条件：colwidth 发生变化（拖拽、setCellWidth、插入/删除列等）
   *   - 百分比宽度的表格（如 "80%"）保留响应式，不自动合计成 px
   *   - 其余情况按首行 colwidth 合计写入 attrs.width = "XXXpx"
   *   - 打字等不改 colwidth 的操作不会触发
   *   - 自身回写的 transaction 带 setMeta('tableWidthAutoSync', 'skip') 避免循环
   */
  onTransaction({ editor, transaction }) {
    // 跳过自身回写产生的事务，避免无限循环
    if (transaction.getMeta("tableWidthAutoSync") === "skip") return;
    if (!transaction.docChanged) return;

    const newDoc = editor.state.doc;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const oldDoc = (transaction as any).before;

    // 比对新旧 doc 中表格的 colwidth 指纹，找出真正发生列宽变化的表格位置
    const changedTablePositions: number[] = [];
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    newDoc.descendants((node: any, pos: number) => {
      if (node.type.name !== "table") return;

      // 百分比宽度的表格维持响应式，不自动合计
      const curWidth = node.attrs.width as string | null;
      if (typeof curWidth === "string" && curWidth.trim().endsWith("%")) {
        return false;
      }

      const newFp = colwidthFingerprint(node);

      let oldFp = "";
      try {
        const oldPos = transaction.mapping.invert().map(pos, -1);
        const oldNode = oldDoc && oldPos >= 0 ? oldDoc.nodeAt(oldPos) : null;
        if (oldNode && oldNode.type.name === "table") {
          oldFp = colwidthFingerprint(oldNode);
        }
      } catch {
        oldFp = "";
      }

      if (oldFp !== newFp) {
        changedTablePositions.push(pos);
      }
      return false;
    });

    if (changedTablePositions.length === 0) return;

    const storage = this.storage as { widthSyncRafId: number | null };
    if (storage.widthSyncRafId !== null) {
      cancelAnimationFrame(storage.widthSyncRafId);
    }

    storage.widthSyncRafId = requestAnimationFrame(() => {
      storage.widthSyncRafId = null;
      try {
        const view = editor.view;
        const state = editor.state;
        const tr = state.tr;
        let changed = false;

        for (const origPos of changedTablePositions) {
          const node = state.doc.nodeAt(origPos);
          if (!node || node.type.name !== "table") continue;

          // 百分比宽度的表格维持响应式，不自动合计
          const tblWidth = node.attrs.width as string | null;
          if (typeof tblWidth === "string" && tblWidth.trim().endsWith("%")) continue;

          // 基于首行 cell 的 colwidth 累加得到目标总宽
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
          const firstRow = (node as any).firstChild;
          if (!firstRow) continue;
          let total = 0;
          let complete = true;
          // eslint-disable-next-line @typescript-eslint/no-explicit-any
          firstRow.forEach((cell: any) => {
            if (!complete) return;
            const cw = cell.attrs && cell.attrs.colwidth;
            const colspan = (cell.attrs && cell.attrs.colspan) || 1;
            if (!Array.isArray(cw) || cw.length !== colspan) {
              complete = false;
              return;
            }
            for (let k = 0; k < colspan; k++) {
              const v = cw[k];
              if (typeof v !== "number" || v <= 0) {
                complete = false;
                return;
              }
              total += v;
            }
          });
          if (!complete || total <= 0) continue;

          const target = `${total}px`;
          const curWidth = node.attrs.width as string | null;
          if (curWidth === target) continue;

          tr.setNodeMarkup(origPos, undefined, {
            ...node.attrs,
            width: target,
          });
          changed = true;
        }

        if (changed) {
          tr.setMeta("tableWidthAutoSync", "skip");
          tr.setMeta("addToHistory", false);
          view.dispatch(tr);
        }
      } catch (e) {
        console.warn("表格宽度自动同步失败", e);
      }
    });
  },

  addAttributes() {
    return {
      ...this.parent?.(),
      // 新增：表格宽度属性
      width: {
        default: null,
        parseHTML: (element: HTMLElement) => {
          const tableElement =
            element.tagName === "TABLE"
              ? element
              : element.querySelector("table");

          if (tableElement) {
            const dataWidth = tableElement.getAttribute("data-width");
            if (dataWidth) {
              return dataWidth;
            }
            const styleWidth = tableElement.style.width;
            if (styleWidth && styleWidth !== "auto") {
              return styleWidth;
            }
          }
          return null;
        },
        renderHTML: (attributes: Record<string, unknown>) => {
          if (!attributes.width) {
            return {};
          }
          const width = attributes.width as string;
          return {
            "data-width": width,
            style: `width:${width}; `,
          };
        },
      },
    };
  },

  renderHTML({ node, HTMLAttributes }) {
    const width = node.attrs.width;

    const cellMinWidth = this.options.cellMinWidth || 50;
    let totalWidth = 0;
    const cols = [];
    const row = node.firstChild;

    if (row) {
      for (let i = 0, col = 0; i < row.childCount; i += 1) {
        const { colspan, colwidth } = row.child(i).attrs;

        for (let j = 0; j < colspan; j += 1, col += 1) {
          const hasWidth = colwidth && (colwidth[j] as number | undefined);

          totalWidth += hasWidth || cellMinWidth;

          cols.push([
            "col",
            { style: hasWidth ? `width: ${hasWidth}px` : `min-width: ${cellMinWidth}px` },
          ]);
        }
      }
    }

    const colgroup = ["colgroup", {}, ...cols];

    if (width) {
      return [
        "table",
        mergeAttributes(this.options.HTMLAttributes, HTMLAttributes, {
          "data-width": width,
          style: `width:${width}; `,
        }),
        colgroup,
        ["tbody", 0],
      ];
    }

    // 检查是否有任何列设置了宽度
    let hasAnyColwidth = false;
    if (row) {
      for (let i = 0; i < row.childCount && !hasAnyColwidth; i += 1) {
        const { colwidth } = row.child(i).attrs;
        if (colwidth && colwidth.some((w: number | null | undefined) => !!w)) {
          hasAnyColwidth = true;
        }
      }
    }

    if (hasAnyColwidth) {
      // 有列宽：按合计值输出，保证导出 HTML 表格宽度自包含
      return [
        "table",
        mergeAttributes(this.options.HTMLAttributes, HTMLAttributes, {
          style: `width: ${totalWidth}px`,
        }),
        colgroup,
        ["tbody", 0],
      ];
    }

    // 所有列都没有宽度：不设置表宽，让内容自然撑开
    return [
      "table",
      mergeAttributes(this.options.HTMLAttributes, HTMLAttributes),
      colgroup,
      ["tbody", 0],
    ];
  },

  addNodeView() {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    return ({ node, editor }: { node: any; editor: any }) => {
      const dom = document.createElement('div');
      dom.className = 'tableWrapper';
      const table = dom.appendChild(document.createElement('table'));
      const colgroup = table.appendChild(document.createElement('colgroup'));
      const contentDOM = table.appendChild(document.createElement('tbody'));

      const cellMinWidth = editor.extensionManager.extensions
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        .find((ext: any) => ext.name === 'table')?.options?.cellMinWidth || 50;

      // 内置列宽计算逻辑：
      //   - 有 attrs.width：直接赋值（用户显式设置的宽度）
      //   - 无 attrs.width：按 sum(colwidth) 赋给 table.style.width，保证拖拽/设列宽后
      //     表格整体宽度精确等于各列之和，不会被 CSS 默认 width:100% 当成“回弹”。
      //     注意：这一步仅操作 DOM 层的 inline style，不会污染 node.attrs.width，
      //     所以 getHTML() 导出的表格仍然不带 width 属性/样式。
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      const applyColWidths = (n: any) => {
        let totalWidth = 0;
        let hasAnyColwidth = false;
        let nextDOM = colgroup.firstChild;
        const row = n.firstChild;
        if (row) {
          for (let i = 0, col = 0; i < row.childCount; i += 1) {
            const { colspan, colwidth } = row.child(i).attrs;
            for (let j = 0; j < colspan; j += 1, col += 1) {
              const hasWidth = colwidth && colwidth[j];
              if (hasWidth) hasAnyColwidth = true;
              totalWidth += hasWidth || cellMinWidth;
              if (!nextDOM) {
                const colEl = document.createElement('col');
                colEl.style.setProperty(hasWidth ? 'width' : 'min-width', hasWidth ? `${hasWidth}px` : `${cellMinWidth}px`);
                colgroup.appendChild(colEl);
              } else {
                (nextDOM as HTMLElement).style.setProperty(hasWidth ? 'width' : 'min-width', hasWidth ? `${hasWidth}px` : `${cellMinWidth}px`);
                nextDOM = nextDOM.nextSibling;
              }
            }
          }
        }
        while (nextDOM) {
          const after = nextDOM.nextSibling;
          nextDOM.parentNode?.removeChild(nextDOM);
          nextDOM = after;
        }
        const customWidth = n.attrs.width;
        if (customWidth) {
          table.style.width = customWidth;
        } else if (hasAnyColwidth) {
          // 有列宽但无表宽：按列宽合计赋值
          table.style.width = `${totalWidth}px`;
        } else {
          // 所有列都没有宽度：不设置表宽，让内容自然撑开
          table.style.width = '';
        }
        table.style.minWidth = '';
      };

      applyColWidths(node);

      // 拦截 prosemirror-tables 自带 columnResizing 插件在拖拽中通过
      // updateColumnsOnResize 写入 table.style.minWidth 的行为（会突破外部 max-width: 100%）。
      // 策略：发现 min-width 就同步搬到 width 上（而非清除），
      // 这样表格视觉宽度不变不会闪烑，且不再出现 inline min-width。
      let observerSelfTrigger = false;
      const styleObserver = new MutationObserver(() => {
        if (observerSelfTrigger) {
          observerSelfTrigger = false;
          return;
        }
        if (!table.style.minWidth) return;
        const minW = table.style.minWidth;
        observerSelfTrigger = true;
        // columnResizing 在 fixedWidth=false 分支会先把 width 清空再写 min-width，
        // 这里把 min-width 的值补回到 width，表格还是完整宽度。
        table.style.width = minW;
        table.style.minWidth = '';
      });
      styleObserver.observe(table, { attributes: true, attributeFilter: ['style'] });

      return {
        dom,
        contentDOM,
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        update(updatedNode: any) {
          if (updatedNode.type !== node.type) return false;
          applyColWidths(updatedNode);
          return true;
        },
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        ignoreMutation(mutation: any) {
          return mutation.type === 'attributes' &&
            (mutation.target === table || colgroup.contains(mutation.target));
        },
        destroy() {
          styleObserver.disconnect();
        },
      };
    };
  },

  addCommands() {
    return {
      ...this.parent?.(),

      setCellBackgroundColor:
        (color: string | null): Command =>
        ({ tr, dispatch, state }) => {
          const { selection } = state;
          const cells: number[] = [];

          if (selection instanceof CellSelection) {
            selection.forEachCell((node, pos) => {
              cells.push(pos);
            });
          } else if (
            selection.$from.parent.type.spec.tableRole === "cell" ||
            selection.$from.parent.type.spec.tableRole === "header_cell"
          ) {
            cells.push(selection.$from.pos);
          } else {
            return false;
          }

          if (cells.length === 0) return false;

          let hasChanged = false;
          for (let i = cells.length - 1; i >= 0; i--) {
            const pos = cells[i];
            const node = tr.doc.nodeAt(pos);
            if (
              node &&
              (node.type.name === "tableCell" ||
                node.type.name === "tableHeader")
            ) {
              const newAttrs = { ...node.attrs, backgroundColor: color };
              if (newAttrs.backgroundColor !== node.attrs.backgroundColor) {
                tr.setNodeMarkup(pos, undefined, newAttrs);
                hasChanged = true;
              }
            }
          }

          if (hasChanged && dispatch) {
            dispatch(tr);
          }
          return hasChanged;
        },

      setCellTextAlign:
        (align: "left" | "center" | "right"): Command =>
        ({ tr, dispatch, state }) => {
          const { selection } = state;
          const cells: number[] = [];

          if (selection instanceof CellSelection) {
            selection.forEachCell((node, pos) => {
              cells.push(pos);
            });
          } else if (
            selection.$from.parent.type.spec.tableRole === "cell" ||
            selection.$from.parent.type.spec.tableRole === "header_cell"
          ) {
            cells.push(selection.$from.pos);
          } else {
            return false;
          }

          if (cells.length === 0) return false;

          let hasChanged = false;
          for (let i = cells.length - 1; i >= 0; i--) {
            const pos = cells[i];
            const node = tr.doc.nodeAt(pos);
            if (
              node &&
              (node.type.name === "tableCell" ||
                node.type.name === "tableHeader")
            ) {
              const newAttrs = { ...node.attrs, textAlign: align };
              if (newAttrs.textAlign !== node.attrs.textAlign) {
                tr.setNodeMarkup(pos, undefined, newAttrs);
                hasChanged = true;
              }
            }
          }

          if (hasChanged && dispatch) {
            dispatch(tr);
          }
          return hasChanged;
        },

      setCellVerticalAlign:
        (align: "top" | "middle" | "bottom"): Command =>
        ({ tr, dispatch, state }) => {
          const { selection } = state;
          const cells: number[] = [];

          if (selection instanceof CellSelection) {
            selection.forEachCell((node, pos) => {
              cells.push(pos);
            });
          } else if (
            selection.$from.parent.type.spec.tableRole === "cell" ||
            selection.$from.parent.type.spec.tableRole === "header_cell"
          ) {
            cells.push(selection.$from.pos);
          } else {
            return false;
          }

          if (cells.length === 0) return false;

          let hasChanged = false;
          for (let i = cells.length - 1; i >= 0; i--) {
            const pos = cells[i];
            const node = tr.doc.nodeAt(pos);
            if (
              node &&
              (node.type.name === "tableCell" ||
                node.type.name === "tableHeader")
            ) {
              const newAttrs = { ...node.attrs, verticalAlign: align };
              if (newAttrs.verticalAlign !== node.attrs.verticalAlign) {
                tr.setNodeMarkup(pos, undefined, newAttrs);
                hasChanged = true;
              }
            }
          }

          if (hasChanged && dispatch) {
            dispatch(tr);
          }
          return hasChanged;
        },

      // 设置单元格列宽命令：统一写入 colwidth（与原生拖拽机制一致），
      // 同时清除旧的自定义 width 属性，避免两套宽度存储机制冲突导致拖拽时闪动。
      // 规则：
      //   - 选单列 → 只改该列；
      //   - 选多列（矩形选区） → 改选区矩形覆盖的所有列；
      //   - 选整行、整表或合并单元格导致 forEachCell 扩展到整行 → 以 anchor/head
      //     两端 cell 的列坐标精确锁定列范围，避免被动扩成全表改宽。
      setCellWidth:
        (width: number): Command =>
        ({ tr, dispatch, state }) => {
          const { selection } = state;

          // 定位所在表格与列范围。只通过 CellSelection 的 anchor/head
          // 两端 cell 计算列边界，忽略 forEachCell 在合并单元格/行选区时
          // 自动扩大的副作用。
          let tableNode: import("prosemirror-model").Node | null = null;
          let tablePos = -1;
          const selectedColIndexes = new Set<number>();

          if (selection instanceof CellSelection) {
            const $anchor = selection.$anchorCell;
            const $head = selection.$headCell;
            tableNode = $anchor.node(-1);
            tablePos = $anchor.before(-1);
            const map = TableMap.get(tableNode);
            const tableStart = $anchor.start(-1);
            const aRect = map.findCell($anchor.pos - tableStart);
            const hRect = map.findCell($head.pos - tableStart);
            const minCol = Math.min(aRect.left, hRect.left);
            const maxCol = Math.max(aRect.right, hRect.right); // right 为开区间
            for (let c = minCol; c < maxCol; c++) {
              selectedColIndexes.add(c);
            }
          } else if (
            selection.$from.parent.type.spec.tableRole === "cell" ||
            selection.$from.parent.type.spec.tableRole === "header_cell"
          ) {
            // 光标在单个单元格内（含文本选区但非 CellSelection）：只改该 cell 所在列
            const $from = selection.$from;
            let depth = $from.depth;
            while (depth > 0 && $from.node(depth).type.name !== "table") {
              depth--;
            }
            if (depth <= 0) return false;
            tableNode = $from.node(depth);
            tablePos = $from.before(depth);
            const map = TableMap.get(tableNode);
            const tableStart = $from.start(depth);
            // 找到当前 cell 节点在 doc 中的绝对位置
            let cellPos = -1;
            for (let d = $from.depth; d > depth; d--) {
              const n = $from.node(d);
              if (n.type.name === "tableCell" || n.type.name === "tableHeader") {
                cellPos = $from.before(d);
                break;
              }
            }
            if (cellPos < 0) return false;
            const rect = map.findCell(cellPos - tableStart);
            for (let c = rect.left; c < rect.right; c++) {
              selectedColIndexes.add(c);
            }
          } else {
            return false;
          }

          if (!tableNode || tablePos === -1 || selectedColIndexes.size === 0) {
            return false;
          }

          // 遍历表格所有行，对属于选中列索引的单元格全部设置宽度
          let hasChanged = false;
          tableNode.forEach((rowNode, rowOffset) => {
            if (rowNode.type.name !== "tableRow") return;
            const rowAbsPos = tablePos + 1 + rowOffset;

            let colIdx = 0;
            rowNode.forEach((cellNode, cellOffset) => {
              if (
                cellNode.type.name !== "tableCell" &&
                cellNode.type.name !== "tableHeader"
              ) return;

              const colspan = cellNode.attrs.colspan || 1;

              // 收集该单元格内被选中的子列本地索引（处理 colspan > 1 的情况）
              const touchedLocalIdxs: number[] = [];
              for (let k = 0; k < colspan; k++) {
                if (selectedColIndexes.has(colIdx + k)) {
                  touchedLocalIdxs.push(k);
                }
              }

              if (touchedLocalIdxs.length > 0) {
                const cellAbsPos = rowAbsPos + 1 + cellOffset;
                const nodeAtPos = tr.doc.nodeAt(cellAbsPos);
                if (nodeAtPos) {
                  // 构造新的 colwidth 数组，保留未触达子列的已有宽度
                  const prevColwidth = Array.isArray(nodeAtPos.attrs.colwidth)
                    ? nodeAtPos.attrs.colwidth
                    : [];
                  const newColwidth: number[] = [];
                  for (let k = 0; k < colspan; k++) {
                    const prev = typeof prevColwidth[k] === "number" ? prevColwidth[k] : 0;
                    newColwidth.push(prev);
                  }
                  for (const localIdx of touchedLocalIdxs) {
                    newColwidth[localIdx] = width;
                  }

                  const newAttrs = {
                    ...nodeAtPos.attrs,
                    colwidth: newColwidth,
                    // 清除旧的自定义 width 属性，避免与 colwidth 冲突导致拖拽闪动
                    width: null,
                  };
                  tr.setNodeMarkup(cellAbsPos, undefined, newAttrs);
                  hasChanged = true;
                }
              }

              colIdx += colspan;
            });
          });

          if (hasChanged && dispatch) {
            dispatch(tr);
          }
          return hasChanged;
        },

      // 批量设置/取消选中单元格内的列表（有序/无序）
      // 只处理 CellSelection（多选单元格）场景；普通光标/单元格由 Tiptap 原生 toggleList 负责。
      // 关键实现：先收集所有选中单元格，再按位置【从后往前】逐个替换单元格内容，
      // 这样前面单元格的文档位置不会因后面单元格内容长度变化而偏移，无需做位置映射。
      // 语义（简化版 toggle）：
      //   - 若所有选中单元格的内容都已经是"单一目标列表"，则取消列表（还原为段落）；
      //   - 否则一律设置为目标列表（段落→列表项；已有的另一种列表→转换为目标列表）。
      toggleListInCells:
        (listType: "bulletList" | "orderedList"): Command =>
        ({ tr, dispatch, state }) => {
          const { selection } = state;
          // 仅接管多选单元格场景，其余交回原生命令
          if (!(selection instanceof CellSelection)) return false;

          const listTypeNode = state.schema.nodes[listType];
          const listItemType = state.schema.nodes.listItem;
          const bulletListType = state.schema.nodes.bulletList;
          const orderedListType = state.schema.nodes.orderedList;
          if (!listTypeNode || !listItemType) return false;

          const isListNode = (n: import("prosemirror-model").Node) =>
            n.type === bulletListType || n.type === orderedListType;

          // 1. 收集所有选中单元格
          const cells: { pos: number; node: import("prosemirror-model").Node }[] = [];
          selection.forEachCell((node, pos) => {
            cells.push({ pos, node });
          });
          if (cells.length === 0) return false;

          // 2. 判断是否应"取消列表"：所有单元格均已是单一的目标列表
          const allAlreadyTargetList = cells.every(
            ({ node }) =>
              node.childCount === 1 && node.child(0).type === listTypeNode
          );

          // 3. 从后往前处理，避免位置偏移
          const sorted = [...cells].sort((a, b) => b.pos - a.pos);
          let hasChanged = false;

          for (const { pos, node } of sorted) {
            const contentStart = pos + 1;
            const contentEnd = pos + 1 + node.content.size;

            if (allAlreadyTargetList) {
              // 取消列表：把列表项里的块内容抽出来，铺回单元格
              const blocks: import("prosemirror-model").Node[] = [];
              node.child(0).forEach((listItem) => {
                listItem.forEach((block) => {
                  blocks.push(block);
                });
              });
              if (blocks.length === 0) continue;
              tr.replaceWith(contentStart, contentEnd, blocks);
              hasChanged = true;
            } else {
              // 设置为目标列表：逐个块子节点转成列表项；
              // 已有的列表（含另一种类型）则拆出其列表项，实现类型转换/合并
              const listItems: import("prosemirror-model").Node[] = [];
              node.forEach((child) => {
                if (isListNode(child)) {
                  child.forEach((li) => listItems.push(li));
                } else {
                  listItems.push(listItemType.create(null, child));
                }
              });
              if (listItems.length === 0) continue;
              const listNode = listTypeNode.create(null, listItems);
              tr.replaceWith(contentStart, contentEnd, listNode);
              hasChanged = true;
            }
          }

          if (hasChanged && dispatch) {
            dispatch(tr);
          }
          return hasChanged;
        },

      // 设置表格宽度命令
      // 关键：应用表格宽度后，必须在下一帧测量渲染后的列宽并回写到每个单元格的 colwidth，
      // 否则拖拽时 columnResizing 插件直接改写 <col>.style.width，会从
      // “min-width + 自动分配”切换到“显式 width”的布局模型，导致闪动。
      setTableWidth:
        (width: string | number): Command =>
        ({ tr, dispatch, state, view }) => {
          const { selection } = state;
          const { $from } = selection;

          let tableNode = null;
          let tablePos = -1;
          let depth = $from.depth;

          while (depth >= 0) {
            const node = $from.node(depth);
            if (node.type.name === "table") {
              tableNode = node;
              tablePos = $from.before(depth);
              break;
            }
            depth--;
          }

          if (!tableNode || tablePos === -1) {
            return false;
          }

          const newAttrs = {
            ...tableNode.attrs,
            width: width.toString(),
          };

          tr.setNodeMarkup(tablePos, undefined, newAttrs);

          if (dispatch) {
            dispatch(tr);

            // 在下一帧 DOM 更新后，测量并回写 colwidth，避免拖拽时的布局模型切换闪动
            if (view) {
              requestAnimationFrame(() => {
                try {
                  const latestState = view.state;
                  const latestTableNode = latestState.doc.nodeAt(tablePos);
                  if (!latestTableNode || latestTableNode.type.name !== "table") return;

                  // 找到表格的 DOM 元素
                  // eslint-disable-next-line @typescript-eslint/no-explicit-any
                  const nodeDOM = (view as any).nodeDOM(tablePos) as HTMLElement | null;
                  if (!nodeDOM) return;
                  const tableEl: HTMLTableElement | null =
                    nodeDOM.tagName === "TABLE"
                      ? (nodeDOM as HTMLTableElement)
                      : nodeDOM.querySelector("table");
                  if (!tableEl) return;

                  // 优先按首行单元格实际宽度测量（比 <col> 更精确）
                  const firstRow = tableEl.querySelector("tr");
                  const measuredWidths: number[] = [];
                  if (firstRow) {
                    firstRow.querySelectorAll("td,th").forEach((cell) => {
                      const rect = (cell as HTMLElement).getBoundingClientRect();
                      const colspanAttr = parseInt(
                        (cell as HTMLElement).getAttribute("colspan") || "1",
                        10
                      ) || 1;
                      // 对 colspan > 1 的单元格，平分宽度到所跨子列
                      const avg = Math.round(rect.width / colspanAttr);
                      for (let k = 0; k < colspanAttr; k++) {
                        measuredWidths.push(avg);
                      }
                    });
                  }

                  if (measuredWidths.length === 0 || measuredWidths.some((w) => !w)) {
                    return;
                  }

                  // 构建一个不计入历史的 transaction，避免污染撤销栈
                  // 同时打上自动同步 skip 标记，避免 onTransaction 里的自动合计重复触发
                  const followUpTr = latestState.tr
                    .setMeta("addToHistory", false)
                    .setMeta("tableWidthAutoSync", "skip");
                  let changed = false;

                  latestTableNode.forEach((rowNode, rowOffset) => {
                    if (rowNode.type.name !== "tableRow") return;
                    const rowAbsPos = tablePos + 1 + rowOffset;
                    let colIdx = 0;
                    rowNode.forEach((cellNode, cellOffset) => {
                      if (
                        cellNode.type.name !== "tableCell" &&
                        cellNode.type.name !== "tableHeader"
                      ) return;
                      const colspan = cellNode.attrs.colspan || 1;
                      const cellAbsPos = rowAbsPos + 1 + cellOffset;
                      const nodeAtPos = followUpTr.doc.nodeAt(cellAbsPos);
                      if (nodeAtPos) {
                        const newColwidth: number[] = [];
                        for (let k = 0; k < colspan; k++) {
                          const w = measuredWidths[colIdx + k];
                          newColwidth.push(typeof w === "number" && w > 0 ? w : 0);
                        }
                        // 若已有完全相同的 colwidth 则跳过，减少无谓刷新
                        const prev = nodeAtPos.attrs.colwidth;
                        const same =
                          Array.isArray(prev) &&
                          prev.length === newColwidth.length &&
                          prev.every((v: unknown, i: number) => v === newColwidth[i]);
                        if (!same) {
                          followUpTr.setNodeMarkup(cellAbsPos, undefined, {
                            ...nodeAtPos.attrs,
                            colwidth: newColwidth,
                            width: null,
                          });
                          changed = true;
                        }
                      }
                      colIdx += colspan;
                    });
                  });

                  if (changed) {
                    view.dispatch(followUpTr);
                  }
                } catch (e) {
                  console.warn("setTableWidth 回写 colwidth 失败", e);
                }
              });
            }
          }
          return true;
        },
    };
  },
});
