<template>
  <div class="pff">
    <div class="pff-list">
      <div v-for="file in displayFiles" :key="file.id" class="pff-item">
        <img v-if="isImage(file)" :src="downloadUrl(file.id)" class="pff-thumb"
          :alt="file.title || file.filename" />
        <el-icon v-else class="pff-icon"><Document /></el-icon>
        <span class="pff-name" :title="file.title || file.filename">{{ file.title || file.filename || file.id }}</span>
        <!--预览：仅已注册（后端回显）的附件可用；本会话新上传的临时文件未注册，无预览文件-->
        <el-button v-if="file.registered" link type="primary" icon="View" title="预览"
          @click="preview(file.id)" />
        <el-button link type="primary" icon="Download" title="下载" @click="download(file.id)" />
        <!--只读（审批回显）：不允许移除，与编辑态共用卡片样式-->
        <el-button v-if="!readonly" link type="danger" icon="Delete" title="移除"
          @click="remove(file.id)" />
      </div>
    </div>
    <el-button v-if="!readonly" class="pff-upload" type="primary" plain icon="Upload"
      size="small" @click="uploadWin = true">上传附件</el-button>
    <Profile_file_upload_win v-if="!readonly && uploadWin" v-model:open="uploadWin"
      :ex-names="exnames" @selected="addFiles" />
    <!--附件预览抽屉（复用知识模块文件预览组件；knowId 传空即通用模式）-->
    <File_view_win ref="fileViewRef" />
  </div>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//档案附件字段：附件条目列表（图标+名称+下载+移除）+ 上传按钮
//回显 = 父级传入的已有文件元数据(files) + 本会话新上传的元数据(uploadedMetas)，按 modelValue 顺序展示
import { computed, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Profile_file_upload_win from './profile_file_upload_win.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';

interface FileMeta { id: string; title?: string; filename?: string; exname?: string }
/**展示条目：registered=已注册（后端回显，有预览能力）；新上传的临时文件无 */
interface DisplayFile extends FileMeta { registered?: boolean }

const props = defineProps({
  //父级动态模型值类型为 unknown，这里不做构造器收窄；内部按 string[] 使用
  modelValue: { type: null, default: () => [] },
  files: { type: Array<FileMeta>, default: () => [] },
  /**字段允许的扩展名白名单（空=沿用全局白名单），透传给上传窗口 */
  exnames: { type: Array<string>, default: () => [] },
  /**只读（审批回显）：保留卡片/预览/下载，隐藏上传与移除 */
  readonly: { type: Boolean, default: false },
});
const emit = defineEmits(['update:modelValue']);
const uploadWin = ref(false);
//本会话新上传文件的元数据（上传接口返回完整实体，字段组件自持，无需父级再查）
const uploadedMetas = ref<FileMeta[]>([]);

const downloadUrl = (id: string) => farm2Request.getFullPath('api/files/download/' + id);
const download = (id: string) => window.open(downloadUrl(id), '_blank');
/**图片附件：左侧显示缩略图（直接用下载地址，img 限高缩放） */
const IMAGE_EXTS = ['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg'];
const isImage = (file: FileMeta) => !!file.exname && IMAGE_EXTS.includes(file.exname.toLowerCase());

/**展示列表：按 modelValue 顺序，合并已知元数据；父级回显的标记为已注册 */
const displayFiles = computed<DisplayFile[]>(() => {
  const ids = (props.modelValue as string[]) || [];
  const known = new Map<string, DisplayFile>();
  for (const f of props.files || []) known.set(f.id, { ...f, registered: true });
  for (const f of uploadedMetas.value) {
    if (!known.has(f.id)) known.set(f.id, f);
  }
  return ids.map(id => known.get(id) || { id });
});

/**附件预览：复用 file_view_win 通用模式（knowId 传空，预览+下载均放通） */
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
const preview = (id: string) => fileViewRef.value?.openWin(id, '', true);

const addFiles = (metas: FileMeta[]) => {
  const merged = [...((props.modelValue as string[]) || [])];
  for (const meta of metas) {
    if (!merged.includes(meta.id)) merged.push(meta.id);
    uploadedMetas.value.push(meta);
  }
  emit('update:modelValue', merged);
};
const remove = (id: string) =>
  emit('update:modelValue', ((props.modelValue as string[]) || []).filter(v => v !== id));
</script>
<style scoped>
/*根容器撑满列宽：el-form-item__content 是 flex 布局，不设宽度会被压缩到内容宽*/
.pff {
  width: 100%;
}
/*附件列表：自适应网格——宽度够两个条目（跨两列字段）时一行两个，单列字段仍一行一个*/
.pff-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 6px;
}
/*附件条目：加高卡片（左侧缩略图/图标），浅灰条目底 hover 提亮*/
.pff-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  min-width: 0;
  min-height: 54px;
  box-sizing: border-box;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
}
.pff-item:hover {
  background: var(--el-fill-color-light);
  border-color: var(--el-border-color-light);
}
/*图片附件缩略图*/
.pff-thumb {
  width: 40px;
  height: 40px;
  object-fit: cover;
  border-radius: 4px;
  flex-shrink: 0;
}
.pff-icon {
  color: var(--el-color-primary);
  font-size: 24px;
  flex-shrink: 0;
}
.pff-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/*上传按钮：小尺寸，占所在列宽 50%（跨两列字段即两列总宽的 50%），居中*/
.pff-upload {
  display: block;
  width: 50%;
  min-width: 120px;
  margin: 4px auto 0;
}
</style>
