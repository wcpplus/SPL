<template>
  <!--退回受理（端点17；原因必填≤512，意见选填；草稿转日志后工单回1态、释放修改通道）-->
  <Farm_section_dialog v-model="visible" title="退回受理" width="560px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="warning" :loading="submitting" @click="onConfirm">确认退回</el-button>
    </template>
    <el-alert type="warning" :closable="false" show-icon class="rt-alert"
      title="退回后工单回到待受理、释放修改通道；当前草稿完整进入处理日志留档，正式输入与结果不变。" />
    <el-form label-position="top" class="rt-form">
      <el-form-item required>
        <template #label>
          退回原因
          <span v-if="reasonError" class="rt-error">{{ reasonError }}</span>
        </template>
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="512" show-word-limit
          placeholder="请填写退回原因（必填，512 字以内）" />
      </el-form-item>
      <el-form-item>
        <template #label>处理意见（选填）</template>
        <el-input v-model="opinion" type="textarea" :rows="3" maxlength="512" show-word-limit
          placeholder="补充说明，随处理日志一并留档" />
      </el-form-item>
    </el-form>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import { handlerApi, stripEmoji, type HandlerAppeal } from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'returned'): void }>();

const visible = ref(false);
const reason = ref('');
const opinion = ref('');
const reasonError = ref('');
const submitting = ref(false);
let current: HandlerAppeal | null = null;

function openWin(appeal: HandlerAppeal): void {
  current = appeal;
  visible.value = true;
  reason.value = '';
  opinion.value = '';
  reasonError.value = '';
}

function onBeforeClose(done: () => void): void {
  if (submitting.value) { return; }
  done();
}

async function onConfirm(): Promise<void> {
  if (!current) { return; }
  //正常视图恒下发版本号（无草稿=0）；为 null 说明视图异常，显式报错而非静默无反应
  if (current.draftEditRev == null) {
    notice.byError('工单版本信息缺失，请关闭窗口刷新后重试');
    return;
  }
  const cleanedReason = stripEmoji(reason.value).trim();
  if (!cleanedReason) {
    reasonError.value = '请填写退回原因';
    return;
  }
  if (cleanedReason.length > 512) {
    reasonError.value = '退回原因最长 512 字';
    return;
  }
  reasonError.value = '';
  //字段校验通过后二次确认（与作废窗同构）：退回可逆，确认框只做动作确认不带警告
  try {
    await ElMessageBox.confirm('确认将该申诉退回受理台？', '退回受理', {
      type: 'warning',
      confirmButtonText: '确认退回',
      cancelButtonText: '取 消',
    });
  } catch {
    return;
  }
  submitting.value = true;
  try {
    await handlerApi.returnAppeal(current.appealId, {
      reason: cleanedReason,
      opinion: opinion.value.trim() || null,
      expectedDraftEditRev: current.draftEditRev,
    });
    notice.bySuccess('已退回受理');
    visible.value = false;
    emit('returned');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
}

defineExpose({ openWin });
</script>

<style scoped>
.rt-alert { margin-bottom: 14px; }
.rt-form { margin-top: 4px; }
.rt-error { margin-left: 10px; color: var(--el-color-danger); font-size: 12px; font-weight: normal; }
</style>
