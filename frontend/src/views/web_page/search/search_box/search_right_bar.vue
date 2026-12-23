<template>
  <!--
  知识检索侧边栏
  -->
  <div v-if="props.showOpenButton && !isMobile" class="toggle-button">
    <el-button color="var(--el-skc-theme-h-color)" @click="openSearchBox" type="primary"
      style="cursor: pointer;width: 50px;height: 50px;" icon="Search" circle size="large" />
  </div>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="400px" style="background-color: var(--el-farms-win-bg-color);">
    <search_min_box :know-id="props.knowId" ref="searchBoxRef" :link-func-handle="props.linkFuncHandle"
      :link-func-title="props.linkFuncTitle">
    </search_min_box>
  </el-drawer>
</template>
<script setup lang="ts">
import search_min_box from './search_min_box.vue';
import { computed, nextTick, reactive, ref } from 'vue';
import { useDeviceStore } from '@/store/useDeviceStore';
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const deviceStore = useDeviceStore();
const searchBoxRef = ref();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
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
  knowId: {//
    type: String,
    required: false,
  },
  showOpenButton: {//
    type: Boolean,
    required: false,
    default: false
  },
  defaultSearchWord: {//
    type: String,
    required: false,
  },
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 打开检索框
 */
const openSearchBox = () => {
  openWin(true);
}

/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean, word?: string) => {
  formCtrl.isDrawerOpen = isOpen;
  const selection = window.getSelection();
  if (selection && selection.toString().trim() !== '') {
    const domWord = selection.toString();
    if (domWord && !word) {
      word = domWord;
    }
  } else {
    if (props.defaultSearchWord) {
      word = props.defaultSearchWord
    }
  }
  if (word) {
    nextTick(() => {
      searchBoxRef.value.setWord(word);
    });
  }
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
  right: 20px;
  width: 50px;
  height: 40px;
  opacity: 1;
  z-index: 888;
  opacity: 0.7;

  /* 确保按钮在抽屉层之上 */
  img {
    width: 46px;
    height: 46px;
    cursor: pointer;
    margin-right: 8px;
  }

  img:hover {
    opacity: 1;
  }
}

.toggle-button:hover {
  opacity: 0.7;
}
</style>
