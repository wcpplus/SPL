<template>
  <el-popover placement="bottom" :width="240" trigger="click" popper-class="farm2-column-setting">
    <template #reference>
      <el-button type="primary" plain icon="Setting">列设置</el-button>
    </template>
    <div v-for="group in props.groups" :key="group.title" class="column-group">
      <div class="column-group-title">{{ group.title }}</div>
      <el-checkbox-group :model-value="checkedKeys" @update:model-value="onCheck">
        <!--锁定列（姓名/操作等）包含在组模型中且禁用勾选，保证页面可用性下限-->
        <el-checkbox v-for="col in group.columns" :key="col.key" :value="col.key"
          :disabled="col.locked" class="column-check">{{ col.label }}</el-checkbox>
      </el-checkbox-group>
    </div>
    <div class="column-footer">
      <el-button size="small" text @click="resetDefault">恢复默认</el-button>
    </div>
  </el-popover>
</template>
<script setup lang="ts">
/**
 * 通用列设置（显隐）组件：分组勾选控制表格列显隐，裸 localStorage 持久化（勿用带 TTL 的
 * farmLocalCacheUtils）。存储值 = { version, hidden }：version 与 props.configVersion 不一致时
 * 丢弃旧偏好（列结构升级后用户不残留死列）；hidden 为隐藏 key 集合——新增列默认可见、
 * 删除列 key 自动失效。锁定列（locked）不可隐藏。
 * 消费方式：v-model:checked="checkedKeys"（已勾选=显示），页面用列 key 判断 v-if；
 * 列结构变化后建议 nextTick 调 el-table.doLayout() 防 fixed 列错位。
 */
import { computed, ref, watch } from 'vue';

export interface ColumnGroup {
  title: string;
  columns: { key: string; label: string; locked?: boolean }[];
}

const props = defineProps<{
  /** 分组列定义（locked 列强制显示且禁用勾选） */
  groups: ColumnGroup[];
  /** 本地存储键（按页面唯一，如 hr.roster.columns） */
  storageKey: string;
  /** 列结构版本号（列清单变化时 +1，旧偏好自动失效恢复默认） */
  configVersion: number;
  /** 默认隐藏的列 key（恢复默认/首次进入的口径） */
  defaultHidden?: string[];
}>();
const emit = defineEmits<{
  (e: 'update:checked', keys: string[]): void;
}>();

const allKeys = computed(() => props.groups.flatMap(g => g.columns.map(c => c.key)));
const lockedKeys = computed(() =>
  props.groups.flatMap(g => g.columns.filter(c => c.locked).map(c => c.key)));

const hiddenKeys = ref<Set<string>>(load());

/** 已勾选（显示）的列 key：锁定列恒显示（不可隐藏） */
const checkedKeys = computed(() =>
  allKeys.value.filter(k => lockedKeys.value.includes(k) || !hiddenKeys.value.has(k)));

watch(checkedKeys, keys => emit('update:checked', keys), { immediate: true });

function load(): Set<string> {
  try {
    const raw = localStorage.getItem(props.storageKey);
    if (raw) {
      const saved = JSON.parse(raw) as { version?: number; hidden?: string[] };
      if (saved.version === props.configVersion && Array.isArray(saved.hidden)) {
        //只保留当前仍存在且非锁定的 key（删除列不残留、锁定列不可隐藏）
        const valid = saved.hidden
          .filter(k => allKeys.value.includes(k) && !lockedKeys.value.includes(k));
        return new Set(valid);
      }
    }
  } catch {
    //解析失败按无偏好处理
  }
  return new Set(props.defaultHidden || []);
}

function persist() {
  localStorage.setItem(props.storageKey, JSON.stringify({
    version: props.configVersion,
    hidden: [...hiddenKeys.value],
  }));
}

function onCheck(keys: string[]) {
  //由勾选集合反算隐藏集合；锁定列强制不隐藏（双保险）
  hiddenKeys.value = new Set(allKeys.value
    .filter(k => !keys.includes(k) && !lockedKeys.value.includes(k)));
  persist();
}

/** 恢复默认（defaultHidden 口径；锁定列同样强制显示） */
function resetDefault() {
  hiddenKeys.value = new Set((props.defaultHidden || [])
    .filter(k => !lockedKeys.value.includes(k)));
  persist();
}
</script>
<style scoped>
.column-group-title {
  font-weight: 600;
  font-size: 13px;
  margin: 4px 0 2px;
}

.column-group + .column-group {
  margin-top: 6px;
  border-top: 1px dashed var(--el-border-color-lighter);
  padding-top: 6px;
}

/*勾选项两列排布（长清单省纵向空间；checkbox-group 自身 inline-flex wrap）*/
.column-check {
  display: inline-flex;
  width: 50%;
  margin-right: 0;
}

.column-footer {
  text-align: right;
  margin-top: 4px;
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 4px;
}
</style>
