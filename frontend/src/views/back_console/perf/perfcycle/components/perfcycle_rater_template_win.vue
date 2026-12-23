<template>
  <!--F2b 圈定模板应用小窗：源被评人的圈选集合覆盖对齐到所选目标被评人（回避行不动）。
      先预览影响计数再执行；源表禁选，默认全选其余被评人。-->
  <el-dialog v-model="visible" title="圈定模板应用" width="min(640px, 100vw - 16px)" append-to-body
    :close-on-click-modal="false">
    <div v-loading="loading">
      <el-alert type="info" :closable="false" show-icon class="rtw-alert">
        <template #title>
          以「{{ sourceName }}」的当前圈选（{{ sourcePickCount }} 人）为模板，覆盖对齐到所选被评人：
          模板内的候选置为已圈、模板外的已圈移回待圈；<b>回避行一律不动</b>。
        </template>
      </el-alert>

      <div class="rtw-filter">
        <el-input v-model="keyword" placeholder="被评人姓名/登录名" clearable class="rtw-kw" />
        <el-checkbox v-model="selectAllMode" :indeterminate="indeterminate"
          @change="onSelectAll">全选当前筛选</el-checkbox>
      </div>

      <el-checkbox-group v-model="targetIds" class="rtw-list">
        <el-checkbox v-for="s in filteredSheets" :key="s.ID" :value="s.ID"
          :disabled="s.ID === sourceSheetId" class="rtw-item">
          <span>{{ s.OBJNAME || s.OBJKEY }}</span>
          <span v-if="s.ORGNAME" class="rtw-org">{{ s.ORGNAME }}</span>
          <span v-if="s.ID === sourceSheetId" class="rtw-source">模板来源</span>
        </el-checkbox>
      </el-checkbox-group>
      <el-empty v-if="!loading && !filteredSheets.length" description="没有可选的被评人" :image-size="60" />

      <div v-if="preview" class="rtw-preview">
        <div class="rtw-summary">
          预计对齐 <b>{{ preview.targetCount }}</b> 个被评人：
          <span class="rtw-pick">圈入 {{ preview.pickRows }}</span>、
          <span class="rtw-unpick">移出 {{ preview.unpickRows }}</span>、
          回避跳过 {{ preview.skippedAvoidRows }}
        </div>
        <el-table :data="preview.details" size="small" max-height="180" stripe>
          <el-table-column prop="objname" label="被评人" min-width="100" show-overflow-tooltip />
          <el-table-column label="圈入" width="80" align="center">
            <template #default="{ row }">
              <span :class="{ 'rtw-pick': row.pick > 0 }">{{ row.pick }}</span>
            </template>
          </el-table-column>
          <el-table-column label="移出" width="80" align="center">
            <template #default="{ row }">
              <span :class="{ 'rtw-unpick': row.unpick > 0 }">{{ row.unpick }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="skipped" label="回避跳过" width="90" align="center" />
        </el-table>
      </div>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button plain :loading="previewLoading" :disabled="!targetIds.length"
        @click="doPreview()">预览影响</el-button>
      <el-button type="primary" :loading="saving" :disabled="!preview || !targetIds.length"
        @click="doApply()">确认应用</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { reconcileText } from '../utils/perfcycle';
import type { RaterTemplatePayload, RaterTemplateResult, SheetRow } from '../utils/perfcycle';

const emit = defineEmits<{ (e: 'applied'): void }>();

const visible = ref(false);
const loading = ref(false);
const previewLoading = ref(false);
const saving = ref(false);
const cycleId = ref('');
const groupId = ref('');
const sourceSheetId = ref('');
const sourceName = ref('');
const sourcePickCount = ref(0);
const sheets = ref<SheetRow[]>([]);
const targetIds = ref<string[]>([]);
const keyword = ref('');
const preview = ref<RaterTemplateResult>();

async function openWin(cycle: string, group: string, source: string, sourceLabel: string, pickCount: number) {
  cycleId.value = cycle;
  groupId.value = group;
  sourceSheetId.value = source;
  sourceName.value = sourceLabel;
  sourcePickCount.value = pickCount;
  visible.value = true;
  keyword.value = '';
  preview.value = undefined;
  targetIds.value = [];
  loading.value = true;
  try {
    const resp = await farm2Request.search('api/perfsheet/query', {
      cycleid: cycle,
      page: 1,
      pagesize: 500,
    } as unknown as DataQuery);
    sheets.value = (resp as DataResult).data as SheetRow[];
    //默认全选（源表禁选，由服务端再兜底剔除）
    targetIds.value = sheets.value.map((s) => s.ID).filter((id) => id !== source);
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    loading.value = false;
  }
}

const filteredSheets = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) {
    return sheets.value;
  }
  return sheets.value.filter((s) =>
    (s.OBJNAME || '').toLowerCase().includes(kw) || (s.OBJKEY || '').toLowerCase().includes(kw));
});

const selectAllMode = computed({
  get: () => filteredSheets.value
    .filter((s) => s.ID !== sourceSheetId.value)
    .every((s) => targetIds.value.includes(s.ID)),
  set: () => undefined,
});
const indeterminate = computed(() => {
  const hit = filteredSheets.value.filter((s) => s.ID !== sourceSheetId.value);
  const picked = hit.filter((s) => targetIds.value.includes(s.ID)).length;
  return picked > 0 && picked < hit.length;
});

function onSelectAll(checked: boolean | string | number) {
  const hitIds = filteredSheets.value.map((s) => s.ID).filter((id) => id !== sourceSheetId.value);
  const keep = targetIds.value.filter((id) => !hitIds.includes(id));
  targetIds.value = checked ? [...keep, ...hitIds] : keep;
  preview.value = undefined;
}

function payload(): RaterTemplatePayload {
  return {
    cycleid: cycleId.value,
    ratergroupid: groupId.value,
    sourcesheetid: sourceSheetId.value,
    targetsheetids: targetIds.value,
  };
}

async function doPreview() {
  if (!targetIds.value.length) {
    notice.byInfo('请先选择目标被评人');
    return;
  }
  previewLoading.value = true;
  try {
    const resp = await farm2Request.submit('api/perfsheet/rater/template-preview',
      RequestTypeEnum.post, previewLoading, payload(), 0);
    preview.value = (resp as { data: RaterTemplateResult }).data;
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    previewLoading.value = false;
  }
}

async function doApply() {
  saving.value = true;
  try {
    const resp = await farm2Request.submit('api/perfsheet/rater/apply-template',
      RequestTypeEnum.post, saving, payload(), 0);
    const r = (resp as { data: RaterTemplateResult }).data;
    notice.bySuccess(`模板应用完成：圈入 ${r.pickRows}、移出 ${r.unpickRows}、回避跳过 ${r.skippedAvoidRows}`
      + `（已记审计）${reconcileText(r.reconcile)}`);
    visible.value = false;
    emit('applied');
  } catch (msg) {
    notice.byError((msg as Error).message);
  } finally {
    saving.value = false;
  }
}

defineExpose({ openWin });
</script>

<style scoped>
.rtw-alert { margin-bottom: 10px; }
.rtw-filter { display: flex; align-items: center; gap: 12px; margin-bottom: 8px; }
.rtw-kw { width: 260px; }
.rtw-list {
  max-height: 260px; overflow-y: auto; border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px; padding: 8px 12px; display: flex; flex-direction: column;
}
.rtw-item { height: 30px; margin-right: 0; }
.rtw-org { color: var(--el-text-color-secondary); font-size: 12px; margin-left: 8px; }
.rtw-source { color: var(--el-color-primary); font-size: 12px; margin-left: 8px; }
.rtw-preview { margin-top: 12px; }
.rtw-summary { margin-bottom: 8px; font-size: 13px; }
.rtw-pick { color: var(--el-color-primary); font-weight: 600; }
.rtw-unpick { color: var(--el-color-warning); font-weight: 600; }
</style>
