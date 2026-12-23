<template>
  <!--申诉处理任务菜单（菜单131，MENUKEY=/system/perfappealtask；布局范式同数据注册/我的评价列表页）-->
  <el-container>
    <el-header>
      <Data_navigate />
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <!--检索工具条：滑块+条件组，窄屏自动换行-->
          <div class="pt-filter-bar">
            <!--单滑块两档：待处理=2/3 态；已处理=4 已办结＋5 已终止合并，状态列标签颜色区分-->
            <el-switch v-model="pendingOnly" active-text="待处理" inactive-text="已处理"
              @change="onScopeChange" />
            <el-select v-model="filters.cycleId" placeholder="考核周期" clearable filterable
              class="pt-filter-cycle" @change="search">
              <el-option v-for="c in cycles" :key="c.ID" :label="c.NAME" :value="c.ID" />
            </el-select>
            <el-input v-model="filters.objname" placeholder="被考核人" clearable class="pt-filter-name"
              @keyup.enter="search" @clear="search" />
            <div class="pt-filter-date">
              <el-date-picker v-model="filters.dateRange" type="daterange" value-format="YYYYMMDD"
                range-separator="至" start-placeholder="提交日起" end-placeholder="提交日止"
                class="pt-filter-date-control" @change="search" />
            </div>
            <el-button type="primary" plain @click="search">查询</el-button>
            <el-button plain @click="resetFilters">重置</el-button>
          </div>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loading" :data="pageState.rows" stripe>
              <el-table-column label="考核周期" min-width="180" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.cycleName ?? row.cycleId }}</template>
              </el-table-column>
              <el-table-column prop="objname" label="被考核人" width="110" fixed="left" />
              <el-table-column label="状态" width="110" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="light" :type="taskTagType(row)">{{ row.astateName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="草稿" width="90" align="center">
                <template #default="{ row }">
                  <el-tag v-if="row.draftPresent" size="small" type="warning" effect="plain">有草稿</el-tag>
                  <span v-else class="pt-muted">—</span>
                </template>
              </el-table-column>
              <el-table-column label="停留" width="130" align="center">
                <template #default="{ row }">
                  <span class="pt-muted">{{ row.stayText }}</span>
                </template>
              </el-table-column>
              <el-table-column label="申诉理由" min-width="220" show-overflow-tooltip>
                <template #default="{ row }">
                  <span>{{ row.reason }}</span>
                  <el-tag v-if="row.source === '2'" size="small" type="warning" effect="plain" class="pt-source-tag">
                    {{ row.sourceName }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="受理截止" width="170" align="center">
                <template #default="{ row }">{{ fmtAppealTime(row.deadline) }}</template>
              </el-table-column>
              <el-table-column label="提交时间" width="170" align="center">
                <template #default="{ row }">{{ fmtAppealTime(row.ctime) }}</template>
              </el-table-column>
              <el-table-column label="办结/终止时间" width="170" align="center">
                <template #default="{ row }">{{ fmtAppealTime(row.finishtime || row.canceltime) }}</template>
              </el-table-column>
              <el-table-column fixed="right" label="操作" width="120" align="center">
                <template #default="{ row }">
                  <el-button link :type="row.writable ? 'primary' : 'info'" size="small"
                    @click.stop="openHandle(row)">
                    {{ row.writable ? '办案' : '查看' }}
                  </el-button>
                </template>
              </el-table-column>
              <template #empty>
                <span class="el-table__empty-text">{{ emptyText }}</span>
              </template>
            </el-table>
          </div>
        </el-main>
        <el-footer>
          <Data_page :remoteData="pageState" />
        </el-footer>
      </el-container>
    </el-main>

    <Perfappeal_handle_win ref="handleRef" @changed="search" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Perfappeal_handle_win from './components/perfappeal_handle_win.vue';
import {
  handlerApi, fmtAppealTime,
  type HandlerScope, type HandlerTaskPage, type HandlerTaskRow,
} from './utils/perfappeal';

const eventBus = provideEventBus();
const loading = ref(false);
const handleRef = ref<InstanceType<typeof Perfappeal_handle_win>>();
const cycles = ref<Array<{ ID: string; NAME: string }>>([]);

/** 主滑块：true=待处理(todo，2/3 态)，false=已处理(done，4 已办结＋5 已终止同档) */
const pendingOnly = ref(true);

/** 输入中的检索条件（点查询才随请求下发，与受理台交互一致） */
const filters = reactive({
  cycleId: '',
  objname: '',
  dateRange: [] as string[],
});

/** 分页状态（DataResult 同构，Data_page 直接消费；rows 为处理台分页行） */
const pageState = reactive<HandlerTaskPage>({
  rows: [], totalSize: 0, totalPage: 0, page: 1, pageSize: 10,
});

const currentScope = computed<HandlerScope>(() => (pendingOnly.value ? 'todo' : 'done'));
const emptyText = computed(() => (pendingOnly.value ? '暂无待处理申诉' : '暂无已处理申诉'));

function loadList(): void {
  loading.value = true;
  handlerApi.tasks({
    scope: currentScope.value,
    cycleId: filters.cycleId || undefined,
    objname: filters.objname?.trim() || undefined,
    ctimeFrom: filters.dateRange?.[0] ? `${filters.dateRange[0]}000000` : undefined,
    ctimeTo: filters.dateRange?.[1] ? `${filters.dateRange[1]}235959` : undefined,
    page: pageState.page,
    pageSize: pageState.pageSize,
  })
    .then((data) => {
      Object.assign(pageState, data);
      //删除末页最后一条后回退一页，避免停在空页
      if (pageState.page > 1 && pageState.rows.length === 0 && pageState.totalSize > 0) {
        pageState.page = Math.min(pageState.page, data.totalPage || 1);
        loadList();
      }
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => { loading.value = false; });
}

function search(): void {
  pageState.page = 1;
  loadList();
}

function resetFilters(): void {
  filters.cycleId = '';
  filters.objname = '';
  filters.dateRange = [];
  search();
}

function onScopeChange(): void {
  pageState.page = 1;
  loadList();
}

/** Data_page 翻页/改条数事件（仅带分页参数，检索条件沿用当前输入） */
function onBusQuery(query: DataQuery): void {
  if (query.pageSize) {
    pageState.pageSize = query.pageSize;
    pageState.page = 1;
  } else if (query.page) {
    pageState.page = query.page;
  }
  loadList();
}

function openHandle(row: HandlerTaskRow): void {
  handleRef.value?.openWin(row);
}

function taskTagType(row: HandlerTaskRow): 'info' | 'warning' | 'primary' | 'success' | 'danger' {
  switch (row.astate) {
    case '1':
    case '2':
    case '3':
      return 'primary';
    case '4':
      return 'success';
    case '5':
      return row.cancelsource === 'STOP' ? 'danger' : 'info';
    default:
      return 'info';
  }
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
.pt-filter-bar {
   display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  padding: 0px 26px 20px;
}
.pt-filter-cycle {
  width: 200px;
}
.pt-filter-name {
  width: 140px;
}
/*宽度由外层 div 持有（固定 280），日期组件只填满容器，不直接参与 flex 拉伸（同受理台）*/
.pt-filter-date {
  flex: 0 0 280px;
  width: 280px;
  max-width: 280px;
}
.pt-filter-date :deep(.el-date-editor.el-input__wrapper) {
  width: 100%;
  box-sizing: border-box;
}
.pt-muted {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}
.pt-source-tag {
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
