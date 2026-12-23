<template>
  <el-dialog :model-value="open" title="上传附件" width="720px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);"
    @update:model-value="(v: boolean) => emit('update:open', v)">
    <File_upload_box model="FILE" :multiple="true" :show-history="true"
      :ex-names="props.exNames.length ? props.exNames : undefined"
      :success-handle="successHandle" :error-handle="errorHandle" />
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//档案附件上传窗口（复用 file_upload_box；多选逐个回调，最后一个返回时关闭并回传全部元数据）
import { ref } from 'vue';
import notice from '@/components/msg/FarmNotice';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';

const props = defineProps({
  open: { type: Boolean, default: false },
  /**字段允许的扩展名白名单（空数组=不限制，走全局白名单） */
  exNames: { type: Array<string>, default: () => [] },
});
const emit = defineEmits(['update:open', 'selected']);

interface FileMeta { id: string; title?: string; filename?: string; exname?: string }
const collected = ref<FileMeta[]>([]);

const successHandle = (response: { data: { id: string; title?: string; filename?: string; exname?: string } },
  remainingCount?: number) => {
  collected.value.push({
    id: response.data.id,
    title: response.data.title,
    filename: response.data.filename,
    exname: response.data.exname,
  });
  //历史文件选择每次回调即确认（不传 remainingCount）；上传方式等上传队列清空才回传
  if (remainingCount === undefined || remainingCount === 0) {
    emit('selected', collected.value);
    collected.value = [];
    emit('update:open', false);
  }
};
const errorHandle = (e: { message: string }) => notice.byError(e.message);
</script>
