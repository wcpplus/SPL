/**
 * Excel 多 Sheet 导航工具（文件预览专用）。
 *
 * 背景：LibreOffice/OpenOffice 把多工作表 Excel 导出成一个长 HTML 页面——
 * 顶部 <center> 是一组 <a href="#tableN">表名</a> 锚链接，每张工作表前有
 * <a name="tableN"><h1>工作表 N: <em>表名</em></h1></a>，后跟 <table>，表间用 <hr>
 * 分隔。所有表纵向铺在同一页，只能靠锚点跳转，体验很差。
 *
 * 本工具在渲染后的 DOM 上做非侵入式改造：
 * - 识别每张工作表的锚点，把"标题锚点 + 表格 + 表间分隔"包进独立的 .skc-sheet-pane；
 * - 一次只显示一个窗格（其余 display:none），由底部标签栏切换；
 * - 隐藏顶部旧的"概览"链接块与表间 <hr>（标签栏已承担导航）。
 *
 * 设计原则（与 farmHtmlTableUtils 一致）：
 * - 不修改后端 HTML 源字符串，仅操作渲染后 DOM
 * - 幂等：容器带 data-skc-sheet-nav 标记后跳过
 * - 不足 2 张表时不启用导航，保持原样返回 null
 */

/** 工作表信息 */
export interface SheetInfo {
  /** 工作表名称（取自 h1>em，如"员工信息"） */
  name: string;
}

/** 导航安装结果 */
export interface SheetNavResult {
  sheets: SheetInfo[];
  /** 切换到指定索引的工作表窗格 */
  show: (index: number) => void;
}

/** 匹配 LibreOffice 导出的锚点名：table0、table1 ... */
const SHEET_ANCHOR_RE = /^table\d+$/i;

/**
 * 找出所有工作表标题锚点：带 name/id="tableN" 且内含 <h1> 的 <a>。
 * 顶部"概览"里的链接只有 href、没有 name/id，不会被误匹配。
 */
function getSheetAnchors(container: HTMLElement): HTMLAnchorElement[] {
  const nodes = container.querySelectorAll<HTMLAnchorElement>('a[name], a[id]');
  const result: HTMLAnchorElement[] = [];
  nodes.forEach((a) => {
    const key = a.getAttribute('name') || a.getAttribute('id') || '';
    if (SHEET_ANCHOR_RE.test(key) && a.querySelector('h1')) {
      result.push(a);
    }
  });
  return result;
}

/** 提取工作表名称：优先 h1>em，其次 h1 全文，再次顶部同名锚链接，最后兜底 */
function getSheetName(
  anchor: HTMLElement,
  container: HTMLElement,
  index: number,
): string {
  const em = anchor.querySelector('em');
  if (em && em.textContent && em.textContent.trim()) {
    return em.textContent.trim();
  }
  const h1 = anchor.querySelector('h1');
  if (h1 && h1.textContent && h1.textContent.trim()) {
    return h1.textContent.trim();
  }
  const key = anchor.getAttribute('name') || anchor.getAttribute('id') || '';
  if (key) {
    const link = container.querySelector(
      `a[href="#${CSS.escape(key)}"]`,
    ) as HTMLAnchorElement | null;
    if (link && link.textContent && link.textContent.trim()) {
      return link.textContent.trim();
    }
  }
  return `工作表 ${index + 1}`;
}

/**
 * 在容器内安装多 Sheet 导航。
 * @param container v-html 渲染后的内容容器
 * @returns 不足 2 张表返回 null；否则返回表名列表与切换函数
 */
const setupSheetNav = (
  container: HTMLElement | null,
): SheetNavResult | null => {
  if (!container) return null;
  if (container.getAttribute('data-skc-sheet-nav') === '1') return null;

  const anchors = getSheetAnchors(container);
  if (anchors.length < 2) return null;

  container.classList.add('skc-has-sheet-nav');

  // 隐藏顶部"概览"链接块（后端给 center 加了 fixed-excel-top class）。
  // 它通常被 <p> 包裹，若该 <p> 除 center 外没有别的内容也一并隐藏。
  const centers = container.querySelectorAll('center');
  centers.forEach((center) => {
    if (center.querySelector('a[href^="#table"]')) {
      center.classList.add('skc-sheet-chrome-hidden');
      const parent = center.parentElement;
      if (parent && parent.tagName === 'P') {
        parent.classList.add('skc-sheet-chrome-hidden');
      }
    }
  });

  const sheets: SheetInfo[] = [];
  const panes: HTMLElement[] = [];

  anchors.forEach((anchor, i) => {
    const name = getSheetName(anchor, container, i);

    // 为这张工作表建一个窗格，插到标题锚点前面，再把锚点及其后直到下一张表
    // 锚点之前的所有兄弟节点（h1、表格、注释、<hr> 等）都搬进窗格
    const pane = document.createElement('div');
    pane.className = 'skc-sheet-pane';
    pane.dataset.sheetIndex = String(i);
    anchor.parentNode?.insertBefore(pane, anchor);
    pane.appendChild(anchor);

    const nextAnchor = anchors[i + 1] || null;
    let sib: Node | null = pane.nextSibling;
    while (sib) {
      // 碰到下一张工作表的标题锚点就停（不把它搬进来）
      if (nextAnchor && sib.nodeType === 1 && sib === nextAnchor) break;
      const next: Node | null = sib.nextSibling;
      pane.appendChild(sib);
      sib = next;
    }

    panes.push(pane);
    sheets.push({ name });
  });

  const show = (index: number) => {
    panes.forEach((p, i) => {
      p.classList.toggle('skc-sheet-pane-active', i === index);
    });
  };

  container.setAttribute('data-skc-sheet-nav', '1');
  return { sheets, show };
};

export default { setupSheetNav };
