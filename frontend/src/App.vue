<template>
  <RouterView />
  <!-- 全局 AI 侧边栏，通过 useAiDrawerStore 驱动，任何页面均可唤醒 -->
  <Ai_right_bar command="APP_QA_DEFAULT" :standalone="true"></Ai_right_bar>
  <!-- 全局任务办理弹窗（v0.18.0 F3），通过 useTaskRunStore 驱动，消息/门户等任意页面均可唤醒 -->
  <Task_run_dialog />
</template>
<script setup lang="ts">
import { RouterView } from 'vue-router';
import Ai_right_bar from '@/views/web_page/ai/ai_right_bar.vue';
import Task_run_dialog from '@/components/frame/task_run_dialog.vue';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>



//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
