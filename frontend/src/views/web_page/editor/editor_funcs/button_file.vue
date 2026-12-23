<template>
  <el-dropdown-item icon="Paperclip" @click="openForm()">插入附件</el-dropdown-item>
  <el-dialog append-to-body v-model="isOpenWin" title="插入附件" width="500" style="max-width: 95%;">
    <file_upload_box :error-handle="imgErrorHandle" :updating-handle="imgUpdatingHandle" :multiple="true"
      :success-handle="imgSuccessHandle" model="FILE">
    </file_upload_box>
  </el-dialog>
</template>
<script setup lang="ts">
import type { DataResponse } from "@/types/commons/DataResponse";
import file_upload_box from "@/views/system/resourcefile/components/file_upload_box.vue";
import { Editor } from "@tiptap/vue-3";
import { ref } from "vue";
import notice from '@/components/msg/FarmNotice';




const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  }
});
const isOpenWin = ref(false);
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>


const imgErrorHandle = (msg: { message: string }) => {
  notice.byError(msg.message);
}
const imgSuccessHandle = (response: DataResponse, remaining: number = 0) => {
  const img = response.data as { id: string, filename: string, title: string };
  insertImg('/icon/file.png', img.title, img.id);
  if (remaining <= 0) {
    isOpenWin.value = false;
  }
}
const imgUpdatingHandle = () => {
  //alert('图片上传中...');
}


const openForm = () => {
  isOpenWin.value = true;
}



const insertImg = (src: string, title: string, fileid: string) => {
  props.editor.chain().focus().insertContent([
    {
      type: 'paragraph', // 插入一个空段落
      content: [], // 空内容表示空白行
    }, {
      type: 'file', // 这里的 'file' 是您在自定义节点中定义的 name
      attrs: {
        src,
        fileid,
        text: title,
      },
    }, {
      type: 'paragraph', // 插入一个空段落
      content: [], // 空内容表示空白行
    },
  ]).run();
}
const call = () => {
  openForm();
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  call,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */

.editor-button-bar .el-button {
  width: 42px;
  height: 42px;
  margin: 1px;
  border-color: #f4f4f5;
}

.editor-button-bar .el-dropdown {
  border: 0px solid #f4f4f5;
}
</style>
