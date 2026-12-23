<template>
  <!--编辑器左侧快捷菜单， 按钮直接用 fixed 定位，不依赖父容器 -->
  <el-popover v-if="showButton" style="padding: 0px;" class="box-item" placement="bottom" width="100">
    <div class="skc-short-menu" v-for="button, index in buttons" :key="index">

      <hr style="margin: 4px;border-style: dashed;" v-if="!button.title && buttons.length > (baseButtons.length + 1)" />

      <el-button size="small" v-if="button.title" type="info" @click="() => {
        if (button.func) {
          button.func();
        }
      }" style="width: 100%;" round :icon="button.icon"> {{
        button.title
      }}</el-button>
    </div>
    <template #reference>
      <div class="side-control-button" :style="buttonStyle">
        <el-icon style="font-size: 12px;">
          <MoreFilled />
        </el-icon>
      </div>
    </template>
  </el-popover>
  <!-- 右键上下文菜单 -->
  <teleport to="body">
    <div v-if="showContextMenu" class="custom-short-menu"  :style="{
      position: 'fixed',
      left: contextMenuX + 'px',
      top: contextMenuY + 'px',
      zIndex: 3000,
      background: '#ffffff',
      border: '1px solid var(--el-border-color-light)',
      borderRadius: '4px',        /* 从 6px → 4px */
      boxShadow: '0 2px 8px rgba(0,0,0,0.12)', /* 更轻的阴影 */
      padding: '2px 0',           /* 从 4px → 2px */
      minWidth: '100px',          /* 从 120px → 100px */
      fontSize: '13px',           /* 从 14px → 13px */
      pointerEvents: 'auto'
    }" @mousedown.stop @click.stop="closeContextMenu" @mouseenter="cancelHide" @mouseleave="startHideTimer">
      <div v-for="(button, index) in buttons" :key="index" :class="button.title?'context-menu-item':''"
        style="display: flex; align-items: center; padding: 6px 12px; cursor: pointer;" @click.stop="() => {
          closeContextMenu();
          button.func?.();
        }">
        <el-icon v-if="button.icon" style="margin-right: 8px; font-size: 14px;">
          <component :is="button.icon" />
        </el-icon>
        <span>{{ button.title || '' }}</span>
      </div>

      <!-- 分割线处理（你原有逻辑） -->
      <!-- 注意：你的 buttons 中可能包含 { title: undefined } 表示分隔符 -->
      <!-- 如果需要支持分隔线，可改用更结构化的渲染 -->
    </div>
  </teleport>
</template>
<script setup lang="ts">
import { onMounted, onUnmounted, computed, ref, reactive } from 'vue';
import { Editor } from '@tiptap/vue-3';
import type { ShortButton } from '../../know/types/shortButton';
import { NodeSelection } from '@tiptap/pm/state';
import type { ResolvedPos } from '@tiptap/pm/model';
const baseButtons: Array<ShortButton> = reactive([{
  title: '删除样式',
  func: () => {
    clearParagraphStyles()
  }, icon: 'Refresh'
}, {
  title: '插入空段落',
  func: () => {
    insertEmptyParagraph()
  }, icon: 'Upload'
}, {
  title: '添加空段落',
  func: () => {
    addEmptyParagraph()
  }, icon: 'Download'
}]);
const buttons: Array<ShortButton> = reactive([]);


const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  },
  setShortButtons: {
    type: Function,
    required: false,
  },
});

// 控制按钮显示与位置
const showButton = ref(false);
const buttonTop = ref(0);
const currentNodeState = reactive({
  clickDom: Object as unknown as HTMLElement,
  overDom: Object as unknown as HTMLElement,
});
//-----------------------------------------------------------------------------------------------------
// 定义一个方法(name: string, attr: object)
const setShortMune = (menus: Array<ShortButton>) => {
  // 合并：基础按钮 + 分隔符 + 自定义菜单
  const combined = [...baseButtons, {}, ...menus];

  // 用于记录已存在的 title（避免重复）
  const seenTitles = new Set<string>();

  // 过滤：只保留首次出现的有 title 的项，分隔符（无 title）全部保留
  const uniqueButtons: ShortButton[] = [];
  for (const btn of combined) {
    if (btn.title == null) {
      // 是分隔符（或无效项），直接保留
      uniqueButtons.push(btn);
    } else {
      if (!seenTitles.has(btn.title)) {
        seenTitles.add(btn.title);
        uniqueButtons.push(btn);
      }
      // 如果 title 已存在，跳过（去重）
    }
  }

  // 更新响应式数组
  buttons.length = 0;
  buttons.push(...uniqueButtons);
};

function clearParagraphStyles() {
  props.editor!.chain().focus()
    .clearNodes()  // 清除所有节点样式
    .unsetAllMarks()  // 移除所有文本标记
    .run();
}
function insertEmptyParagraph() {
  const editorInstance = props.editor!;
  if (!editorInstance) return;
  const { state, view } = editorInstance;
  const { selection, schema } = state;
  const { $from } = selection;
  let insertPos: number | null = null;
  if (isInsideTable($from)) {
    const tableEndPos = findTableStartPos($from);
    if (tableEndPos !== null) {
      insertPos = tableEndPos;
    }
  } else {
    if (selection instanceof NodeSelection) {
      insertPos = selection.from; // 在节点开始前插入
    }
    else {
      insertPos = $from.start() - 1; // -1 是为了跳过节点开始标记（如 <p> 前）
    }
  }
  // 创建空段落
  const paragraph = schema.nodes.paragraph.createAndFill();
  if (!paragraph || insertPos === null) return;

  // 插入段落
  const tr = state.tr.insert(insertPos, paragraph);
  view.dispatch(tr);
}

function addEmptyParagraph() {
  const editorInstance = props.editor!;
  if (!editorInstance) return;
  const { state, view } = editorInstance;
  const { selection, schema } = state;
  const { $from } = selection;
  let insertPos = null;
  if (isInsideTable($from)) {
    const tableEndPos = findTableEndPos($from);
    if (tableEndPos !== null) {
      insertPos = tableEndPos;
    }
  } else {
    // ✅ 正确判断是否为 NodeSelection（支持 image、table、graph 等）
    if (selection instanceof NodeSelection) {
      insertPos = selection.to;
    }
    // 普通文本选中或光标
    else {
      insertPos = $from.end() + 1;
    }
  }
  const paragraph = schema.nodes.paragraph.createAndFill();
  if (!paragraph || insertPos === null) return;
  const tr = state.tr.insert(insertPos, paragraph);
  view.dispatch(tr);
}
// 辅助函数：找到当前表格的起始位置
function findTableStartPos($pos: ResolvedPos): number | null {
  for (let i = $pos.depth; i > 0; i--) {
    const node = $pos.node(i);
    if (node.type.name === 'table') {
      return $pos.start(i);
    }
  }
  return null;
}
// 辅助函数：找到当前表格的结束位置
function findTableEndPos($pos: ResolvedPos): number | null {
  for (let i = $pos.depth; i > 0; i--) {
    const node = $pos.node(i);
    if (node.type.name === 'table') {
      return $pos.end(i) + 1; // +1 是因为要插入到节点结束标记之后
    }
  }
  return null;
}

// 辅助函数：判断是否在表格内
function isInsideTable($pos: ResolvedPos): boolean {
  for (let i = $pos.depth; i > 0; i--) {
    if ($pos.node(i).type.name === 'table') {
      return true;
    }
  }
  return false;
}
//----------------------------------------------------------------------------------------------------

// 动态计算按钮的 left 值：基于编辑器在页面中的真实位置
const editorLeft = computed(() => {
  const editorDom = props.editor?.view.dom as HTMLElement;
  if (!editorDom) return 0;
  return editorDom.getBoundingClientRect().left;
});

// 按钮样式：使用 fixed 定位
const buttonStyle = computed(() => {
  return {
    position: 'fixed' as const,
    left: `${editorLeft.value - 32}px`, // 在编辑器左边 40px
    top: `${buttonTop.value}px`, // fixed 需加上滚动偏移
    width: '30px',
    height: '30px',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    fontSize: '18px',
    color: '#999',
    cursor: 'pointer',
    borderRadius: '4px',
    userSelect: 'none' as const,
    zIndex: '1000',
  };
});
const initButtonState = () => {
  if (currentNodeState.clickDom == currentNodeState.overDom) {
    showButton.value = true;
  } else {
    showButton.value = false;
  }
}



// 新增：控制右键上下文菜单显隐和位置
const showContextMenu = ref(false);
const contextMenuX = ref(0);
const contextMenuY = ref(0);
let hideTimer: number | null = null;
const startHideTimer = () => {
  // 如果已有定时器，先清除
  if (hideTimer) clearTimeout(hideTimer);
  // 设置 200ms 后关闭（可调整）
  hideTimer = window.setTimeout(() => {
    closeContextMenu();
    hideTimer = null;
  }, 200);
};
const cancelHide = () => {
  if (hideTimer) {
    clearTimeout(hideTimer);
    hideTimer = null;
  }
};
const showAt = (x: number, y: number) => {
  showButton.value = false;

  // 获取视口尺寸
  const viewportWidth = window.innerWidth;
  const viewportHeight = window.innerHeight;

  // 估算菜单尺寸（可根据实际内容动态计算，这里用保守估计）
  const menuWidth = 160;   // 宽度：略大于 minWidth
  const menuHeight = Math.max(40, buttons.length * 36 + 8); // 高度：至少显示一个按钮

  // 1. 水平方向：防止超出右侧
  let finalX = x;
  if (x + menuWidth > viewportWidth) {
    finalX = viewportWidth - menuWidth - 5; // 距右边留 5px
  }
  // 防止超出左侧（虽然不太可能，但保险）
  finalX = Math.max(0, finalX);

  // 2. 垂直方向：防止超出底部
  let finalY = y;
  if (y + menuHeight > viewportHeight) {
    // 如果上方空间足够，尝试向上弹出
    if (y > menuHeight) {
      finalY = y - menuHeight; // 菜单显示在鼠标上方
    } else {
      // 否则还是贴底，但不超出
      finalY = viewportHeight - menuHeight - 5;
    }
  }
  // 防止超出顶部
  finalY = Math.max(0, finalY);

  contextMenuX.value = finalX;
  contextMenuY.value = finalY;
  showContextMenu.value = true;

  props.editor?.chain().focus().run();
};
const closeContextMenu = () => {
  showContextMenu.value = false;
};
//------------------------------------------------------------------------------

// 暴露方法给父组件
defineExpose({
  setShortMune,
  showAt,
  closeContextMenu,
});


let onMouseMoveHandler: ((event: MouseEvent) => void) | null = null;
let onMouseClickHandler: ((event: MouseEvent) => void) | null = null;

onMounted(() => {
  const editorDom = props.editor.view.dom as HTMLElement;
  onMouseMoveHandler = (event: MouseEvent) => {
    let currentNode: HTMLElement | null = event.target as HTMLElement;

    while (currentNode && !currentNode.matches('.tiptap.ProseMirror > *')) {
      currentNode = currentNode.parentElement;
    }
    if (currentNode) {
      const editorRect = editorDom.getBoundingClientRect();
      const nodeRect = currentNode.getBoundingClientRect();
      const computedStyle = window.getComputedStyle(currentNode);
      const paddingTop = parseFloat(computedStyle.paddingTop);
      const topInViewport = nodeRect.top - editorRect.top + editorRect.top + paddingTop;
      buttonTop.value = topInViewport;
      buttonTop.value = nodeRect.top + paddingTop;
      currentNodeState.overDom = currentNode;
      initButtonState();
    }
  }
  onMouseClickHandler = (event: MouseEvent) => {
    let currentNode: HTMLElement | null = event.target as HTMLElement;
    while (currentNode && !currentNode.matches('.tiptap.ProseMirror > *')) {
      currentNode = currentNode.parentElement;
    }
    if (currentNode) {
      currentNodeState.clickDom = currentNode
      initButtonState();
    }
  }
  editorDom.addEventListener('click', onMouseClickHandler);
  editorDom.addEventListener('mousemove', onMouseMoveHandler);

  setShortMune([]);
});

onUnmounted(() => {
  const editorDom = props.editor.view.dom as HTMLElement;
  if (onMouseMoveHandler) {
    editorDom.removeEventListener('mousemove', onMouseMoveHandler);
  }
  if (onMouseClickHandler) {
    editorDom.removeEventListener('click', onMouseClickHandler);
  }
});
</script>

<style scoped>
/* 样式由 :style 动态控制，这里可以留空或用于调试 */
.skc-short-menu {
  padding: 2px 4px;
}

.side-control-button {
  opacity: 0.5;
  color: #000000;
  font-weight: 700;
}

.side-control-button:hover {
  opacity: 1;
  background-color: #eeeeee;
}

.context-menu-item {
  display: flex;
  align-items: center;
  padding: 4px 10px; /* 与 inline style 一致 */
  cursor: pointer;
  color: var(--el-text-color-primary);
  border-radius: 3px; /* 更小圆角 */
  margin: 0 2px;      /* 减小左右 margin */
  transition: background-color 0.1s ease; /* 动画更快 */
}

.context-menu-item:hover {
  background-color: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}
</style>
