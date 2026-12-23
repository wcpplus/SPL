<template>
  <!--历史版本恢复进草稿（端点15/16；只进草稿不生效，需重新预览并办结；系数不恢复）-->
  <Farm_section_dialog v-model="visible" title="恢复历史版本到当前草稿" width="720px" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="primary" :loading="submitting" :disabled="!selectedId"
        @click="onConfirm">恢复选中版本</el-button>
    </template>
    <el-alert type="info" :closable="false" show-icon class="rs-alert"
      title="恢复内容是该版本办结后的完整人工输入（含动态行真实 ID 与行位次），不是旧总分或旧等次；人员系数保持当前值不恢复。恢复后须重新预览、填写处理意见并办结才生效。" />
    <el-table v-loading="loading" :data="versions" stripe max-height="380"
      highlight-current-row @current-change="onRowChange">
      <el-table-column width="55" align="center">
        <template #default="{ row }">
          <el-radio v-model="selectedId" :label="row.versionId"><span></span></el-radio>
        </template>
      </el-table-column>
      <el-table-column label="版本" width="80" align="center">
        <template #default="{ row }">v{{ row.versionNo }}</template>
      </el-table-column>
      <el-table-column label="来源" width="120">
        <template #default="{ row }">
          <span>{{ row.sourceName }}</span>
          <el-tag v-if="row.source === '2' && !row.changed" size="small" type="info" effect="plain"
            class="rs-keep-tag">维持原值</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="原因/处理意见" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.reason || '—' }}</template>
      </el-table-column>
      <el-table-column label="时间" width="165" align="center">
        <template #default="{ row }">{{ fmtAppealTime(row.ctime) }}</template>
      </el-table-column>
      <template #empty><span class="el-table__empty-text">{{ loading ? '加载中…' : '暂无可恢复版本' }}</span></template>
    </el-table>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import { handlerApi, fmtAppealTime, type AppealVersion, type HandlerAppeal } from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'restored'): void }>();

const visible = ref(false);
const loading = ref(false);
const submitting = ref(false);
const versions = ref<AppealVersion[]>([]);
const selectedId = ref('');
let current: HandlerAppeal | null = null;

function openWin(appeal: HandlerAppeal): void {
  current = appeal;
  visible.value = true;
  loading.value = true;
  selectedId.value = '';
  versions.value = [];
  handlerApi.versions(appeal.appealId)
    .then((rows) => { versions.value = rows; })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => { loading.value = false; });
}

function onRowChange(row: AppealVersion | null): void {
  if (row) { selectedId.value = row.versionId; }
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
  if (!selectedId.value) { return; }
  const picked = versions.value.find((v) => v.versionId === selectedId.value);
  try {
    await ElMessageBox.confirm(
      `确认把 v${picked?.versionNo ?? ''} 的人工输入恢复进当前草稿？现有草稿将被覆盖。`,
      '恢复确认', { type: 'warning', confirmButtonText: '覆盖当前草稿' });
  } catch {
    return;
  }
  submitting.value = true;
  try {
    await handlerApi.restore(current.appealId, {
      versionId: selectedId.value,
      expectedDraftEditRev: current.draftEditRev,
    });
    notice.bySuccess('已恢复进草稿，请重新预览并办结');
    visible.value = false;
    emit('restored');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
}

defineExpose({ openWin });
</script>

<style scoped>
.rs-alert { margin-bottom: 14px; }
.rs-keep-tag { margin-left: 6px; }
</style>
