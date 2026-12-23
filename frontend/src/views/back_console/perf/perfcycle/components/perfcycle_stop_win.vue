<template>
  <!--强停小窗（P4-F1-5）：必填原因；小维护窗白底 el-dialog 规范-->
  <el-dialog v-model="visible" title="强制停止考核周期" width="min(520px, 100vw - 16px)" append-to-body
    :close-on-click-modal="false">
    <el-alert type="warning" :closable="false" show-icon class="ps-alert">
      <template #title>
        停止后周期进入终态「已停止」：未交评价任务关闭、评价窗口关闭、待处理台账废弃；
        已有评分数据保留、ISLATEST（最新周期标记）保留，可重新启动新周期（数据不继承）。
      </template>
    </el-alert>
    <el-form label-width="90px" class="ps-form">
      <el-form-item label="周期">
        <span>{{ cycleName }}</span>
      </el-form-item>
      <el-form-item label="强停原因" required>
        <el-input v-model="reason" type="textarea" :rows="4" maxlength="512" show-word-limit
          placeholder="必填：将记入审计日志（如：组织架构调整，本期考核终止）" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="danger" :loading="stopping" :disabled="!reason.trim()" @click="doStop()">
        确认强停
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
//强停（P4-F1-5）：必填原因（≤512 字，emoji 由服务端剥离），POST api/perfcycle/stop
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

const emit = defineEmits<{ (e: 'stopped'): void }>();

const visible = ref(false);
const stopping = ref(false);
const reason = ref('');
const cycleId = ref('');
const cycleName = ref('');

function openWin(id: string, name: string) {
  cycleId.value = id;
  cycleName.value = name;
  reason.value = '';
  visible.value = true;
}
defineExpose({ openWin });

function doStop() {
  const tip = reason.value.trim();
  if (!tip) {
    notice.byError('强停原因不能为空');
    return;
  }
  ElMessageBox.confirm(`确认强制停止「${cycleName.value}」？该操作不可撤销`, '最后确认', {
    type: 'warning',
    confirmButtonText: '确认强停',
  }).then(() => {
    farm2Request.submit('api/perfcycle/stop', RequestTypeEnum.post, stopping,
      { cycleid: cycleId.value, reason: tip }, 0)
      .then(() => {
        notice.bySuccess('周期已停止');
        visible.value = false;
        emit('stopped');
      })
      .catch((msg: Error) => notice.byError(msg.message));
  }).catch(() => { /*取消*/ });
}
</script>

<style scoped>
.ps-alert {
  margin-bottom: 14px;
}

.ps-form {
  margin-top: 4px;
}
</style>
