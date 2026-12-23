<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <Data_querys placeholder="登录名|姓名|联系方式值" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Delete" type="danger" :disabled="multipleSelection.length === 0"
                @click="datasDeleteClick" plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column v-if="false" sortable="custom" prop="ID" label="主键" min-width="120" />
                <el-table-column sortable="custom" prop="LOGINNAME" label="登录名" min-width="120" />
                <el-table-column sortable="custom" prop="USERNAME" label="用户姓名" min-width="120" />
                <el-table-column sortable="custom" prop="MODEL" :formatter="dic.formatMODEL" label="类型" min-width="90" />
                <el-table-column sortable="custom" prop="CONTACT" label="联系方式值" min-width="200"
                  show-overflow-tooltip />
                <el-table-column sortable="custom" prop="ISPRIMARY" label="首选" min-width="70" align="center">
                  <template #default="scope">
                    <el-tag v-if="scope.row.ISPRIMARY === '1'" type="warning" size="small" disable-transitions>首选</el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="NOTE" label="备注" min-width="180" show-overflow-tooltip />
                <el-table-column sortable="custom" prop="ETIME" label="修改时间" min-width="140" />
                <el-table-column fixed="right" label="操作" min-width="200">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small"
                      @click="dataViewClick(scope.row)">查看</el-button>
                    <el-button link type="primary" icon="Edit" size="small"
                      @click="dataEditClick(scope.row)">修改</el-button>
                    <el-button link type="danger" icon="Delete" size="small"
                      @click="dataDeleteClick(scope.row)">删除</el-button>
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
  </el-container>
  <Localcontacts_form_query></Localcontacts_form_query>
  <Localcontacts_form_data></Localcontacts_form_data>
</template>
<script lang="ts">
export default { name: 'LocalcontactsPage' };
</script>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import dic from './utils/dictinarys';
import Localcontacts_form_query from './components/localcontacts_form_query.vue';
import Localcontacts_form_data from './components/localcontacts_form_data.vue';

const eventBus = mitt();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const multipleSelection = ref<{ ID: string }[]>([]);
const handleSelectionChange = (selection: { ID: string }[]) => {
  multipleSelection.value = selection;
};

const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/localcontacts/query', Object.assign(dataQuery, query), loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
};

const doDataDelete = (ids: string[]) => {
  Farm2Request.submit('api/localcontacts/batch', RequestTypeEnum.delete, loadingFlag, ids)
    .then(() => { doDataQuery(); })
    .catch((msg: string) => { notice.byError(msg); });
};

const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
};
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => { doDataDelete([row.ID]); }).catch(() => { });
};
const datasDeleteClick = () => {
  const ids = multipleSelection.value.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => { doDataDelete(ids); }).catch(() => { });
};
const dataViewClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
};
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
});
onBeforeMount(() => {
  provide('eventBus', eventBus);
});
onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>
