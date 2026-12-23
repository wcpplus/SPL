<template>
  <el-container>
    <el-header><Data_navigate /></el-header>
    <el-main>
      <el-container>
        <el-header>
          <div class="rr-filter-bar">
            <el-select v-model="filters.cycleId" placeholder="考核周期" clearable filterable class="rr-cycle"
              @change="search">
              <el-option v-for="c in cycles" :key="c.ID" :label="c.NAME" :value="c.ID" />
            </el-select>
            <el-select v-model="filters.rstate" placeholder="执行状态" clearable class="rr-state" @change="search">
              <el-option v-for="(item, key) in RSTATE_DICT" :key="key" :label="item.label" :value="key" />
            </el-select>
            <el-input v-model="filters.actionType" placeholder="事件身份，如 PERF_RESULT.PIP" clearable
              class="rr-action" @keyup.enter="search" @clear="search" />
            <el-button type="primary" plain @click="search">查询</el-button>
            <el-button plain @click="resetFilters">重置</el-button>
          </div>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loading" :data="pageState.rows" stripe>
              <el-table-column label="考核周期" min-width="180" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.cycleName || row.cycleId }}</template>
              </el-table-column>
              <el-table-column label="被考核人" min-width="110" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.objName || row.sheetId }}</template>
              </el-table-column>
              <el-table-column label="机构" min-width="130" show-overflow-tooltip>
                <template #default="{ row }">{{ row.orgName || '—' }}</template>
              </el-table-column>
              <el-table-column prop="ruleId" label="规则标识" min-width="220" show-overflow-tooltip />
              <el-table-column prop="actionType" label="事件身份" min-width="200" show-overflow-tooltip />
              <el-table-column label="状态" width="100" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain" :type="RSTATE_DICT[row.rState]?.type ?? 'info'">
                    {{ RSTATE_DICT[row.rState]?.label ?? row.rState }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="attempts" label="派发次数" width="90" align="center" />
              <el-table-column label="最近错误" min-width="210" show-overflow-tooltip>
                <template #default="{ row }">
                  <span v-if="row.lastError" class="rr-error">{{ row.lastError }}</span>
                  <span v-else class="rr-muted">—</span>
                </template>
              </el-table-column>
              <el-table-column label="发射时间" width="165" align="center">
                <template #default="{ row }">{{ fmtDateTime14(row.emitTime) || '—' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="145" fixed="right" align="center">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openEvidence(row)">证据</el-button>
                  <el-button v-if="row.rState === '3' && hasPerm('perfRrule.runRetry')" link type="warning"
                    :loading="retryingId === row.id" @click="confirmRetry(row)">重试</el-button>
                </template>
              </el-table-column>
              <template #empty><span class="el-table__empty-text">暂无数据</span></template>
            </el-table>
          </div>
        </el-main>
        <el-footer><Data_page :remoteData="pageState" /></el-footer>
      </el-container>
    </el-main>
  </el-container>

  <el-drawer v-model="evidenceOpen" title="结果执行证据" size="min(640px, 100vw)" append-to-body>
    <template v-if="evidenceRow">
      <el-descriptions :column="1" border size="small" class="rr-evidence-meta">
        <el-descriptions-item label="考核周期">{{ evidenceRow.cycleName || evidenceRow.cycleId }}</el-descriptions-item>
        <el-descriptions-item label="被考核人">{{ evidenceRow.objName || evidenceRow.sheetId }}</el-descriptions-item>
        <el-descriptions-item label="事件身份">{{ evidenceRow.actionType }}</el-descriptions-item>
        <el-descriptions-item label="执行状态">
          {{ RSTATE_DICT[evidenceRow.rState]?.label ?? evidenceRow.rState }}
        </el-descriptions-item>
        <el-descriptions-item label="认领时间">{{ fmtDateTime14(evidenceRow.claimTime) || '—' }}</el-descriptions-item>
        <el-descriptions-item label="发射时间">{{ fmtDateTime14(evidenceRow.emitTime) || '—' }}</el-descriptions-item>
        <el-descriptions-item label="幂等键">{{ evidenceRow.execKey }}</el-descriptions-item>
      </el-descriptions>
      <div v-if="evidenceRow.lastError" class="rr-evidence-error">
        <div class="rr-evidence-title">最近错误</div>
        <div class="rr-evidence-error-text">{{ evidenceRow.lastError }}</div>
      </div>
      <div class="rr-evidence-title">命中证据</div>
      <pre class="rr-json">{{ prettyJson(evidenceRow.matchJson) }}</pre>
      <div class="rr-evidence-title">事件参数快照</div>
      <pre class="rr-json">{{ prettyJson(evidenceRow.parasJson) }}</pre>
    </template>
  </el-drawer>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { fmtDateTime14 as formatTime14 } from '../perfcycle/utils/perfcycle';
import {
  prettyJson, rrunApi, RSTATE_DICT, type RuleRunPage, type RuleRunView,
} from './utils/perfrrun';

const eventBus = provideEventBus();
const { hasPerm } = usePermission();
const fmtDateTime14 = (value?: string | null): string => formatTime14(value ?? undefined);
const loading = ref(false);
const retryingId = ref('');
const cycles = ref<Array<{ ID: string; NAME: string }>>([]);
const filters = reactive({ cycleId: '', rstate: '', actionType: '' });
const pageState = reactive<RuleRunPage>({
  ...(QueryUtils.getDefaultResult() as DataResult<RuleRunView>), rows: [],
});
const evidenceOpen = ref(false);
const evidenceRow = ref<RuleRunView | null>(null);
let requestSeq = 0;

function loadList(): void {
  const seq = ++requestSeq;
  loading.value = true;
  rrunApi.runs({
    cycleId: filters.cycleId || undefined,
    rstate: filters.rstate || undefined,
    actionType: filters.actionType.trim() || undefined,
    page: pageState.page,
    pagesize: pageState.pageSize,
  }).then((data) => {
    if (seq !== requestSeq) return;
    Object.assign(pageState, data);
    if (pageState.page > 1 && pageState.rows.length === 0 && pageState.totalSize > 0) {
      pageState.page = Math.min(pageState.page, pageState.totalPage || 1);
      loadList();
    }
  }).catch((e: Error) => {
    if (seq === requestSeq) notice.byError(e.message);
  }).finally(() => {
    if (seq === requestSeq) loading.value = false;
  });
}

function search(): void {
  pageState.page = 1;
  loadList();
}

function resetFilters(): void {
  filters.cycleId = '';
  filters.rstate = '';
  filters.actionType = '';
  search();
}

function onBusQuery(query: DataQuery): void {
  if (query.pageSize) {
    pageState.pageSize = query.pageSize;
    pageState.page = 1;
  } else if (query.page) {
    pageState.page = query.page;
  }
  loadList();
}

function openEvidence(row: RuleRunView): void {
  evidenceRow.value = row;
  evidenceOpen.value = true;
}

function confirmRetry(row: RuleRunView): void {
  ElMessageBox.confirm('确认重试这条待人工的结果事件？', '手工重试', {
    type: 'warning', confirmButtonText: '确认重试', cancelButtonText: '取消',
  }).then(() => {
    retryingId.value = row.id;
    rrunApi.retry(row.id)
      .then((emitted) => {
        if (emitted) notice.bySuccess('结果事件已重新发射');
        else notice.byInfo('重试后仍待人工，请查看该记录的最近错误');
        loadList();
      })
      .catch((e: Error) => notice.byError(e.message))
      .finally(() => { retryingId.value = ''; });
  }).catch(() => { /* 取消重试 */ });
}

onMounted(() => {
  if (hasPerm('perfCycle.query')) {
    farm2Request.search('api/perfcycle/query', {
      rules: [{ key: 'CSTATE', value: '7', compara: '=' }], page: 1, pageSize: 500,
    }).then((data: DataResult) => {
      cycles.value = (data.data ?? []) as Array<{ ID: string; NAME: string }>;
    }).catch((e: Error) => notice.byError(e.message));
  }
  loadList();
  eventBus.on(PageEvent.data_do_query, (query) => onBusQuery(query as DataQuery));
});
onBeforeUnmount(() => eventBus.all.clear());
</script>

<style scoped>
.rr-filter-bar { display: flex; flex-wrap: wrap; justify-content: flex-end; align-items: center; gap: 8px; padding: 0 26px 20px; }
.rr-cycle { width: 210px; }
.rr-state { width: 130px; }
.rr-action { width: 230px; }
.rr-error { color: var(--el-color-danger); }
.rr-muted { color: var(--el-text-color-placeholder); }
.farm2-data-table { height: 100%; }
.farm2-data-table :deep(.el-table--fit) { height: 100%; }
.farm2-data-table :deep(.el-table__empty-block) { height: 60px; }
:deep(.el-footer) { display: block; flex: none; width: 100%; }
:deep(.farm2-data-page) { display: flex; justify-content: flex-start; }
.rr-evidence-meta { margin-bottom: 18px; }
.rr-evidence-title { margin: 16px 0 8px; color: var(--el-text-color-primary); font-size: 14px; font-weight: 600; }
.rr-json { box-sizing: border-box; max-height: 300px; overflow: auto; margin: 0; padding: 12px; background: var(--el-fill-color-lighter); border: 1px solid var(--el-border-color-lighter); border-radius: 6px; color: var(--el-text-color-regular); font: 12px/1.6 Consolas, monospace; white-space: pre-wrap; word-break: break-all; }
.rr-evidence-error-text { padding: 10px 12px; background: var(--el-color-danger-light-9); border-radius: 6px; color: var(--el-color-danger); line-height: 1.6; white-space: pre-wrap; word-break: break-word; }
</style>
