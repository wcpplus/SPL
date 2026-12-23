<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <Data_querys placeholder="实例标题" :isShowQueryPlus="false"></Data_querys>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
              :highlight-current-row="true" class="table">
              <el-table-column prop="TITLE" label="实例标题" min-width="220"
                show-overflow-tooltip />
              <el-table-column prop="FLOWKEY" label="流程标识" min-width="150" />
              <el-table-column label="状态" min-width="150">
                <template #default="scope">
                  <div class="state-cell">
                    <el-tag v-if="scope.row.PARALLELCOUNT > 0" size="small"
                      style="color:#7c3aed;border-color:#7c3aed;background:#f5f3ff;">
                      并行中×{{ scope.row.PARALLELCOUNT }}
                    </el-tag>
                    <el-tooltip v-if="scope.row.WAITTRIGERTIME" placement="top"
                      :content="'定时等待中，将于 '
                        + dic.formatTime14(scope.row.WAITTRIGERTIME) + ' 自动继续'">
                      <el-tag size="small" type="info">
                        <el-icon style="vertical-align: -2px;"><Timer /></el-icon>
                        定时等待中
                      </el-tag>
                    </el-tooltip>
                    <!--完成态中性标签（结果以详情内模板文本为准，不预设红绿）；其余按实例状态-->
                    <el-tag v-if="!scope.row.WAITTRIGERTIME" size="small"
                      :type="dic.instanceStateType(scope.row.STATE)">
                      {{ dic.instanceStateName(scope.row.STATE) }}
                    </el-tag>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="CTIME" :formatter="formatCtime" label="发起时间" min-width="170" />
              <el-table-column fixed="right" label="操作" width="100">
                <template #default="scope">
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
    </el-main>

    <!--实例详情抽屉（公共组件·发起人形态）-->
    <Instance_detail_drawer mode="mine" ref="drawerRef" />
  </el-container>
</template>

<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Instance_detail_drawer from '../components/instance_detail_drawer.vue';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import dic from '../utils/dictinarys';
import { Timer } from '@element-plus/icons-vue';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';

const eventBus = provideEventBus();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const drawerRef = ref();

const formatCtime = (_row: never, _column: never, cellValue: string) =>
  dic.formatTime14(cellValue);

const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  farm2Request.search('api/flowmine/instances/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => notice.byError(msg));
};

const openDetail = (row: { ID: string }) => {
  drawerRef.value.openWin(true, row.ID);
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
});
</script>

<style scoped>
/*状态列：并行徽标与状态标签横排*/
.state-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
</style>
