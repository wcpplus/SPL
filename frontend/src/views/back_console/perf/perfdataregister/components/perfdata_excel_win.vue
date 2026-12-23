<template>
  <el-dialog v-model="visible" title="Excel 批量导入数据" width="760px" top="6vh" :close-on-click-modal="false"
    @closed="resetAll">
    <el-alert type="info" :closable="false" show-icon class="excel-tip">
      <template #title>
        模板按勾选的 {{ registerIds.length }} 条注册行动态生成，五列：注册Key/主体/业务日期/值/备注，
        注册Key 在数据注册列表可一键复制，表头批注含注册Key与名称对照；
        人填登录名、机构填机构 ID、公司型注册行主体留空；备注为选填辅助列，不入库仅随错误回执回显；
        单批最多 500 行，仅支持 .xlsx/.xls。
      </template>
    </el-alert>

    <div class="excel-actions">
      <el-button type="primary" plain icon="Download" :loading="templateLoading"
        @click="onDownloadTemplate">下载导入模板</el-button>
      <span class="scope-hint">范围：{{ scopeText }}</span>
    </div>

    <el-upload drag accept=".xlsx,.xls" :show-file-list="false" :http-request="onUpload"
      :disabled="uploading" class="excel-upload">
      <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
      <div class="el-upload__text" v-if="!uploading">拖动文件到此或 <em>点击上传</em></div>
      <div class="el-upload__text" v-else>正在导入，请稍候…</div>
      <template #tip>
        <div class="el-upload__tip">单阶段导入：上传即逐行校验入池，失败行不影响成功行</div>
      </template>
    </el-upload>

    <div v-if="outcome" class="result-pane">
      <div class="result-summary">
        <el-tag type="info">总行数 {{ outcome.result.total }}</el-tag>
        <el-tag type="success">成功 {{ outcome.result.success }}</el-tag>
        <el-tag type="danger">失败 {{ outcome.result.fail }}</el-tag>
        <el-button v-if="outcome.errorRows.length" size="small" plain icon="Document"
          :loading="receiptLoading" @click="onDownloadReceipt">下载错误回执</el-button>
      </div>
      <el-table v-if="outcome.errorRows.length" :data="outcome.errorRows" size="small" stripe max-height="280">
        <el-table-column prop="rowNo" label="Excel 行号" width="100" />
        <el-table-column prop="errorMessage" label="错误信息" min-width="220" show-overflow-tooltip />
        <el-table-column label="原始内容" min-width="240">
          <template #default="{ row }">
            <span class="raw-cell">{{ row.values.join(' | ') }}</span>
          </template>
        </el-table-column>
      </el-table>
      <el-alert v-else type="success" :closable="false" show-icon title="全部行入池成功" class="ok-alert" />
    </div>

    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { UploadFilled } from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import {
  downloadExcelTemplate, importExcel, downloadErrorReceipt,
  type ExcelImportOutcome,
} from '../utils/perfdataregister';

const props = defineProps<{
  modelValue: boolean;
  registerIds: string[];
  registerNames: string[];
}>();
const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [];
}>();

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});
const scopeText = computed(() => props.registerNames.slice(0, 3).join('、')
  + (props.registerNames.length > 3 ? ` 等 ${props.registerNames.length} 条` : ''));

const templateLoading = ref(false);
const uploading = ref(false);
const receiptLoading = ref(false);
const outcome = ref<ExcelImportOutcome | null>(null);

const onDownloadTemplate = async () => {
  templateLoading.value = true;
  try {
    await downloadExcelTemplate(props.registerIds);
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  } finally {
    templateLoading.value = false;
  }
};

const onUpload = async (req: { file: File }) => {
  if (!props.registerIds.length) {
    ElMessage.warning('请先勾选注册行再导入');
    return;
  }
  uploading.value = true;
  try {
    outcome.value = await importExcel(req.file, props.registerIds);
    if (outcome.value.result.fail === 0) {
      ElMessage.success(`成功导入 ${outcome.value.result.success} 行`);
      emit('success');
    } else {
      ElMessage.warning(`成功 ${outcome.value.result.success} 行，失败 ${outcome.value.result.fail} 行，可下载错误回执`);
      if (outcome.value.result.success > 0) {
        emit('success');
      }
    }
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  } finally {
    uploading.value = false;
  }
};

const onDownloadReceipt = async () => {
  if (!outcome.value) {
    return;
  }
  receiptLoading.value = true;
  try {
    await downloadErrorReceipt(outcome.value.dataTitles, outcome.value.errorRows);
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  } finally {
    receiptLoading.value = false;
  }
};

const resetAll = () => {
  outcome.value = null;
};
</script>

<style scoped>
.excel-tip {
  margin-bottom: 14px;
}
.excel-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}
.scope-hint {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.excel-upload {
  width: 100%;
}
.result-pane {
  margin-top: 16px;
}
.result-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.raw-cell {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.ok-alert {
  margin-top: 8px;
}
</style>
