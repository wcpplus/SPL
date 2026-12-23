// 导入 NoteInfo 类型定义，用于类型检查和提示
import type { NoteInfo } from "../types/NoteInfo";
import farmEmojiUtils from "@/hook/farmEmojiUtils";

//高亮片段的 class（与历史样式一致）
const NOTE_CLASS = "skc_social_note";
//高亮片段挂载书签 id 的属性（一条书签跨多个文本节点会产生多个 span，不能用 HTML id）
const NOTE_ID_ATTR = "data-note-id";
//选区前后取多少字符作为消歧上下文
const CONTEXT_LEN = 32;

/**
 * 获取当前选中的 HTML 内容（用于"加到记事本/搜索/AI"，保持原有行为）
 * @returns 选中内容的 HTML 字符串，如果没有选中则返回 null
 */
function getHtml() {
  const selection = window.getSelection();
  if (selection && selection.rangeCount > 0) {
    const range = selection.getRangeAt(0);
    const tempDiv = document.createElement("div");
    tempDiv.appendChild(range.cloneContents());
    return tempDiv.innerHTML;
  }
  return null;
}

/**
 * 文本节点在 flat 纯文本流中的区间
 */
interface TextSegment {
  node: Text;
  start: number; //该文本节点首字符在 flat 中的偏移
  end: number; //该文本节点末字符之后的偏移（start + textContent.length）
}

/**
 * 正文容器的纯文本流及其到文本节点的映射。
 * 关键约定：flat 按文档顺序直接拼接所有文本节点的 textContent，
 * 不在块级元素之间插入任何分隔符（换行/空格）。建书签与回显都使用同一套
 * 映射，因此即使跨段落文字粘连，存取仍一致，可唯一定位。
 */
interface TextOffsetMap {
  flat: string;
  segments: TextSegment[];
}

/**
 * 判断文本节点是否位于已高亮的书签 span 内。
 * 已高亮的文本不参与 flat，避免重复包裹/嵌套高亮。
 */
function isInsideNoteSpan(node: Node | null): boolean {
  let p: Node | null = node?.parentNode ?? null;
  while (p) {
    if (
      p.nodeType === Node.ELEMENT_NODE &&
      (p as HTMLElement).classList?.contains(NOTE_CLASS)
    ) {
      return true;
    }
    p = p.parentNode;
  }
  return false;
}

/**
 * 禁止划词的非文本/组件元素：附件、绘图（Vue 动态挂载点）、链接卡片、图片。
 * 命中其子树的文本节点不参与定位与包裹；建书签时选区与这些元素相交则禁止建书签。
 */
const BLOCKED_SELECTOR = ".skc-file, .skc-graph, .skc-link-card, img";

/**
 * 判断节点是否位于 <pre> 等空白有意义的容器内。
 * 代码块（tiptap codeBlock / hljs）渲染为 <pre class="hljs"><code>，其中的换行/缩进必须保留。
 */
function isInsidePre(node: Node | null): boolean {
  let p: Node | null = node?.parentNode ?? null;
  while (p && p.nodeType === Node.ELEMENT_NODE) {
    if ((p as HTMLElement).tagName === "PRE") {
      return true;
    }
    p = p.parentNode;
  }
  return false;
}

/**
 * 判断节点是否位于禁选组件（附件/绘图/链接卡片/图片）内部。
 */
function isInsideBlockedComponent(node: Node | null): boolean {
  const el =
    node?.nodeType === Node.ELEMENT_NODE
      ? (node as HTMLElement)
      : (node?.parentElement ?? null);
  return !!el?.closest?.(BLOCKED_SELECTOR);
}

/**
 * 是否为应跳过的"结构性空白"文本节点：纯空白、不在 <pre> 内、且包含换行符。
 *
 * 表格（tr/td 之间）、列表（ul/li/p 之间）在 HTML 源码里的缩进/换行空白都含 \n，
 * 这些空白在渲染时被折叠、不可见；若被包成 inline span 会成为 <tr>/<ul> 等元素的
 * 非法子节点，撑坏表格/列表结构。
 *
 * 注意不能跳过所有纯空白：行内元素间的单个分词空格（如 `<b>a</b> <i>b</i>`，
 * 不含换行）是有意义的，必须保留。用"是否含换行"区分二者，简单且可预测。
 */
function isSkippableWhitespace(node: Node): boolean {
  if (node.nodeType !== Node.TEXT_NODE) return false;
  const text = node.textContent ?? "";
  if (text.trim() !== "") return false; //含非空白内容，保留
  if (isInsidePre(node)) return false; //pre 内空白有意义，保留
  return /[\r\n]/.test(text); //含换行的结构性缩进空白，跳过
}

/**
 * 文本节点是否参与书签定位/包裹：未被高亮、不在禁选组件内、不是结构性空白。
 * 建锚点、算偏移、回显包裹三处必须使用同一过滤口径，否则偏移会错位。
 */
function isRelevantText(node: Node): boolean {
  if (isInsideNoteSpan(node)) return false;
  if (isInsideBlockedComponent(node)) return false;
  if (isSkippableWhitespace(node)) return false;
  return true;
}

/**
 * 创建正文容器的文本遍历器，统一过滤口径。
 */
function createTextWalker(root: Node): TreeWalker {
  return document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
    acceptNode: (n) =>
      isRelevantText(n) ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT,
  });
}

/**
 * 遍历正文容器，构建纯文本偏移映射。
 * @param root 正文容器
 */
function buildTextOffsetMap(root: Node): TextOffsetMap {
  const segments: TextSegment[] = [];
  let flat = "";
  const walker = createTextWalker(root);
  let n: Node | null;
  while ((n = walker.nextNode())) {
    const text = n.textContent ?? "";
    segments.push({
      node: n as Text,
      start: flat.length,
      end: flat.length + text.length,
    });
    flat += text;
  }
  return { flat, segments };
}

/**
 * 根据全局偏移找到所在的文本节点及节点内偏移。
 * 偏移恰好落在两段交界处时，归入后一段（偏移 0）；落在 flat 末尾时归入最后一段末尾。
 */
function locateOffset(
  map: TextOffsetMap,
  globalOffset: number
): { node: Text; offset: number } {
  const segs = map.segments;
  if (segs.length === 0) {
    throw new Error("正文不含可定位的文本节点");
  }
  let lo = 0;
  let hi = segs.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    const seg = segs[mid];
    if (globalOffset < seg.start) {
      hi = mid - 1;
    } else if (globalOffset > seg.end) {
      lo = mid + 1;
    } else {
      //命中 [seg.start, seg.end]
      if (globalOffset === seg.end && mid < segs.length - 1) {
        //交界处归到下一段起点，更贴近"从这个字符开始"
        return { node: segs[mid + 1].node, offset: 0 };
      }
      return { node: seg.node, offset: globalOffset - seg.start };
    }
  }
  //兜底：最后一段末尾
  const last = segs[segs.length - 1];
  return { node: last.node, offset: last.node.textContent?.length ?? 0 };
}

/**
 * 判断文本节点 n 是否在"container.childNodes[childIndex] 之前"。
 * 用于元素边界（选区起止位于元素节点而非文本节点）时计算全局偏移。
 */
function isBeforeChild(
  n: Node,
  container: Node,
  childIndex: number
): boolean {
  if (childIndex >= container.childNodes.length) {
    //边界在 container 末尾：n 在 container 内部、或 n 位于 container 之前，都算"在此之前"
    if (container === n) return false;
    if (container.contains(n)) return true;
    //n 在 container 之前：container 出现在 n 之后
    return !!(
      n.compareDocumentPosition(container) & Node.DOCUMENT_POSITION_FOLLOWING
    );
  }
  const child = container.childNodes[childIndex];
  if (!child) return true;
  if (child === n) return false;
  //FOLLOWING 表示 child 在 n 之后 -> n 在边界之前
  return !!(n.compareDocumentPosition(child) & Node.DOCUMENT_POSITION_FOLLOWING);
}

/**
 * 把一个 DOM 边界（container, offset）换算为正文 flat 中的全局字符偏移。
 * - container 为文本节点：段内偏移
 * - container 为元素节点：其 childNodes[offset] 之前的位置
 * 返回 -1 表示无法定位（如边界落在已高亮的 span 内）。
 */
function boundaryToGlobal(
  root: Node,
  map: TextOffsetMap,
  container: Node,
  offset: number
): number {
  if (container.nodeType === Node.TEXT_NODE) {
    const seg = map.segments.find((s) => s.node === container);
    if (!seg) return -1;
    return seg.start + offset;
  }
  //元素边界：累加所有位于该边界之前的文本节点长度（与 flat 使用同一过滤口径）
  let total = 0;
  const walker = createTextWalker(root);
  let n: Node | null;
  while ((n = walker.nextNode())) {
    if (isBeforeChild(n, container, offset)) {
      total += n.textContent?.length ?? 0;
    } else {
      break; //TreeWalker 按文档顺序，首个不满足的节点之后均不满足
    }
  }
  return total;
}

/**
 * 鼠标划词：从当前选区提取 TextQuoteSelector（exact/prefix/suffix）。
 * @param event 鼠标事件（currentTarget 为正文容器）
 */
function getNoteInfo(event: MouseEvent): NoteInfo {
  const info: NoteInfo = {
    able: false,
    text: "",
    prefix: "",
    suffix: "",
  };
  const selection = window.getSelection();
  if (!selection || selection.isCollapsed) {
    return info;
  }
  const root = event.currentTarget as HTMLElement | null;
  if (!root) return info;
  const range = selection.getRangeAt(0);
  if (!root.contains(range.commonAncestorContainer)) {
    return info;
  }
  //稳定优先：选区碰到附件/绘图/链接卡片/图片等非文本组件时，禁止建书签，
  //避免包裹这些组件的内部 DOM 或在跨组件划词时破坏其结构。
  const blocked = root.querySelectorAll(BLOCKED_SELECTOR);
  for (const el of Array.from(blocked)) {
    if (range.intersectsNode(el)) {
      return info;
    }
  }
  const map = buildTextOffsetMap(root);
  const gs = boundaryToGlobal(
    root,
    map,
    range.startContainer,
    range.startOffset
  );
  const ge = boundaryToGlobal(root, map, range.endContainer, range.endOffset);
  if (gs < 0 || ge < 0 || ge <= gs) {
    return info;
  }
  const exact = map.flat.slice(gs, ge);
  info.text = exact;
  info.prefix = map.flat.slice(Math.max(0, gs - CONTEXT_LEN), gs);
  info.suffix = map.flat.slice(ge, ge + CONTEXT_LEN);
  info.able = exact.trim().length > 0;
  return info;
}

/**
 * 在 flat 中找出 needle 出现的全部位置
 */
function indexOfAll(hay: string, needle: string): number[] {
  const positions: number[] = [];
  if (!needle) return positions;
  let i = 0;
  while ((i = hay.indexOf(needle, i)) >= 0) {
    positions.push(i);
    i += needle.length;
  }
  return positions;
}

/**
 * 根据 TextQuoteSelector 在正文中定位并构造 Range。
 * 策略：
 * 1. 优先用 prefix+exact+suffix 强匹配；
 * 2. 失败则仅用 exact，用 prefix/suffix 在多处命中处消歧，取首个匹配；
 * 3. 均失败返回 null（原文已变化，不删除书签，仅本次不回显）。
 * 注意：库存文本经过 emoji 转义，回显匹配前先反转义到真实字符空间，
 * 偏移始终基于真实文本流，避免转义后长度变化导致错位。
 */
function findQuoteRange(root: Node, note: NoteInfo): Range | null {
  const map = buildTextOffsetMap(root);
  const exact = farmEmojiUtils.unescapeEmoji(note.text ?? "");
  const pre = farmEmojiUtils.unescapeEmoji(note.prefix ?? "");
  const suf = farmEmojiUtils.unescapeEmoji(note.suffix ?? "");
  if (!exact) return null;

  let start = -1;
  if (pre || suf) {
    const idx = map.flat.indexOf(pre + exact + suf);
    if (idx >= 0) start = idx + pre.length;
  }
  if (start < 0) {
    const positions = indexOfAll(map.flat, exact);
    if (positions.length === 0) return null;
    const matched = positions.find((i) => {
      const prefixOk =
        !pre || map.flat.slice(i - pre.length, i) === pre;
      const suffixOk =
        !suf ||
        map.flat.slice(i + exact.length, i + exact.length + suf.length) ===
          suf;
      return prefixOk && suffixOk;
    });
    start = matched ?? positions[0];
  }

  const end = start + exact.length;
  const s = locateOffset(map, start);
  const e = locateOffset(map, end);
  const range = document.createRange();
  range.setStart(s.node, s.offset);
  range.setEnd(e.node, e.offset);
  return range;
}

/**
 * 把单个文本节点的 [s,e) 区间替换为高亮 span。
 */
function splitAndWrap(
  node: Text,
  s: number,
  e: number,
  note: NoteInfo
): void {
  const text = node.textContent ?? "";
  const before = text.slice(0, s);
  const mid = text.slice(s, e);
  const after = text.slice(e);
  if (!mid) return;

  const span = document.createElement("span");
  //书签下划线：2px 红色虚线下移 4px，既醒目又与文字保持距离
  span.style.textDecorationLine = "underline";
  span.style.textDecorationStyle = "dashed";
  span.style.textDecorationColor = "#d93026";
  span.style.textDecorationThickness = "2px";
  span.style.textUnderlineOffset = "4px";
  if (note.color) {
    span.style.backgroundColor = note.color;
    span.style.color = "#555555";
  } else {
    span.style.color = "inherit";
  }
  span.className = NOTE_CLASS;
  span.setAttribute(NOTE_ID_ATTR, note.id ?? "");
  span.dataset.note = mid;
  span.textContent = mid;
  if (note.clickFunc) {
    span.style.cursor = "pointer";
    span.onclick = () => note.clickFunc!(span);
  }

  const parent = node.parentNode;
  if (!parent) return;
  if (before) parent.insertBefore(document.createTextNode(before), node);
  parent.insertBefore(span, node);
  if (after) parent.insertBefore(document.createTextNode(after), node);
  parent.removeChild(node);
}

/**
 * 跨多个文本节点分段包裹 Range 涉及的文本（不能用 surroundContents，跨节点会抛异常）。
 */
function wrapRange(range: Range, note: NoteInfo): void {
  const root = note.document as Node;
  const startContainer = range.startContainer;
  const endContainer = range.endContainer;
  //先用统一口径过滤掉已高亮/结构性空白文本节点，再按是否与选区相交筛选
  const walker = createTextWalker(root);
  const targets: Text[] = [];
  let n: Node | null;
  while ((n = walker.nextNode())) {
    if (range.intersectsNode(n)) {
      targets.push(n as Text);
    }
  }

  const parents = new Set<Node>();
  for (const node of targets) {
    const len = node.textContent?.length ?? 0;
    //边界落在元素节点时，没有文本节点等于 start/endContainer，首尾节点分别取整段
    const s = node === startContainer ? range.startOffset : 0;
    const e = node === endContainer ? range.endOffset : len;
    if (s < e) {
      splitAndWrap(node, s, e, note);
      if (node.parentNode) parents.add(node.parentNode);
    }
  }
  //合并包裹产生的相邻文本节点，保持 DOM 整洁
  parents.forEach((p) => p.normalize());
}

/**
 * 回显：把一条书签高亮到正文。
 * @returns 是否成功定位并渲染（匹配失败时返回 false，调用方不应据此删除书签）
 */
function markNotes(info: NoteInfo): boolean {
  const root = info.document as Node | null;
  if (!root) return false;
  const range = findQuoteRange(root, info);
  if (!range) {
    console.warn("书签原文在正文中找不到，本次不回显:", info.text);
    return false;
  }
  try {
    wrapRange(range, info);
    return true;
  } catch (err) {
    console.error("书签高亮渲染失败:", err);
    return false;
  }
}

/**
 * 移除指定书签 id 的所有高亮片段。
 * 一条书签可能对应多个 span（跨节点分段包裹），用 data-note-id 定位。
 */
function removeNote(spanId: string): void {
  if (!spanId) return;
  const spans = document.querySelectorAll<HTMLSpanElement>(
    `span.${NOTE_CLASS}[${NOTE_ID_ATTR}="${spanId}"]`
  );
  spans.forEach((span) => {
    const parent = span.parentNode;
    if (!parent) return;
    parent.replaceChild(
      document.createTextNode(span.textContent ?? ""),
      span
    );
    parent.normalize();
  });
}

// 导出函数供外部使用
export default { getNoteInfo, markNotes, removeNote, getHtml };
