<template>
  <!--受理台作废（点码 132；1/2/3 态，原因必填≤512 字；不出版本不重算）-->
  <Farm_section_dialog v-model="visible" title="申诉作废" width="520px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="danger" :loading="submitting" @click="onConfirm">确认作废</el-button>
    </template>
    <el-alert type="warning" :closable="false" show-icon class="vw-alert"
      title="作废后工单终止，证据附件同步注销；该操作不产生结果版本、不触发重算。" />
    <el-form label-position="top" class="vw-form">
      <el-form-item required>
        <template #label>
          作废原因
          <span v-if="fieldError" class="vw-error">{{ fieldError }}</span>
        </template>
        <el-input v-model="reason" type="textarea" :rows="5" maxlength="512" show-word-limit
          placeholder="请填写作废原因（必填，512 字以内）" />
      </el-form-item>
    </el-form>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import { stripEmoji, appealApi, type ReceiptRow } from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'changed'): void }>();

const visible = ref(false);
const reason = ref('');
const submitting = ref(false);
const fieldError = ref('');
let current: ReceiptRow | null = null;

function openWin(row: ReceiptRow): void {
  current = row;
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
  if (!current) {
    return;
  }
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
  //字段校验通过后二次确认（与退回窗同构）：作废是终态动作，确认框带不可恢复警告
  try {
    await ElMessageBox.confirm('确认作废该申诉？作废后工单终止，不可恢复。', '申诉作废', {
      type: 'warning',
      confirmButtonText: '确认作废',
      cancelButtonText: '取 消',
    });
  } catch {
    return;
  }
  submitting.value = true;
  try {
    await appealApi.voidAppeal(current.appealId, { reason: cleaned });
    notice.bySuccess('申诉已作废');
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
.vw-alert {
  margin-bottom: 14px;
}
.vw-form {
  margin-top: 4px;
}
.vw-error {
  margin-left: 10px;
  color: var(--el-color-danger);
  font-size: 12px;
  font-weight: normal;
}
</style>
