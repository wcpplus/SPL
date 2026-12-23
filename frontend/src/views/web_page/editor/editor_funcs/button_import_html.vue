<template>
  <el-dropdown>
    <el-button class="editor-button-bar" title="内容导入" type="info" icon="DocumentAdd" plain></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item icon="Link" @click="openWebForm()">网页下载</el-dropdown-item>
        <el-dropdown-item icon="Document" @click="openWordForm()">Word导入</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>

  <!-- 网页下载对话框：append-to-body 传送到 body，避免嵌套在"创建知识"大弹窗内被其全局样式（86vh 体高/头部边框）连带命中 -->
  <el-dialog v-model="isWebOpen" append-to-body style="padding: 20px;" title="网页下载" width="500">
    <el-input v-model="weburl" style="width: 100%" placeholder="请输入页面URL地址" suffix-icon="Link" />
    <div style="margin-top: 12px;">
      <el-checkbox v-model="useReadability" label="尝试提取正文内容" />
    </div>
    <div style="height: 50px;padding-top: 15px;">
      <process_wait ref="processWaitRef"></process_wait>
    </div>
    <el-button v-loading="loadingFlag" type="primary" @click="insertHtml" style="width: 100%;margin-bottom: 50px;"
      plain>下载页面</el-button>
  </el-dialog>

  <!-- Word导入对话框：同网页下载，append-to-body 规避嵌套弹窗样式穿透 -->
  <el-dialog v-model="isWordOpen" append-to-body style="padding: 20px;" title="Word导入" width="500">
    <file_upload_box :error-handle="wordErrorHandle" :updating-handle="wordUpdatingHandle" :multiple="false"
      :success-handle="wordSuccessHandle" model="FILE" :ex-names="['docx']" :max-size="300 * 1024 * 1024"
      :show-history="true">
    </file_upload_box>
    <div v-if="selectedWordFile"
      style="margin-top: 15px; padding: 10px; background-color: #f5f7fa; border-radius: 4px;">
      <div style="display: flex; align-items: center; justify-content: space-between;">
        <span style="font-size: 14px; color: #606266;">{{ selectedWordFile.name }}</span>
        <el-button size="small" type="danger" link @click="clearWordFile">清除</el-button>
      </div>
      <div style="font-size: 12px; color: #909399; margin-top: 5px;">
        文件大小: {{ formatFileSize(selectedWordFile.size) }}
      </div>
    </div>
    <el-button v-loading="wordLoadingFlag" type="primary" @click="importWord" :disabled="!selectedWordFile"
      style="width: 100%;margin-top: 20px;" plain>
      导入Word文档
    </el-button>
  </el-dialog>
</template>

<script setup lang="ts">
import { Editor } from "@tiptap/vue-3";
import { ref } from "vue";
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from "@/types/commons/RequestTypeEnum";
import type { DataResponse } from "@/types/commons/DataResponse";
import notice from '@/components/msg/FarmNotice';
import process_wait from '@/components/utils/process_wait.vue';
import file_upload_box from "@/views/system/resourcefile/components/file_upload_box.vue";
import farmUuidUtils from "@/hook/farmUuidUtils";
import farmCleanHtml from "@/hook/farmCleanHtml";

const processWaitRef = ref();//后台process进度展示组件
const loadingFlag = ref(false);//加载中遮罩
const useReadability = ref(false);//是否提取正文，默认开启
const isWebOpen = ref(false);//网页下载对话框开关
const isWordOpen = ref(false);//Word导入对话框开关
const wordLoadingFlag = ref(false);//Word导入加载状态
const selectedWordFile = ref<{ name: string; size: number; id?: string } | null>(null);//选中的Word文件信息
const uploadedWordFiles = ref(new Set<string>());//已上传的Word文件集合

const props = defineProps({
  editor: {
    type: Editor,
    required: true,
  }
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const weburl = ref('');

/**
 * 打开网页下载表单
 */
const openWebForm = () => {
  isWebOpen.value = true;
}

/**
 * 打开Word导入表单
 */
const openWordForm = () => {
  // 每次打开表单时清空已上传文件记录
  uploadedWordFiles.value.clear();
  isWordOpen.value = true;
}

/**
 * 插入网页HTML内容
 */
const insertHtml = () => {
  if (weburl.value) {
    const processkey = farmUuidUtils.getUUID();
    farm2Request.submit('api/webpage', RequestTypeEnum.post, loadingFlag, { url: weburl.value.trim(), key: processkey, baseUrl: farm2Request.getFullPath(""), isOnlyContent: useReadability.value }, 60 * 1000)
      .then((response: DataResponse) => {
        const htmlData = response.data as { html: string };
        if (!htmlData || !htmlData.html) {
          notice.byError('获取的页面内容为空');
          return;
        }
        const html = farm2Request.initBasePathToHtml(htmlData.html);
        //清理 HTML 内容，使其适配 TipTap / ProseMirror 等富文本编辑器的 schema
        const cleanedHtml = farmCleanHtml.cleanHtmlForEditor(html, {
          removeEmptyNodes: true,
          fixEmptyListItems: true,
          wrapOrphanedListItems: true,
          removeTags: ['script', 'style', 'meta'], // 可选
          allowedAttributes: ['src', 'href', 'class', 'style']
        });
        props.editor!.chain().focus().insertContent(cleanedHtml).run();
        weburl.value = "";
        isWebOpen.value = false;
        notice.bySuccess('页面下载成功');
      }).catch((error: Error | string) => {
        const errorMsg = typeof error === 'string' ? error : (error.message || '页面下载失败');
        notice.byError(errorMsg);
      });
    if (processWaitRef.value) {
      processWaitRef.value.show(processkey, "WEBPAGE_DOWNLOAD");
    }
  }
}

/**
 * Word文件上传成功回调
 */
const wordSuccessHandle = (response: DataResponse) => {
  const fileData = response.data as { id: string; filename: string; title: string; filesize: number };
  const fileName = fileData.title || fileData.filename;

  // 检查是否为重复上传（使用文件名+大小作为唯一标识）
  const fileKey = `${fileName}_${fileData.filesize}`;
  if (uploadedWordFiles.value.has(fileKey)) {
    notice.byInfo('该文件已上传过，请勿重复上传');
    return;
  }

  selectedWordFile.value = {
    name: fileName,
    size: fileData.filesize,
    id: fileData.id
  };
  // 记录已上传的文件
  uploadedWordFiles.value.add(fileKey);
  notice.bySuccess('Word文件上传成功');
}

/**
 * Word文件上传错误回调
 */
const wordErrorHandle = (msg: { message: string }) => {
  notice.byError(msg.message);
}

/**
 * Word文件上传中回调
 */
const wordUpdatingHandle = () => {
  // 可以在这里显示上传进度提示
}

/**
 * 清除选中的Word文件
 */
const clearWordFile = () => {
  selectedWordFile.value = null;
  uploadedWordFiles.value.clear(); // 清空已上传文件记录
}

/**
 * 格式化文件大小
 */
const formatFileSize = (bytes: number): string => {
  if (bytes === 0) return '0 B';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
}

/**
 * 导入Word文档（后端 WebImportWordController /api/wordToHtml 转换为 HTML 后清洗入编辑器）
 */
const importWord = () => {
  if (!selectedWordFile.value || !selectedWordFile.value.id) {
    notice.byInfo('请先上传Word文件');
    return;
  }

  wordLoadingFlag.value = true;

  farm2Request.submit('api/wordToHtml', RequestTypeEnum.post, wordLoadingFlag, { id: selectedWordFile.value.id })
    .then((response: DataResponse) => {
      const html = farm2Request.initBasePathToHtml((response.data as { html: string }).html);
      const cleanedHtml = farmCleanHtml.cleanHtmlForEditor(html, {
        removeEmptyNodes: true,
        fixEmptyListItems: true,
        wrapOrphanedListItems: true,
        allowedAttributes: ['src', 'href', 'class', 'style']
      });
      props.editor!.chain().focus().insertContent(cleanedHtml).run();
      clearWordFile();
      isWordOpen.value = false;
      notice.bySuccess('Word导入成功');
    })
    .catch((msg: string) => {
      notice.byError(msg);
    })
    .finally(() => {
      wordLoadingFlag.value = false;
    });
}

const call = () => {
  openWebForm();
}

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  call, openWordForm,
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
