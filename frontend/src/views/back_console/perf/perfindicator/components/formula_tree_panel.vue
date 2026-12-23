<template>
  <!--公式变量树面板（2026-11-27 抽出，六场景公式弹窗与工作流连线公式构造共用）：搜索+分组树+空态。
      纯展示/选择件——分组点击只展开，叶子点击 emit leaf-click（是否关窗、如何插入由宿主决定），
      perf_formula_editor_dialog（连点不关窗）等宿主共用。-->
  <div class="formula-tree-panel" :style="maxHeight ? { maxHeight } : undefined">
    <el-input v-model="filterText" placeholder="搜索函数 / 参数名称 / 说明"
      prefix-icon="Search" clearable class="ftp-search" />
    <div class="ftp-body">
      <el-tree ref="treeRef" :data="groups" node-key="id" :props="treeProps" default-expand-all
        :filter-node-method="filterNode" :expand-on-click-node="true" @node-click="onNodeClick">
        <template #default="{ data }">
          <span v-if="data.group" class="formula-node" :class="{ 'formula-node--disabled': data.disabled }">
            <el-icon class="group-icon"><Folder /></el-icon>
            <span class="group-label">{{ data.label }}</span>
          </span>
          <span v-else class="formula-node formula-leaf" :class="{ 'formula-leaf--disabled': data.disabled }">
            <span class="leaf-label">{{ data.label }}</span>
            <code class="leaf-code" :title="data.insertText">{{ data.insertText }}</code>
            <span class="leaf-desc" :title="data.desc">{{ data.desc }}</span>
          </span>
        </template>
      </el-tree>
      <el-empty v-if="visibleLeafCount === 0" description="无匹配项" :image-size="60" />
    </div>
  </div>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//公式变量树面板：树数据完全由宿主按语境构造（formula/group/row/ENTER 四种方言皆可），
//本件不感知变量语义，只负责过滤、展开、叶子点击。
import { computed, nextTick, ref, watch } from 'vue';
import { Folder } from '@element-plus/icons-vue';

/**树节点：group=true 为分组（可嵌套，点击只展开），否则为叶子（点击整段上抛） */
export interface FormulaNode {
  id: string;
  group?: true;
  label: string;
  insertText?: string;
  desc?: string;
  children?: FormulaNode[];
  /**禁用=结构上不可引用；叶子点击不上抛，分组仍可展开查看 */
  disabled?: boolean;
}

const props = defineProps<{
  /**宿主构造的变量树（任意方言，结构同构即可）*/
  groups: FormulaNode[];
  /**面板最大高度（薄壳弹窗无定高父容器时传如 52vh 约束滚动；固定高链条场景不传，靠 height:100%）*/
  maxHeight?: string;
}>();
const emit = defineEmits<{ (e: 'leaf-click', insertText: string): void }>();

const filterText = ref('');
const treeRef = ref();
const treeProps = { label: 'label', children: 'children' };

watch(filterText, (val) => {
  nextTick(() => treeRef.value?.filter(val));
});

const leafVisible = (data: FormulaNode, value: string): boolean => {
  if (!value) return true;
  return !!data.label?.includes(value) || !!data.insertText?.includes(value)
    || !!data.desc?.includes(value);
};

/**组可见=任一叶子后代命中（嵌套树递归） */
const nodeMatches = (data: FormulaNode, value: string): boolean =>
  data.group ? (data.children || []).some((c) => nodeMatches(c, value)) : leafVisible(data, value);

const filterNode = (value: string, data: FormulaNode): boolean => nodeMatches(data, value);

/**当前搜索词下实际可见的叶子数：不能用原始叶子总数，否则过滤空结果时不显示 el-empty*/
const countVisibleLeaves = (data: FormulaNode, keyword: string): number => {
  if (data.group) {
    return (data.children || []).reduce((n, child) => n + countVisibleLeaves(child, keyword), 0);
  }
  return leafVisible(data, keyword) ? 1 : 0;
};
const visibleLeafCount = computed(() =>
  props.groups.reduce((n, g) => n + countVisibleLeaves(g, filterText.value), 0));

/**叶子点击=整段上抛（关不关窗宿主定）；分组节点点击只做展开；禁用叶子不上抛 */
const onNodeClick = (data: FormulaNode) => {
  if (data.group || data.disabled) return;
  if (data.insertText) { emit('leaf-click', data.insertText); }
};

/**开窗重置：清搜索词与树过滤态（宿主每次 openWin 调用，防跨开窗残留）*/
const resetFilter = () => {
  filterText.value = '';
  nextTick(() => treeRef.value?.filter(''));
};
defineExpose({ resetFilter });
</script>
<style scoped>
/*根容器吃满宿主给的弹性高度，搜索固定、树体独立滚动（flex min-height/min-width:0 纪律）*/
.formula-tree-panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  height: 100%;
}
.ftp-search {
  flex: none;
  margin-bottom: 10px;
}
.ftp-body {
  flex: 1;
  min-width: 0;
  min-height: 0;
  /*长模板代码走节点内省略号，禁止撑出横向滚动条（纵向滚动不变）*/
  overflow-x: hidden;
  overflow-y: auto;
  background-color: #ffffff;
  padding: 12px 16px;
  border-radius: 4px;
}
/*收窄链条：el-tree 每层直接子项默认 min-width:auto，会被长内容撑爆，层层显式置 0。
  关键漏网层=.el-tree-node__label（flex:1 但默认 min-width:auto，不收窄则叶子 width:100% 失效）*/
.ftp-body :deep(.el-tree),
.ftp-body :deep(.el-tree-node),
.ftp-body :deep(.el-tree-node__content),
.ftp-body :deep(.el-tree-node__label) {
  min-width: 0;
}

.formula-node {
  display: inline-flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  max-width: 100%;
}

.group-icon {
  color: var(--el-text-color-secondary);
}

.group-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.formula-leaf {
  margin: -3px 0;
  padding: 5px 8px;
  border-radius: 4px;
  cursor: pointer;
  width: calc(100% - 16px);
  min-width: 0;
}

.formula-leaf:hover {
  background: var(--el-fill-color-light);
}

/*禁用节点：灰化+禁止光标，hover 不给可点反馈*/
.formula-leaf--disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.formula-leaf--disabled:hover {
  background: transparent;
}

.formula-node--disabled .group-label {
  color: var(--el-text-color-placeholder);
  font-weight: 500;
}

.leaf-label {
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--el-text-color-regular);
}

.leaf-code {
  flex: none;
  min-width: 0;
  max-width: 45%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  color: var(--el-color-primary);
}

.leaf-desc {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
