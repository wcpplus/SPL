<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <!--按实例标题搜索（default 规则后端转 B.TITLE like）-->
            <Data_querys placeholder="实例标题" :isShowQueryPlus="false"></Data_querys>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                :highlight-current-row="true" class="table">
                <el-table-column prop="INSTANCETITLE" label="实例标题" min-width="220"
                  show-overflow-tooltip />
                <el-table-column prop="FLOWNAME" label="流程" min-width="140" />
                <el-table-column label="当前节点" min-width="160">
                  <template #default="scope">
                    <span>{{ scope.row.NODENAME }}</span>
                    <el-tag v-if="scope.row.CS_TOTAL" size="small" type="warning"
                      effect="plain" class="cs-tag">
                      会签 {{ scope.row.CS_DONE }}/{{ scope.row.CS_TOTAL }}
                    </el-tag>
                  </template>
                </el-table-column>
                <!--v0.18.0 SLA：节点配置了预警/超期时长才有这些字段；NORMAL 不渲染，只显临期/超期 pill-->
                <el-table-column v-if="hasWarnLevel" label="时限" min-width="140">
                  <template #default="scope">
                    <el-tag v-if="scope.row.WARNLEVEL === 'WARN'" size="small" type="warning"
                      effect="light">临期</el-tag>
                    <el-tag v-else-if="scope.row.WARNLEVEL === 'DUE'" size="small" type="danger"
                      effect="light">超期</el-tag>
                    <span v-if="scope.row.REMAINTEXT" class="remain-text"
                      :class="{ 'is-due': scope.row.WARNLEVEL === 'DUE' }">{{
                        scope.row.REMAINTEXT }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="CTIME" :formatter="formatCtime" label="派发时间" min-width="170" />
                <el-table-column fixed="right" label="操作" width="110">
                  <template #default="scope">
                    <el-button link type="primary" icon="EditPen" size="small"
                      @click="openTask(scope.row)">办理</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <Data_page :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>

    <!--办理弹窗-->
    <Flow_task_dialog ref="taskDialogRef" @saved="doDataQuery()" />
  </el-container>
</template>

<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Flow_task_dialog from './components/flow_task_dialog.vue';
import { nextTick, onMounted, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import dic from '../utils/dictinarys';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';

const eventBus = provideEventBus();
const route = useRoute();
const router = useRouter();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const taskDialogRef = ref();

const formatCtime = (_row: never, _column: never, cellValue: string) =>
  dic.formatTime14(cellValue);

/**v0.18.0 SLA：会话内出现过时限字段即保持"时限"列显示（混排待办翻页时列不抖动，审查修复 L2） */
const hasWarnLevel = ref(false);

/**待办分页查询 */
const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  farm2Request.search('api/flowtask/todo/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
      hasWarnLevel.value = hasWarnLevel.value
        || (remoteResult.data || []).some(
          (row) => (row as Record<string, unknown>).WARNLEVEL !== undefined);
    })
    .catch((msg: string) => notice.byError(msg));
};

const openTask = (row: { ID: string }) => {
  taskDialogRef.value.openWin(row.ID);
};

onMounted(() => {
  doDataQuery();
  //v0.18.0 F3 深链：?taskid= 带参进入自动弹该任务办理窗（消息/门户直达）；
  //弹窗自带属主/状态校验，任务不存在或已办结提示错误不空白；弹后清参防 F5 重复弹
  const taskid = route.query.taskid as string | undefined;
  if (taskid) {
    nextTick(() => {
      taskDialogRef.value?.openWin(taskid);
    });
    router.replace({ query: { ...route.query, taskid: undefined } });
  }
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
});
</script>

<style scoped>
.cs-tag {
  margin-left: 6px;
}

.remain-text {
  margin-left: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-variant-numeric: tabular-nums;
}

.remain-text.is-due {
  color: var(--el-color-danger);
}
</style>
