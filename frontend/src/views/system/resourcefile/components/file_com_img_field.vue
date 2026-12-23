<template>
  <el-popover class="box-item" title="上传图片" placement="left" width="328">
    <div style="padding-top: 10px;text-align: center;margin: auto;">
      <file_upload_box  :show-search-box="false" :multiple="false" model="IMG" :max-size="props.size * 1024" :title="title"
        :tip="'尺寸' + props.width + '像素*' + props.height + '像素'" :success-handle="(data: any) => {
          props.handle(data.data.id);
        }" :error-handle="(data: any) => {
          FarmNotice.byError(data.message);
        }"></file_upload_box>
    </div>
    <template #reference>
      <el-button style="width: 100%;margin-top: 4px;" size="small" type="primary">{{ props.title }}</el-button>
    </template>
  </el-popover>
  <div
    style="border-radius: 4px 4px 4px 4px;background-color: #ffffff;margin: auto;margin-top: 20px;border:1px solid #ebeef5;"
    :style="'height: ' + props.height + 'px;' + 'width: ' + props.width + 'px;  overflow: hidden;  text-align: center;margin: auto;'"
    v-if="props.imgId">
    <img style="width: 100%;" :src="Farm2Request.getFullPath('api/files/download/' + props.imgId)" />
  </div>
</template>
<script setup lang="ts">
import FarmNotice from '@/components/msg/FarmNotice';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import File_upload_box from './file_upload_box.vue';

const props = defineProps({
  title: {
    type: String,
    required: true,
  },
  imgId: {
    type: String,
    required: false,
  },
  size: {
    type: Number,//kb
    required: true,
  },
  handle: {
    type: Function,
    required: true
  },
  width: {
    type: Number,
    required: true
  },
  height: {
    type: Number,
    required: true
  }
});
</script>
<style scoped></style>
