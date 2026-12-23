<template>
  <!-- 全局任务办理弹窗（v0.18.0 F3 件④）：useTaskRunStore 驱动，
       消息/门户待办卡等任意页面唤起，原地浮窗办理不跳转 -->
  <Flow_task_dialog ref="taskDialogRef" @saved="onSaved" @closed="taskRunStore.close()" />
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//App.vue 挂载一次；watch store.triggerId 转调现有 Flow_task_dialog.openWin(taskid)
//（弹窗自带属主/状态校验，任务不存在或已办结提示错误）。办理/关闭后 store 复位。
import { ref, watch } from 'vue';
import Flow_task_dialog from '@/views/flowcenter/flowtask/components/flow_task_dialog.vue';
import { useTaskRunStore } from '@/store/useTaskRunStore';

const taskRunStore = useTaskRunStore();
const taskDialogRef = ref();

watch(() => taskRunStore.triggerId, () => {
  if (taskRunStore.taskid) {
    taskDialogRef.value?.openWin(taskRunStore.taskid);
  }
});

const onSaved = () => {
  //办理完成：先广播 savedTick（唤起方如门户列表据此重查），再复位开关态
  //（弹窗由其内部 saved 流程自行收口）
  taskRunStore.markSaved();
  taskRunStore.close();
};
</script>
