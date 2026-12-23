<template>
  <div class="skc_knowview_type">
    <el-tree :key="treeInnerKeyRef" v-loading="loadingFlag" ref="treeRef" :highlight-current="true" :indent="10"
      :default-expanded-keys="expandedKeysRef" node-key="ID" :expand-on-click-node="false" :load="loadNode" lazy
      :props="defaultProps" @node-click="handleNodeClick">
      <template v-slot="{ node, data }">
        <div :class="'level' + data.LEVEL">
          <el-icon style="margin-right: 8px;" v-if="data.LEVEL == '1'">
            <Menu />
          </el-icon>
          <span class="tree-node-label" :title="node.label">{{ node.label }}</span>
          <span v-if="data.NUM > 0" class="num">{{ data.NUM }}</span>
          <span v-if="(data.ALLNUM > 0) && (data.ALLNUM != data.NUM)" class="num" style="font-size:10px">more</span>
        </div>
      </template>
    </el-tree>
  </div>
</template>
<script setup lang="ts">
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import { nextTick, onMounted, ref } from 'vue';
const loadingFlag = ref(false);//加载中遮罩
const treeRef = ref();
const props = defineProps({
  clickHandle: {
    type: Function,
    required: true
  },
  cTypeIds: {
    type: Array<string>,
    required: false
  }
});
const defaultProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf'
}
const treeInnerKeyRef = ref(0);//树重建 key：refresh 时自增触发重挂载
const expandedKeysRef = ref<string[]>([...(props.cTypeIds || [])]);//默认展开节点：初始为当前分类路径，refresh 时记录实际展开的节点
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
/**
 * 加载远程数据
 * @param node
 * @param resolve
 */
const loadNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const theRules = [];
  if (node.data.ID) {
    theRules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/wtype/tree', { rules: theRules }, loadingFlag)
    .then((remoteResult: DataResult) => {
      resolve(remoteResult.data);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}
//点击节点
const handleNodeClick = (data: { NAME: string, ID: string, STATE: string }) => {
  props.clickHandle(data.ID, data.NAME);
}


const setCurrentKey = (typeId: string) => {
  treeRef.value.setCurrentKey();
  treeRef.value.setCurrentKey(typeId);
}
/**
 * 刷新树数据：重建前记录当前展开的节点与选中节点，重建后恢复（数据重新拉取，展开/选中状态不变）
 */
const refresh = () => {
  const store = treeRef.value?.store;
  const currentKey = treeRef.value?.getCurrentKey();
  if (store) {
    const keys = Object.values(store.nodesMap as Record<string, { expanded: boolean, key: string }>)
      .filter((node) => node.expanded)
      .map((node) => node.key);
    expandedKeysRef.value = Array.from(new Set([...keys, ...(props.cTypeIds || [])]));
  }
  treeInnerKeyRef.value++;
  nextTick(() => {
    if (currentKey) {
      treeRef.value?.setCurrentKey(currentKey);
    }
  });
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
onMounted(() => {
  if (props.cTypeIds) {
    treeRef.value.setCurrentKey(props.cTypeIds[props.cTypeIds.length - 1]);
  }
});
// 暴露方法给父组件
defineExpose({
  setCurrentKey,
  refresh,
});
</script>
<style>
.skc_knowview_type {
  .el-tree-node__content {
    height: 43px;
    overflow: hidden;
  }

  .el-tree-node__label {
    overflow: hidden;
    min-width: 0;
  }

  .tree-node-label {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .el-tree-node__expand-icon {
    color: var(--el-tree-expand-icon-color);
    cursor: pointer;
    font-size: 1.5em;
  }

  [class^="level"] {
    overflow: hidden;
    display: flex;
    align-items: center;
    font-size: 13px;
  }

  .level1 {
    height: 50px;
    font-size: 14px;
    font-weight: 600;
    color: var(--el-menu-text-color);
    display: flex;
    align-items: center;
    overflow: hidden;
  }

  .level2 {
    font-size: 14px;
  }

  .is-current>.el-tree-node__content {
    color: #f3616d;
  }

  .is-current .level1 {
    color: #f3616d;
  }

  .num {
    flex-shrink: 0;
    color: #f3616d;
    margin-left: 4px;
    padding-right: 8px;
  }
}
</style>
