<template>
  <el-dropdown>
    <!-- 主按钮：点击可以执行默认操作（例如切换当前选中的字号或弹出更多） -->
    <el-button title="设置字体大小" type="info" @click="setPublicShortButtons();" plain>
      H1
    </el-button>

    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-for="(button, index) in buttons" :key="index" :icon="button.icon" @click="() => {
          setPublicShortButtons();
          if (button.func) {
            button.func();
          }
        }">
          {{ button.title }}
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>

  <!-- ✨ 美化后的自定义字体大小弹窗 -->
  <el-dialog v-model="dialogVisible" title="自定义字体大小" width="270px" :close-on-click-modal="true" destroy-on-close
    class="custom-font-dialog">
    <div class="dialog-content">
      <p class="dialog-label">请输入数值并选择单位：</p>
      <div class="input-group">
        <!-- 数值输入 -->
        <el-input-number v-model="customSizeValue" :min="1" :max="200" :step="1" controls-position="right"
          style="width: 140px;" placeholder="大小" />
        <!-- 单位切换：改为 Select 下拉框 -->
        <el-select v-model="sizeUnit" placeholder="单位" style="width: 80px; margin-left: 10px;" size="default">
          <el-option label="px" value="px" />
          <el-option label="em" value="em" />
        </el-select>
      </div>
    </div>
    <template #footer>
      <span class="dialog-footer">
        <el-button type="info" round size="small" style="width: 100%;height: 30px;" @click="confirmCustomSize">
          应用
        </el-button>
      </span>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import type { ShortButton } from "../../know/types/shortButton";
import { nextTick, reactive, ref } from "vue";
// --- 状态定义 ---
const dialogVisible = ref(false);
// 假设你的 ShortButton 类型定义包含 title, func, icon
// interface ShortButton { title: string; func?: () => void; icon?: string; }
// 数值和单位
const customSizeValue = ref<number>(16);
const sizeUnit = ref<'px' | 'em'>('px'); // 默认使用 px，更符合大众习惯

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

// 定义常用字号列表
const fontSizes = [
  { label: '默认大小', value: null },
  { label: '0.7em(小)', value: '0.7em' },
  { label: '1.5em(大)', value: '1.5em' },
  { label: '2em(特大)', value: '2em' },
];

const buttons: Array<ShortButton> = reactive([
  // ... 原有的标题按钮 ...
  {
    title: '标题1',
    func: () => {
      props.editor!.chain().focus().toggleHeading({ level: 1 }).run();
    },
    icon: 'Fold' // 请确保你的图标库有 'Fold' 或者替换为实际图标如 'Header'
  },
  {
    title: '标题2',
    func: () => {
      props.editor!.chain().focus().toggleHeading({ level: 2 }).run();
    },
    icon: 'Fold'
  },
  {
    title: '标题3',
    func: () => {
      props.editor!.chain().focus().toggleHeading({ level: 3 }).run();
    },
    icon: 'Fold'
  },
  {
    title: '正文',
    func: () => {
      // 原文中 toggleHeading({ level: 4 }) 重复了两次，这里修正为设置为段落
      props.editor?.chain().focus().setParagraph().run();
    },
    icon: 'Document'
  },

  // >>> 新增：字体大小功能 >>>
  ...fontSizes.map(size => ({
    title: size.label,
    icon: 'ScaleToOriginal', // 或者 'ScaleToOriginal' 等图标
    func: () => {
      const chain = props.editor!.chain().focus();

      if (!size.value) {
        // 清除字体大小样式
        chain.unsetFontSize().run();
      } else {
        // 设置字体大小
        chain.setFontSize(size.value).run();
      }
    }
  })),
  {
    title: '自定义大小',
    func: () => {
      openCustomDialog();
    },
    icon: 'ScaleToOriginal'
  },
  {
    title: '删除样式',
    func: () => {
      clearParagraphStyles();
    },
    icon: 'Minus'
  }
]);

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 打开自定义弹窗
 * 尝试获取当前选区的字体大小作为默认值
 */
const openCustomDialog = async () => {
  // 重置状态
  sizeUnit.value = 'px';
  customSizeValue.value = 16; // 默认 fallback

  // 尝试从编辑器获取当前字体大小 (高级功能，取决于你的 extension 是否支持 getAttributes)
  // 注意：Tiptap 原生 fontSize 扩展可能不直接暴露 getFontSize，这里做一个模拟尝试
  try {
    const { state } = props.editor;
    // 尝试获取 textStyle 属性中的 fontSize
    const currentNodeMarks = state.selection.$from.marks();
    const fontSizeMark = currentNodeMarks.find(m => m.type.name === 'textStyle' && m.attrs.fontSize);

    if (fontSizeMark && fontSizeMark.attrs.fontSize) {
      const rawSize = fontSizeMark.attrs.fontSize; // 例如 "16px" or "1.5em"
      const match = rawSize.match(/^([\d.]+)(px|em)$/i);
      if (match) {
        customSizeValue.value = parseFloat(match[1]);
        sizeUnit.value = match[2].toLowerCase() as 'px' | 'em';
      }
    }
  } catch (e) {
    console.warn('无法获取当前字体大小，使用默认值', e);
  }

  dialogVisible.value = true;

  // 聚焦输入框 (可选优化体验)
  await nextTick();
  // 如果需要自动聚焦 input，可以给 el-input-number 加 ref 然后调用 focus()
};
/**
 * 确认应用字体大小
 */
const confirmCustomSize = () => {
  if (!customSizeValue.value || customSizeValue.value <= 0) {
    // 简单校验
    customSizeValue.value = 1;
  }


  // 构造带单位的字符串
  const finalSize = `${customSizeValue.value}${sizeUnit.value}`;

  // 执行 Tiptap 命令
  // 确保你的编辑器安装了 @tiptap/extension-font-size 或类似扩展
  props.editor
    .chain()
    .focus()
    .setFontSize(finalSize)
    .run();

  // 延迟关闭以展示加载状态（可选）
  setTimeout(() => {
    dialogVisible.value = false;
    setPublicShortButtons(); // 刷新外部状态
  }, 300);
};
/**
 * 设置快捷菜单（如果有得话）
 */
const setPublicShortButtons = () => {
  if (props.setShortButtons) {
    props.setShortButtons(buttons);
  }
};

function clearParagraphStyles() {
  props.editor!.chain().focus()
    .clearNodes()  // 清除所有节点样式 (如 h1, p, blockquote)
    .unsetAllMarks()  // 移除所有文本标记 (如 bold, italic, 以及 textStyle 中的 fontSize, color 等)
    .run();
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const chooseHandle = () => {
  setPublicShortButtons();
};

defineExpose({
  chooseHandle,
});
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

/* 可选：让下拉菜单中的字号项显示得更直观 */
:deep(.el-dropdown-menu__item) {
  /* 如果需要，可以在这里调整 item 样式 */
}
</style>
