<template>
  <!--绩效公示（布局范式同数据注册/我的评价列表页：语义化 el-container 嵌套，表格自然高度，分页随 el-footer 靠左）-->
  <el-container>
    <el-header>
      <Data_navigate />
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <div class="pp-filter-bar">
            <el-input v-model="filters.cycleName" placeholder="考核周期" clearable class="pp-filter-cycle"
              @keyup.enter="search" @clear="search" />
            <el-input v-model="filters.objname" placeholder="姓名" clearable class="pp-filter-name" @keyup.enter="search"
              @clear="search" />
            <el-input v-model="filters.grade" placeholder="考核结果/等次" clearable class="pp-filter-grade" @keyup.enter="search"
              @clear="search" />
            <div class="pp-filter-date">
              <el-date-picker v-model="publishDateRange" type="daterange" value-format="YYYYMMDD" range-separator="至"
                start-placeholder="公示开始起" end-placeholder="公示开始止" class="pp-filter-date-control" @change="search" />
            </div>
            <el-input :model-value="orgName" placeholder="机构（含下级）" readonly class="pp-filter-org">
              <template #append>
                <el-button @click="orgWinRef?.openWin(true, filters.orgId || undefined)">选择机构</el-button>
              </template>
            </el-input>
            <el-button v-if="filters.orgId" link type="info" @click="clearOrg">清除机构</el-button>
            <el-button type="primary" plain @click="search">查询</el-button>
            <el-button plain style="margin-left: 4px;margin-right: 20px;" @click="resetFilters">重置</el-button>
          </div>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loadingFlag" :data="dataResult.data ?? []" stripe>
              <el-table-column prop="cycleName" label="考核周期" min-width="190" fixed="left" show-overflow-tooltip />
              <el-table-column prop="objname" label="姓名" width="110" fixed="left" show-overflow-tooltip />
              <el-table-column prop="orgname" label="机构" min-width="170" show-overflow-tooltip>
                <template #default="{ row }">{{ row.orgname || '—' }}</template>
              </el-table-column>
              <el-table-column label="考核结果" width="130" align="center">
                <template #default="{ row }">
                  <!-- 不定档项目无等次，改显综合得分（4 位小数，与全系统总分口径一致）；定档项目仍只显等次 -->
                  <el-tag v-if="row.totalScore != null" size="small" effect="plain" type="info">
                    {{ Number(row.totalScore).toFixed(4) }} 分
                  </el-tag>
                  <el-tag v-else-if="row.grade" size="small" effect="plain">{{ row.grade }}</el-tag>
                  <span v-else class="pp-none">—</span>
                </template>
              </el-table-column>
              <el-table-column label="公示开始时间" width="172" align="center">
                <template #default="{ row }">{{ fmt14(row.publishBegin) }}</template>
              </el-table-column>
              <el-table-column label="公示截止时间" width="172" align="center">
                <template #default="{ row }">{{ fmt14(row.publishEnd) }}</template>
              </el-table-column>
              <template #empty><span class="el-table__empty-text">暂无可查看的绩效公示</span></template>
            </el-table>
          </div>
        </el-main>
        <el-footer>
          <Data_page :remoteData="dataResult" />
        </el-footer>
      </el-container>
    </el-main>
    <Org_choose :choosehandle="onOrgChosen" ref="orgWinRef" />
  </el-container>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Org_choose from '@/components/datas/org_choose.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import {
  fmt14, publicityApi, type PublicityRow, type PublicitySearchQuery,
} from '../perfcycle/utils/perfpublic';

const eventBus = provideEventBus();
const dataResult = reactive(QueryUtils.getDefaultResult() as DataResult<PublicityRow>);
const loadingFlag = ref(false);
const filters = reactive({ cycleName: '', objname: '', grade: '', orgId: '' });
const orgName = ref('');
const publishDateRange = ref<string[]>([]);
const orgWinRef = ref<InstanceType<typeof Org_choose>>();
const page = ref(1);
const pagesize = ref(dataResult.pageSize);
let requestSeq = 0;

function optionalText(value: string): string | undefined {
  const text = value.trim();
  return text || undefined;
}

function buildBody(): PublicitySearchQuery {
  return {
    cycleName: optionalText(filters.cycleName),
    objname: optionalText(filters.objname),
    grade: optionalText(filters.grade),
    orgId: filters.orgId || undefined,
    publishDateFrom: publishDateRange.value[0],
    publishDateTo: publishDateRange.value[1],
    page: page.value,
    pagesize: pagesize.value,
  };
}

function loadList() {
  const currentSeq = ++requestSeq;
  loadingFlag.value = true;
  publicityApi.search(buildBody())
    .then((data) => {
      if (currentSeq === requestSeq) { Object.assign(dataResult, data); }
    })
    .catch((error: Error) => {
      if (currentSeq === requestSeq) { notice.byError(error.message); }
    })
    .finally(() => {
      if (currentSeq === requestSeq) { loadingFlag.value = false; }
    });
}

function search() {
  page.value = 1;
  dataResult.page = 1;
  loadList();
}

function resetFilters() {
  filters.cycleName = '';
  filters.objname = '';
  filters.grade = '';
  filters.orgId = '';
  orgName.value = '';
  publishDateRange.value = [];
  search();
}

function onOrgChosen(org: { id: string; name: string }) {
  filters.orgId = org.id;
  orgName.value = org.name;
  search();
}

function clearOrg() {
  filters.orgId = '';
  orgName.value = '';
  search();
}

function onBusQuery(query: DataQuery) {
  if (query.page) { page.value = query.page; }
  if (query.pageSize) {
    pagesize.value = query.pageSize;
    page.value = 1;
  }
  loadList();
}

onMounted(() => {
  loadList();
  eventBus.on(PageEvent.data_do_query, (query) => onBusQuery(query as DataQuery));
});
</script>

<style scoped>
/*布局交给 el-container/el-main/el-footer 语义标签（同数据注册页），不自定义高度与溢出，
  表格自然高度：空数据提示贴表头、不出现多余滚动条；分页条随 el-footer 靠左。*/
.pp-filter-bar {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  box-sizing: border-box;
  padding: 0px 12px 20px;
}

.pp-filter-cycle {
  width: 200px;
}

.pp-filter-name {
  width: 140px;
}

.pp-filter-grade {
  width: 140px;
}

.pp-filter-date {
  flex: 0 0 280px;
  width: 280px;
  max-width: 280px;
}

/*宽度由检索项外层持有；日期组件只填满固定容器，不直接参与整行 flex 拉伸*/
.pp-filter-date :deep(.el-date-editor.el-input__wrapper) {
  width: 100%;
  box-sizing: border-box;
}

.pp-filter-org {
  width: 240px;
}

.pp-none {
  color: var(--el-text-color-placeholder);
}

@media (max-width: 900px) {
  .pp-filter-org {
    width: 220px;
  }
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
