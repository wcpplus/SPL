<template>
  <span v-if="props.info">
    &nbsp;&nbsp;&nbsp;&nbsp;
    <b>访问量</b>：{{ props.info?.visitnum }}人次
  </span>
  <!-- 评价分数：仅展示知识平均得分，不再支持点击打分；
       打分入口保留在右侧工具栏 know_tools_bar.vue 的"评分"按钮中。 -->
  <span v-if="props.info">
    &nbsp;&nbsp;&nbsp;&nbsp; <b>评价</b>：
    <el-rate v-if="hasEvalRef" :title="pointRef * 2 + '分'" disabled :model-value="pointRef" :max="5" size="small" />
    <span v-else>未评价</span>
  </span>
</template>
<script setup lang="ts">
import type { SocialInfo } from "@/types/knows/SocialInfo";
import { computed, type PropType } from "vue";
const props = defineProps({
  info: {
    type: Object as PropType<SocialInfo>, // 使用 PropType 明确指定复杂类型
    required: false
  }
});
const hasEvalRef = computed(() => {
  return !!props.info && props.info.evalunum > 0;
});
const pointRef = computed(() => {
  return hasEvalRef.value ? (Math.floor(props.info!.evalusum / props.info!.evalunum) / 2) : 0;
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
