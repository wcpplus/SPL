<template>
  <!--移动机构表单-->
  <el-dialog v-model="dialogMoveTreeVisible" title="请选择知识分类" width="280" :append-to-body="true">
    <Data_tree :treeReloadMittKey="PageEvent.data_do_reload_tree_node" :isShowCtrl="false"
      loadTreeUrl="api/skctype/tree" :chooseNodeMittKey="'moveTreeChooseNode'">
    </Data_tree>
  </el-dialog>
</template>
<script setup lang="ts">
import { onBeforeMount, onMounted, provide, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import Data_tree from '@/components/datas/data_tree.vue';
import mitt from 'mitt';
const dialogMoveTreeVisible = ref(false)//移动树窗口
const eventBus = mitt();//事件总线
const props = defineProps({
  chooseHandle: {
    type: Function,//NAME: string, ID: string
    required: true,
  },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const openWin = () => {
  dialogMoveTreeVisible.value = true;
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  openWin,
});
onMounted(() => {
  eventBus.on('moveTreeChooseNode', (row) => {
    const node = (row as { NAME: string, ID: string });//用户点击移动树
    props.chooseHandle(node.ID, node.NAME)
    dialogMoveTreeVisible.value = false;
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
