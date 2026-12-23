<template>
  <!--发起申诉（点码 128；灰底白卡大窗规范件，仅公示中 6+本人行+有资格的入口可见，后端另有硬闸）-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="720px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="primary" :loading="submitting" @click="onSubmit">提交申诉</el-button>
    </template>
    <div v-loading="loading">
      <Farm_dialog_section title="申诉信息">
        <el-alert type="info" :closable="false" show-icon class="ac-alert"
          :title="`申诉受理截止：${fmtAppealTime(appealEnd)}（截止时刻前均可提交）`" />
        <el-alert v-if="openCount > 0" type="warning" :closable="false" show-icon class="ac-alert"
          :title="`该考核表已有 ${openCount} 条申诉在处理中，仍可提交，将按提交顺序排队受理`" />
        <el-form label-position="top" class="ac-form">
          <el-form-item label="申诉理由" required>
            <el-input v-model="form.reason" type="textarea" :rows="6" maxlength="4000" show-word-limit
              placeholder="请客观描述申诉事项与理由，最多 4000 字（表情符号提交时自动清除）" />
          </el-form-item>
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
        <div v-for="(f, idx) in evidenceFiles" :key="f.id" class="ac-file-row">
          <el-icon class="ac-file-icon"><Paperclip /></el-icon>
          <span class="ac-file-name" :title="f.filename ?? f.title ?? f.id">
            {{ f.filename || f.title || f.id }}
          </span>
          <span class="ac-file-size">{{ fileSizeText(f.filesize) }}</span>
          <el-button link type="danger" :disabled="uploading" @click="removeFile(idx)">删除</el-button>
        </div>
        <div v-if="!evidenceFiles.length" class="ac-file-empty">暂未上传证据附件</div>
      </Farm_dialog_section>
    </div>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { Paperclip, UploadFilled } from '@element-plus/icons-vue';
import type { UploadRequestOptions } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { AttachmentView } from '../../perfetask/utils/perfetask';
import type { ConfirmRow } from '../../perfconfirm/utils/perfconfirm';
import { resultApi } from '../../perfcycle/utils/perfresult';
import { appealApi, fmtAppealTime, stripEmoji } from '../utils/perfappeal';

const EVIDENCE_MAX = 20;

const emit = defineEmits<{ (e: 'changed'): void }>();

const visible = ref(false);
const loading = ref(false);
const uploading = ref(false);
const submitting = ref(false);
const contextRow = ref<ConfirmRow | null>(null);
const appealEnd = ref<string | null>(null);
const openCount = ref(0);
const form = ref<{ reason: string }>({ reason: '' });
const evidenceFiles = ref<AttachmentView[]>([]);

const winTitle = computed(() =>
  `发起申诉${contextRow.value?.CYCLENAME ? ` · ${contextRow.value.CYCLENAME}` : ''}`
  + `${contextRow.value?.OBJNAME ? ` · ${contextRow.value.OBJNAME}` : ''}`);
const atLimit = computed(() => evidenceFiles.value.length >= EVIDENCE_MAX);

/** 入口：我的绩效行（ID=考核表 sheetId）；并行取受理截止与在处理申诉数，失败不阻断填写 */
function openWin(row: ConfirmRow): void {
  contextRow.value = row;
  visible.value = true;
  form.value = { reason: '' };
  evidenceFiles.value = [];
  appealEnd.value = null;
  openCount.value = 0;
  loading.value = true;
  resultApi
    .mine(row.CYCLEID)
    .then((view) => {
      appealEnd.value = view.appealEnd ?? null;
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      loading.value = false;
    });
  appealApi
    .mineList(row.CYCLEID)
    .then((list) => {
      openCount.value = list.filter((a) => ['1', '2', '3'].includes(a.astate)
        && a.sheetId === row.ID).length;
    })
    .catch(() => { /*排队提示是体验项，失败静默*/ });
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
    //同文件二次上传服务端会给新 ID，前端按 ID 去重防误传
    if (!evidenceFiles.value.some((f) => f.id === saved.id)) {
      evidenceFiles.value.push(saved);
    }
  } catch (e) {
    notice.byError((e as Error).message);
  }
}

function removeFile(idx: number): void {
  //提单前文件仅临时态、未注册归属，直接移出清单即可（后端定时清理临时文件）
  evidenceFiles.value.splice(idx, 1);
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
  return `${(size / 1024 / 1024).toFixed(2)}MB`;
}

function onBeforeClose(done: () => void): void {
  if (submitting.value) {
    return;
  }
  done();
}

async function onSubmit(): Promise<void> {
  const row = contextRow.value;
  if (!row) {
    return;
  }
  //与后端 removeEmoji 同语义：提交时统一物理清除表情（utf8 库存不下），再校长度
  const reason = stripEmoji(form.value.reason).trim();
  if (!reason) {
    notice.byError('请填写申诉理由');
    return;
  }
  if (reason.length > 4000) {
    notice.byError('申诉理由最长 4000 字');
    return;
  }
  submitting.value = true;
  try {
    await appealApi.create({
      sheetId: row.ID,
      reason,
      evidenceFileIds: evidenceFiles.value.map((f) => f.id),
    });
    notice.bySuccess('申诉已提交，可在「我的申诉」查看处理进度');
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
.ac-alert {
  margin-bottom: 12px;
}
.ac-form {
  margin-top: 4px;
}
.ac-file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 13px;
}
.ac-file-icon {
  color: var(--el-color-primary);
}
.ac-file-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ac-file-size {
  color: var(--el-text-color-secondary);
}
.ac-file-empty {
  padding: 8px 4px 0;
  color: var(--el-text-color-placeholder);
  font-size: 13px;
}
</style>
