<template>
  <div style="background-color: var(--el-farms-win-bg-color);">
    <ai_view ref="aiRef" :shortcuts-keys="['TRANSLATE','ABSTRACT']" :show-head="true"
      persist-conversation :app-key="appKey || undefined"></ai_view>
  </div>
</template>
<script setup lang="ts">
import ai_view from './ai_view.vue';
import { onMounted, onUnmounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import type { SendMsg } from '@/types/ai/SendMsg';
const route = useRoute();
const aiRef = ref();
const windowHeight = ref(window.innerHeight - 210);
const routWord = ref('');
/** 指定智能应用（移动门户 AI 悬浮钮 /aimin?appkey= 透传；空串走 ai_view 默认应用）。
 * 必须 setup 同步读参：onMounted 才赋值会让 ai_view 先按默认应用初始化、prop 变化再重置会话二次初始化 */
const appKey = ref((route.query.appkey as string) || '');
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const updateWindowSize = () => {
  windowHeight.value = window.innerHeight - 210;
};

// 在组件挂载时添加事件监听器
onMounted(() => {
  window.addEventListener('resize', updateWindowSize);
  if (route.query.word) {
    routWord.value = route.query.word as string;
    const msg = { userMsg: routWord.value } as SendMsg;
    aiRef.value.sendMsgByMsg(msg);
  }
});

// 在组件卸载时移除事件监听器
onUnmounted(() => {
  window.removeEventListener('resize', updateWindowSize);
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
