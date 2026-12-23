<template>
  <el-dialog v-model="visible" title="员工 Excel 导入" width="72%" top="6vh" :close-on-click-modal="false"
    @closed="resetAll">
    <el-steps :active="step - 1" align-center class="wizard-steps">
      <el-step title="上传文件" />
      <el-step title="预检确认" />
      <el-step title="导入结果" />
    </el-steps>

    <!-- 第一步：下载模板 + 上传 -->
    <div v-show="step === 1" class="step-pane">
      <el-alert type="info" :closable="false" show-icon class="wizard-tip">
        <template #title>
          先下载最新模板（列随档案模板动态生成），填写后上传；导入支持 .xlsx / .xls，
          单次最多 5000 行、10MB。库内已存在的登录名按"更新"处理，文件内登录名重复会判错。
          更新行注意：员工状态/岗位/入职日期不生效，组织机构留空=不改，档案列与备注留空=清空该列现值。
        </template>
      </el-alert>
      <div class="step-actions">
        <el-button type="primary" plain :loading="templateLoading" @click="downloadTemplate">
          下载导入模板
        </el-button>
      </div>
      <el-upload drag :accept="'.xlsx,.xls'" :show-file-list="false" :http-request="handleUpload"
        :disabled="uploading" class="wizard-upload">
        <el-icon class="el-icon--upload"><upload-filled /></el-icon>
        <div class="el-upload__text" v-if="!uploading">拖动文件到此或 <em>点击上传</em></div>
        <div class="el-upload__text" v-else>正在上传并预检，请稍候…</div>
            <template #tip>
              <div class="el-upload__tip">上传后自动预检，不会立即写库</div>
            </template>
      </el-upload>
    </div>

    <!-- 第二步：预检结果 -->
    <div v-show="step === 2" class="step-pane">
      <el-alert v-if="!preview.headerValid" type="error" :closable="false" show-icon class="wizard-tip"
        title="表头不正确，缺少必填列或存在重名列，请使用最新模板填写后重新上传" />
      <el-alert v-if="preview.unknownColumns?.length" type="warning" :closable="false" show-icon class="wizard-tip">
        <template #title>
          以下列不在模板内，数据已忽略：{{ preview.unknownColumns.join('、') }}
        </template>
      </el-alert>
      <div class="preview-summary">
        <el-tag type="info">总行数 {{ preview.totalRows }}</el-tag>
        <el-tag type="success">新建 {{ preview.newCount }}</el-tag>
        <el-tag type="warning">更新 {{ preview.updateCount }}</el-tag>
        <el-tag type="danger">错误 {{ preview.errorCount }}</el-tag>
        <el-radio-group v-model="dupStrategy" :disabled="preview.updateCount === 0" class="dup-switch">
          <el-radio-button label="UPDATE">库内存量：更新</el-radio-button>
          <el-radio-button label="SKIP">库内存量：跳过</el-radio-button>
        </el-radio-group>
      </div>
      <el-radio-group v-model="rowFilter" size="small" class="row-filter">
        <el-radio-button label="all">全部</el-radio-button>
        <el-radio-button label="error">仅错误</el-radio-button>
        <el-radio-button label="new">新建</el-radio-button>
        <el-radio-button label="update">更新</el-radio-button>
      </el-radio-group>
      <el-table :data="filteredRows" height="360" size="small" stripe class="preview-table">
        <el-table-column prop="rowNo" label="Excel 行号" width="90" />
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column prop="loginname" label="登录名" width="160" />
        <el-table-column label="动作" width="90">
          <template #default="{ row }">
            <el-tag v-if="row.action === '新建'" type="success" size="small">新建</el-tag>
            <el-tag v-else-if="row.action === '更新'" type="warning" size="small">更新</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="错误" min-width="240">
          <template #default="{ row }">
            <span v-for="(msg, i) in row.errors" :key="i" class="error-msg">{{ msg }}<br /></span>
          </template>
        </el-table-column>
        <el-table-column label="提示" min-width="200">
          <template #default="{ row }">
            <span v-for="(msg, i) in row.warnings" :key="i" class="warning-msg">{{ msg }}<br /></span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 第三步：导入结果 -->
    <div v-show="step === 3" class="step-pane">
      <el-result :icon="result.failCount === 0 ? 'success' : 'warning'"
        :title="result.failCount === 0 ? '导入完成' : '部分行导入失败'">
        <template #sub-title>
          <div class="result-summary">
            <el-tag type="success">成功 {{ result.successCount }}（新建 {{ result.newCount }} / 更新 {{ result.updateCount }}）</el-tag>
            <el-tag v-if="result.skipCount" type="info">跳过 {{ result.skipCount }}</el-tag>
            <el-tag v-if="result.failCount" type="danger">失败 {{ result.failCount }}</el-tag>
          </div>
        </template>
      </el-result>
      <el-table v-if="result.failures?.length" :data="result.failures" max-height="280" size="small" stripe>
        <el-table-column prop="rowNo" label="Excel 行号" width="100" />
        <el-table-column prop="loginname" label="登录名" width="160" />
        <el-table-column prop="message" label="失败原因" min-width="240" />
      </el-table>
    </div>

    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
      <el-button v-if="step === 2" @click="backToUpload">重新选择文件</el-button>
      <el-button v-if="step === 2" type="primary" :loading="confirmLoading"
        :disabled="!preview.headerValid || preview.errorCount > 0" @click="doConfirm">
        确认导入{{ preview.newCount + preview.updateCount > 0 ? `（${dupStrategy === 'SKIP' ? preview.newCount : preview.newCount + preview.updateCount} 行）` : '' }}
      </el-button>
      <el-button v-if="step === 3 && result.failCount > 0" type="danger" plain
        :loading="receiptLoading" @click="downloadReceipt">下载错误回执</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { UploadFilled } from '@element-plus/icons-vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

interface PreviewRow {
  rowNo: number;
  loginname: string;
  name: string;
  action: '新建' | '更新' | null;
  errors: string[];
  warnings: string[];
}
interface PreviewResult {
  headerValid: boolean;
  missingRequiredTitles: string[];
  duplicateTitles: string[];
  unknownColumns: string[];
  templateVersion: string;
  totalRows: number;
  newCount: number;
  updateCount: number;
  errorCount: number;
  rows: PreviewRow[];
}
interface ConfirmResult {
  successCount: number;
  newCount: number;
  updateCount: number;
  skipCount: number;
  failCount: number;
  dataTitles: string[];
  failures: { rowNo: number; loginname: string; message: string; values: string[] }[];
}

const emit = defineEmits<{ (e: 'success'): void }>();

const visible = ref(false);
const step = ref(1);
const templateLoading = ref(false);
const confirmLoading = ref(false);
const receiptLoading = ref(false);
const fileId = ref('');
const dupStrategy = ref<'UPDATE' | 'SKIP'>('UPDATE');
const rowFilter = ref<'all' | 'error' | 'new' | 'update'>('all');
const preview = ref<PreviewResult>(emptyPreview());
const result = ref<ConfirmResult>(emptyResult());

function emptyPreview(): PreviewResult {
  return {
    headerValid: false, missingRequiredTitles: [], duplicateTitles: [], unknownColumns: [],
    templateVersion: '', totalRows: 0, newCount: 0, updateCount: 0, errorCount: 0, rows: [],
  };
}
function emptyResult(): ConfirmResult {
  return { successCount: 0, newCount: 0, updateCount: 0, skipCount: 0, failCount: 0, dataTitles: [], failures: [] };
}

const filteredRows = computed(() => {
  if (rowFilter.value === 'error') return preview.value.rows.filter(r => r.errors.length > 0);
  if (rowFilter.value === 'new') return preview.value.rows.filter(r => r.action === '新建');
  if (rowFilter.value === 'update') return preview.value.rows.filter(r => r.action === '更新');
  return preview.value.rows;
});

const open = () => {
  resetAll();
  visible.value = true;
};
const resetAll = () => {
  step.value = 1;
  fileId.value = '';
  dupStrategy.value = 'UPDATE';
  rowFilter.value = 'all';
  preview.value = emptyPreview();
  result.value = emptyResult();
};
defineExpose({ open });

const downloadTemplate = () => {
  Farm2Request.downloadReport('api/hremproster/import/template', {}, '员工导入模板.xlsx',
    () => { templateLoading.value = true; },
    () => { templateLoading.value = false; notice.bySuccess('模板下载成功'); })
    .catch((msg: Error) => { templateLoading.value = false; notice.byError(msg.message); });
};

/** el-upload 自定义上传：先传通用文件服务拿 id，再调导入预检（全程禁用上传区，防并发预检错配） */
const uploading = ref(false);
const handleUpload = (option: { file: File }) => {
  if (uploading.value) return;
  uploading.value = true;
  const loading = ref(false);
  Farm2Request.uploadFile('api/files/upload', loading, option.file)
    .then((resp) => {
      fileId.value = (resp.data as { id: string }).id;
      //timeout 0：大文件预检会超过 axios 默认 20s（预检本身不写库，长等安全）
      return Farm2Request.submit('api/hremproster/import/preview', RequestTypeEnum.post, loading,
        { id: fileId.value }, 0);
    })
    .then((resp) => {
      preview.value = resp.data as PreviewResult;
      step.value = 2;
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    })
    .finally(() => {
      uploading.value = false;
    });
};

const backToUpload = () => {
  step.value = 1;
};

const doConfirm = () => {
  confirmLoading.value = true;
  //timeout 0：逐行写入大文件会超过 axios 默认 20s，超时前端报错但服务端会继续写完（假失败）
  Farm2Request.submit('api/hremproster/import/confirm', RequestTypeEnum.post, confirmLoading,
    { fileId: fileId.value, dupStrategy: dupStrategy.value }, 0)
    .then((resp) => {
      result.value = resp.data as ConfirmResult;
      step.value = 3;
      if (result.value.successCount > 0) {
        emit('success');
      }
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
};

const downloadReceipt = () => {
  Farm2Request.downloadReport('api/hremproster/import/errorreceipt', result.value, '导入错误回执.xlsx',
    () => { receiptLoading.value = true; },
    () => { receiptLoading.value = false; notice.bySuccess('回执下载成功'); })
    .catch((msg: Error) => { receiptLoading.value = false; notice.byError(msg.message); });
};
</script>

<style scoped>
.wizard-steps {
  margin: 8px 0 20px;
}
.step-pane {
  min-height: 320px;
}
.wizard-tip {
  margin-bottom: 14px;
}
.step-actions {
  margin-bottom: 14px;
}
.wizard-upload {
  width: 100%;
}
.preview-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.dup-switch {
  margin-left: auto;
}
.row-filter {
  margin-bottom: 8px;
}
.error-msg {
  color: var(--el-color-danger);
  line-height: 1.6;
}
.warning-msg {
  color: var(--el-color-warning);
  line-height: 1.6;
}
.result-summary {
  display: flex;
  justify-content: center;
  gap: 10px;
}
</style>
