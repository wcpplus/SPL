<template>
  <!--申诉受理总台（菜单129，MENUKEY=/system/perfappealreceipt；布局范式同数据注册/我的评价列表页）-->
  <el-container>
    <el-header>
      <Data_navigate />
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <!--零处理人软告警：实时统计，空列表也展示；指引去角色管理勾选 131-->
          <el-alert v-if="page.zeroHandler" type="error" :closable="false" show-icon class="pr-banner"
            title="当前没有启用账号持有「申诉处理」权限，申诉单将无法分派"
            description="请先到角色管理为处理角色勾申诉处理菜单，或启用被停用的处理账号。" />

          <div class="pr-filter-bar">
            <!--左：操作按钮组（margin-right:auto 钉左，把查询条件顶到右侧）-->
            <div class="pr-actions">
              <el-button v-if="hasPerm('perfAppeal.receive')" type="primary" plain
                @click="proxyRef?.openWin()">代登记</el-button>
              <el-button v-if="hasPerm('perfAppeal.void')" type="danger" plain
                :disabled="voidSelection.length === 0" @click="openBatchVoid">
                批量作废（{{ voidSelection.length }}）
              </el-button>
              <el-button v-if="hasPerm('perfAppeal.purge')" type="danger" plain
                :disabled="purgeSelection.length === 0" @click="onBatchPurge">
                物理删除（{{ purgeSelection.length }}）
              </el-button>
            </div>
            <!--右：查询条件组，整体靠右-->
            <div class="pr-filters">
              <el-switch v-model="scopePending" active-text="待受理" inactive-text="全部"
                @change="onScopeChange" />
              <el-select v-model="filters.cycleId" placeholder="考核周期" clearable filterable
                class="pr-filter-cycle" @change="search">
                <el-option v-for="c in cycles" :key="c.ID" :label="c.NAME" :value="c.ID" />
              </el-select>
              <el-input v-model="filters.objname" placeholder="被考核人" clearable class="pr-filter-name"
                @keyup.enter="search" @clear="search" />
              <el-input v-model="filters.resolverName" placeholder="处理人" clearable class="pr-filter-handler"
                @keyup.enter="search" @clear="search" />
              <div class="pr-filter-date">
                <el-date-picker v-model="ctimeRange" type="daterange" value-format="YYYYMMDD"
                  range-separator="至" start-placeholder="提交日起" end-placeholder="提交日止"
                  class="pr-filter-date-control" @change="search" />
              </div>
              <el-button type="primary" plain @click="search">查询</el-button>
              <el-button plain @click="resetFilters">重置</el-button>
            </div>
          </div>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loading" :data="page.rows" stripe ref="tableRef"
              @selection-change="onSelectionChange">
              <el-table-column fixed="left" type="selection" width="48" :selectable="isRowSelectable" />
              <el-table-column label="考核周期" min-width="180" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.cycleName ?? row.cycleId }}</template>
              </el-table-column>
              <el-table-column prop="objname" label="被考核人" width="110" fixed="left" />
              <el-table-column label="状态" width="110" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="light" :type="receiptTagType(row)">{{ row.astateName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="排队/停留" width="150" align="center">
                <template #default="{ row }">
                  <div v-if="row.queuePosition != null" class="pr-queue">第 {{ row.queuePosition }} 位</div>
                  <div class="pr-stay">{{ row.stayText }}</div>
                </template>
              </el-table-column>
              <el-table-column label="申诉理由" min-width="220" show-overflow-tooltip>
                <template #default="{ row }">
                  <span>{{ row.reason }}</span>
                  <el-tag v-if="row.source === '2' && !row.notifyRecorded" size="small" type="warning"
                    effect="plain" class="pr-notify-tag">未记录告知</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="来源" width="120" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.source === '2' ? 'warning' : 'info'" effect="plain">
                    {{ row.sourceName }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="处理人" width="110" align="center">
                <template #default="{ row }">{{ row.resolverName || '—' }}</template>
              </el-table-column>
              <el-table-column label="证据" width="70" align="center">
                <template #default="{ row }">{{ row.evidenceCount }}</template>
              </el-table-column>
              <el-table-column label="提交时间" width="170" align="center">
                <template #default="{ row }">{{ fmtAppealTime(row.ctime) }}</template>
              </el-table-column>
              <el-table-column label="办结/终止时间" width="170" align="center">
                <template #default="{ row }">
                  {{ fmtAppealTime(row.finishtime || row.canceltime) }}
                </template>
              </el-table-column>
              <el-table-column fixed="right" label="操作" width="210" align="center">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" @click="openTrack(row)">跟踪</el-button>
                  <el-button v-if="hasPerm('perfAppeal.assign') && ['1', '2', '3'].includes(row.astate)"
                    link type="success" size="small" @click="openAssign(row)">
                    {{ row.astate === '1' ? '分派' : '改派' }}
                  </el-button>
                  <el-button v-if="hasPerm('perfAppeal.void') && ['1', '2', '3'].includes(row.astate)"
                    link type="danger" size="small" @click="openVoid(row)">作废</el-button>
                </template>
              </el-table-column>
              <template #empty>
                <span class="el-table__empty-text">{{ scopePending ? '暂无待受理申诉' : '暂无申诉记录' }}</span>
              </template>
            </el-table>
          </div>
        </el-main>
        <el-footer>
          <Data_page :remoteData="page" />
        </el-footer>
      </el-container>
    </el-main>

    <!--代登记窗-->
    <Perfappeal_proxy_win ref="proxyRef" @changed="search" />
    <!--分派/改派窗-->
    <Perfappeal_assign_win ref="assignRef" @changed="search" />
    <!--单笔作废窗-->
    <Perfappeal_void_win ref="voidRef" @changed="search" />
    <!--批量作废窗-->
    <Perfappeal_batch_void_win ref="batchVoidRef" @changed="search" />
    <!--全过程跟踪抽屉-->
    <Perfappeal_receipt_drawer ref="drawerRef" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { usePermission } from '@/hook/usePermission';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { ElMessageBox } from 'element-plus';
import {
  appealApi, fmtAppealTime, type BatchResult, type ReceiptPage, type ReceiptRow,
} from './utils/perfappeal';
import Perfappeal_proxy_win from './components/perfappeal_proxy_win.vue';
import Perfappeal_assign_win from './components/perfappeal_assign_win.vue';
import Perfappeal_void_win from './components/perfappeal_void_win.vue';
import Perfappeal_batch_void_win from './components/perfappeal_batch_void_win.vue';
import Perfappeal_receipt_drawer from './components/perfappeal_receipt_drawer.vue';

const eventBus = provideEventBus();
const { hasPerm } = usePermission();

const loading = ref(false);
/** true=待受理（ASTATE=1，默认）；false=全部 */
const scopePending = ref(true);
const page = reactive<ReceiptPage>({
  rows: [], totalSize: 0, totalPage: 0, page: 1, pageSize: 10, handlerCount: 0, zeroHandler: false,
});
const filters = reactive({ cycleId: '', objname: '', resolverName: '' });
const ctimeRange = ref<string[]>([]);
const cycles = ref<Array<{ ID: string; NAME: string }>>([]);

const proxyRef = ref<InstanceType<typeof Perfappeal_proxy_win>>();
const assignRef = ref<InstanceType<typeof Perfappeal_assign_win>>();
const voidRef = ref<InstanceType<typeof Perfappeal_void_win>>();
const batchVoidRef = ref<InstanceType<typeof Perfappeal_batch_void_win>>();
const drawerRef = ref<InstanceType<typeof Perfappeal_receipt_drawer>>();
const tableRef = ref();
/** 当前勾选行（翻页/刷新由 el-table 自行清空，选择列对 4 态已办结禁选） */
const selected = ref<ReceiptRow[]>([]);

/** 批量作废合法态：1/2/3（终态 5 不可作废，4 不可选） */
const voidSelection = computed(() =>
  selected.value.filter((r) => ['1', '2', '3'].includes(r.astate)));
/** 物理删除合法态：1 待受理/5 已终止 */
const purgeSelection = computed(() =>
  selected.value.filter((r) => ['1', '5'].includes(r.astate)));

function isRowSelectable(row: ReceiptRow): boolean {
  //已办结单关联结果版本，两个批量动作都不允许，选择列直接禁选
  return row.astate !== '4';
}

function onSelectionChange(rows: ReceiptRow[]): void {
  selected.value = rows;
}

function openBatchVoid(): void {
  if (voidSelection.value.length === 0) {
    notice.byInfo('勾选的工单中没有可作废的（仅待受理/待处理/处理中可作废）');
    return;
  }
  batchVoidRef.value?.openWin(voidSelection.value);
}

async function onBatchPurge(): Promise<void> {
  if (purgeSelection.value.length === 0) {
    notice.byInfo('勾选的工单中没有可物理删除的（仅待受理/已终止可删除）');
    return;
  }
  const names = purgeSelection.value.map((r) => r.objname).join('、');
  try {
    await ElMessageBox.confirm(
      `确认物理删除 ${purgeSelection.value.length} 单申诉（${names}）？删除后不可恢复。`,
      '物理删除强确认',
      { confirmButtonText: '确认删除', cancelButtonText: '取 消', type: 'error', confirmButtonClass: 'el-button--danger' },
    );
  } catch {
    return;
  }
  try {
    const result: BatchResult = await appealApi.batchPurge(
      purgeSelection.value.map((r) => r.appealId),
    );
    if (result.succeeded === result.total) {
      notice.bySuccess(`物理删除完成：${result.succeeded} 单全部成功`);
    } else {
      const failed = result.items.filter((i) => !i.success);
      notice.byError(`删除成功 ${result.succeeded}/${result.total} 单；失败：`
        + failed.map((f) => `${f.unitName}（${f.error}）`).join('；'));
    }
    tableRef.value?.clearSelection();
    loadList();
  } catch (e) {
    notice.byError((e as Error).message);
  }
}

function loadList(): void {
  loading.value = true;
  appealApi
    .receipts({
      scope: scopePending.value ? 'pending' : 'all',
      cycleId: filters.cycleId || undefined,
      objname: filters.objname?.trim() || undefined,
      resolverName: filters.resolverName?.trim() || undefined,
      ctimeFrom: ctimeRange.value?.[0] ? `${ctimeRange.value[0]}000000` : undefined,
      ctimeTo: ctimeRange.value?.[1] ? `${ctimeRange.value[1]}235959` : undefined,
      page: page.page,
      pagesize: page.pageSize,
    })
    .then((data: ReceiptPage) => {
      Object.assign(page, data);
      //末页删空后回退一页
      if (page.page > 1 && page.rows.length === 0 && page.totalSize > 0) {
        page.page = Math.min(page.page, data.totalPage || 1);
        loadList();
      }
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      loading.value = false;
    });
}

function search(): void {
  page.page = 1;
  loadList();
}

function resetFilters(): void {
  filters.cycleId = '';
  filters.objname = '';
  filters.resolverName = '';
  ctimeRange.value = [];
  search();
}

function onScopeChange(): void {
  search();
}

/** Data_page 翻页/改条数事件（仅带分页参数，检索条件沿用当前输入） */
function onBusQuery(query: DataQuery): void {
  if (query.pageSize) {
    page.pageSize = query.pageSize;
    page.page = 1;
  } else if (query.page) {
    page.page = query.page;
  }
  loadList();
}

function openTrack(row: ReceiptRow): void {
  drawerRef.value?.openWin(row.appealId);
}

function openAssign(row: ReceiptRow): void {
  assignRef.value?.openWin(row);
}

function openVoid(row: ReceiptRow): void {
  voidRef.value?.openWin(row);
}

/** 总台行 tag 配色（与跟踪抽屉同尺，组件内不共享函数避免循环依赖） */
function receiptTagType(row: ReceiptRow): 'info' | 'warning' | 'primary' | 'success' | 'danger' {
  if (row.astate === '1') {
    return 'warning';
  }
  if (row.astate === '2' || row.astate === '3') {
    return 'primary';
  }
  if (row.astate === '4') {
    return 'success';
  }
  return row.cancelsource === 'STOP' ? 'danger' : 'info';
}

onMounted(() => {
  farm2Request
    .search('api/perfcycle/query', { rules: [], page: 1, pageSize: 100 })
    .then((data: DataResult) => {
      cycles.value = (data.data ?? []) as Array<{ ID: string; NAME: string }>;
    })
    .catch((e: Error) => notice.byError(e.message));
  loadList();
  eventBus.on(PageEvent.data_do_query, (query) => onBusQuery(query as DataQuery));
});
</script>

<style scoped>
/*布局交给 el-container/el-main/el-footer 语义标签（同数据注册页），不自定义高度与溢出，
  表格自然高度：空数据提示贴表头、不出现多余滚动条；分页条随 el-footer 靠左。*/
.pr-banner {
  margin: 12px 20px 4px;
}
.pr-filter-bar {
  display: flex;
  flex-wrap: wrap;
  /*flex-end 保证条件组换行到第二行后仍靠右；同行时 pr-actions 的 margin-right:auto 优先把按钮钉左*/
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  padding: 0px 26px 20px;
}
/*左：操作按钮组，margin-right:auto 吃掉中间空隙把查询条件整组顶到右侧*/
.pr-actions {
  flex: 0 0 auto;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-right: auto;
}
/*右：查询条件组，自身右对齐，窄屏换行后仍靠右*/
.pr-filters {
  flex: 0 1 auto;
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
}
.pr-filter-cycle {
  width: 200px;
}
.pr-filter-name {
  width: 140px;
}
.pr-filter-handler {
  width: 140px;
}
/*宽度由外层 div 持有（固定 280，flex-shrink:0 不被压缩）；
  日期组件只填满固定容器，不直接参与整行 flex 拉伸（结构同 perfpublic 页）*/
.pr-filter-date {
  flex: 0 0 280px;
  width: 280px;
  max-width: 280px;
}
/*必须穿透 scoped 且带双类提特异性，才能压住组件库 .el-date-editor.el-range-editor 的默认宽度*/
.pr-filter-date :deep(.el-date-editor.el-input__wrapper) {
  width: 100%;
  box-sizing: border-box;
}
.pr-queue {
  color: var(--el-color-warning);
  font-weight: 600;
}
.pr-stay {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.pr-notify-tag {
  margin-left: 6px;
}
/*覆盖全局 farm2_data.css 的 height:100%：表格按内容自然高度，
  空数据时提示紧贴表头（不垂直居中），也不产生多余横纵滚动条。*/
.farm2-data-table {
  height: 100%;
}
.farm2-data-table :deep(.el-table--fit) {
  height: 100%;
}
.farm2-data-table :deep(.el-table__empty-block) {
  height: 60px;
}
/*分页固定靠左并留出下边距（el-footer 块级化，Data_page 不再被拉伸靠右）*/
:deep(.el-footer) {
  display: block;
  flex: none;
  width: 100%;
}
:deep(.farm2-data-page) {
  display: flex;
  justify-content: flex-start;
}
</style>
