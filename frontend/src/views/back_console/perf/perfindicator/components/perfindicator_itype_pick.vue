<template>
  <!--指标分类归属：全量 /map 数据塞树形下拉（多选；check-strictly=归属正交，勾父不含子；
      filterable 按名称过滤；el-tree-select 内部在树实例就绪时自动按 v-model 回显勾选，异步数据可靠）-->
  <el-tree-select v-model="checked" :data="treeData" :props="{ label: 'NAME', children: 'children' }"
    node-key="ID" multiple show-checkbox check-strictly filterable clearable default-expand-all
    collapse-tags collapse-tags-tooltip :render-after-expand="false"
    placeholder="可多选分类，输入名称过滤" empty-text="暂无分类，可先在左侧维护"
    popper-class="itype-pick-popper" v-loading="loadingFlag" style="width: 100%;" />
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标表单·分类归属树形下拉。不用懒加载 Data_tree：未加载层不在 el-tree store，勾选回显不可靠
import { computed, onMounted, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import type { ItypeMapRow } from '../utils/perfindicator';

interface ItypeTreeNode extends ItypeMapRow {
  children?: ItypeTreeNode[];
}

const props = defineProps<{ modelValue: string[] }>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string[]): void }>();

/**v-model 双向：check-strictly+multiple 下值即全部勾选 ID（含勾中的父节点） */
const checked = computed({
  get: () => props.modelValue || [],
  set: (v) => emit('update:modelValue', (v as string[]) || []),
});

const loadingFlag = ref(false);
const treeData = ref<ItypeTreeNode[]>([]);

/**扁平行组树（PARENTID 缺失的为根） */
const buildTree = (rows: ItypeMapRow[]): ItypeTreeNode[] => {
  const map = new Map<string, ItypeTreeNode>();
  rows.forEach((r) => map.set(r.ID, { ...r }));
  const roots: ItypeTreeNode[] = [];
  map.forEach((node) => {
    const parent = node.PARENTID && node.PARENTID !== 'NONE' ? map.get(node.PARENTID) : undefined;
    if (parent) {
      (parent.children = parent.children || []).push(node);
    } else {
      roots.push(node);
    }
  });
  return roots;
};

const loadData = () => {
  loadingFlag.value = true;
  farm2Request.search('api/perfitype/map', {})
    .then((result: DataResult) => {
      treeData.value = buildTree((result.data || []) as unknown as ItypeMapRow[]);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

onMounted(loadData);

defineExpose({ reload: loadData });
</script>
<style>
/*下拉面板 teleport 到 body，scoped 选不中；el-tree-select 默认树不限高，这里限高滚动*/
.itype-pick-popper .el-tree {
  max-height: 300px;
  overflow: auto;
}
</style>
