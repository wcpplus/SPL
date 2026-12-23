<template>
  <!--批量作废（点码 132；统一原因，逐单独立事务部分失败不连坐；仅 1/2/3 态可作）-->
  <Farm_section_dialog v-model="visible" title="批量作废申诉" width="560px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="danger" :loading="submitting" @click="onConfirm">
        确认作废（{{ rows.length }} 单）
      </el-button>
    </template>
    <el-alert type="warning" :closable="false" show-icon class="bv-alert"
      title="作废后工单终止、证据附件同步注销，不产生结果版本、不触发重算；每单独立处理，部分失败不影响其他单。" />
    <div class="bv-targets">
      <div v-for="r in rows" :key="r.appealId" class="bv-target-row">
        <span class="bv-target-name">{{ r.objname }}</span>
        <span class="bv-target-cycle">{{ r.cycleName ?? r.cycleId }}</span>
        <el-tag size="small" effect="plain">{{ r.astateName }}</el-tag>
      </div>
    </div>
    <el-form label-position="top" class="bv-form">
      <el-form-item required>
        <template #label>
          统一作废原因
          <span v-if="fieldError" class="bv-error">{{ fieldError }}</span>
        </template>
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="512" show-word-limit
          placeholder="将应用到本次勾选的全部申诉单（必填，512 字以内）" />
      </el-form-item>
    </el-form>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import { appealApi, stripEmoji, type BatchResult, type ReceiptRow } from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'changed'): void }>();

const visible = ref(false);
const reason = ref('');
const submitting = ref(false);
const fieldError = ref('');
const rows = ref<ReceiptRow[]>([]);

function openWin(selected: ReceiptRow[]): void {
  rows.value = selected;
  visible.value = true;
  reason.value = '';
  fieldError.value = '';
}

function onBeforeClose(done: () => void): void {
  if (submitting.value) {
    return;
  }
  done();
}

async function onConfirm(): Promise<void> {
  const cleaned = stripEmoji(reason.value).trim();
  if (!cleaned) {
    fieldError.value = '请填写作废原因';
    return;
  }
  if (cleaned.length > 512) {
    fieldError.value = '作废原因最长 512 字';
    return;
  }
  fieldError.value = '';
  //字段校验通过后二次确认（与单笔作废/退回窗同构）：批量终止终态动作，确认框带不可恢复警告
  try {
    await ElMessageBox.confirm(
      `确认作废选中的 ${rows.value.length} 单申诉？作废后工单终止，不可恢复。`,
      '批量作废申诉',
      { type: 'warning', confirmButtonText: '确认作废', cancelButtonText: '取 消' },
    );
  } catch {
    return;
  }
  submitting.value = true;
  try {
    const result: BatchResult = await appealApi.batchVoid(
      rows.value.map((r) => r.appealId), cleaned,
    );
    notifyBatchResult('作废', result);
    if (result.succeeded > 0) {
      visible.value = false;
      emit('changed');
    }
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
}

/** 批量结果汇总：全成走成功提示，有失败逐条列出原因。 */
function notifyBatchResult(action: string, result: BatchResult): void {
  if (result.succeeded === result.total) {
    notice.bySuccess(`${action}完成：${result.succeeded} 单全部成功`);
    return;
  }
  const failed = result.items.filter((i) => !i.success);
  notice.byError(`${action}成功 ${result.succeeded}/${result.total} 单；失败：`
    + failed.map((f) => `${f.unitName}（${f.error}）`).join('；'));
}

defineExpose({ openWin });
</script>

<style scoped>
.bv-alert {
  margin-bottom: 14px;
}
.bv-targets {
  max-height: 180px;
  overflow-y: auto;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 6px 10px;
  margin-bottom: 14px;
}
.bv-target-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 0;
  font-size: 13px;
}
.bv-target-name {
  font-weight: 600;
}
.bv-target-cycle {
  flex: 1;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bv-form {
  margin-top: 4px;
}
.bv-error {
  margin-left: 10px;
  color: var(--el-color-danger);
  font-size: 12px;
  font-weight: normal;
}
</style>
