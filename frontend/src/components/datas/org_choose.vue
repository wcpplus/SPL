<template>
  <el-dialog v-model="isOpen" title="选择组织机构" width="min(460px, calc(100vw - 24px))" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-input v-model="filterText" placeholder="搜索机构名称" prefix-icon="Search" clearable
      style="margin-bottom: 10px;" />
    <div class="org-tree-body">
      <el-tree ref="treeRef" lazy :load="loadNode" node-key="ID" :props="treeProps"
        :default-expanded-keys="['NONE']" :expand-on-click-node="false"
        :filter-node-method="filterNode" highlight-current
        @node-click="onNodeClick">
        <template #default="{ data }">
          <span class="org-node">
            <el-icon v-if="data.ID === 'NONE'" class="org-root-icon"><HomeFilled /></el-icon>
            <span>{{ data.NAME }}</span>
            <el-tag v-if="data.ID && data.ID === currentKey" size="small" type="success"
              class="org-current">当前</el-tag>
          </span>
        </template>
      </el-tree>
    </div>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//组织机构树选择器（单选）：懒加载 api/localorg/tree；值=机构 ID
import { nextTick, ref, watch } from 'vue';
import { HomeFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';

interface OrgNode { ID: string; NAME: string; isLeaf?: boolean; icon?: string }

const props = defineProps({
  /**选中回调 {id,name} */
  choosehandle: { type: Function, required: true },
});

const isOpen = ref(false);
const treeRef = ref();
const filterText = ref('');
const currentKey = ref('');
const treeProps = { label: 'NAME', children: 'children', isLeaf: (d: OrgNode) => !!d.isLeaf };

/**懒加载节点：根（无 parentid）返回虚拟根 NONE；其余按 PARENTID 查子节点 */
const loadNode = (node: { data: OrgNode }, resolve: (data: unknown) => void) => {
  const rules: { key: string; value: string; compara: string }[] = [];
  if (node.data && node.data.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/localorg/tree', { rules })
    .then((result: DataResult) => resolve(result.data))
    .catch(() => resolve([]));
};

const openWin = (show: boolean, selectedId?: string) => {
  isOpen.value = show;
  if (show) {
    filterText.value = '';
    currentKey.value = selectedId || '';
  }
};

const onNodeClick = (data: OrgNode) => {
  //虚拟根不可选（仅作树顶）；点其余机构即选中关闭
  if (!data.ID || data.ID === 'NONE') return;
  props.choosehandle({ id: data.ID, name: data.NAME });
  isOpen.value = false;
};

/**前端过滤仅作用于已加载节点（懒加载树，搜索深度有限——提示轻量） */
watch(filterText, (val) => {
  nextTick(() => treeRef.value?.filter(val));
});
const filterNode = (value: string, data: OrgNode) =>
  !value || (data.NAME || '').includes(value);

defineExpose({ openWin });
</script>
<style scoped>
.org-tree-body {
  min-height: 220px;
  max-height: 52vh;
  overflow-y: auto;
  background-color: #ffffff;
  padding: 12px;
  border-radius: 4px;
}
.org-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.org-root-icon {
  color: var(--el-color-primary);
}
.org-current {
  flex-shrink: 0;
}
</style>
