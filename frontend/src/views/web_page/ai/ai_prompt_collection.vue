<template>
  <!--提示词收藏夹功能-->
  <el-popover class="box-item" ref="popoverRef" placement="top" width="250" v-if="props.isShowButton" trigger="click"
    @before-enter="loadPropt">
    <div class="skc-collection-box">
      <div v-if="promptsArray.length <= 0" style="color: #999999;">
        <el-icon style="top: 2px;"><InfoFilled /></el-icon>&nbsp;暂无内容，请收藏用户提示词
      </div>
      <div class="skc-collection-node" v-for="node, index in promptsArray" :key="index" :title="node">
        <div class="skc-content" @click="clickPrompt(node)">{{ node }}</div>
        <div class="skc-button"> <el-button type="danger" link icon="Delete" size="small" circle
            @click="delPrompt(index)" /></div>
      </div>
    </div>
    <template #reference>
      <el-button type="primary" size="small" link>
        收藏指令
      </el-button>
    </template>
  </el-popover>
</template>
<script setup lang="ts">

import notice from '@/components/msg/FarmNotice';
import { reactive, ref } from 'vue';
const props = defineProps({
  isShowButton: {
    type: Boolean,
    required: true,
  }, chooseHandle: {
    type: Function,
    required: false,
  }
});
const promptsArray = reactive([]);
const popoverRef = ref();
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

/**
 * 加载提示词
 */
const loadPropt = () => {
  const existingPrompts = localStorage.getItem('skc_prompts');
  promptsArray.length = 0;
  Object.assign(promptsArray, existingPrompts ? JSON.parse(existingPrompts) : [])
}

const clickPrompt = (str: string) => {
  popoverRef.value.hide();
  if (props.chooseHandle) {
    props.chooseHandle(str);
  }
}

/**
 * 删除一个条目
 * @param index
 * @returns
 */
const delPrompt = (index: number) => {
  // 从 localStorage 获取已有数据
  const existingPrompts = localStorage.getItem('skc_prompts');
  if (!existingPrompts) return;
  const promptsArray: string[] = JSON.parse(existingPrompts);
  // 删除指定索引的项
  if (index >= 0 && index < promptsArray.length) {
    promptsArray.splice(index, 1); // 删除一个元素
    // 更新回 localStorage
    localStorage.setItem('skc_prompts', JSON.stringify(promptsArray));
  }
  loadPropt();
};

/**
 * 存储提示词
 * @param prompt
 */
const savePrompt = (prompt: string) => {
  // 从 localStorage 获取已有数据，或初始化为空数组
  const existingPrompts = localStorage.getItem('skc_prompts');
  let promptsArray: string[] = existingPrompts ? JSON.parse(existingPrompts) : [];
  // 将新 prompt 添加到数组开头（或 push 到末尾，按需）
  promptsArray.unshift(prompt); // 添加到最前面
  // 限制最多 10 条
  if (promptsArray.length > 10) {
    promptsArray = promptsArray.slice(0, 10);
  }
  // 存回 localStorage
  localStorage.setItem('skc_prompts', JSON.stringify(promptsArray));
  notice.byInfo('已收藏提示词');
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({ savePrompt })
</script>
<style scoped>
/* 样式可以根据需要添加 */
.skc-collection-box {
  .skc-collection-node {
    display: flex;
    margin: 5px;

    .skc-content {
      white-space: nowrap;
      /* 禁止换行 */
      overflow: hidden;
      /* 隐藏溢出内容 */
      text-overflow: ellipsis;
      /* 溢出部分用省略号代替 */
      flex-grow: 1;
      /* 撑满剩余空间 */
    }

    .skc-content:hover {
      color: #f67c7c;
      cursor: pointer;
    }

    .skc-button {
      padding-left: 4px;
      margin-top: -2px;
      flex-shrink: 0;
    }
  }
}
</style>
