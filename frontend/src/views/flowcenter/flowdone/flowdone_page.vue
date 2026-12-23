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
                <el-table-column prop="INSTANCETITLE" label="实例标题" min-width="200"
                  show-overflow-tooltip />
                <el-table-column prop="FLOWNAME" label="流程" min-width="120" />
                <el-table-column label="办理节点" min-width="140">
                  <template #default="scope">
                    <span>{{ scope.row.NODENAME }}</span>
                    <el-tag v-if="scope.row.CS_TOTAL" size="small" type="warning"
                      effect="plain" style="margin-left:6px">
                      会签 {{ scope.row.CS_DONE }}/{{ scope.row.CS_TOTAL }}
                    </el-tag>
                  </template>
                </el-table-column>
                <!--任务已办但实例可能仍在运行（后续节点等他人办），实例状态独立展示-->
                <el-table-column label="流程状态" min-width="95">
                  <template #default="scope">
                    <el-tag size="small" :type="dic.instanceStateType(scope.row.INSTANCESTATE || '')">
                      {{ dic.instanceStateName(scope.row.INSTANCESTATE || '') }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="DONETIME" :formatter="formatTime" label="处理时间"
                  min-width="170" />
                <el-table-column label="决策" min-width="90">
                  <template #default="scope">
                    <!--DECISIONNAME=后端按节点按钮配置翻译的中文；DECISION 原值仅用于转交配色；
                        转交任务的 COMMENT=转交备注，悬停查看（意见列已删，详情时间线亦可见）-->
                    <el-tooltip v-if="scope.row.COMMENT" :content="'备注：' + scope.row.COMMENT"
                      placement="top">
                      <el-tag size="small" type="warning">
                        {{ dic.decisionName(scope.row.DECISIONNAME || scope.row.DECISION) }}
                      </el-tag>
                    </el-tooltip>
                    <el-tag v-else size="small" type="info">
                      {{ dic.decisionName(scope.row.DECISIONNAME || scope.row.DECISION) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column fixed="right" label="操作" width="150">
                  <template #default="scope">
                    <!--办理表单快照（点开懒拉；历史任务/转交点开显示空态）-->
                    <el-button link type="primary" icon="Document" size="small"
                      @click="openSnapshot(scope.row)">快照</el-button>
                    <el-button link type="primary" icon="View" size="small"
                      @click="openDetail(scope.row)">详情</el-button>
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

    <!--实例详情抽屉（公共组件·办理人形态）-->
    <Instance_detail_drawer mode="done" ref="drawerRef" />
    <!--办理表单快照弹窗-->
    <Task_snapshot_dialog ref="snapshotRef" />
  </el-container>
</template>

<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Instance_detail_drawer from '../components/instance_detail_drawer.vue';
import Task_snapshot_dialog from '../components/task_snapshot_dialog.vue';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import QueryUtils from '@/hook/farmQueryUtils';
import dic from '../utils/dictinarys';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';

const eventBus = provideEventBus();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const drawerRef = ref();
const snapshotRef = ref();

const formatTime = (_row: never, _column: never, cellValue: string) =>
  dic.formatTime14(cellValue);

/**已办分页查询（后端固定 STATE='2' + 任务归属人，按处理时间倒序） */
const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  farm2Request.search('api/flowtask/done/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => notice.byError(msg));
};

const openDetail = (row: { INSTANCEID: string }) => {
  drawerRef.value.openWin(true, row.INSTANCEID);
};

/**快照查看（大字段不随列表行走，点开懒拉：本人已办端点带归属校验） */
const openSnapshot = (row: { ID: string; INSTANCETITLE?: string; NODENAME?: string; DONETIME?: string }) => {
  farm2Request.submit('api/flowtask/done/snapshot?taskid=' + encodeURIComponent(row.ID),
    RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as { snapshot: string };
      snapshotRef.value.openWin(true, {
        title: row.INSTANCETITLE,
        nodeName: row.NODENAME,
        donetime: row.DONETIME,
        snapshot: data.snapshot,
      });
    })
    .catch((msg: string) => notice.byError(msg));
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
});
</script>
