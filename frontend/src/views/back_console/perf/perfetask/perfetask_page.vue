<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <Data_querys :key="'q-' + onlyTodo" :placeholder="KW_PLACEHOLDER" :isShowQueryPlus="false" />
          <!--状态开关（范式同流程实例页 flowinstance_page：右浮搜索框左侧）：
              开（默认）=仅待评价，关=含已交历史；计数融入两侧文案-->
          <span class="state-switch">
            <el-switch v-model="onlyTodo" :active-text="`仅待评价（${todoTotal}）`"
              :inactive-text="`含历史（${allTotal}）`" @change="onStateToggle" />
          </span>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loadingFlag" :data="tableRows" :stripe="true" class="table">
              <el-table-column label="被评人" min-width="120" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.OBJNAME ?? row.SHEETID }}</template>
              </el-table-column>
              <el-table-column label="考核周期" min-width="180" show-overflow-tooltip>
                <template #default="{ row }">{{ row.CYCLENAME ?? row.CYCLEID }}</template>
              </el-table-column>
              <el-table-column label="评价组" min-width="150" show-overflow-tooltip>
                <template #default="{ row }">{{ row.GROUPNAME ?? row.GROUPID }}</template>
              </el-table-column>
              <!--独立窄列放组类型，避免组名长短不齐时标签忽前忽后-->
              <el-table-column label="组类型" width="84" align="center">
                <template #default="{ row }">
                  <el-tag v-if="groupTypeKind(row) === 'shared'" size="small" effect="plain"
                    class="group-type-tag group-type-tag--shared">共评</el-tag>
                  <el-tag v-else-if="groupTypeKind(row) === 'eval'" size="small" effect="plain"
                    class="group-type-tag group-type-tag--eval">环评</el-tag>
                  <span v-else class="group-type-empty">—</span>
                </template>
              </el-table-column>
              <el-table-column label="评分单元" min-width="150" show-overflow-tooltip>
                <template #default="{ row }">{{ row.UNITNAME ?? row.UNITID }}</template>
              </el-table-column>
              <el-table-column label="状态" width="100" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain"
                    :type="ETASK_STATE_DICT[row.TSTATE]?.type ?? 'info'">
                    {{ ETASK_STATE_DICT[row.TSTATE]?.label ?? row.TSTATE }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="备注" min-width="220">
                <template #default="{ row }">
                  <!--F3-4 NOTE 分流：重开特许票显黄色「重开说明」，普通退票维持红色「已退回」-->
                  <el-tooltip v-if="row.NOTE && row.REOPENFLAG === '1'" :content="row.NOTE" placement="top"
                    :show-after="200">
                    <!--tooltip 唯一子节点挂稳定 span（EP OnlyChild 纪律），截断交给 CSS-->
                    <span class="etask-note">
                      <el-tag type="warning" size="small" effect="light">重开说明</el-tag>
                      <span class="etask-note-text etask-note-text--muted">{{ row.NOTE }}</span>
                    </span>
                  </el-tooltip>
                  <el-tooltip v-else-if="row.NOTE" :content="row.NOTE" placement="top" :show-after="200">
                    <span class="etask-note">
                      <el-tag type="danger" size="small" effect="light">已退回</el-tag>
                      <span class="etask-note-text">{{ row.NOTE }}</span>
                    </span>
                  </el-tooltip>
                  <span v-else>—</span>
                </template>
              </el-table-column>
              <el-table-column label="时间" width="170">
                <template #default="{ row }">{{ rowTimeOf(row) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="100" align="center" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="openScore(row)">
                    {{ actionLabel(row) }}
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
          <!--:key 切 tab/换查询时重挂载，分页条 currentPage 同步回第一页-->
          <Data_page :key="pageKey" :remoteData="dataResult" />
        </el-footer>
      </el-container>
    </el-main>
    <!--评分大窗（第四宿主；待评可写、已交只读；保存/提交/撤回后刷新列表与进展计数）-->
    <Perfetask_score_win ref="scoreWinRef" v-model="scoreWinOpen" @changed="onScoreChanged" />
    <!--F7-S3 刀7 共评组共填大窗（按 FILLMODE 分流；待评可写、2/4 态只读回看）-->
    <Perfetask_shared_score_win ref="sharedWinRef" v-model="sharedWinOpen" @changed="onScoreChanged" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import {
  ETASK_API,
  ETASK_STATE_DICT,
  rowTimeOf,
  type EtaskRow,
  type MyTaskQueryBody,
} from './utils/perfetask';
import { groupTypeKind, isSharedEtask } from './utils/perfshared';
import Perfetask_score_win from './components/perfetask_score_win.vue';
import Perfetask_shared_score_win from './components/perfetask_shared_score_win.vue';

const eventBus = provideEventBus();

const KW_PLACEHOLDER = '周期名 / 被评人 / 评价组 / 评分单元';

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const loadingFlag = ref(false);
/** 状态开关：true=仅待评价（默认）；false=含已交历史（后端 scope=all） */
const onlyTodo = ref(true);
/** 关键字（由 Data_querys 的 default 规则映射，服务端内存过滤） */
const keyword = ref('');
const page = ref(1);
const pagesize = ref(dataResult.pageSize);
/** 分页条重挂载键 */
const pageKey = ref(0);
/** 我的进展·全局计数（不带 keyword，pagesize=1 轻取 totalSize） */
const todoTotal = ref(0);
const allTotal = ref(0);

const tableRows = computed<EtaskRow[]>(() => (dataResult.data ?? []) as EtaskRow[]);

const emptyText = computed(() => {
  if (keyword.value) {
    return `未找到匹配「${keyword.value}」的${onlyTodo.value ? '待评价' : '历史'}任务`;
  }
  return onlyTodo.value ? '暂无待评价任务' : '暂无历史评价';
});

/** 组装 /mine 入参（小驼峰 MyTaskQuery 形态，非通用 DataQuery） */
const buildBody = (): MyTaskQueryBody => ({
  scope: onlyTodo.value ? 'todo' : 'all',
  keyword: keyword.value || undefined,
  page: page.value,
  pagesize: pagesize.value,
});

const loadList = () => {
  farm2Request
    .submit(ETASK_API.mine, RequestTypeEnum.post, loadingFlag, buildBody())
    .then((resp: DataResponse) => {
      Object.assign(dataResult, resp.data as DataResult);
    })
    .catch((e: Error) => notice.byError(e.message));
};

/** 我的进展：两态各轻取一页一条只消费 totalSize；失败保留旧值不阻塞列表 */
const refreshCounts = () => {
  const targets: Array<[typeof todoTotal, 'todo' | 'all']> = [
    [todoTotal, 'todo'],
    [allTotal, 'all'],
  ];
  for (const [target, sc] of targets) {
    farm2Request
      .submit(ETASK_API.mine, RequestTypeEnum.post, undefined, {
        scope: sc,
        page: 1,
        pagesize: 1,
      })
      .then((resp: DataResponse) => {
        target.value = (resp.data as DataResult)?.totalSize ?? 0;
      })
      .catch(() => {
        /* 计数失败静默：保留上次值，下次写操作/重进页面再试 */
      });
  }
};

/**
 * 页面总线 → /mine 入参映射：
 * Data_querys 发 {rules:[{key:'default'}]}（带 rules）→ 更新 keyword 并回第一页；
 * Data_page 发 {page} 或 {pageSize}（无 rules）→ 仅更新分页，改档回第一页。
 */
const onBusQuery = (query: DataQuery) => {
  if (query.rules) {
    const kw = query.rules.find((r) => r.key === 'default')?.value;
    keyword.value = kw ? String(kw) : '';
    page.value = 1;
    pageKey.value++;
  }
  if (query.page) {
    page.value = query.page;
  }
  if (query.pageSize) {
    pagesize.value = query.pageSize;
    page.value = 1;
    pageKey.value++;
  }
  loadList();
};

/** 切状态开关：清关键字、回第一页后重查（查询框已由 :key 重挂载清空；同流程实例页 onStateToggle） */
const onStateToggle = () => {
  keyword.value = '';
  page.value = 1;
  pageKey.value++;
  loadList();
};

/*---------------- 评分大窗（M2 渲染/只读；M3 接保存提交撤回） ----------------*/
const scoreWinOpen = ref(false);
const scoreWinRef = ref<InstanceType<typeof Perfetask_score_win>>();
/** F7-S3 刀7 共填大窗（共评组 4 型任务分流，环评任务仍走老评分窗） */
const sharedWinOpen = ref(false);
const sharedWinRef = ref<InstanceType<typeof Perfetask_shared_score_win>>();

/** 操作按钮文案：待评态统一"评分"（组类型由独立"组类型"列表达，按钮不再区分）；历史态一律"查看" */
const actionLabel = (row: EtaskRow): string => (row.TSTATE === '1' ? '评分' : '查看');

const openScore = (row: EtaskRow) => {
  if (isSharedEtask(row)) {
    sharedWinRef.value?.openWin(row);
  } else {
    scoreWinRef.value?.openWin(row);
  }
};
/** 窗内写操作成功：刷新当前列表与"我的进展"计数；末页清空时回退一页防悬空 */
const onScoreChanged = () => {
  refreshCounts();
  if (page.value > 1 && tableRows.value.length === 1) {
    page.value--;
    pageKey.value++;
  }
  loadList();
};

onMounted(() => {
  loadList();
  refreshCounts();
  eventBus.on(PageEvent.data_do_query, (q) => onBusQuery(q as DataQuery));
});
</script>

<style scoped>
/* 状态开关：右浮紧邻搜索框左侧（DOM 在搜索框之后），范式同 flowinstance_page.state-switch */
.state-switch {
  float: right;
  margin-right: 4px;
  margin-bottom: 20px;
  font-size: 13px;
}

/* 退回原因单元格：危险标签+截断文本横排，全文走 tooltip */
.etask-note {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  vertical-align: middle;
}

.etask-note-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-color-danger);
}

/*F3-4 重开说明：黄色标签已表语义，文本走次级灰避免误读为退票*/
.etask-note-text--muted {
  color: var(--el-text-color-secondary);
}

/*组类型列标签：环评=系统蓝、共评=青色，同尺寸描边风格垂直对齐*/
.group-type-tag--eval {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}

.group-type-tag--shared {
  color: var(--el-color-cyan-600, #08979c);
  border-color: var(--el-color-cyan-500, #13c2c2);
  background: var(--el-color-cyan-50, #e6fffb);
}

.group-type-empty {
  color: var(--el-text-color-placeholder);
}
</style>
