<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <Data_querys placeholder="盘点项目名称" :isShowQueryPlus="false"></Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('perftreview.edit')" type="primary" plain icon="Plus"
                @click="() => formRef?.openWin()">新建盘点项目</el-button>
              <el-button v-if="hasPerm('perftreview.edit')" type="danger" plain icon="Delete"
                :disabled="multipleSelection.length === 0" @click="batchPurge">删除作废项目</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true" class="table"
                @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="46" :selectable="(row: { TSTATE: string }) => row.TSTATE === '9'" />
                <el-table-column prop="NAME" fixed="left" label="盘点项目名称" min-width="240" show-overflow-tooltip />
                <el-table-column label="状态" width="110">
                  <template #default="{ row }">
                    <el-tag :type="TSTATE_MAP[row.TSTATE]?.type ?? 'info'" size="small" effect="plain">
                      {{ TSTATE_MAP[row.TSTATE]?.text ?? row.TSTATE }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="绑定周期" width="170">
                  <template #default="{ row }">
                    <span class="tr-cycle">
                      横 {{ row.CYCLEXID === NONE ? '不绑' : '已绑' }} / 纵 {{ row.CYCLEYID === NONE ? '不绑' : '已绑' }}
                    </span>
                  </template>
                </el-table-column>
                <el-table-column prop="CUSERKEY" label="创建人" width="120" />
                <el-table-column label="创建时间" width="160">
                  <template #default="{ row }">{{ fmtDate14(row.CTIME) }}</template>
                </el-table-column>
                <el-table-column label="操作" width="280" align="center" fixed="right">
                  <template #default="{ row }">
                    <el-button type="primary" link :disabled="row.TSTATE === '0'"
                      @click="() => matrixRef?.openWin(row.ID)">查看矩阵</el-button>
                    <template v-if="hasPerm('perftreview.edit') && row.TSTATE !== '9'">
                      <el-button type="primary" link @click="() => formRef?.openEdit(row.ID)">配置</el-button>
                      <el-button type="primary" link @click="() => copyProject(row)">复制</el-button>
                      <el-button type="danger" link @click="() => voidProject(row)">作废</el-button>
                    </template>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <Data_page :key="pageKey" :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
    <FormWin ref="formRef" @changed="doDataQuery()" />
    <MatrixWin ref="matrixRef" />
  </el-container>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import mitt from 'mitt';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import FormWin from './components/perftreview_form_win.vue';
import MatrixWin from './components/perftreview_matrix_win.vue';
import { TSTATE_MAP, NONE, voidTreview, copyTreview, batchPurgeTreviews } from './utils/perftreview';

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const pageKey = ref(0);

const formRef = ref<InstanceType<typeof FormWin>>();
const matrixRef = ref<InstanceType<typeof MatrixWin>>();

/** 时间格式 yyyyMMddHHmmss → yyyy-MM-dd HH:mm:ss */
const fmtDate14 = (raw?: string) => {
  if (!raw || raw.length < 14) { return raw || '—'; }
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)} ${raw.slice(8, 10)}:${raw.slice(10, 12)}:${raw.slice(12, 14)}`;
};

const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  farm2Request.search('api/perftreview/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

const doFilterQuery = (query?: DataQuery) => {
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery(query);
};

/** 一键复制（含规则与全部名单成员，不带格位/标签/留痕） */
const copyProject = async (row: { ID: string; NAME: string }) => {
  const { value } = await ElMessageBox.prompt('请输入新项目名称', '复制盘点项目', {
    inputValue: row.NAME + '-副本',
    confirmButtonText: '复制',
    cancelButtonText: '取消',
  });
  copyTreview(row.ID, value, loadingFlag)
    .then(() => { ElMessage.success('已复制（含规则与全部名单成员）'); doDataQuery(); })
    .catch((msg: Error) => notice.byError(msg.message));
};

/** 多选（仅作废行可勾）批量物理删除 */
const multipleSelection = ref<{ ID: string; NAME: string }[]>([]);
const handleSelectionChange = (rows: { ID: string; NAME: string }[]) => {
  multipleSelection.value = rows;
};
const batchPurge = async () => {
  await ElMessageBox.confirm(
    `确定物理删除选中的 ${multipleSelection.value.length} 个作废项目？将连带删除其名单/格位/标签/留痕，不可恢复。`,
    '删除作废项目', { type: 'warning' });
  batchPurgeTreviews(multipleSelection.value.map((r) => r.ID), loadingFlag)
    .then(() => { ElMessage.success('已删除'); doDataQuery(); })
    .catch((msg: Error) => notice.byError(msg.message));
};

const voidProject = async (row: { ID: string; NAME: string }) => {
  await ElMessageBox.confirm(
    `确定作废盘点项目「${row.NAME}」？作废后留档不可再用（不物理删除）。`, '作废确认', { type: 'warning' });
  voidTreview(row.ID, loadingFlag)
    .then(() => { ElMessage.success('已作废'); doDataQuery(); })
    .catch((msg: Error) => notice.byError(msg.message));
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    const q = (query as DataQuery) || {};
    if (q.page === undefined || q.page === 1) {
      doFilterQuery(q);
    } else {
      doDataQuery(q);
    }
  });
});

onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>

<style scoped>
.tr-cycle {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
