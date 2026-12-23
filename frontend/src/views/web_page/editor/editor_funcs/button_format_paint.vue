<template>
  <el-dropdown trigger="hover" placement="bottom-start" @command="onMenuCommand">
    <el-button
      :title="buttonTitle"
      :class="{ 'is-active': isPainting, 'is-continuous': isContinuous }"
      type="info"
      plain
      @click="onButtonClick"
    >
      <el-icon><Brush /></el-icon>
      <!-- 有历史记录时右下角显示小圆点提示 -->
      <span v-if="historyFormats.length > 0" class="history-dot"></span>
    </el-button>

    <template #dropdown>
      <el-dropdown-menu>
        <!-- 操作区 -->
        <el-dropdown-item command="single">
          <el-icon><Brush /></el-icon> 单次格式刷
        </el-dropdown-item>
        <el-dropdown-item command="continuous">
          <el-icon><Brush /></el-icon> 连续格式刷
        </el-dropdown-item>

        <!-- 历史记录区 -->
        <template v-if="historyFormats.length > 0">
          <el-dropdown-item divided disabled class="format-history-header">
            最近使用的格式
          </el-dropdown-item>
          <el-dropdown-item
            v-for="(fmt, index) in historyFormats"
            :key="index"
            :command="{ type: 'history', format: fmt }"
            class="format-history-item"
          >
            <span class="format-preview" :style="getPreviewStyle(fmt)">Aa</span>
            <span class="format-desc">{{ getFormatDesc(fmt) }}</span>
          </el-dropdown-item>
          <el-dropdown-item divided command="clear" class="format-history-clear">
            清除历史
          </el-dropdown-item>
        </template>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import { computed, ref, watch, onMounted, onBeforeUnmount } from "vue";

// ======================== 类型定义 ========================

interface PickedFormat {
  bold: boolean;
  italic: boolean;
  strike: boolean;
  color: string;
  fontSize: string;
  headingLevel: number | null;
}

interface SelectionRange {
  from: number;
  to: number;
}

type MenuCommand =
  | 'single'
  | 'continuous'
  | 'clear'
  | { type: 'history'; format: PickedFormat };

// ======================== 常量 ========================

const STORAGE_KEY = 'tiptap-format-history';
const MAX_HISTORY = 5;

// ======================== Props ========================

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

// ======================== 状态 ========================

const isPainting = ref(false);
const isContinuous = ref(false);
const pickedFormat = ref<PickedFormat | null>(null);

/** 历史格式记录（最多5条，已去重） */
const historyFormats = ref<PickedFormat[]>([]);

/** 单击/双击区分计时器 */
let clickTimer: ReturnType<typeof setTimeout> | null = null;

/** 划词过程中捕获的选区（防止 mouseup 后选区丢失） */
let capturedSelection: SelectionRange | null = null;

// ======================== 计算属性 ========================

const buttonTitle = computed(() => {
  if (!isPainting.value) return '格式刷（单击单次，双击连续，hover查看历史）';
  return isContinuous.value
    ? '格式刷(连续) - 再次点击或按Esc退出'
    : '格式刷 - 按Esc退出';
});

// ======================== 格式采集 ========================

/**
 * 从当前光标位置采集文本格式
 */
const pickFormat = (): PickedFormat => {
  const editor = props.editor;
  const textStyleAttrs = editor.getAttributes('textStyle');
  const headingAttrs = editor.getAttributes('heading');

  // 从 textStyle mark 中读取 fontSize
  let fontSize = '';
  try {
    const marks = editor.state.selection.$from.marks();
    const mark = marks.find(m => m.type.name === 'textStyle' && m.attrs.fontSize);
    if (mark?.attrs.fontSize) {
      fontSize = mark.attrs.fontSize;
    }
  } catch {
    // ignore
  }

  return {
    bold: editor.isActive('bold'),
    italic: editor.isActive('italic'),
    strike: editor.isActive('strike'),
    color: textStyleAttrs.color || '',
    fontSize,
    headingLevel: editor.isActive('heading') ? (headingAttrs.level || null) : null,
  };
};

// ======================== 格式应用 ========================

/**
 * 将采集的格式应用到指定选区
 * 先锁定选区再执行命令，防止反向划词时 focus 重置选区
 */
const applyFormat = (format: PickedFormat, selection: SelectionRange) => {
  const chain = props.editor.chain().focus().setTextSelection(selection);

  // 1. 清除目标原有格式
  chain.unsetAllMarks();

  // 2. 应用行内格式
  if (format.bold) chain.toggleBold();
  if (format.italic) chain.toggleItalic();
  if (format.strike) chain.toggleStrike();
  if (format.color) chain.setColor(format.color);
  if (format.fontSize) chain.setFontSize(format.fontSize);

  // 3. 应用块级格式：先重置为正文，再按需设置标题（避免 toggle 反转）
  chain.setParagraph();
  if (format.headingLevel) {
    chain.toggleHeading({ level: format.headingLevel as 1 | 2 | 3 });
  }

  chain.run();
};

// ======================== 历史记录管理 ========================

/** 判断两个格式是否完全相同（用于去重） */
const isSameFormat = (a: PickedFormat, b: PickedFormat): boolean =>
  a.bold === b.bold &&
  a.italic === b.italic &&
  a.strike === b.strike &&
  a.color === b.color &&
  a.fontSize === b.fontSize &&
  a.headingLevel === b.headingLevel;

/**
 * 将格式推入历史记录
 * 策略：新格式置顶 → 去重 → 截取前5条 → 持久化
 */
const pushToHistory = (format: PickedFormat) => {
  const deduped = historyFormats.value.filter(f => !isSameFormat(f, format));
  historyFormats.value = [format, ...deduped].slice(0, MAX_HISTORY);
  saveHistory();
};

const saveHistory = () => {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(historyFormats.value));
  } catch {
    // ignore
  }
};

const loadHistory = () => {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    if (stored) {
      const parsed = JSON.parse(stored);
      if (Array.isArray(parsed)) {
        historyFormats.value = parsed.slice(0, MAX_HISTORY);
      }
    }
  } catch {
    // ignore
  }
};

const clearHistory = () => {
  historyFormats.value = [];
  try {
    localStorage.removeItem(STORAGE_KEY);
  } catch {
    // ignore
  }
};

// ======================== 状态控制 ========================

/** 进入格式刷模式，采集当前格式并记录历史 */
const startPainting = (continuous: boolean, format?: PickedFormat) => {
  const fmt = format ?? pickFormat();
  pickedFormat.value = fmt;
  isPainting.value = true;
  isContinuous.value = continuous;
  pushToHistory(fmt);
};

/** 退出格式刷模式 */
const stopPainting = () => {
  isPainting.value = false;
  isContinuous.value = false;
  pickedFormat.value = null;
  capturedSelection = null;
};

// ======================== 选区获取（三级回退） ========================

/**
 * 获取当前有效选区
 * 1. ProseMirror 选区（最准确）
 * 2. 划词过程中捕获的选区（ProseMirror 未同步时的回退）
 * 3. 浏览器原生 Selection（反向划词到段落起始时的最终回退）
 */
const getSelectionRange = (): SelectionRange | null => {
  const { from, to } = props.editor.state.selection;
  if (from !== to) return { from, to };

  if (capturedSelection && capturedSelection.from !== capturedSelection.to) {
    return capturedSelection;
  }

  const domSel = window.getSelection();
  if (domSel && domSel.rangeCount > 0 && !domSel.isCollapsed) {
    try {
      const range = domSel.getRangeAt(0);
      const startPos = props.editor.view.posAtDOM(range.startContainer, range.startOffset);
      const endPos = props.editor.view.posAtDOM(range.endContainer, range.endOffset);
      return { from: Math.min(startPos, endPos), to: Math.max(startPos, endPos) };
    } catch {
      // posAtDOM 转换失败
    }
  }

  return null;
};

// ======================== 预览工具函数 ========================

/** 根据格式生成「Aa」预览的行内样式 */
const getPreviewStyle = (fmt: PickedFormat): Record<string, string> => {
  const style: Record<string, string> = {};
  if (fmt.bold) style.fontWeight = 'bold';
  if (fmt.italic) style.fontStyle = 'italic';
  if (fmt.strike) style.textDecoration = 'line-through';
  if (fmt.color) style.color = fmt.color;
  if (fmt.fontSize) style.fontSize = fmt.fontSize;
  return style;
};

/** 生成格式的文字描述（用于列表展示） */
const getFormatDesc = (fmt: PickedFormat): string => {
  const parts: string[] = [];
  if (fmt.headingLevel) parts.push(`H${fmt.headingLevel}`);
  if (fmt.bold) parts.push('加粗');
  if (fmt.italic) parts.push('斜体');
  if (fmt.strike) parts.push('删除线');
  if (fmt.color) parts.push(fmt.color);
  if (fmt.fontSize) parts.push(fmt.fontSize);
  return parts.length > 0 ? parts.join(' · ') : '正文默认';
};

// ======================== 事件处理 ========================

/**
 * 下拉菜单命令处理
 */
const onMenuCommand = (command: MenuCommand) => {
  if (command === 'single') {
    startPainting(false);
  } else if (command === 'continuous') {
    startPainting(true);
  } else if (command === 'clear') {
    clearHistory();
  } else if (typeof command === 'object' && command.type === 'history') {
    // 历史格式直接进入单次刷，不重新采集
    startPainting(false, command.format);
  }
};

/**
 * 按钮左键点击：延时区分单击/双击
 * - 单击：取格式 → 单次刷（若已在刷则退出）
 * - 双击：取格式 → 连续刷
 */
const onButtonClick = () => {
  if (clickTimer) {
    clearTimeout(clickTimer);
    clickTimer = null;
    startPainting(true);
    return;
  }

  clickTimer = setTimeout(() => {
    clickTimer = null;
    if (isPainting.value) {
      stopPainting();
      return;
    }
    startPainting(false);
  }, 250);
};

/** 划词过程中持续捕获选区，作为 mouseup 后选区丢失时的回退 */
const onSelectionUpdate = () => {
  if (!isPainting.value) return;
  const { from, to } = props.editor.state.selection;
  if (from !== to) {
    capturedSelection = { from, to };
  }
};

/** 松开鼠标后，尝试获取选区并应用格式 */
const onMouseUp = () => {
  if (!isPainting.value || !pickedFormat.value) return;

  requestAnimationFrame(() => {
    if (!isPainting.value || !pickedFormat.value) return;

    const sel = getSelectionRange();
    if (sel && sel.from !== sel.to) {
      applyFormat(pickedFormat.value, sel);
      capturedSelection = null;
      if (!isContinuous.value) {
        stopPainting();
      }
    }
  });
};

/** 按 Esc 退出格式刷 */
const onKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && isPainting.value) {
    stopPainting();
  }
};

// ======================== 光标样式控制 ========================

/**
 * 格式刷光标（SVG data-URI），仿 Word 的油漆刷造型。
 * 热点设在刷子左下的刷毛尖端 (4,20)。
 * 白色描边保证在深浅背景下都清晰；不支持时回退到 copy。
 */
const BRUSH_CURSOR =
  `url("data:image/svg+xml;utf8,` +
  `<svg xmlns='http://www.w3.org/2000/svg' width='28' height='28' viewBox='0 0 28 28'>` +
  // 刷柄（细长手柄，右上）
  `<path fill='%23f0a020' stroke='white' stroke-width='1.6' stroke-linejoin='round' ` +
  `d='M22.5 6.5 15 14l-1.5-1.5 7.5-7.5a1 1 0 0 1 1.5 1.5z'/>` +
  // 金属箍（连接柄与刷身）
  `<path fill='%23909399' stroke='white' stroke-width='1.6' stroke-linejoin='round' ` +
  `d='M9.5 13.5 15.5 19.5 18 17 12 11z'/>` +
  // 刷身/刷毛（方头板刷，左下）
  `<path fill='%23409eff' stroke='white' stroke-width='1.6' stroke-linejoin='round' ` +
  `d='M9.5 13.5 3.5 19.5 8 24 15.5 19.5z'/>` +
  `</svg>") 4 20, copy`;

/** 根据格式刷激活状态切换编辑器 DOM 的光标 */
watch(isPainting, (active) => {
  const dom = props.editor?.view?.dom as HTMLElement | undefined;
  if (!dom) return;
  dom.style.cursor = active ? BRUSH_CURSOR : '';
});

// ======================== 生命周期 ========================

onMounted(() => {
  loadHistory();
  // 监听 document 的 mouseup，防止鼠标划出编辑器后释放时无法触发
  document.addEventListener('mouseup', onMouseUp);
  props.editor.on('selectionUpdate', onSelectionUpdate);
  document.addEventListener('keydown', onKeydown);
});

onBeforeUnmount(() => {
  document.removeEventListener('mouseup', onMouseUp);
  props.editor.off('selectionUpdate', onSelectionUpdate);
  document.removeEventListener('keydown', onKeydown);
  // 兜底：卸载时若仍处于格式刷模式，恢复编辑器光标
  const dom = props.editor?.view?.dom as HTMLElement | undefined;
  if (dom) dom.style.cursor = '';
});
</script>

<style scoped>
/* 按钮本体样式 */
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
  position: relative;
}

.editor-button-bar .el-button.is-active {
  background-color: #e9e9eb;
  border-color: #c0c4cc;
  color: #606266;
}

.editor-button-bar .el-button.is-continuous {
  border-color: #909399;
}

/* 有历史记录时右下角的小提示圆点 */
.history-dot {
  position: absolute;
  bottom: 4px;
  right: 4px;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background-color: #909399;
}

/* 历史记录区标题 */
.format-history-header {
  font-size: 11px;
  color: #909399;
  cursor: default;
}

/* 历史格式条目 */
.format-history-item {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 180px;
}

/* 「Aa」预览文字 */
.format-preview {
  display: inline-block;
  width: 28px;
  text-align: center;
  flex-shrink: 0;
  font-size: 14px;
  line-height: 1;
}

/* 格式描述文字 */
.format-desc {
  font-size: 12px;
  color: #606266;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 清除历史按钮 */
.format-history-clear {
  color: #f56c6c;
  justify-content: center;
}
</style>
