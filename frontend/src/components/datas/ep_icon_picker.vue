<template>
  <!-- EP 图标选择字段：只读输入框外观（当前图标+名称），点击弹出对话框按组浏览选择；非法/空值显示占位 -->
  <div class="ep-icon-picker" :class="{ 'is-disabled': disabled }">
    <el-input :model-value="displayText" :placeholder="placeholder" :size="size" readonly :disabled="disabled"
      @click="openDialog">
      <template #prefix>
        <el-icon v-if="validIcon" :size="18"><component :is="validIcon" /></el-icon>
      </template>
      <template #suffix>
        <el-icon v-if="clearable && modelValue && !disabled" class="ep-icon-picker__clear" title="清除"
          @click.stop="clearIcon">
          <CircleCloseFilled />
        </el-icon>
      </template>
    </el-input>

    <el-dialog v-model="dialogVisible" title="选择图标" width="620px" append-to-body style="background-color:var(--el-skc-theme-body-back-c)"
      :close-on-click-modal="false" @open="onDialogOpen">
      <div class="ep-icon-picker__search">
        <el-input v-model="keyword" placeholder="输入图标名搜索，如 user" clearable :prefix-icon="Search" />
      </div>
      <div ref="bodyRef" class="ep-icon-picker__body">
        <div v-for="g in viewGroups" :key="g.key" class="ep-icon-picker__group">
          <div v-if="g.label" class="ep-icon-picker__group-title">{{ g.label }}<span>{{ g.icons.length }}</span></div>
          <div class="ep-icon-picker__grid">
            <button v-for="name in g.icons" :key="name" type="button" class="ep-icon-picker__cell"
              :class="{ 'is-selected': name === modelValue }" :title="name" @click="choose(name)">
              <el-icon :size="16"><component :is="name" /></el-icon>
              <span class="ep-icon-picker__name">{{ name }}</span>
              <el-icon v-if="name === modelValue" class="ep-icon-picker__check"><CircleCheckFilled /></el-icon>
            </button>
          </div>
        </div>
        <div v-if="viewGroups.length === 0 || viewGroups[0].icons.length === 0" class="ep-icon-picker__empty">
          无匹配图标
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//Element Plus 图标选择器：值=图标组件名（PascalCase）。全量图标已在 main.ts 全局注册，
//清单与渲染方共用 hook/epIcons（可选即可渲染）。无分页：按类型分组纵向浏览 + 名称搜索。
import { computed, nextTick, ref } from 'vue';
import { CircleCheckFilled, CircleCloseFilled, Search } from '@element-plus/icons-vue';
import { EP_ICON_GROUPS, isEpIcon, type EpIconGroup } from '@/hook/epIcons';

const props = withDefaults(defineProps<{
  /**EP 图标组件名（PascalCase）；空或非法名显示占位，不报错 */
  modelValue?: string;
  placeholder?: string;
  disabled?: boolean;
  clearable?: boolean;
  size?: 'large' | 'default' | 'small';
}>(), {
  modelValue: '',
  placeholder: '选择图标',
  disabled: false,
  clearable: true,
  size: 'default',
});

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void;
  (e: 'change', value: string): void;
}>();

const dialogVisible = ref(false);
const keyword = ref('');
const bodyRef = ref<HTMLElement>();

const validIcon = computed(() => (isEpIcon(props.modelValue) ? props.modelValue : ''));
const displayText = computed(() => (isEpIcon(props.modelValue) ? props.modelValue : ''));

/**搜索时跨组扁平展示（一个无标题组）；空查询按分组展示 */
const viewGroups = computed<EpIconGroup[]>(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) {
    return EP_ICON_GROUPS;
  }
  return [{
    key: '__search__', label: '',
    icons: EP_ICON_GROUPS.flatMap(g => g.icons).filter(n => n.toLowerCase().includes(kw)),
  }];
});

const onDialogOpen = () => {
  keyword.value = '';
  //已有选中值：无感滚动到该图标所在位置（nearest 不跳位），无选中停在顶部「常用」组
  nextTick(() => {
    const selected = bodyRef.value?.querySelector('.ep-icon-picker__cell.is-selected');
    selected?.scrollIntoView({ block: 'nearest' });
  });
};

const openDialog = () => {
  if (!props.disabled) {
    dialogVisible.value = true;
  }
};

const choose = (name: string) => {
  emit('update:modelValue', name);
  emit('change', name);
  dialogVisible.value = false;
};

const clearIcon = () => {
  emit('update:modelValue', '');
  emit('change', '');
};
</script>

<style scoped>
.ep-icon-picker {
  width: 100%;
}

.ep-icon-picker :deep(.el-input__inner) {
  cursor: pointer;
}

.ep-icon-picker.is-disabled :deep(.el-input__inner) {
  cursor: not-allowed;
}

.ep-icon-picker__clear {
  cursor: pointer;
  color: var(--el-text-color-placeholder);
}

.ep-icon-picker__clear:hover {
  color: var(--el-text-color-secondary);
}

.ep-icon-picker__search {
  margin-bottom: 12px;
}

/* 只保留纵向滚动；minmax(0,1fr) 防止长英文名把列撑出横向滚动条 */
.ep-icon-picker__body {
  max-height: 62vh;
  overflow-y: auto;
  overflow-x: hidden;
}

.ep-icon-picker__group + .ep-icon-picker__group {
  margin-top: 16px;
}

.ep-icon-picker__group-title {
  position: sticky;
  top: 0;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 20px;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
  background-color: var(--el-bg-color);
  border-radius: 8px;
}

.ep-icon-picker__group-title span {
  font-weight: 400;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.ep-icon-picker__grid {
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 8px;
  background-color: var(--el-bg-color);
  padding: 10px;
  border-radius: 8px;
}

.ep-icon-picker__cell {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-width: 0;
  height: 68px;
  padding: 0 4px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--el-text-color-regular);
  cursor: pointer;
  transition:
    background-color 0.15s ease,
    color 0.15s ease;
}

.ep-icon-picker__cell:hover {
  background-color: var(--el-color-primary-light-9);
}

.ep-icon-picker__cell.is-selected {
  background-color: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
}

.ep-icon-picker__name {
  max-width: 100%;
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ep-icon-picker__check {
  position: absolute;
  top: 4px;
  right: 4px;
  font-size: 14px;
  color: var(--el-color-primary);
}

.ep-icon-picker__empty {
  padding: 40px 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  text-align: center;
}
</style>
