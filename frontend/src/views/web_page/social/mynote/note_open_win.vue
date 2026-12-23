<template>
  <el-dialog v-model="winOpenIsRef" width="500" style="background-color: var(--el-farms-win-bg-color);padding: 0px;">
    <Note_list :content-height="450" :link-func-title="props.linkFuncTitle" :link-func-handle="props.linkFuncHandle"
      ref="notesRef">
    </Note_list>
    <br /><br />
  </el-dialog>
</template>
<script setup lang="ts">
import { nextTick, ref } from 'vue';
import Note_list from './note_list.vue';
const winOpenIsRef = ref(false);
const notesRef = ref();
const props = defineProps({
  linkFuncHandle: {// linkFuncHandle和linkFuncTitle同时存在才有意义，linkFuncTitle为功能按钮名称，linkFuncHandle接收两个参数，知识名称和知识id
    type: Function,
    required: false,
  },
  linkFuncTitle: {//
    type: String,
    required: false,
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const openWin = (isOpen: boolean) => {
  winOpenIsRef.value = isOpen;
}
const creatNote = (html: string) => {
  winOpenIsRef.value = true;
  nextTick(() => {
    notesRef.value.creatNote(html, (isSave: boolean) => {
      if (!isSave) {
        winOpenIsRef.value = false;
      }
    });
  });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

// 暴露方法给父组件
defineExpose({
  openWin,
  creatNote
});
</script>
<style scoped></style>
