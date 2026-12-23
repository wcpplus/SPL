<template>
  <!--分类树-->
  <el-dialog v-model="dialogChooseTreeVisible" title="请选择知识分类" width="280" :append-to-body="true">
    <div class="farm2-tree" v-loading="loadingFlag" :key="componentKey" style="padding: 0px;padding-bottom: 20px;">
      <el-tree :default-expanded-keys="['NONE']" node-key="ID" :expand-on-click-node="false" :load="loadNode" lazy
        :props="defaultProps" @node-click="handleNodeClick">
        <template v-slot="{ node, data }">
          <!--此处可自定义图标-->
          <el-icon v-if="data.icon" :size="16">
            <span v-html="farmHtmlUtils.sanitizeHtml(data.icon)"></span>
          </el-icon>&nbsp;
          {{ node.label }}<span style="margin-left: 8px;color:chocolate;" v-if="data.NUM > 0" class="num">{{ data.NUM
          }}</span>
          <span v-if="(data.ALLNUM > 0) && (data.ALLNUM != data.NUM)"
            style="margin-left: 8px; color:chocolate; font-size:10px">more</span>
        </template>
      </el-tree>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResult } from '@/types/commons/DataResult';
import notice from '@/components/msg/FarmNotice';
import farmClientUtils from '@/hook/farmClientUtils';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
const dialogChooseTreeVisible = ref(false)//移动树窗口
const defaultProps = {
  children: 'children',
  label: 'NAME',
  isLeaf: 'isLeaf'
};
const componentKey = ref(0);//组件KEY，用来刷新树
const myMap = new Map();
const loadingFlag = ref(false);//加载中遮罩

const props = defineProps({
  chooseHandle: {
    type: Function, // { id: data.ID, name: data.NAME }
    required: true,
  },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//点击节点
const handleNodeClick = (data: { NAME: string, ID: string }) => {
  const node = { id: data.ID, name: data.NAME }
  props.chooseHandle(node);
  dialogChooseTreeVisible.value = false;
}
/**
 * 加载远程数据
 * @param node
 * @param resolve
 */
const loadNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  myMap.set(node.data.ID, { id: node.data.ID, node: node, resolve: resolve });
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
const openWin = (isOpen: boolean) => {
  dialogChooseTreeVisible.value = isOpen;
}
/**
 * 用于回显分类
 * @param typeids
 * @param handle
 */
const getTypes = (typeids: string[], handle: (types: Array<SkcType>) => void) => {  if (!typeids) {
    handle([]);
    return;
  }
  farmClientUtils.postList('api/wtype/types', { ids: typeids }, (list: []) => {
    const types = list as Array<SkcType>;
    handle(types);
  })
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  openWin, getTypes
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
