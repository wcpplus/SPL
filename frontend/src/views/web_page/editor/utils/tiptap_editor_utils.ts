import { Editor } from "@tiptap/vue-3";
/**
 * 检查当前选中的元素类型（核心逻辑）
 * 1. 获取编辑器选中状态
 * 2. 解析选中位置的节点类型及详细属性
 */
const checkSelectedNodeType = (
  editor: Editor,
  handle: (name: string, attr: object) => void
) => {
  if (!editor || !editor.isEditable) return;

  const { selection } = editor.state;
  const { from, to } = selection;

  // 如果有选区（非光标）
  if (from !== to) {
    // 可以遍历选区内所有节点，这里简化为取起始位置
    const node = editor.state.doc.nodeAt(from);
    if (node) {
      handle(node.type.name, node.attrs);
    }
    return;
  }

  // 光标情况：使用 resolve 获取完整路径
  const  $pos = editor.state.doc.resolve(from);

  // 从最深的子节点向上遍历所有祖先（包括自身）
  //  $ pos.parents 是 [root, ..., parent, current]，但我们用 for 循环从深到浅更直观
  for (let depth =  $pos.depth; depth >= 0; depth--) {
    const node =  $pos.node(depth);
    const nodeName = node.type.name;

    // 优先匹配有意义的容器节点（跳过 doc, paragraph, text）
    if (
      nodeName === 'table' ||
      nodeName === 'tableCell' ||
      nodeName === 'tableHeader' ||
      nodeName === 'image' ||
      nodeName === 'math' ||
      nodeName === 'graph'
    ) {
      handle(nodeName, node.attrs);
      return;
    }

    // 如果是段落，也可以作为 fallback（比如纯文本）
    if (nodeName === 'paragraph') {
      // 继续往上找，不在此处理
      continue;
    }
  }

  // 如果都没匹配到，可能是纯文本区域
  handle('text', {});
};

/**
 * 检查当前选区/光标是否落在超链接上
 *  - 卡片式链接（linkcard 块节点）：getAttributes('linkcard').href
 *  - 行内 link 文本 mark：isActive('link')
 *  - 拖选部分覆盖到链接：扫描选区范围内的 text 节点 mark
 *
 * 命中时回调 onLink=true 并附带 attrs（attrs 里带 kind: 'link' | 'linkcard'），
 * 未命中回调 onLink=false。
 */
const isSelectionOnLink = (
  editor: Editor,
  handle: (onLink: boolean, attrs: Record<string, unknown>) => void
) => {
  if (!editor || !editor.isEditable) {
    handle(false, {});
    return;
  }

  // 1) 卡片式链接（块节点 linkcard）—— 优先判断，块节点上的右键应优先于光标 mark
  const linkcard = editor.getAttributes('linkcard');
  if (linkcard && linkcard.href) {
    handle(true, { kind: 'linkcard', ...linkcard });
    return;
  }

  // 2) 光标（或无范围选区）位于 link mark 内
  if (editor.isActive('link')) {
    handle(true, { kind: 'link', ...editor.getAttributes('link') });
    return;
  }

  // 3) 范围选区内是否包含 link mark（拖选部分覆盖到链接）
  const { from, to } = editor.state.selection;
  if (from !== to) {
    let foundAttrs: Record<string, unknown> | null = null;
    editor.state.doc.nodesBetween(from, to, (node) => {
      if (foundAttrs) return false;
      if (node.isText) {
        const linkMark = node.marks.find((m) => m.type.name === 'link');
        if (linkMark) {
          foundAttrs = { kind: 'link', ...linkMark.attrs };
          return false;
        }
      }
    });
    if (foundAttrs) {
      handle(true, foundAttrs);
      return;
    }
  }

  handle(false, {});
};

// 导出函数供外部使用
export default { checkSelectedNodeType, isSelectionOnLink };
