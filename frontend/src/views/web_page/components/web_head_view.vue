<template><!--知识浏览页面的head-->
  <div style="" class="skc-sticky-header">
    <div style="max-width: 1200px;margin: auto;" :style="{ maxWidth: props.isWideModel ? '' : '1200px' }">
      <div style="flex-grow: 1; display: flex; justify-content: center; align-items: center;">
        <!-- 左侧固定宽度 -->
        <div style="width: 200px; margin-top: -10px; ">
          <mini_logo></mini_logo>
        </div>
        <div style="flex-grow: 1;"></div>
        <!-- 右侧固定宽度 -->
        <div style="padding-right: 8px ;">
          <web_head></web_head>
        </div>
      </div>
    </div>
  </div>
  <div style="height: 58px;width: 100%;"></div>
</template>
<script setup lang="ts">
import mini_logo from '../know/components/mini_logo.vue';
import web_head from './web_head_tools.vue';

const props = defineProps({
  activeMenuKey: {//HOME,KNOW,PLANS,COURSES,EXAM,TASK,
    type: String,
    required: false,
  },
  isWideModel: {
    type: Boolean,
    required: false,
    default: false,
  },
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

</script>
<style scoped>
.skc-sticky-header {
  padding-top: 5px;
  height: 54px;
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: 1000;
  background: white;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.05);
}
</style>
