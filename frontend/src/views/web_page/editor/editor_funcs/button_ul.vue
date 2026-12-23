<template>
  <el-dropdown>
    <el-button title="项目列表" type="info" plain icon="Tickets" @click="setPublicShortButtons();"></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="button, index in buttons" :icon="button.icon" :key="index" @click="() => {
          setPublicShortButtons();
          if (button.func) {
            button.func();
          }
        }">{{
          button.title
        }}</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>
<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import type { ShortButton } from "../../know/types/shortButton";
import { reactive } from "vue";
import { CellSelection } from "prosemirror-tables";
import { Fragment, type Node as PMNode } from "@tiptap/pm/model";
import { TextSelection } from "@tiptap/pm/state";
const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  setShortButtons: {
    type: Function,
    required: false
  }
});

/**
 * 转列表前的预处理：把选中范围内需要拆分的段落拆成多个独立段落。
 * 识别两种分行情况：
 *   1) hardBreak 节点（<br>）—— 来自富文本粘贴 / 编辑器内 Shift+Enter
 *   2) text 节点里的换行符（\n）—— 来自记事本纯文本粘贴 + 「保留换行」模式
 * 历史 BUG：这两种分行都在同一个段落节点里，toggleList 只会把整段包成一个 <li>。
 * 修复：先拆成多个段落，再走原生 toggle。
 * @returns true 表示发生了拆分，selection 已重设覆盖到所有新段落；false 表示未变。
 */
const splitMultilineParagraphs = (): boolean => {
  const editor = props.editor!;
  const { state } = editor;
  const { schema, doc, selection } = state;
  const paragraphType = schema.nodes.paragraph;
  if (!paragraphType) return false;

  // 光标态时，把「光标所在段落」整段纳入处理范围
  // （用户粘贴后光标停在段落中/末尾，若只用 selection.from/to，nodesBetween 只会命中光标点所在节点）
  let from = selection.from;
  let to = selection.to;
  if (selection.empty) {
    const $pos = doc.resolve(from);
    // 找到光标所在的顶层 block（通常是 paragraph）
    for (let depth = $pos.depth; depth >= 0; depth--) {
      const parent = $pos.node(depth);
      if (parent.type.name === 'paragraph') {
        from = $pos.before(depth);
        to = $pos.after(depth);
        break;
      }
    }
  }

  // 收集需要重写的段落（包含 hardBreak 或 text 里有换行符才处理）
  const targets: { pos: number; node: PMNode }[] = [];
  doc.nodesBetween(from, to, (node, pos) => {
    if (node.type.name === 'paragraph') {
      let shouldSplit = false;
      node.content.forEach(child => {
        if (child.type.name === 'hardBreak') {
          shouldSplit = true;
          return false;
        }
        if (child.isText && child.text && (child.text.includes('\n') || child.text.includes('\r'))) {
          shouldSplit = true;
          return false;
        }
      });
      if (shouldSplit) targets.push({ pos, node });
      return false; // 段落内部不再深入
    }
    return true;
  });
  if (targets.length === 0) return false;

  const tr = state.tr;
  // 追踪拆分后覆盖的整体范围（从最早段落起点，到最晚段落终点）
  let newSelFrom = Number.POSITIVE_INFINITY;
  let newSelTo = Number.NEGATIVE_INFINITY;

  // 从后往前替换，避免位置偏移
  for (let i = targets.length - 1; i >= 0; i--) {
    const { pos, node } = targets[i];

    // 先按 hardBreak 拆出分段。
    // 每段要么是纯文本串（单个 text 节点时取其 text），要么是一组节点（PMNode[]），
    // 消费端按 typeof seg === 'string' / Array.isArray(seg) 分流（见下方 forEach）。
    const segments: (PMNode[] | string)[] = [];
    let currentBuffer: PMNode[] = [];

    node.content.forEach(child => {
      if (child.type.name === 'hardBreak') {
        segments.push(currentBuffer.length === 1 && currentBuffer[0].isText ? currentBuffer[0].text! : currentBuffer);
        currentBuffer = [];
      } else if (child.isText) {
        const text = child.text || '';
        if (!text.includes('\n') && !text.includes('\r')) {
          currentBuffer.push(child);
          return;
        }
        const lines = text.split(/\r?\n|\r/);
        lines.forEach((line, idx) => {
          if (idx > 0) {
            segments.push(currentBuffer.length === 1 && currentBuffer[0].isText ? currentBuffer[0].text! : currentBuffer);
            currentBuffer = [];
          }
          if (line.length > 0) {
            currentBuffer.push(schema.text(line, child.marks));
          }
        });
      } else {
        currentBuffer.push(child);
      }
    });
    if (currentBuffer.length > 0) {
      segments.push(currentBuffer.length === 1 && currentBuffer[0].isText ? currentBuffer[0].text! : currentBuffer);
    } else if (segments.length > 0) {
      segments.push('');
    }

    const newParagraphs: PMNode[] = [];
    segments.forEach(seg => {
      if (typeof seg === 'string') {
        if (seg === '') {
          newParagraphs.push(paragraphType.create(node.attrs, Fragment.fromArray([])));
        } else {
          newParagraphs.push(paragraphType.create(node.attrs, Fragment.fromArray([schema.text(seg)])));
        }
      } else if (Array.isArray(seg)) {
        newParagraphs.push(paragraphType.create(node.attrs, Fragment.fromArray(seg)));
      }
    });

    if (newParagraphs.length >= 2) {
      // 计算替换后这批段落覆盖的范围（在当前 tr 里映射）
      const mappedStart = tr.mapping.map(pos);
      let totalNodeSize = 0;
      newParagraphs.forEach(p => { totalNodeSize += p.nodeSize; });
      tr.replaceWith(pos, pos + node.nodeSize, Fragment.fromArray(newParagraphs));
      // 记录覆盖范围（用「首段起点内部」和「末段终点内部」，好让 TextSelection 落在文本上）
      if (mappedStart + 1 < newSelFrom) newSelFrom = mappedStart + 1;
      const end = mappedStart + totalNodeSize - 1;
      if (end > newSelTo) newSelTo = end;
    }
  }

  if (!tr.docChanged) return false;

  // 关键：把 selection 扩展到所有新段落覆盖的范围，这样 toggleList 才会作用到每一段
  if (newSelFrom !== Number.POSITIVE_INFINITY && newSelTo !== Number.NEGATIVE_INFINITY) {
    const $from = tr.doc.resolve(Math.max(1, newSelFrom));
    const $to = tr.doc.resolve(Math.min(tr.doc.content.size, newSelTo));
    tr.setSelection(new TextSelection($from, $to));
  }
  editor.view.dispatch(tr);
  return true;
};

// 多选单元格时批量设置列表，否则走 Tiptap 原生 toggle
const applyList = (listType: 'bulletList' | 'orderedList') => {
  const editor = props.editor!;
  if (editor.state.selection instanceof CellSelection) {
    editor.chain().focus().toggleListInCells(listType).run();
    return;
  }
  // 先把「同段落内的分行」拆成独立段落，再切列表
  splitMultilineParagraphs();
  if (listType === 'bulletList') {
    editor.chain().focus().toggleBulletList().run();
  } else {
    editor.chain().focus().toggleOrderedList().run();
  }
};

const buttons: Array<ShortButton> = reactive([{
  title: '项目列表',
  func: () => {
    applyList('bulletList');
  }, icon: 'Tickets'
}, {
  title: '有序列表',
  func: () => {
    applyList('orderedList');
  }, icon: 'Memo'
}]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 设置快捷菜单（如果有得话）
 */
const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons)
  }
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
