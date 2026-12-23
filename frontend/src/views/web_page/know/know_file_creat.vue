<template>
  <el-dialog v-if="formCtrl.isDrawerOpen" :close-on-click-modal="false" :close-on-press-escape="false" direction="rtl"
    title="创建附件知识" v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="true"
    :destroy-on-close="true" width="660px" style="max-width: 95%; background-color:#f8f8fa;">
    <div style="padding: 12px 20px 0 20px; ">
      <el-alert v-if="submitError" :title="submitError" type="error" :closable="false" show-icon
        style="margin-bottom: 16px;" />
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px" label-position="right">
        <!-- 区块 A：附件上传区（单文件） -->
        <div style="margin-bottom: 12px;">
          <div v-if="!state.uploaded" class="upload-wrapper">
            <File_upload_box :show-search-box="false" :show-history="false" model="FILE" :multiple="false"
              :success-handle="handleSuccess" :error-handle="handleError" :updating-handle="handleUpdating"
              tip="拖动文件到此或点击上传单个附件" />
          </div>
          <div v-else class="uploaded-file-card" style="margin-left: 90px;">
            <div class="file-info">
              <img :src="getFileIconUrl(form.fileName)" class="file-icon" @error="onFileIconError" />
              <div class="file-meta">
                <el-tooltip :content="form.fileName" placement="top" :disabled="form.fileName.length <= 24">
                  <div class="file-name-text">{{ form.fileName }}</div>
                </el-tooltip>
                <div class="file-size-text">{{ formatSize(form.fileSize) }}</div>
              </div>
            </div>
            <el-button type="warning" size="small" plain @click="resetFile">重新上传</el-button>
          </div>
        </div>
        <!-- 区块 B：知识名称（必填） -->
        <template v-if="state.uploaded">
          <el-form-item label="知识名称" prop="title">
            <el-input v-model="form.title" placeholder="请输入知识名称" :maxlength="100" show-word-limit
              :disabled="state.creating" />
          </el-form-item>

          <!-- 区块 C：知识分类（必填） -->
          <el-form-item label="知识分类" prop="typeIds" style="margin-bottom: 0;">
            <div class="type-choose-wrapper">
              <know_type_choose :max-type-num="1" ref="typeChooseRef" :know-types="[]" :has-del-pop="true"
                :show-pop="false" :show-ai="false" :edit-pop="'1'" :choose-handle="onCategoryChanged">
              </know_type_choose>
            </div>
          </el-form-item>

          <!-- 区块 D：知识标签（可选） -->
          <el-form-item label="知识标签">
            <div class="tag-form-wrapper">
              <tag_form_item title="" note="请选择知识标签" :change-handle="onTagsChanged" :show-query="true" />
            </div>
          </el-form-item>
        </template>
      </el-form>
    </div>

    <template #footer>
      <div style="text-align: right; padding: 0 20px 20px 20px;">
        <el-button @click="close" :disabled="state.creating">取消</el-button>
        <el-button type="primary" :loading="state.creating" :disabled="!canSubmit" @click="onSubmit">创建知识</el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import { ref, reactive, computed, watch, nextTick } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import know_type_choose from './components/know_type_choose.vue';
import Tag_form_item from '@/views/web_page/tag/tag_form_item.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmKnowCreatFormInfoUtils from '@/hook/farmKnowCreatFormInfoUtils';
import { notifyKnowChanged } from '@/hook/useKnowChange';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { TagInfoMin } from '@/types/knows/TagInfoMin';

interface UploadSourceFile extends File {
  uid?: string | number;
}

// 表单响应式数据
const formCtrl = reactive({
  isDrawerOpen: false,
});
const form = reactive({
  fileId: '',
  fileName: '',
  fileSize: 0,
  title: '',
  typeIds: [] as string[],
  tagKeys: [] as string[],
});

// 上传/创建 状态
const state = reactive({
  uploading: false,
  uploaded: false,
  creating: false,
});

const submitError = ref('');
const formRef = ref<FormInstance | null>(null);
const typeChooseRef = ref<InstanceType<typeof know_type_choose> | null>(null);
// 待带入的当前页面分类：分类选择器在上传成功后才渲染，需先缓存、待组件挂载后再应用
const pendingTypeId = ref('');

// 校验规则
const rules: FormRules = {
  title: [
    { required: true, message: '请输入知识名称', trigger: 'blur' },
    { max: 100, message: '最多 100 字', trigger: 'blur' },
  ],
  typeIds: [{
    required: true,
    validator: (_rule, _value, callback) => {
      if (form.typeIds.length > 0) {
        callback();
      } else {
        callback(new Error('请选择知识分类'));
      }
    },
    trigger: 'change',
  }],
};

// 提交按钮是否可用
const canSubmit = computed(() => {
  return (
    state.uploaded &&
    !state.uploading &&
    !state.creating &&
    form.title.trim().length > 0 &&
    form.typeIds.length > 0
  );
});

// ================== 工具方法 ==================
const getFileIconUrl = (fileName: string): string => {
  const ext = fileName.split('.').pop()?.toUpperCase() || '';
  return `/fileicon/${ext}.png`;
};

const onFileIconError = (e: Event) => {
  const img = e.target as HTMLImageElement;
  img.src = '/fileicon/Default.png';
};

const formatSize = (size: number): string => {
  if (!size || size <= 0) return '0 B';
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / 1024 / 1024).toFixed(2)} MB`;
};

const getCleanName = (name: string): string => {
  let cleaned = name.replace(/\.[^.]+$/, '');
  cleaned = cleaned.replace(/[_\-\s]*(副本|copy|copy\d*|copy\(\d+\)|\(\d+\)|（\d+）|v\d+|V\d+|final|final版|版本\d+|草稿|draft)$/i, '');
  cleaned = cleaned.replace(/[_\-\s]+$/g, '');
  return cleaned.trim();
};

// 从 response.data 中尽量提取 fileId / originalName
const extractFileInfo = (response: DataResponse, fallbackFile?: UploadSourceFile | null) => {
  const responseData = response?.data as Record<string, unknown> | string | undefined;
  const responseObject = typeof responseData === 'object' && responseData !== null ? responseData : undefined;
  const responseString = typeof responseData === 'string' ? responseData : undefined;

  const originalName = responseObject
    ? (typeof responseObject.title === 'string'
      ? responseObject.title
      : typeof responseObject.name === 'string'
        ? responseObject.name
        : typeof responseObject.filename === 'string'
          ? responseObject.filename
          : typeof responseObject.fileName === 'string'
            ? responseObject.fileName
            : typeof responseObject.originalName === 'string'
              ? responseObject.originalName
              : undefined)
    : undefined;

  const fileId = responseObject && (typeof responseObject.id === 'string' || typeof responseObject.id === 'number')
    ? String(responseObject.id)
    : responseString;

  return {
    fileId: fileId || '',
    originalName: originalName || fallbackFile?.name || '',
    fileSize: fallbackFile?.size || 0,
  };
};

// ================== File_upload_box 三回调 ==================
const handleUpdating = (_file?: UploadSourceFile | null) => {
  state.uploading = true;
  submitError.value = '';
};

const handleSuccess = (response: DataResponse, file?: UploadSourceFile | null) => {
  const { fileId, originalName, fileSize } = extractFileInfo(response, file);
  if (!fileId) {
    handleError({ message: '上传响应缺少文件 id' } as Error, file);
    return;
  }
  form.fileId = fileId;
  form.fileName = originalName;
  form.fileSize = fileSize;
  // 自动回填标题为去后缀的文件名
  form.title = getCleanName(originalName);
  state.uploaded = true;
  state.uploading = false;
  submitError.value = '';
  formRef.value?.clearValidate();
  // 分类选择器随 v-if 渲染挂载后，带入当前页面缓存的分类
  if (pendingTypeId.value) {
    const typeIdToApply = pendingTypeId.value;
    pendingTypeId.value = '';
    nextTick(() => {
      typeChooseRef.value?.addTypeById(typeIdToApply);
    });
  }
};

const handleError = (error: unknown, _file?: UploadSourceFile | null) => {
  state.uploading = false;
  state.uploaded = false;
  form.fileId = '';
  const message = typeof error === 'string'
    ? error
    : (error && typeof error === 'object' && 'message' in error
      ? String((error as { message: unknown }).message)
      : '上传失败');
  notice.byError(message || '附件上传失败，请重试');
  submitError.value = message || '附件上传失败，请重试';
};

// ================== 分类 / 标签 ==================
interface ChooserTypeItem {
  id?: string;
  name?: string;
}
const onCategoryChanged = () => {
  if (!typeChooseRef.value) return;
  const types = typeChooseRef.value.getTypes?.() as ChooserTypeItem[] | undefined;
  form.typeIds = (types || [])
    .filter((t) => !!t?.id)
    .map((t) => String(t.id));
  // 触发 typeIds 字段的校验清除
  formRef.value?.clearValidate('typeIds');
};

const onTagsChanged = (tags: TagInfoMin[]) => {
  form.tagKeys = (tags || []).map((t) => t.key).filter((k) => !!k);
};

// ================== 提交 ==================
const onSubmit = async () => {
  if (state.creating) return;
  submitError.value = '';
  // 表单校验
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  if (!form.fileId) {
    submitError.value = '请上传附件';
    return;
  }
  if (form.typeIds.length === 0) {
    submitError.value = '请选择知识分类';
    return;
  }
  if (!form.title.trim()) {
    submitError.value = '请输入知识名称';
    return;
  }

  state.creating = true;
  const payload = {
    fileId: form.fileId,
    title: form.title.trim(),
    typeIds: [...form.typeIds],
    tagKeys: [...form.tagKeys],
  };

  farm2Request.submit('api/wknow/fileCreatKnow', RequestTypeEnum.post, null, payload)
    .then(() => {
      state.creating = false;
      notice.bySuccess('创建成功');
      notifyKnowChanged();//通知知识库抽屉等列表自动刷新
      // 创建成功：关闭弹窗并刷新分类知识列表，不再跳转知识详情页
      close();
    })
    .catch((msg: string | Error) => {
      state.creating = false;
      const message = typeof msg === 'string' ? msg : (msg?.message || '创建知识失败');
      submitError.value = message;
      notice.byError(message);
    });
};

// ================== 重传 / 关闭 / 重置 ==================
const resetFile = () => {
  form.fileId = '';
  form.fileName = '';
  form.fileSize = 0;
  form.title = '';
  form.typeIds = [];
  form.tagKeys = [];
  state.uploaded = false;
  state.uploading = false;
  submitError.value = '';
  formRef.value?.clearValidate();
};

const resetState = () => {
  form.fileId = '';
  form.fileName = '';
  form.fileSize = 0;
  form.title = '';
  form.typeIds = [];
  form.tagKeys = [];
  state.uploading = false;
  state.uploaded = false;
  state.creating = false;
  submitError.value = '';
  pendingTypeId.value = '';
  // 清除 el-form 校验痕迹
  formRef.value?.clearValidate();
};

const close = () => {
  formCtrl.isDrawerOpen = false;
};

const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
  if (isOpen) {
    // 分类选择器在附件上传成功后才渲染，先缓存当前分类，待上传成功后应用。
    // 读知识库抽屉写入的 CREAT_KNOW_TYPES（与文档知识同一套预填机制）
    const creatTypes = farmKnowCreatFormInfoUtils.getCreatFormInfo().types;
    pendingTypeId.value = (creatTypes && creatTypes.length > 0 && creatTypes[0].id)
      ? creatTypes[0].id
      : '';
  } else {
    resetState();
  }
};

watch(
  () => formCtrl.isDrawerOpen,
  (isOpen) => {
    if (!isOpen) {
      resetState();
    }
  }
);

defineExpose({
  openWin,
});
</script>
<style scoped>
.farm2-data-form :deep(.el-dialog__header) {
  padding: 16px 20px;
}

.upload-wrapper {
  width: 100%;
}

.uploaded-file-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #ffffff;
}

.file-info {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
  margin-right: 12px;
}

.file-icon {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  object-fit: contain;
}

.file-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.file-name-text {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 13px;
  color: #303133;
  max-width: 480px;
}

.file-size-text {
  font-size: 11px;
  color: #909399;
  line-height: 1;
}

.type-choose-wrapper {
  width: 100%;
}

.tag-form-wrapper {
  width: 100%;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  padding: 8px 10px;
  background: #ffffff;
  min-height: 50px;
}
</style>
