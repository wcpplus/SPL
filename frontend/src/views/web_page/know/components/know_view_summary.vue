<template>
  <!--知识摘要-->
  <div v-if="props.summary" class="summary">
    <span style="font-weight: 700;">&nbsp;&nbsp;<el-icon>
        <ChatLineSquare />
      </el-icon> 摘要:&nbsp;&nbsp;</span> {{ props.summary }}
  </div>
</template>
<script setup lang="ts">
const props = defineProps({
  summary: {
    type: String,
    required: false,
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
.summary {
  border-radius: 20px;
  background-color:var(--el-skc-theme-gray-color);
  padding: 20px;
  margin: 20px;
  font-size: 0.9em;
  opacity: 0.6;
  line-height: 2em;

}
</style>
