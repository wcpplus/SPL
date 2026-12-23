<template>
  <el-dropdown>
    <el-button title="颜色" type="info" plain>
      <el-icon>
        <BrushFilled />
      </el-icon>
      <!-- 右下角颜色小圆角块 -->
      <span v-if="currentFontColor" class="color-dot" :style="{ backgroundColor: currentFontColor }"></span>
    </el-button>
    <template #dropdown>
      <div class="skc-color-box">
        <!--
          直接遍历 predefineColors，因为逻辑层已经保证它最多只有 5 个
        -->
        <div class="skc-color" v-for="(btnColor, index) in predefineColors" :key="'color-' + index"
          @click="applyColor(btnColor)" :style="{ 'background-color': btnColor }" :title="btnColor"></div>

        <!-- 清除颜色按钮 -->
        <div class="skc-color" @click="applyColor('')"
          style="background-color: #ffffff; color: #bbbbbb; text-align: center;">
          <el-icon style="top: 3px; font-size: 1.3em;">
            <Delete />
          </el-icon>
        </div>

        <!-- 打开更多颜色选择器按钮 -->
        <div class="skc-color" @click="openColorPicker"
          style="background-color: #aaaaaa; color: #ffffff; text-align: center;">
          <el-icon style="top: 3px; font-size: 1.3em;">
            <ForkSpoon />
          </el-icon>
        </div>
      </div>
    </template>
  </el-dropdown>

  <el-dialog v-model="state.dialogVisible" :append-to-body="true" :show-close="false"
    style="background-color: #ffffff; width: 360px; text-align: center;">
    <div style="text-align: center;">
      <!-- 面板中也使用同样的列表，保持体验一致 -->
      <el-color-picker-panel v-model="color" :border="false" :predefine="[...INITIAL_DEFAULTS]" />
      <el-button round type="info" size="small" style="width: 100%; margin-top:10px;height: 30px;" @click="confirmColor">
        确定
      </el-button>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import { reactive, ref, onMounted, onBeforeUnmount } from "vue";

// --- 配置常量 ---
const STORAGE_KEY = 'tipTap-recent-colors';
const MAX_COLORS = 5; // 严格限制为 5 个

// 初始默认颜色 (仅在本地无记录时作为种子)
const INITIAL_DEFAULTS = [
  '#2d499d',
  '#4fbe87',
  '#eaca4a',
  '#ef6d59',
  '#000000' // 补一个凑够 5 个，或者留空让逻辑处理
];

// --- 状态定义 ---
const state = reactive({
  dialogVisible: false
});

// 当前选择的颜色
const color = ref('#409EFF');

// 核心列表：最近使用的 5 个颜色
const predefineColors = ref<string[]>([]);

// 当前光标位置的字体颜色
const currentFontColor = ref('');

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

// --- 核心逻辑 ---

/**
 * 初始化：加载本地记录或 defaults
 */
onMounted(() => {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    if (stored) {
      const parsed = JSON.parse(stored);
      if (Array.isArray(parsed) && parsed.length > 0) {
        predefineColors.value = parsed;
      }
    }
    if (predefineColors.value.length === 0) {
      // 如果没有本地记录，使用初始默认值，并确保不超过 5 个
      predefineColors.value = INITIAL_DEFAULTS.slice(0, MAX_COLORS);
    }
  } catch (e) {
    console.error("读取颜色配置失败", e);
    predefineColors.value = INITIAL_DEFAULTS.slice(0, MAX_COLORS);
  }

  // 监听编辑器选区变化，实时更新当前字体颜色
  props.editor.on('transaction', updateCurrentColor);
  updateCurrentColor();
});

onBeforeUnmount(() => {
  props.editor.off('transaction', updateCurrentColor);
});

/**
 * 从编辑器状态中获取当前光标位置的字体颜色
 * 遵循回退策略：未设置颜色时 currentFontColor 为空字符串，
 * 图标保持 Element Plus 按钮默认颜色，不强制覆盖为黑色
 */
const updateCurrentColor = () => {
  try {
    const textStyleAttrs = props.editor.getAttributes('textStyle');
    currentFontColor.value = textStyleAttrs.color || '';
  } catch {
    currentFontColor.value = '';
  }
};

const openColorPicker = () => {
  // 打开面板时，将当前光标位置的颜色回显到选择器中
  if (currentFontColor.value) {
    color.value = currentFontColor.value;
  }
  state.dialogVisible = true;
};

const applyColor = (colorValue: string) => {
  props.editor!.chain().focus().setColor(colorValue).run();
};

const confirmColor = () => {
  const selectedColor = color.value;
  if (!selectedColor) {
    state.dialogVisible = false;
    return;
  }

  // 1. 应用颜色
  applyColor(selectedColor);

  // 2. 更新列表逻辑 (替换策略)
  updateRecentColors(selectedColor);

  // 3. 关闭
  state.dialogVisible = false;
};

/**
 * 更新最近颜色列表
 * 逻辑：新颜色置顶 -> 去重 -> 截取前 5 个 -> 保存
 */
const updateRecentColors = (newColor: string) => {
  // 创建新数组，将新颜色放在最前面
  const newOrder = [newColor, ...predefineColors.value];

  // 去重：利用 Set 或者 filter 保留第一次出现的元素
  // 因为 newColor 在最前面，filter 会保留它，并过滤掉后面重复的旧位置
  const uniqueColors = newOrder.filter((c, index, self) =>
    self.indexOf(c) === index
  );

  // 截断：只保留前 5 个
  const finalColors = uniqueColors.slice(0, MAX_COLORS);

  // 更新响应式数据 (界面立即刷新)
  predefineColors.value = finalColors;

  // 持久化到 localStorage
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(finalColors));
  } catch (e) {
    console.error("保存颜色配置失败", e);
  }
};

</script>

<style scoped>
.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
  position: relative;
}

/* 右下角颜色小圆角块 */
.color-dot {
  position: absolute;
  bottom: 3px;
  right: 3px;
  width: 4px;
  height: 4px;
  border-radius: 4px;
  border: 1px solid rgba(0, 0, 0, 0.15);
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}

.skc-color-box {
  display: flex;
  padding: 4px;
  flex-wrap: wrap;
  /* 5 个颜色 + 2 个功能按钮，大概需要 7 个位置，宽度自适应即可 */
  max-width: 240px;

  .skc-color {
    width: 24px;
    height: 24px;
    margin: 4px;
    border-radius: 4px;
    cursor: pointer;
    border: 1px solid #cccccc;
    flex-shrink: 0;
    position: relative;
  }

  /* 可选：给第一个颜色加个小标记表示最新，看需求，这里暂不加 */

  .skc-color:hover {
    opacity: 0.8;
    transform: scale(1.1);
    transition: all 0.2s;
    z-index: 1;
  }
}
</style>
