<template>
  <el-dialog v-model="formCtrl.isDrawerOpen" width="500" style="background-color: var(--el-farms-win-bg-color);padding: 0px;">
    <search_min_box :height="300"
    :link-func-handle="props.linkFuncHandle"
    :link-func-title="props.linkFuncTitle">
    </search_min_box>
    <br /><br />
  </el-dialog>
</template>
<script setup lang="ts">
import search_min_box from './search_min_box.vue';
import { reactive } from 'vue';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
const props = defineProps({
  linkFuncHandle: {// linkFuncHandle和linkFuncTitle同时存在才有意义，linkFuncTitle为功能按钮名称，linkFuncHandle接收两个参数，知识名称和知识id
    type: Function,
    required: false,
  },
  linkFuncTitle: {//
    type: String,
    required: false,
  },
  showOpenButton: {//
    type: Boolean,
    required: false,
    default: false
  },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>


/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 暴露方法给父组件
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */


.toggle-button {
  position: fixed;
  top: calc(100vh - 180px);
  right: 18px;
  width: 50px;
  height: 40px;
  opacity: 0.3;
  z-index: 888;

  /* 确保按钮在抽屉层之上 */
  img {
    width: 46px;
    height: 46px;
    cursor: pointer;
    margin-right: 8px;
  }

  img:hover {
    opacity: 0.9;
  }
}

.toggle-button:hover {
  opacity: 0.9;
}
</style>
