<template>
  <!--受理台代登记（点码 129；SOURCE=2，联系来源/代录原因/线下告知强制口径；资格校验与本人同尺）-->
  <Farm_section_dialog v-model="visible" title="代登记申诉" width="820px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="primary" :loading="submitting" @click="onSubmit">提交代登记</el-button>
    </template>
    <div v-loading="loading">
      <Farm_dialog_section title="选择考核对象">
        <el-form label-position="top" class="pw-form">
          <el-form-item required>
            <template #label>
              考核周期
              <span v-if="errors.cycleId" class="pw-error">{{ errors.cycleId }}</span>
            </template>
            <el-select v-model="form.cycleId" filterable placeholder="请选择考核周期" class="pw-cycle"
              @change="onCycleChange">
              <el-option v-for="c in cycles" :key="String(c.ID)" :label="String(c.NAME ?? c.ID)"
                :value="String(c.ID)" />
            </el-select>
          </el-form-item>
          <el-form-item required>
            <template #label>
              被考核人考核表
              <span v-if="errors.sheetId" class="pw-error">{{ errors.sheetId }}</span>
            </template>
            <div class="pw-picker">
              <el-input v-model="sheetKeyword" placeholder="输入姓名关键字检索本周期考核表" clearable
                class="pw-picker-input" @keyup.enter="searchSheets" @clear="searchSheets" />
              <el-button plain type="primary" :loading="sheetLoading" @click="searchSheets">检索</el-button>
            </div>
            <el-table v-if="sheetRows.length" :data="sheetRows" size="small" highlight-current-row
              class="pw-sheet-table" @current-change="onSheetPick">
              <el-table-column width="55" align="center">
                <template #default="{ row }">
                  <el-radio v-model="form.sheetId" :value="row.ID"><span /></el-radio>
                </template>
              </el-table-column>
              <el-table-column prop="OBJNAME" label="姓名" width="120" />
              <el-table-column prop="ORGNAME" label="机构" min-width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ row.ORGNAME || '—' }}</template>
              </el-table-column>
              <el-table-column prop="SSTATE" label="表态" width="90" align="center">
                <template #default="{ row }">{{ row.SSTATE }}</template>
              </el-table-column>
            </el-table>
            <div v-else class="pw-empty">请先选择周期并检索考核表</div>
          </el-form-item>
        </el-form>
      </Farm_dialog_section>

      <Farm_dialog_section title="申诉信息">
        <el-form label-position="top" class="pw-form">
          <el-form-item required>
            <template #label>
              申诉理由
              <span v-if="errors.reason" class="pw-error">{{ errors.reason }}</span>
            </template>
            <el-input v-model="form.reason" type="textarea" :rows="5" maxlength="4000" show-word-limit
              placeholder="请客观描述申诉事项与理由，最多 4000 字（表情符号提交时自动清除）" />
          </el-form-item>
          <div class="pw-grid">
            <el-form-item required>
              <template #label>
                联系来源
                <span v-if="errors.contactway" class="pw-error">{{ errors.contactway }}</span>
              </template>
              <el-select v-model="form.contactway" placeholder="请选择" class="pw-full">
                <el-option v-for="o in PROXY_CONTACT_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
            <el-form-item required>
              <template #label>
                代登记原因
                <span v-if="errors.proxyreason" class="pw-error">{{ errors.proxyreason }}</span>
              </template>
              <el-input v-model="form.proxyreason" maxlength="512" show-word-limit
                placeholder="如：员工来电诉求、现场口述等" />
            </el-form-item>
          </div>
        </el-form>
      </Farm_dialog_section>

      <Farm_dialog_section title="证据附件（选填，最多 20 个）">
        <el-upload drag :show-file-list="false" :http-request="onUpload" :disabled="uploading || atLimit">
          <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
          <div class="el-upload__text">拖动文件到此或 <em>点击上传</em></div>
          <template #tip>
            <div class="el-upload__tip">截图、聊天记录、扫描件等；文件类型与大小走系统全局白名单</div>
          </template>
        </el-upload>
        <div v-for="(f, idx) in evidenceFiles" :key="f.id" class="pw-file-row">
          <el-icon class="pw-file-icon"><Paperclip /></el-icon>
          <span class="pw-file-name" :title="f.filename ?? f.title ?? f.id">
            {{ f.filename || f.title || f.id }}
          </span>
          <span class="pw-file-size">{{ fileSizeText(f.filesize) }}</span>
          <el-button link type="danger" :disabled="uploading" @click="removeFile(idx)">删除</el-button>
        </div>
        <div v-if="!evidenceFiles.length" class="pw-empty">暂未上传证据附件</div>
      </Farm_dialog_section>

      <Farm_dialog_section>
        <template #title>
          线下告知情况（选填，代登记时一次填完，最多 10 条）
        </template>
        <div v-for="(n, idx) in form.notifyRecords" :key="idx" class="pw-notify-row">
          <el-select v-model="n.way" placeholder="告知方式" class="pw-notify-way">
            <el-option v-for="o in PROXY_CONTACT_OPTIONS" :key="o.value" :label="o.label" :value="o.label" />
          </el-select>
          <el-date-picker v-model="n.notifyTime" type="datetime" value-format="YYYYMMDDHHmmss"
            placeholder="告知时间" class="pw-notify-time" />
          <el-input v-model="n.operator" maxlength="64" placeholder="经办人" class="pw-notify-op" />
          <el-button link type="danger" @click="removeNotify(idx)">删除</el-button>
        </div>
        <el-button v-if="form.notifyRecords.length < 10" plain size="small" class="pw-add-notify"
          @click="addNotify">+ 添加告知记录</el-button>
      </Farm_dialog_section>
    </div>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { Paperclip, UploadFilled } from '@element-plus/icons-vue';
import type { UploadRequestOptions } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { AttachmentView } from '../../perfetask/utils/perfetask';
import {
  appealApi, isAppealPeriodCycle, PROXY_CONTACT_OPTIONS, stripEmoji, type NotifyRecord,
} from '../utils/perfappeal';

const EVIDENCE_MAX = 20;
const PAGE_SIZE = 10;

const emit = defineEmits<{ (e: 'changed'): void }>();

const visible = ref(false);
const loading = ref(false);
const submitting = ref(false);
const uploading = ref(false);
/** 仅申诉受理期周期（CSTATE=6 且 APPEALEND 未过），过滤在前端完成，提交时后端还有硬闸 */
const cycles = ref<Array<Record<string, unknown>>>([]);
const sheetRows = ref<Record<string, unknown>[]>([]);
const sheetKeyword = ref('');
const sheetLoading = ref(false);
const sheetPage = ref(1);
const evidenceFiles = ref<AttachmentView[]>([]);
const errors = reactive<Record<string, string>>({});

const form = reactive({
  cycleId: '',
  sheetId: '',
  reason: '',
  contactway: '',
  proxyreason: '',
  notifyRecords: [] as NotifyRecord[],
});

const atLimit = computed(() => evidenceFiles.value.length >= EVIDENCE_MAX);

function openWin(): void {
  visible.value = true;
  resetForm();
  loading.value = true;
  farm2Request
    .search('api/perfcycle/query', { rules: [], page: 1, pageSize: 100 }, loading)
    .then((data: DataResult) => {
      const rows = (data.data ?? []) as Array<Record<string, unknown>>;
      cycles.value = rows.filter(isAppealPeriodCycle);
      if (cycles.value.length === 0) {
        notice.byInfo('当前没有处于申诉受理期（公示中且受理未截止）的考核周期');
      }
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      loading.value = false;
    });
}

function resetForm(): void {
  form.cycleId = '';
  form.sheetId = '';
  form.reason = '';
  form.contactway = '';
  form.proxyreason = '';
  form.notifyRecords = [];
  sheetRows.value = [];
  sheetKeyword.value = '';
  sheetPage.value = 1;
  evidenceFiles.value = [];
  Object.keys(errors).forEach((k) => delete errors[k]);
}

function onCycleChange(): void {
  form.sheetId = '';
  sheetRows.value = [];
  searchSheets();
}

function searchSheets(): void {
  if (!form.cycleId) {
    notice.byInfo('请先选择考核周期');
    return;
  }
  sheetLoading.value = true;
  farm2Request
    .search('api/perfsheet/query', {
      cycleid: form.cycleId,
      keyword: sheetKeyword.value?.trim() || undefined,
      page: sheetPage.value,
      pagesize: PAGE_SIZE,
    } as unknown as DataQuery, sheetLoading)
    .then((data: DataResult) => {
      sheetRows.value = (data.data ?? []) as Record<string, unknown>[];
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      sheetLoading.value = false;
    });
}

function onSheetPick(row: Record<string, unknown> | null): void {
  if (row) {
    form.sheetId = String(row.ID);
  }
}

async function onUpload(options: UploadRequestOptions): Promise<void> {
  if (atLimit.value) {
    notice.byInfo(`证据附件最多 ${EVIDENCE_MAX} 个`);
    return;
  }
  try {
    const resp: DataResponse = await farm2Request.uploadFile(
      appealApi.uploadUrl, uploading, options.file,
    );
    const saved = resp.data as AttachmentView;
    if (!evidenceFiles.value.some((f) => f.id === saved.id)) {
      evidenceFiles.value.push(saved);
    }
  } catch (e) {
    notice.byError((e as Error).message);
  }
}

function removeFile(idx: number): void {
  evidenceFiles.value.splice(idx, 1);
}

function addNotify(): void {
  form.notifyRecords.push({ way: '', notifyTime: '', operator: '' });
}

function removeNotify(idx: number): void {
  form.notifyRecords.splice(idx, 1);
}

function onBeforeClose(done: () => void): void {
  if (submitting.value) {
    return;
  }
  done();
}

function fileSizeText(size?: number | null): string {
  if (size == null) {
    return '';
  }
  if (size < 1024) {
    return `${size}B`;
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)}KB`;
  }
  return `${(size / (1024 * 1024)).toFixed(2)}MB`;
}

async function onSubmit(): Promise<void> {
  Object.keys(errors).forEach((k) => delete errors[k]);
  if (!form.cycleId) {
    errors.cycleId = '请选择考核周期';
  }
  if (!form.sheetId) {
    errors.sheetId = '请检索并选择被考核人考核表';
  }
  const reason = stripEmoji(form.reason).trim();
  if (!reason) {
    errors.reason = '请填写申诉理由';
  } else if (reason.length > 4000) {
    errors.reason = '申诉理由最长 4000 字';
  }
  if (!form.contactway) {
    errors.contactway = '请选择联系来源';
  }
  const proxyreason = stripEmoji(form.proxyreason).trim();
  if (!proxyreason) {
    errors.proxyreason = '请填写代登记原因';
  }
  const notifyRecords = form.notifyRecords
    .filter((n) => n.way || n.notifyTime || n.operator)
    .map((n) => ({
      way: stripEmoji(n.way).trim(),
      notifyTime: (n.notifyTime || '').trim(),
      operator: stripEmoji(n.operator).trim(),
    }));
  if (notifyRecords.some((n) => !n.way || !n.notifyTime || !n.operator)) {
    notice.byError('线下告知记录需填齐方式、时间、经办人，或删除不完整的行');
    return;
  }
  if (Object.keys(errors).length) {
    notice.byError('请先修正表单中的必填项');
    return;
  }
  submitting.value = true;
  try {
    await appealApi.proxy({
      sheetId: form.sheetId,
      reason,
      contactway: form.contactway,
      proxyreason,
      evidenceFileIds: evidenceFiles.value.map((f) => f.id),
      notifyRecords: notifyRecords.length ? notifyRecords : undefined,
    });
    notice.bySuccess('代登记申诉已提交');
    visible.value = false;
    emit('changed');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
}

defineExpose({ openWin });
</script>

<style scoped>
.pw-form {
  margin-top: 4px;
}
.pw-cycle,
.pw-full {
  width: 100%;
}
.pw-picker {
  display: flex;
  gap: 8px;
  width: 100%;
}
.pw-picker-input {
  flex: 1;
}
.pw-sheet-table {
  width: 100%;
  margin-top: 10px;
}
.pw-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.pw-error {
  margin-left: 10px;
  color: var(--el-color-danger);
  font-size: 12px;
  font-weight: normal;
}
.pw-file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 13px;
}
.pw-file-icon {
  color: var(--el-color-primary);
}
.pw-file-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pw-file-size {
  color: var(--el-text-color-secondary);
}
.pw-empty {
  padding: 8px 4px 0;
  color: var(--el-text-color-placeholder);
  font-size: 13px;
}
.pw-notify-row {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}
.pw-notify-way {
  flex: 0 0 130px;
}
.pw-notify-time {
  flex: 1;
}
.pw-notify-op {
  flex: 1;
}
.pw-add-notify {
  margin-top: 4px;
}
@media (max-width: 720px) {
  .pw-grid {
    grid-template-columns: 1fr;
  }
}
</style>
