<template>
  <el-dialog v-model="isOpenWin" title="选择系统参数" width="700" :append-to-body="true"
    style="background-color: rgb(248, 248, 250);">
    <el-container style="height: 450px;">
      <el-main>
        <el-container>
          <el-aside width="150px" style="padding-left: 20px;">
            <el-segmented v-model="value" v-loading="loadingGroups" id="key" aria-label="name"
              @change="chooseGroupEvent"
              style="background-color: #fff;padding: 20px; width: 100%;margin-top: 10px;border-radius: 1em;"
              :options="options" direction="vertical" size="small">
              <template #default="scope">
                <div style="border-radius: 1em;">
                  <div>{{ scope.item.label }}</div>
                </div>
              </template>
            </el-segmented>
          </el-aside>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="参数名称" :isShowQueryPlus="false">
              </Data_querys>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" sortable="custom" prop="NAME" label="参数名称" min-width="150" />
                  <el-table-column sortable="custom" prop="PKEY" label="参数关键字" min-width="200" />
                  <el-table-column fixed="right" label="操作" width="70">
                    <template #default="scope">
                      <el-button link type="primary" icon="Select" size="small" @click="chooseClick(scope.row)">
                        选择
                      </el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-main>
            <el-footer>
              <!--分页框-->
              <Data_page :remoteData="dataResult" />
            </el-footer>
          </el-container>
        </el-container>
      </el-main>
    </el-container>
    <!--高级查询表单-->
    <Parameter_form_query></Parameter_form_query>
  </el-dialog>
</template>
<script setup lang="ts">
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import Parameter_form_query from '../../parameter/components/parameter_form_query.vue';
import type { Parameter } from '../../parameter/utils/parameter';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';

const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const isOpenWin = ref(false);
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};

//---------------------------------------------------------
// 参数分组导航
const value = ref('all');
const loadingGroups = ref(true);
const options = reactive<[{ value?: string, label?: string }]>([{}]);

/**
 * 切换参数分组
 */
const chooseGroupEvent = (groupkey: string | number | boolean) => {
  if (groupkey == 'all') {
    doDataQuery({ rules: [] });
  } else {
    doDataQuery({ rules: [{ key: 'GKEY', value: groupkey as string, compara: '=' }] });
  }
}

/**
 * 加载参数分组（只保留存在USERABLE=1参数的分组）
 */
const doQueryGroups = async () => {
  // 并行拉取：全部分组 + 存在USERABLE=1参数的GKEY集合
  const groupsPromise = farm2Request.submit("api/parameter/groups", RequestTypeEnum.post, loadingGroups, {});
  const usablePromise = farm2Request.search('api/parameter/query', {
    page: 1,
    pageSize: 10000,
    rules: [{ key: 'USERABLE', value: '1', compara: '=' }]
  } as DataQuery, ref(false));

  Promise.all([groupsPromise, usablePromise])
    .then(([groupsResult, usableResult]) => {
      // 从可覆盖参数中提取唯一的GKEY集合
      const usableKeys = new Set<string>();
      ((usableResult as DataResult).data as [{ GKEY?: string }] || []).forEach((item) => {
        if (item.GKEY) {
          usableKeys.add(item.GKEY);
        }
      });
      options.splice(0, options.length);
      ((groupsResult as DataResponse).data as [{ name: string, key: string }]).forEach((item) => {
        // 只保留存在可覆盖参数的分组
        if (usableKeys.has(item.key)) {
          options.push({ label: item.name, value: item.key });
        }
      });
      options.unshift({ value: 'all', label: '全部' });
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}
//---------------------------------------------------------

const props = defineProps({
  chooseHandle: {
    type: Function,
    required: true,
  }
});

/**
 * 选择单条参数
 * @param row
 */
const chooseClick = (row: Parameter & { ID: string }) => {
  props.chooseHandle(row);
  isOpenWin.value = false;
}

/**
 * 后台检索查询--HTTP(POST)，只查询USERABLE=1的系统参数
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  // 只查询USERABLE=1（允许个性化）的系统参数
  QueryUtils.initRule(dataQuery, "USERABLE", "1", "=");
  farm2Request.search('api/parameter/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

const openWin = () => {
  isOpenWin.value = true;
  doQueryGroups();
  doDataQuery();
}

defineExpose({
  openWin,
});
//---------------------------------------------------------
onMounted(() => {
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
});
</script>
