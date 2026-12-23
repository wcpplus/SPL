<template>
  <el-dropdown-item icon="VideoPlay" @click="openForm()">插入视频</el-dropdown-item>
  <el-dialog append-to-body v-model="isOpenWin" title="视频上传" width="500" style="max-width: 90%;">
    <file_upload_box :error-handle="imgErrorHandle" :updating-handle="imgUpdatingHandle" :multiple="false"
      :success-handle="imgSuccessHandle" model="VEDIO">
    </file_upload_box>
  </el-dialog>
</template>
<script setup lang="ts">
import type { DataResponse } from "@/types/commons/DataResponse";
import file_upload_box from "@/views/system/resourcefile/components/file_upload_box.vue";
import { Editor } from "@tiptap/vue-3";
import { ref } from "vue";
import notice from '@/components/msg/FarmNotice';
import Farm2Request from "@/service/remoteRequests/Farm2Request";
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
const imgSuccessHandle = (response: DataResponse) => {
  const img = response.data as { id: string, filename: string, title: string };
  insertImg(Farm2Request.getFullPath('api/files/media/' + img.id), img.title);
  isOpenWin.value = false;
}
const imgUpdatingHandle = () => {
  //alert('图片上传中...');
}


const openForm = () => {
  isOpenWin.value = true;
}
const call = () => {
  openForm();
}

// eslint-disable-next-line @typescript-eslint/no-unused-vars
const insertImg = (src: string, title: string, width?: number) => {
  props.editor?.commands.insertContent({
    type: "video", // 自定义节点的名称
    attrs: {
      src: src, // 视频的 src 属性
    },
  });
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
