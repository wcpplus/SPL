<template>
  <!--推送批次日志抽屉（F6-1）：系统无头抽屉范式（farm2-data-form 蓝条+Data_querys+Data_page），
      独立事件总线与页面隔离，父组件以 ref.openWin() 开窗-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="900px" style="max-width: 90vw;" @opened="onDrawerOpened" @closed="onDrawerClosed">
    <div class="title blw-title">
      <span>推送批次日志</span>
      <el-button link class="blw-close" title="关闭（ESC）" @click="isOpenWin = false">
        <el-icon size="18"><Close /></el-icon>
      </el-button>
    </div>
    <el-container class="blw-canvas">
      <el-header class="blw-header" style="padding-top: 20px;">
        <Data_querys placeholder="批次号|推送账号" :isShowQueryPlus="false">
          <div class="blw-filters">
            <el-select v-model="source" clearable placeholder="全部来源" style="width: 150px"
              @change="onSearch">
              <el-option v-for="(label, code) in SOURCE_MAP" :key="code" :label="label" :value="code" />
            </el-select>
          </div>
        </Data_querys>
      </el-header>
      <el-main>
        <div class="farm2-data-table">
          <el-table v-if="tableReady" v-loading="loading" :data="dataResult.data" stripe row-key="ID">
            <el-table-column type="expand">
              <template #default="{ row }">
                <pre class="blw-detail">{{ prettyDetail(row.DETAILJSON) }}</pre>
              </template>
            </el-table-column>
            <el-table-column prop="BATCHID" label="批次号" min-width="200" show-overflow-tooltip />
            <el-table-column prop="SOURCE" :formatter="fmtSource" label="来源" width="100" />
            <el-table-column prop="APICUSER" label="推送账号" width="120" show-overflow-tooltip>
              <template #default="{ row }">{{ row.APICUSER || '—' }}</template>
            </el-table-column>
            <el-table-column prop="TOTAL" label="总行" width="80" />
            <el-table-column prop="SUCCESS" label="成功" width="80" />
            <el-table-column prop="FAIL" label="失败" width="80">
              <template #default="{ row }">
                <span :class="{ 'blw-fail': row.FAIL > 0 }">{{ row.FAIL }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="LSTATE" :formatter="fmtLstate" label="批次态" width="100" />
            <el-table-column prop="CTIME" :formatter="(_: unknown, __: unknown, val: string) => dic.formatTime14(val)" label="创建时间" width="150" />
          </el-table>
        </div>
      </el-main>
      <el-footer>
        <Data_page :remoteData="dataResult" />
      </el-footer>
    </el-container>
  </el-drawer>
</template>

<script setup lang="ts">
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { BatchLogRow } from '../utils/perfdataregister';
import { searchBatchLog } from '../utils/perfdataregister';
import dic, { SOURCE_MAP, LSTATE_MAP } from '../utils/dictinarys';

//独立总线：抽屉内查询条/分页的事件自消化，不冒到页面总线
const eventBus = provideEventBus();
const isOpenWin = ref(false);
/**表格延迟到抽屉打开动画结束（容器有尺寸）才挂载，规避隐藏容器内 el-table 初始化后不渲染行的问题*/
const tableReady = ref(false);
const onDrawerOpened = () => {
  tableReady.value = true;
};
const onDrawerClosed = () => {
  tableReady.value = false;
};
const loading = ref(false);
const source = ref('');
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({ rules: [] });

const fmtSource = (row: BatchLogRow) => SOURCE_MAP[row.SOURCE] ?? row.SOURCE;
const fmtLstate = (row: BatchLogRow) => LSTATE_MAP[row.LSTATE] ?? row.LSTATE;
const prettyDetail = (json?: string | null) => {
  if (!json) {
    return '（无明细）';
  }
  try {
    return JSON.stringify(JSON.parse(json), null, 2);
  } catch {
    return json;
  }
};

/**来源规则整体重建（default 关键字规则由 Data_querys 自行维护，原样保留；清空时旧规则同步移除）*/
const applyFixedRules = () => {
  dataQuery.rules = (dataQuery.rules ?? []).filter((r) => r.key !== 'SOURCE');
  if (source.value) {
    dataQuery.rules.push({ key: 'SOURCE', value: source.value, compara: '=' });
  }
};

const onSearch = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  applyFixedRules();
  try {
    const res = await searchBatchLog(dataQuery, loading);
    Object.assign(dataResult, res);
  } catch (e) {
    notice.byError(e instanceof Error ? e.message : String(e));
  }
};

const openWin = (isOpen: boolean) => {
  //先查询后开窗：避免 el-table 在抽屉过渡零尺寸容器内接收数据导致布局塌缩（同 values 窗范式）
  if (isOpen) {
    onSearch();
  }
  isOpenWin.value = isOpen;
};
defineExpose({ openWin });

onMounted(() => {
  eventBus.on(PageEvent.data_do_query, (q) => onSearch(q as DataQuery));
});
onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>

<style scoped>
.blw-title {
  padding-right: 12px;
}
/*工作区定高 flex 列：el-main 自然滚动，空表不出滚动条*/
.blw-canvas {
  height: calc(100vh - 58px);
  background-color: var(--el-farms-win-bg-color);
}
.blw-header {
  height: auto;
  min-height: 60px;
  line-height: normal;
}
/*与池窗同款：inline-flex 容器保证 select 与关键字输入框同一基线*/
.blw-filters {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  vertical-align: top;
}
.blw-close {
  margin-left: auto;
  color: #ffffff;
  font-size: 18px;
}
.blw-close:hover {
  color: rgba(255, 255, 255, 0.85);
}
.blw-detail {
  margin: 0;
  padding: 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
.blw-fail {
  color: var(--el-color-danger);
  font-weight: 600;
}
</style>
