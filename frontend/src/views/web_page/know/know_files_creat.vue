<template>
  <el-dialog v-if="formCtrl.isDrawerOpen" :close-on-click-modal="false" :close-on-press-escape="false" direction="rtl"
    title="批量上传知识" v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    :destroy-on-close="true" width="980px" style="max-width: 95%; background-color:#f8f8fa;">
    <div style="padding: 20px 20px 0 20px; padding-bottom: 60px;">
      <div style="display: flex; flex-wrap: wrap; gap: 16px; align-items: flex-start; margin-bottom: 24px;">
        <div style="flex: 1; min-width: 320px;">
          <File_upload_box :show-search-box="false" :show-history="false" model="FILE" :multiple="true"
            :success-handle="uploadSuccessHandle" :error-handle="uploadErrorHandle"
            :updating-handle="uploadUpdatingHandle" tip="拖动文件到此或点击上传多个附件" />
        </div>
        <div style="flex: 1; min-width: 300px; display: grid; gap: 16px;">
          <know_type_choose :max-type-num="1" ref="unifiedTypeChooseRef" :know-types="[]" :has-del-pop="true"
            :show-pop="false" :show-ai="false" :edit-pop="'1'" :choose-handle="onUnifiedCategoryChanged">
          </know_type_choose>
          <div
            style="border: 1px solid #e4e7ed; border-radius:4px; padding: 14px; background: #ffffff;min-height:69px;">
            <tag_form_item title="" note="请选择知识标签" :change-handle="onUnifiedTagsChanged" :show-query="true" />
          </div>
        </div>
      </div>
      <template v-if="fileItems.length > 0">
        <el-table :data="fileItems" stripe style="width: 100%;" size="small" max-height="440">
          <el-table-column label="附件名称" prop="originalName" min-width="220">
            <template #default="{ row }">
              <div class="file-name-cell">
                <img :src="getFileIconUrl(row.originalName)" class="file-icon" @error="onFileIconError" />
                <div class="file-name-info">
                  <el-tooltip :content="row.originalName" placement="top" :disabled="row.originalName.length <= 24">
                    <span class="file-name-text">{{ row.originalName }}</span>
                  </el-tooltip>
                </div>
                <el-tag v-if="row.status === 'uploading'" type="info" size="small" effect="plain"
                  class="uploading-tag">上传中</el-tag>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="知识名称" min-width="180">
            <template #default="{ row }">
              <el-input v-model="row.name" placeholder="请输入知识名称" size="small" @input="onRowNameInput(row)"
                :disabled="row.status === 'created'"></el-input>
            </template>
          </el-table-column>
          <el-table-column label="知识分类" width="180">
            <template #default="{ row }">
              <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap; cursor: pointer;"
                @click="row.status !== 'created' && openRowCategoryDialog(row)">
                <span :style="{ flex: 1, minWidth: '120px', color: hasRowCategory(row) ? '#409EFF' : '#f56c6c' }">
                  {{ row.category ? (row.category.pathTitle || row.category.name) : (unifiedCategory?.pathTitle ||
                    '未选择')
                  }}
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="知识标签" width="170">
            <template #default="{ row }">
              <div style="display: flex; align-items: center; gap: 6px; flex-wrap: wrap; cursor: pointer;"
                @click="row.status !== 'created' && openRowTagsDialog(row)">
                <template v-if="row.tags && row.tags.length > 0">
                  <el-tag v-for="tag in row.tags" :key="tag.key" type="info" size="small" effect="plain">
                    {{ tag.title }}
                  </el-tag>
                </template>
                <span v-else style="color: #409EFF;">未选择</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140">
            <template #default="{ row }">
              <div style="display: flex; flex-direction: column; gap: 6px;">
                <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap;">
                  <el-tag v-if="row.status === 'failed' || row.status === 'created'" :type="statusTagType(row.status)"
                    effect="plain" size="small">{{ row.statusLabel }}</el-tag>
                  <el-button type="warning" size="small" plain @click="retryRow(row)"
                    v-if="row.status === 'failed'">重试</el-button>
                  <el-button type="success" size="small" plain @click="createKnowledge(row)"
                    :disabled="!hasRowCategory(row)"
                    v-if="row.status === 'ready' || row.status === 'failed'">创建</el-button>
                  <el-button type="danger" size="small" plain @click="deleteRow(row)"
                    v-if="row.status !== 'created'">删除</el-button>
                </div>
                <span v-if="row.errorMessage" style="color: var(--el-color-danger); font-size: 12px;">{{
                  row.errorMessage
                }}</span>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <div class="table-footer">
          <div class="summary-info">
            <span>共 <b>{{ fileItems.length }}</b> 个附件</span>
            <span v-if="uploadingItems.length > 0" class="summary-uploading">上传中 {{ uploadingItems.length }}</span>
            <span v-if="pendingItems.length > 0" class="summary-pending">待创建 {{ pendingItems.length }}</span>
            <span v-if="createdItems.length > 0" class="summary-created">已创建 {{ createdItems.length }}</span>
            <span v-if="failedItems.length > 0" class="summary-failed">失败 {{ failedItems.length }}</span>
          </div>
          <div style="display: flex; gap: 8px;">
            <el-button type="info" size="small" plain @click="clearCompletedItems"
              :disabled="createdItems.length === 0">
              清理已完成
            </el-button>
            <el-button type="primary" size="small" @click="createAllKnowledge" :disabled="pendingItems.length === 0">
              全部创建
            </el-button>
          </div>
        </div>
      </template>

      <div v-else style="padding: 48px 0; text-align: center; color: #999999;">
        请先上传附件，附件会自动生成列表并自动继承统一分类/标签。
      </div>
    </div>

    <el-dialog title="选择知识分类" v-model="rowCategoryDialogVisible" width="420px" :append-to-body="true">
      <div style="padding: 16px 0;">
        <el-tree :data="treeRoots" :props="treeProps" node-key="ID" lazy :load="loadCategoryTreeNode"
          @node-click="selectCategoryNode" default-expanded-keys="['NONE']" style="max-height: 420px; overflow:auto;">
          <template #default="{ node }">
            {{ node.label }}
          </template>
        </el-tree>
      </div>
    </el-dialog>

    <el-dialog title="设置附件标签" v-model="rowTagDialogVisible" width="560px" :append-to-body="true">
      <div style="padding: 12px 0;">
        <tag_form_item ref="rowTagFormRef" title="附件标签" note="请选择标签" :change-handle="onRowTagChanged" :show-query="true" />
      </div>
      <template #footer>
        <el-button @click="rowTagDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmRowTagDialog">确定</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>
<script setup lang="ts">
import { ref, reactive, watch, computed, nextTick } from 'vue';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import File_upload_box from '@/views/system/resourcefile/components/file_upload_box.vue';
import know_type_choose from './components/know_type_choose.vue';
import Tag_form_item from '@/views/web_page/tag/tag_form_item.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmKnowCreatFormInfoUtils from '@/hook/farmKnowCreatFormInfoUtils';
import { notifyKnowChanged } from '@/hook/useKnowChange';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';

interface CategoryInfo {
  id: string;
  name: string;
  pathTitle: string;
}
interface TagInfo {
  key: string;
  title: string;
}
interface UploadSourceFile extends File {
  uid?: string | number;
}
interface FileItem {
  uid: string;
  file: UploadSourceFile;
  originalName: string;
  autoName: string;
  name: string;
  fileSize: number;
  category: CategoryInfo | null;
  tags: TagInfo[];
  manualNameModified: boolean;
  manualCategoryModified: boolean;
  manualTagsModified: boolean;
  status: 'uploading' | 'ready' | 'creating' | 'created' | 'failed';
  statusLabel: string;
  errorMessage: string;
  fileId?: string;
  knowId?: string;
}

const formCtrl = reactive({
  isDrawerOpen: false,
});
const fileItems = reactive<FileItem[]>([]);
const unifiedCategory = ref<CategoryInfo | null>(null);
const unifiedTags = reactive<TagInfo[]>([]);
const treeRoots = ref([{ ID: 'NONE', NAME: '知识分类' }]);
const treeProps = reactive({ children: 'children', label: 'NAME', isLeaf: 'isLeaf' });
const rowCategoryDialogVisible = ref(false);
const rowTagDialogVisible = ref(false);
const currentRow = ref<FileItem | null>(null);
const currentTagRow = ref<FileItem | null>(null);
const unifiedTypeChooseRef = ref<InstanceType<typeof know_type_choose> | null>(null);
const rowTagFormRef = ref<InstanceType<typeof Tag_form_item> | null>(null);

const isDuplicateFile = (fileName: string, fileSize: number): boolean => {
  return fileItems.some(
    (item) => item.originalName === fileName && item.fileSize === fileSize
  );
};



const getFileIconUrl = (fileName: string): string => {
  const ext = fileName.split('.').pop()?.toUpperCase() || '';
  return `/fileicon/${ext}.png`;
};

const onFileIconError = (e: Event) => {
  const img = e.target as HTMLImageElement;
  img.src = '/fileicon/Default.png';
};

const getCleanName = (name: string) => {
  let cleaned = name.replace(/\.[^.]+$/, '');
  cleaned = cleaned.replace(/[_\-\s]*(副本|copy|copy\d*|copy\(\d+\)|\(\d+\)|（\d+）|v\d+|V\d+|final|final版|版本\d+|草稿|draft)$/i, '');
  cleaned = cleaned.replace(/[_\-\s]+$/g, '');
  return cleaned.trim();
};

const buildCategoryPath = (node: { getPath?: () => Array<{ data?: { NAME?: string } }> } | null) => {
  if (!node) return '';
  const path = node.getPath ? node.getPath() : [];
  return path.map((item) => item.data?.NAME || '').filter(Boolean).join('/');
};

const createFileItem = (file?: UploadSourceFile | null, originalName?: string): FileItem => {
  const name = file?.name || originalName || '未知附件';
  const cleaned = getCleanName(name);
  return {
    uid: file?.uid !== undefined ? String(file.uid) : `${Date.now()}-${Math.random()}`,
    file: file || ({} as UploadSourceFile),
    originalName: name,
    autoName: cleaned,
    name: cleaned,
    fileSize: file?.size || 0,
    category: unifiedCategory.value ? { ...unifiedCategory.value } : null,
    tags: unifiedTags.map((tag) => ({ ...tag })),
    manualNameModified: false,
    manualCategoryModified: false,
    manualTagsModified: false,
    status: 'uploading',
    statusLabel: '',
    errorMessage: '',
  };
};

const uploadUpdatingHandle = (file?: UploadSourceFile | null) => {
  if (!file) return;
  const fileUid = file.uid !== undefined ? String(file.uid) : '';
  const exist = fileItems.find((item) => item.uid === fileUid);
  if (exist) return;
  if (isDuplicateFile(file.name || '', file.size || 0)) {
    notice.byInfo(`文件「${file.name}」已存在，已跳过`);
    return;
  }
  fileItems.push(createFileItem(file));
};

const loadFileTitle = async (fileId: string): Promise<string | undefined> => {
  try {
    const response = await farm2Request.submit('api/wfile/info', RequestTypeEnum.post, null, { id: fileId });
    const fileInfo = response.data as { title?: string } | undefined;
    return fileInfo?.title;
  } catch {
    return undefined;
  }
};

const uploadSuccessHandle = async (response: DataResponse, file?: UploadSourceFile | null) => {
  const fileUid = file?.uid !== undefined ? String(file.uid) : '';
  let item = fileUid ? fileItems.find((node) => node.uid === fileUid) : undefined;

  const responseData = response?.data as Record<string, unknown> | string | undefined;
  const responseObject = typeof responseData === 'object' && responseData !== null ? responseData : undefined;
  const responseString = typeof responseData === 'string' ? responseData : undefined;

  const originalName = responseObject
    ? typeof responseObject.title === 'string'
      ? responseObject.title
      : typeof responseObject.name === 'string'
        ? responseObject.name
        : typeof responseObject.filename === 'string'
          ? responseObject.filename
          : typeof responseObject.fileName === 'string'
            ? responseObject.fileName
            : typeof responseObject.originalName === 'string'
              ? responseObject.originalName
              : undefined
    : undefined;

  const fileId = responseObject && (typeof responseObject.id === 'string' || typeof responseObject.id === 'number')
    ? String(responseObject.id)
    : responseString;

  if (!item) {
    const checkName = originalName || file?.name || '';
    const checkSize = file?.size || 0;
    if (isDuplicateFile(checkName, checkSize)) {
      notice.byInfo(`文件「${checkName}」已存在，已跳过`);
      return;
    }
    item = createFileItem(file, originalName);
    fileItems.push(item);
  } else if (originalName) {
    item.originalName = originalName;
    if (!item.manualNameModified) {
      item.autoName = getCleanName(originalName);
      item.name = item.autoName;
    }
  }

  if (fileId) {
    item.fileId = fileId;
  }

  item.status = 'ready';
  item.statusLabel = '';
  item.errorMessage = '';

  const needLoadTitle = !originalName && fileId;
  const isIdAsName = item.originalName && item.fileId && item.originalName === item.fileId;
  if ((needLoadTitle || isIdAsName) && item.fileId) {
    const title = await loadFileTitle(item.fileId);
    if (title) {
      item.originalName = title;
      if (!item.manualNameModified) {
        item.autoName = getCleanName(title);
        item.name = item.autoName;
      }
    }
  }
};

const uploadErrorHandle = (error: unknown, file?: UploadSourceFile | null) => {
  const fileUid = file?.uid !== undefined ? String(file.uid) : '';
  let item = fileUid ? fileItems.find((node) => node.uid === fileUid) : undefined;
  const message = typeof error === 'string'
    ? error
    : (error && typeof error === 'object' && 'message' in error ? String((error as { message: unknown }).message) : '上传失败');
  if (!item && file) {
    if (!isDuplicateFile(file.name || '', file.size || 0)) {
      item = createFileItem(file);
      fileItems.push(item);
    } else {
      notice.byInfo(`文件「${file.name}」已存在，已跳过`);
    }
  }
  if (!item && error && typeof error === 'object') {
    const responseData = error as Record<string, unknown>;
    const originalName = typeof responseData?.title === 'string'
      ? responseData.title
      : typeof responseData?.name === 'string'
        ? responseData.name
        : typeof responseData?.filename === 'string'
          ? responseData.filename
          : typeof responseData?.fileName === 'string'
            ? responseData.fileName
            : typeof responseData?.originalName === 'string'
              ? responseData.originalName
              : undefined;
    if (originalName && !isDuplicateFile(originalName, 0)) {
      item = createFileItem(file, originalName);
      fileItems.push(item);
    }
  }
  if (item) {
    item.status = 'failed';
    item.statusLabel = '上传失败';
    item.errorMessage = message;
  } else {
    notice.byError(message);
  }
};

interface ChooserTypeItem {
  id?: string;
  name?: string;
  pathTitle?: string;
}
const onUnifiedCategoryChanged = () => {
  if (!unifiedTypeChooseRef.value) return;
  const types = unifiedTypeChooseRef.value.getTypes?.() as ChooserTypeItem[] | undefined;
  const first = types?.[0];
  unifiedCategory.value = first && first.id && first.name
    ? { id: first.id, name: first.name, pathTitle: first.pathTitle || first.name }
    : null;
  fillPendingCategoryItems();
};

const onUnifiedTagsChanged = (tags: TagInfo[]) => {
  unifiedTags.length = 0;
  if (tags && tags.length > 0) {
    unifiedTags.push(...tags.map((tag) => ({ ...tag })));
  }
  fillPendingTagItems();
};

const fillPendingCategoryItems = () => {
  fileItems.forEach((item) => {
    // 不要覆盖已创建的知识的分类
    if (item.status === 'created') return;
    if (!item.manualCategoryModified) {
      item.category = unifiedCategory.value ? { ...unifiedCategory.value } : null;
    }
  });
};

const fillPendingTagItems = () => {
  fileItems.forEach((item) => {
    // 不要覆盖已创建的知识的标签
    if (item.status === 'created') return;
    if (!item.manualTagsModified) {
      item.tags = unifiedTags.map((tag) => ({ ...tag }));
    }
  });
};

const onRowNameInput = (row: FileItem) => {
  if (row.status === 'created') return; // 已创建的不允许修改名称
  row.manualNameModified = row.name !== row.autoName;
};

const openRowCategoryDialog = (row: FileItem) => {
  if (row.status === 'created') {
    notice.byInfo('该附件已创建为知识，属性不可修改');
    return;
  }
  currentRow.value = row;
  rowCategoryDialogVisible.value = true;
};

const openRowTagsDialog = (row: FileItem) => {
  if (row.status === 'created') {
    notice.byInfo('该附件已创建为知识，标签不可修改');
    return;
  }
  currentTagRow.value = row;
  rowTagDialogVisible.value = true;
  if (rowTagFormRef.value?.setTags) {
    rowTagFormRef.value.setTags(row.tags || []);
  }
};

const onRowTagChanged = (tags: TagInfo[]) => {
  if (!currentTagRow.value) return;
  if (currentTagRow.value.status === 'created') {
    notice.byInfo('该附件已创建为知识，标签不可修改');
    return;
  }
  currentTagRow.value.tags = tags.map((tag) => ({ ...tag }));
  currentTagRow.value.manualTagsModified = true;
};

const confirmRowTagDialog = () => {
  rowTagDialogVisible.value = false;
};

const selectCategoryNode = (data: { ID: string; NAME: string }, node: { getPath?: () => Array<{ data?: { NAME?: string } }> }) => {
  if (!currentRow.value) return;
  if (currentRow.value.status === 'created') {
    notice.byInfo('该附件已创建为知识，分类不可修改');
    rowCategoryDialogVisible.value = false;
    return;
  }
  const pathTitle = buildCategoryPath(node) || data.NAME;
  currentRow.value.category = {
    id: data.ID,
    name: data.NAME,
    pathTitle,
  };
  currentRow.value.manualCategoryModified = true;
  rowCategoryDialogVisible.value = false;
};

const loadCategoryTreeNode = (node: { data: { ID: string } }, resolve: (data: unknown) => void) => {
  const rules = [] as Array<{ key: string; value: string; compara: string }>;
  if (node.data.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/wtype/creattree', { rules }, undefined)
    .then((remoteResult) => {
      resolve(remoteResult.data);
    })
    .catch((err: Error) => {
      notice.byError(err.message);
    });
};

const retryRow = (row: FileItem) => {
  row.status = 'ready';
  row.statusLabel = '';
  row.errorMessage = '';
};

const hasRowCategory = (row: FileItem) => {
  return Boolean(row.category?.id || unifiedCategory.value?.id);
};

const pendingItems = computed(() => fileItems.filter((item) => item.status === 'ready'));
const uploadingItems = computed(() => fileItems.filter((item) => item.status === 'uploading'));
const createdItems = computed(() => fileItems.filter((item) => item.status === 'created'));
const failedItems = computed(() => fileItems.filter((item) => item.status === 'failed'));

const createKnowledge = (row: FileItem): Promise<void> => {
  if (row.status === 'created' || row.status === 'creating') return Promise.resolve();
  if (!row.fileId) {
    notice.byError('缺少 fileId，无法创建知识');
    return Promise.resolve();
  }
  if (!hasRowCategory(row)) {
    row.errorMessage = '知识分类不能为空';
    notice.byError('知识分类不能为空');
    return Promise.resolve();
  }
  row.status = 'creating';
  row.statusLabel = '创建中...';
  row.errorMessage = '';

  const payload = {
    fileId: row.fileId,
    title: (row.name || row.autoName || row.originalName).trim(),
    typeIds: [] as string[],
    tagKeys: (row.tags || []).map((t) => t.key),
    // 标记"批量创建"调用场景，后端收到 true 时限制仅 super admin 可调用
    isBatch: true,
  };
  const typeId = row.category?.id || unifiedCategory.value?.id;
  if (typeId) payload.typeIds.push(typeId);

  return farm2Request.submit('api/wknow/fileCreatKnow', RequestTypeEnum.post, null, payload).then((response: DataResponse) => {
    const knowid = response.data as string | undefined;
    row.status = 'created';
    row.statusLabel = '已创建';
    if (knowid) {
      row.knowId = String(knowid);
    }
    notice.bySuccess('创建成功');
  }).catch((msg: string) => {
    row.status = 'failed';
    row.statusLabel = '创建失败';
    row.errorMessage = typeof msg === 'string' ? msg : String(msg);
    notice.byError(row.errorMessage || '创建知识失败');
  });
};

const createAllKnowledge = async () => {
  const readyItems = fileItems.filter(
    (item) => item.status === 'ready' && hasRowCategory(item)
  );
  if (readyItems.length === 0) {
    notice.byInfo('没有可创建的附件，请确保已上传且选择了分类');
    return;
  }
  for (const row of readyItems) {
    await createKnowledge(row);
  }
  // 批量创建完成后统一通知一次（避免逐行触发列表重载）
  notifyKnowChanged();
  // 全部创建成功才自动关窗并刷新分类知识列表；有失败行时保留窗口展示错误
  if (readyItems.every((row) => row.status === 'created')) {
    formCtrl.isDrawerOpen = false;
  }
};

const clearCompletedItems = () => {
  for (let i = fileItems.length - 1; i >= 0; i--) {
    if (fileItems[i].status === 'created') {
      fileItems.splice(i, 1);
    }
  }
};

const deleteRow = (row: FileItem) => {
  const index = fileItems.findIndex((item) => item.uid === row.uid);
  if (index !== -1) {
    fileItems.splice(index, 1);
  }
};

const statusTagType = (status: string) => {
  if (status === 'created') return 'success';
  if (status === 'failed') return 'danger';
  return 'info';
};

const resetState = () => {
  fileItems.length = 0;
  unifiedCategory.value = null;
  unifiedTags.length = 0;
  rowCategoryDialogVisible.value = false;
  rowTagDialogVisible.value = false;
  currentRow.value = null;
  currentTagRow.value = null;
};

watch(
  () => formCtrl.isDrawerOpen,
  (isOpen) => {
    if (!isOpen) {
      resetState();
    }
  }
);

const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
  if (!isOpen) {
    resetState();
  } else {
    // 读知识库抽屉写入的 CREAT_KNOW_TYPES（与文档知识同一套预填机制）
    const creatTypes = farmKnowCreatFormInfoUtils.getCreatFormInfo().types;
    const currentTypeId = (creatTypes && creatTypes.length > 0 && creatTypes[0].id)
      ? creatTypes[0].id
      : '';
    if (currentTypeId) {
      nextTick(() => {
        unifiedTypeChooseRef.value?.addTypeById(currentTypeId);
      });
    }
  }
};

defineExpose({
  openWin,
});

</script>
<style scoped>
.farm2-data-form :deep(.el-dialog__header) {
  padding: 16px 20px;
}

.section-title {
  color: #333333;
  font-size: 14px;
  margin-bottom: 8px;
}

/* 文件名单元格 */
.file-name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.file-icon {
  width: 20px;
  height: 20px;
  flex-shrink: 0;
  object-fit: contain;
}

.file-name-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.file-name-text {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  display: block;
  font-size: 13px;
  color: #303133;
}

.file-size-text {
  font-size: 11px;
  color: #909399;
  line-height: 1;
}

.uploading-tag {
  animation: pulse 1.5s ease-in-out infinite;
  flex-shrink: 0;
}

@keyframes pulse {

  0%,
  100% {
    opacity: 1;
  }

  50% {
    opacity: 0.5;
  }
}

/* 表格底部汇总栏 */
.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  margin-top: 10px;
  background: #ffffff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
}

.summary-info {
  display: flex;
  gap: 16px;
  font-size: 13px;
  color: #606266;
}

.summary-info b {
  color: #303133;
}

.summary-uploading {
  color: #409EFF;
}

.summary-pending {
  color: #E6A23C;
}

.summary-created {
  color: #67C23A;
}

.summary-failed {
  color: #F56C6C;
}
</style>
