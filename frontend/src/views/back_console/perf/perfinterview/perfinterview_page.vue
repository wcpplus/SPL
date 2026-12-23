<template>
  <el-container>
    <el-header>
      <Data_navigate />
    </el-header>
    <el-main><el-container>
        <el-header>
          <div class="pi-filter-bar">
            <el-select v-model="filters.cycleId" placeholder="考核周期" clearable filterable class="pi-cycle"
              @change="search">
              <el-option v-for="c in cycleOptions" :key="c.ID" :label="c.NAME" :value="c.ID" />
            </el-select>
            <el-input v-model="filters.keyword" placeholder="被点评人" clearable class="pi-keyword" @keyup.enter="search"
              @clear="search" />
            <el-button type="primary" plain @click="search">查询</el-button><el-button plain
              @click="resetFilters">重置</el-button>
          </div>
        </el-header>
        <el-main>
          <div class="farm2-data-table"><el-table v-loading="loading" :data="pageState.rows" stripe>
              <el-table-column label="考核周期" min-width="180" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.cycleName || row.cycleId }}</template>
              </el-table-column>
              <el-table-column label="被点评人" min-width="140" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.objName || row.objKey }}<el-tag v-if="row.exemptType !== '0'" size="small"
                    type="warning" effect="plain" class="pi-tag">特殊处理</el-tag></template>
              </el-table-column>
              <el-table-column label="我的身份" min-width="150" align="center">
                <template #default="{ row }"><el-tag size="small" effect="plain">{{ identityOf(row) }}</el-tag></template>
              </el-table-column>
              <el-table-column label="点评人" min-width="130" show-overflow-tooltip>
                <template #default="{ row }">{{ row.interviewerName || row.interviewerKey || '缺失' }}</template>
              </el-table-column>
              <el-table-column label="点评人确认" min-width="120" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain" :type="row.raterSign === '1' ? 'success' : 'info'">
                    {{ row.raterSign === '1' ? '已确认' : '待确认' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="状态" min-width="130" align="center"><template #default="{ row }"><el-tag size="small"
                    effect="plain"
                    :type="interviewStatus(row).type">{{ interviewStatus(row).label }}</el-tag></template></el-table-column>
              <el-table-column label="完成时间" width="165" align="center"><template
                  #default="{ row }">{{ formatTime14(row.finishTime) }}</template></el-table-column>
              <el-table-column label="操作" width="140" fixed="right" align="center"><template #default="{ row }">
                  <el-button link :type="isViewOnly(row) ? 'info' : 'primary'"
                    @click="openRow(row)">{{ isViewOnly(row) ? '查看' : '办理' }}</el-button>
                </template></el-table-column>
              <template #empty><span class="el-table__empty-text">暂无与你相关的点评面谈记录</span></template>
            </el-table></div>
        </el-main>
        <el-footer>
          <Data_page :remoteData="pageState" />
        </el-footer>
      </el-container></el-main>
    <Perfinterview_edit_win ref="editRef" @changed="loadList" />
  </el-container>
</template>
<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue'; import Data_page from '@/components/datas/data_page.vue';
import notice from '@/components/msg/FarmNotice'; import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus'; import { useUserInfoStore } from '@/store/useUserInfoStore';
import { PageEvent } from '@/types/commons/PageEvent'; import type { DataQuery } from '@/types/commons/DataQuery'; import type { DataResult } from '@/types/commons/DataResult';
import Perfinterview_edit_win from './components/perfinterview_edit_win.vue';
import { formatTime14, interviewApi, interviewStatus, type InterviewPage, type InterviewView } from './utils/perfinterview';
const eventBus = provideEventBus(); const userStore = useUserInfoStore(); const editRef = ref<InstanceType<typeof Perfinterview_edit_win>>();
const loading = ref(false); const filters = reactive({ cycleId: '', keyword: '' });
const pageState = reactive<InterviewPage>({ ...(QueryUtils.getDefaultResult() as DataResult<InterviewView>), rows: [] });
const cycleMap = ref<Record<string, { ID: string; NAME: string }>>({}); let requestSeq = 0;
const cycleOptions = computed(() => Object.values(cycleMap.value));
function loadList() {
  const seq = ++requestSeq; loading.value = true;
  interviewApi.participants({ cycleId: filters.cycleId || undefined, keyword: filters.keyword.trim() || undefined, page: pageState.page, pagesize: pageState.pageSize })
    .then(data => {
      if (seq !== requestSeq) return; Object.assign(pageState, data); const next = { ...cycleMap.value }; data.rows.forEach(r => { next[r.cycleId] = { ID: r.cycleId, NAME: r.cycleName || r.cycleId }; }); cycleMap.value = next;
      if (pageState.page > 1 && pageState.rows.length === 0 && pageState.totalSize > 0) { pageState.page = Math.min(pageState.page, pageState.totalPage || 1); loadList(); }
    })
    .catch((e: Error) => { if (seq === requestSeq) notice.byError(e.message); }).finally(() => { if (seq === requestSeq) loading.value = false; });
}
function search() { pageState.page = 1; loadList(); } function resetFilters() { filters.cycleId = ''; filters.keyword = ''; search(); }
function identityOf(row: InterviewView) { const login = userStore.user?.loginname; const rater = row.interviewerKey === login, ratee = row.objKey === login; return rater && ratee ? '自评' : rater ? '点评' : '被点评'; }
function isRater(row: InterviewView) { return row.interviewerKey === userStore.user?.loginname; }
/** P6-8：点评人未确认可办理；被点评人恒只读，完成后人人只读。 */
function isViewOnly(row: InterviewView) {
  if (row.readOnly || row.raterSign === '1') return true;
  return !isRater(row);
}
function openRow(row: InterviewView) {
  editRef.value?.openWin(true, row.id || '');
}
function onBusQuery(q: DataQuery) { if (q.pageSize) { pageState.pageSize = q.pageSize; pageState.page = 1; } else if (q.page) pageState.page = q.page; loadList(); }
onMounted(() => { loadList(); eventBus.on(PageEvent.data_do_query, q => onBusQuery(q as DataQuery)); }); onBeforeUnmount(() => eventBus.all.clear());
</script>
<style scoped>
.pi-filter-bar {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  padding: 0 26px 20px
}

.pi-cycle {
  width: 210px
}

.pi-keyword {
  width: 160px
}

.pi-tag {
  margin-left: 6px
}

.farm2-data-table {
  height: 100%
}

.farm2-data-table :deep(.el-table--fit) {
  height: 100%
}

.farm2-data-table :deep(.el-table__empty-block) {
  height: 60px;
}

:deep(.el-footer) {
  display: block;
  flex: none;
  width: 100%
}

.farm2-data-page {
  display: flex;
  justify-content: flex-start
}
</style>
