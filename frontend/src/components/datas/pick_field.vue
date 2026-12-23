<template>
  <!--通用"选择"字段：只读显示名称 + 右侧单个选择按钮 + 选中后框内 ✕ 清除。
      人员/岗位等弹窗选择统一外观；具体选人/选岗位与"值→名称"解析由父组件负责-->
  <el-input :model-value="displayText" readonly :placeholder="placeholder" class="pick-field">
    <template #suffix>
      <el-icon v-if="modelValue" class="pick-field__clear" title="清除"
        @click="emit('clear')"><CircleClose /></el-icon>
    </template>
    <template #append>
      <el-button @click="emit('choose')">{{ chooseText }}</el-button>
    </template>
  </el-input>
</template>

<script setup lang="ts">
import { CircleClose } from '@element-plus/icons-vue';

/**
 * @param modelValue 实际值（登录名/岗位编码；非空才显示清除图标）
 * @param displayText 输入框展示文本（通常是中文名）
 * @param placeholder 未选择时占位
 * @param chooseText 右侧按钮文案（如 选择人员 / 选择岗位）
 */
defineProps<{
  modelValue: string;
  displayText: string;
  placeholder?: string;
  chooseText: string;
}>();

const emit = defineEmits<{
  (e: 'choose'): void;
  (e: 'clear'): void;
}>();
</script>

<style scoped>
.pick-field__clear {
  cursor: pointer;
  color: var(--el-text-color-placeholder);
}
.pick-field__clear:hover {
  color: var(--el-color-danger);
}
</style>
