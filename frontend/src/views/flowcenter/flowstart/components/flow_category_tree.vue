<template>
  <div class="fct">
    <!--全部流程-->
    <button type="button" class="fct-item" :class="{ 'is-active': selectedKey === 'ALL' }"
      @click="selectAll">
      <el-icon class="fct-icon"><Files /></el-icon>
      <span class="fct-label">全部流程</span>
      <span class="fct-count">{{ totalCount }}</span>
    </button>

    <!--真实分类树（节点数量=含所有子分类的累计可发起数）-->
    <el-tree
      class="fct-tree"
      :data="treeData"
      node-key="id"
      default-expand-all
      :expand-on-click-node="false"
      @node-click="onNodeClick"
    >
      <template #default="{ data }">
        <span class="fct-node" :class="{ 'is-active': selectedKey === data.id }">
          <el-icon class="fct-icon"><Folder /></el-icon>
          <span class="fct-label">{{ data.label }}</span>
          <span class="fct-count">{{ countOf(data.id) }}</span>
        </span>
      </template>
    </el-tree>

    <div class="fct-divider"></div>

    <!--未分类-->
    <button type="button" class="fct-item" :class="{ 'is-active': selectedKey === 'UNCAT' }"
      @click="selectUncat">
      <el-icon class="fct-icon"><Document /></el-icon>
      <span class="fct-label">未分类</span>
      <span class="fct-count">{{ uncatCount }}</span>
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { Document, Files, Folder } from '@element-plus/icons-vue';
import type {
  CategorySelection, FlowCategoryNode, StartableFlow,
} from '@/views/flowcenter/types';

const props = defineProps<{
  categories: FlowCategoryNode[];
  flows: StartableFlow[];
}>();
const emit = defineEmits<{ (e: 'select', payload: CategorySelection): void }>();

const selectedKey = ref<string>('ALL');

/**parentid → 子分类（按 sortcode） */
const childrenMap = computed(() => {
  const map = new Map<string, FlowCategoryNode[]>();
  for (const c of props.categories) {
    const pid = c.parentid || 'NONE';
    const arr = map.get(pid) ?? [];
    arr.push(c);
    map.set(pid, arr);
  }
  for (const arr of map.values()) {
    arr.sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0));
  }
  return map;
});

/**收集某节点子树（含自身）的全部分类 id */
const subtreeIdsOf = (id: string): string[] => {
  const result: string[] = [id];
  const stack = [id];
  while (stack.length) {
    const current = stack.pop() as string;
    for (const child of childrenMap.value.get(current) ?? []) {
      result.push(child.id);
      stack.push(child.id);
    }
  }
  return result;
};

interface TreeNode {
  id: string;
  label: string;
  children?: TreeNode[];
}
const toTreeNode = (node: FlowCategoryNode): TreeNode => {
  const kids = childrenMap.value.get(node.id) ?? [];
  return {
    id: node.id,
    label: node.name,
    children: kids.length ? kids.map(toTreeNode) : undefined,
  };
};

/**el-tree 数据：顶级分类（parentid='NONE'） */
const treeData = computed<TreeNode[]>(() =>
  (childrenMap.value.get('NONE') ?? []).map(toTreeNode),
);

/**某分类（含子分类）下可发起流程数 */
const countOf = (id: number | string): number => {
  const ids = new Set(subtreeIdsOf(String(id)));
  return props.flows.filter(f => ids.has(f.categoryid)).length;
};
const totalCount = computed(() => props.flows.length);
const uncatCount = computed(
  () => props.flows.filter(f => !f.categoryid || f.categoryid === 'NONE').length,
);

const selectAll = () => {
  selectedKey.value = 'ALL';
  emit('select', { mode: 'ALL' });
};
const selectUncat = () => {
  selectedKey.value = 'UNCAT';
  emit('select', { mode: 'UNCAT' });
};
const onNodeClick = (data: TreeNode) => {
  selectedKey.value = data.id;
  emit('select', {
    mode: 'CAT',
    ids: subtreeIdsOf(data.id),
    name: data.label,
  });
};
</script>

<style scoped>
.fct {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

/* 通用行（全部/未分类按钮 + 树节点共用视觉） */
.fct-item,
.fct-node {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 10px;
  margin: 0;
  font-size: 13px;
  line-height: 1.4;
  color: var(--el-text-color-regular);
  text-align: left;
  border: none;
  border-radius: 8px;
  background-color: transparent;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease;
}
.fct-item:hover,
.fct-node:hover {
  background-color: var(--el-fill-color-light);
}
.fct-item.is-active,
.fct-node.is-active {
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}

.fct-icon {
  flex-shrink: 0;
  font-size: 15px;
}
.fct-label {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fct-count {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.is-active .fct-count {
  color: var(--el-color-primary);
}

.fct-divider {
  height: 1px;
  margin: 8px 4px;
  background-color: var(--el-border-color-lighter);
}

/* el-tree 贴合：透明底、行高、缩进节点也填满可点区 */
.fct-tree {
  background-color: transparent;
}
.fct-tree :deep(.el-tree-node__content) {
  height: 34px;
}
.fct-tree .fct-node {
  flex: 1 1 auto;
}
</style>
