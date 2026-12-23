// src/extensions/MathExtension.ts
import { Node, mergeAttributes, type CommandProps } from "@tiptap/core";
import { NodeSelection } from "@tiptap/pm/state";
import katex from "katex";
import "katex/dist/katex.min.css";

const renderKatexToString = (latex: string): string => {
  try {
    return katex.renderToString(latex, {
      throwOnError: false,
      displayMode: false,
      trust: true,
    });
  } catch {
    return '<span style="color:red;">❌</span>';
  }
};

export const MathExtension = Node.create({
  name: "math",
  group: "inline",
  inline: true,
  selectable: true,
  atom: true,
  // 不再用子文本存 LaTeX，统一存到 attrs.latex
  content: "",

  // ✅ 声明 latex 属性
  addAttributes() {
    return {
      latex: {
        default: "",
        parseHTML: (element) => element.getAttribute("data-latex") || "",
        renderHTML: (attributes) => ({
          "data-latex": attributes.latex,
        }),
      },
    };
  },

  renderHTML({ HTMLAttributes, node }) {
    return [
      "span",
      mergeAttributes(HTMLAttributes, {
        class: "math-node",
        "data-latex": node.attrs.latex,
        contenteditable: "false",
      }),
      "", // 序列化时内容为空：阅读端靠 data-latex 重新渲染（见 farmViewUtils.bindMath）
    ];
  },

  parseHTML() {
    return [
      {
        tag: "span.math-node",
        getAttrs: (dom) => ({
          latex: (dom as HTMLElement).getAttribute("data-latex") || "",
        }),
      },
    ];
  },

  // ✅ 使用 NodeView 把 KaTeX 渲染进节点本身，替代旧的 Widget Decoration。
  // 旧方案用 Decoration.widget 在节点前面外挂渲染，可见的公式与真正可选中的节点
  // 不是同一个 DOM，导致"看到的公式点不中、节点零宽难选中"。NodeView 让两者合一，
  // 并在 mousedown 时主动设置 NodeSelection，实现单击即整体选中、双击触发编辑。
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  addNodeView(): (props: any) => any {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    return (initialProps: any) => {
      // 用独立变量持有当前节点快照，便于 update 时刷新（避免重新赋值入参）
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
      let currentNode: any = initialProps.node;
      const editor = initialProps.editor;
      const getPos = initialProps.getPos;

      const dom = document.createElement("span");
      dom.className = "math-node";
      dom.setAttribute("contenteditable", "false");
      dom.setAttribute("data-latex", currentNode.attrs.latex);
      dom.setAttribute("draggable", "false");

      const render = () => {
        dom.innerHTML = renderKatexToString(currentNode.attrs.latex);
      };
      render();

      // 单击：阻止默认（避免把光标塞进 atom 内部）并整体选中该公式节点
      const onMouseDown = (event: MouseEvent) => {
        event.preventDefault();
        const pos = typeof getPos === "function" ? getPos() : null;
        if (pos == null) return;
        const tr = editor.state.tr.setSelection(
          NodeSelection.create(editor.state.doc, pos)
        );
        editor.view.dispatch(tr);
        editor.view.focus();
      };

      // 双击：派发自定义事件，由 button_math 监听并打开"编辑公式"弹窗
      const onDblClick = (event: MouseEvent) => {
        event.preventDefault();
        dom.dispatchEvent(
          new CustomEvent("farm-math-edit", {
            bubbles: true,
            detail: { latex: currentNode.attrs.latex },
          })
        );
      };

      dom.addEventListener("mousedown", onMouseDown);
      dom.addEventListener("dblclick", onDblClick);

      return {
        dom,
        // 内部 DOM 由 KaTeX 生成，禁止 ProseMirror 接管其变更
        ignoreMutation: () => true,
        selectNode() {
          dom.classList.add("ProseMirror-selectednode");
        },
        deselectNode() {
          dom.classList.remove("ProseMirror-selectednode");
        },
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        update(updatedNode: any) {
          if (updatedNode.type !== currentNode.type) return false;
          if (updatedNode.attrs.latex !== currentNode.attrs.latex) {
            currentNode = updatedNode;
            dom.setAttribute("data-latex", currentNode.attrs.latex);
            render();
          }
          return true;
        },
        destroy() {
          dom.removeEventListener("mousedown", onMouseDown);
          dom.removeEventListener("dblclick", onDblClick);
        },
      };
    };
  },

  addCommands() {
    return {
      insertMath:
        (formula: string) =>
        ({ commands }: CommandProps) => {
          if (typeof formula !== "string") return false;
          return commands.insertContent({
            type: this.name,
            attrs: { latex: formula },
          });
        },
      // ✅ 更新当前选中公式节点的 LaTeX（原地编辑，不新增节点）
      updateMath:
        (formula: string) =>
        ({ state, dispatch }: CommandProps) => {
          if (typeof formula !== "string") return false;
          const { selection } = state;
          if (
            !(selection instanceof NodeSelection) ||
            selection.node.type.name !== this.name
          ) {
            return false;
          }
          if (dispatch) {
            dispatch(
              state.tr.setNodeMarkup(selection.from, null, {
                ...selection.node.attrs,
                latex: formula,
              })
            );
          }
          return true;
        },
    } as never;
  },
});
