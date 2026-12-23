<template>
  <!--移动分组：项目内组树选目标聚合组（评价组/自身/子孙不可选）-->
  <el-dialog v-model="isOpen" title="移动分组到" width="420px" append-to-body
    :close-on-click-modal="false">
    <el-tree ref="treeRef" :data="treeData" node-key="nodeKey" :props="{ label: 'name' }"
      :default-expanded-keys="expandedKeys" highlight-current check-strictly
      :expand-on-click-node="false" :current-node-key="''" class="move-tree"
      @node-click="onNodeClick">
      <template #default="{ data }">
        <span :class="{ 'is-disabled-target': data.disableTarget }">
          <el-icon v-if="data.isRoot"><Lock /></el-icon>
          <el-icon v-else-if="isEvalLikeGroup(data.grouptype)"><Document /></el-icon>
          <el-icon v-else><FolderOpened /></el-icon>
          <span class="move-node-name">{{ data.name }}</span>
          <el-tag size="small" effect="plain" type="info">{{ GROUP_TYPE_NAME[data.grouptype] }}</el-tag>
        </span>
      </template>
    </el-tree>
    <template #footer>
      <el-button @click="isOpen = false">取消</el-button>
      <el-button type="primary" :disabled="!target" @click="confirmMove">移动到「{{ target?.name }}」</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//只允许移动到聚合组：评价组节点/源自身/源子孙 disableTarget（后端同样拦截）
import { nextTick, ref } from 'vue';
import { FolderOpened, Document, Lock } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { GROUP_TYPE_NAME, isEvalLikeGroup, type GroupNode } from '../utils/perfproject';

interface TreeNode extends GroupNode {
  nodeKey: string;
  children?: TreeNode[];
  isRoot: boolean;
  disableTarget: boolean;
}

const emit = defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const treeRef = ref();
const treeData = ref<TreeNode[]>([]);
const expandedKeys = ref<string[]>([]);
const sourceId = ref('');
const target = ref<TreeNode | null>(null);

/**组 nested 树（同父按 SORTCODE）*/
const buildTree = (groups: GroupNode[]): TreeNode[] => {
  const map = new Map<string, TreeNode>();
  const nodes: TreeNode[] = groups.map((g) => ({
    ...g, nodeKey: 'g:' + g.id, children: [], isRoot: g.parentid === 'NONE', disableTarget: false,
  }));
  const roots: TreeNode[] = [];
  nodes.forEach((n) => {
    map.set(n.id, n);
  });
  //标记禁用：源自身+子孙（treecode 前缀）
  const source = groups.find((g) => g.id === sourceId.value);
  nodes.forEach((n) => {
    if (source && (n.id === source.id || n.treecode.startsWith(source.treecode))) {
      n.disableTarget = true;
    }
    if (isEvalLikeGroup(n.grouptype)) {
      n.disableTarget = true;//环评组/共评组必为叶，不能当父
    }
  });
  nodes.forEach((n) => {
    if (n.parentid === 'NONE' || !map.has(n.parentid)) {
      roots.push(n);
    } else {
      map.get(n.parentid)!.children!.push(n);
    }
  });
  const sortRec = (list: TreeNode[]) => {
    list.sort((a, b) => a.sortcode - b.sortcode);
    list.forEach((n) => sortRec(n.children || []));
  };
  sortRec(roots);
  return roots;
};

const openWin = (groups: GroupNode[], source: GroupNode) => {
  sourceId.value = source.id;
  target.value = null;
  treeData.value = buildTree(groups);
  expandedKeys.value = treeData.value.map((n) => n.nodeKey);
  isOpen.value = true;
  nextTick(() => treeRef.value?.setCurrentKey(''));
};

const onNodeClick = (data: TreeNode) => {
  if (data.disableTarget) {
    notice.byError(isEvalLikeGroup(data.grouptype) ? '只能移动到聚合组下' : '不能移动到自身或其子组下');
    return;
  }
  target.value = data;
};

const confirmMove = () => {
  if (!target.value) { return; }
  ElMessageBox.confirm(`确认移动到「${target.value.name}」下？`, '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/perfgroup/move', RequestTypeEnum.put, null,
        { ids: [sourceId.value], id: target.value!.id })
        .then(() => {
          notice.bySuccess('移动成功');
          isOpen.value = false;
          emit('saved');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    })
    .catch(() => { });
};

defineExpose({ openWin });
</script>
<style scoped>
.move-tree {
  max-height: 420px;
  overflow: auto;
}

.move-node-name {
  margin: 0 6px;
}

.is-disabled-target {
  color: var(--el-text-color-placeholder);
  cursor: not-allowed;
}
</style>
