<template>
  <el-dialog title="事件统计" v-if="state.dialogVisible" :append-to-body="true"
    style="background-color: rgb(248, 248, 250);" v-model="state.dialogVisible" width="900">
    <el-container style="height: 500px;">
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件-->
              <div style="display: flex;float: right;">
                <!-- 年查询条件 -->
                <el-form-item label="年：">
                  <el-select v-model="queryForm.year" clearable placeholder="请选择" style="width: 120px"
                    @change="handleYearChange">
                    <el-option v-for="item in enums.Years" :key="item.key" :label="item.title" :value="item.key" />
                  </el-select>
                </el-form-item>

                <!-- 月查询条件 -->
                <el-form-item label="月：" style="margin-left: 10px;">
                  <el-select v-model="queryForm.month" clearable placeholder="请选择" style="width: 100px"
                    @change="handleMonthChange">
                    <el-option v-for="item in enums.Months" :key="item.key" :label="item.title" :value="item.key" />
                  </el-select>
                </el-form-item>

                <!-- 对象查询条件 -->
                <el-form-item label="对象：" style="margin-left: 10px;">
                  <el-select v-model="queryForm.objType" clearable placeholder="请选择" style="width: 180px"
                    @change="handleObjTypeChange">
                    <el-option v-for="item in enums.ObjectTypes" :key="item.key" :label="item.title + ' : ' + item.key"
                      :value="item.key" />
                  </el-select>
                </el-form-item>

                <!-- 动作查询条件 -->
                <el-form-item label="动作：" style="margin-left: 10px;">
                  <el-select v-model="queryForm.actionType" clearable placeholder="请选择" style="width: 180px"
                    @change="handleActionTypeChange">
                    <el-option v-for="item in enums.ActionTypes" :key="item.key" :label="item.title + ' : ' + item.key"
                      :value="item.key" />
                  </el-select>
                </el-form-item>

                <div class="farm2-data-buttons-operators">
                  <el-button v-if="false" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
                  <el-button v-if="false" icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
                </div>
              </div>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true" show-summary
                  :summary-method="getSummaries" @selection-change="handleSelectionChange" :highlight-current-row="true"
                  class="table" @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="55" />
                  <el-table-column fixed="left" sortable="custom" prop="OBJTYPE" label="事件对象" width="200">
                    <template #default="scope">
                      {{ scope.row.OBJTYPE_ALT }}
                    </template>
                  </el-table-column>
                  <el-table-column fixed="left" sortable="custom" prop="ACTIONTYPE" label="事件动作" width="200">
                    <template #default="scope">
                      {{ scope.row.ACTIONTYPE_ALT }}
                    </template>
                  </el-table-column>
                  <el-table-column sortable="custom" prop="YMD" label="年月日" :formatter="dic.formatTime" width="100" />
                  <el-table-column sortable="custom" v-if="false" prop="YM" label="年月" min-width="120" />
                  <el-table-column sortable="custom" v-if="false" prop="Y" label="年" min-width="90" />
                  <el-table-column sortable="custom" prop="EVENTCOUNT" label="周期累积" min-width="90" />
                  <el-table-column sortable="custom" prop="ETIME" label="修改时间" :formatter="dic.formatTime"
                    min-width="120" />
                  <el-table-column v-if="false" fixed="right" label="操作" min-width="200">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                        查看
                      </el-button>
                      <el-button link type="primary" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                        修改
                      </el-button>
                      <el-button link type="danger" icon="Delete" size="small"
                        @click="dataDeleteClick(scope.row)">删除</el-button>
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
    <EventStats_form_query></EventStats_form_query>
    <!--数据实体表单-->
    <EventStats_form_data></EventStats_form_data>
  </el-dialog>
</template>

<script setup lang="ts">
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import EventStats_form_query from './components/eventstats_form_query.vue';
import EventStats_form_data from './components/eventstats_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import dic from './utils/dictinarys'
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import farmClientUtils from '@/hook/farmClientUtils';

//---------------------------------------------------------
//路由信息：
//import eventstats_page from "@/views/system/eventstats/eventstats_page.vue";
// {
//     path: "eventstats",
//     name: "eventstats_page",
//     component: eventstats_page,
//     meta: { title: "事件日志" },
//   },
//---------------------------------------------------------
const isLoading = ref(false);//加载状态：true|false
const state = reactive({
  dialogVisible: false
})
const queryForm = reactive({
  objType: '',
  actionType: '',
  year: '',      // 新增：年
  month: '',     // 新增：月
})
const id2Ref = ref('');
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const enums = reactive({
  ObjectTypes: [] as Array<{ title: string, key: string }>,
  ActionTypes: [] as Array<{ title: string, key: string }>,
  Years: [] as Array<{ title: string, key: string }>,      // 新增：年选项
  Months: [] as Array<{ title: string, key: string }>,     // 新增：月选项
});

//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 加载枚举数据
 */
const loadEnums = () => {
  farmClientUtils.postObject('api/eventlog/enums', {}, (list: object) => {
    enums.ObjectTypes = (list as { ObjectTypes: [], ActionTypes: [], UserTypes: [] }).ObjectTypes;
    enums.ActionTypes = (list as { ObjectTypes: [], ActionTypes: [], UserTypes: [] }).ActionTypes;
  }, isLoading)

  // 初始化年选项（最近10年）
  initYearOptions();

  // 初始化月选项（12个月）
  initMonthOptions();
}

/**
 * 初始化年选项（最近10年）
 */
const initYearOptions = () => {
  const currentYear = new Date().getFullYear();
  enums.Years = [];
  for (let i = 0; i < 10; i++) {
    const year = currentYear - i;
    enums.Years.push({
      title: `${year}年`,
      key: String(year)
    });
  }
}

/**
 * 初始化月选项（12个月）
 */
const initMonthOptions = () => {
  enums.Months = [];
  for (let i = 1; i <= 12; i++) {
    const month = i.toString().padStart(2, '0'); // 格式化为 01, 02, ... 12
    enums.Months.push({
      title: `${month}月`,
      key: month
    });
  }
}

/**
 * 年选择变化处理
 */
const handleYearChange = (value: string) => {
  if (value) {
    QueryUtils.initRule(dataQuery, 'Y', value, '=');
  } else {
    QueryUtils.removeRuleByKey(dataQuery.rules!, 'Y');
  }
  doDataQuery();
}

/**
 * 月选择变化处理
 */
const handleMonthChange = (value: string) => {
  if (value) {
    if (!queryForm.year) {
      queryForm.year = new Date().getFullYear().toString();
    }
    QueryUtils.initRule(dataQuery, 'YM', queryForm.year + queryForm.month, '=');
  } else {
    QueryUtils.removeRuleByKey(dataQuery.rules!, 'YM');
  }
  doDataQuery();
}

/**
 * 对象类型选择变化处理
 */
const handleObjTypeChange = (value: string) => {
  if (value) {
    QueryUtils.initRule(dataQuery, 'OBJTYPE', value, '=');
  } else {
    QueryUtils.removeRuleByKey(dataQuery.rules!, 'OBJTYPE');
  }
  doDataQuery();
}

/**
 * 动作类型选择变化处理
 */
const handleActionTypeChange = (value: string) => {
  if (value) {
    QueryUtils.initRule(dataQuery, 'ACTIONTYPE', value, '=');
  } else {
    QueryUtils.removeRuleByKey(dataQuery.rules!, 'ACTIONTYPE');
  }
  doDataQuery();
}

/**
 * 自定义合计方法 - 只合计"周期累积"列
 */
const getSummaries = (param: {
  columns: Array<{ property: string }>;
  data: Array<Record<string, unknown>>
}): string[] => {
  const { columns, data } = param;

  // 第一列显示"合计"文字
  const sums: string[] = ['合计', '', '', '', '', ''];

  // 找到 EVENTCOUNT 列的索引并计算合计
  columns.forEach((column, index) => {
    if (column.property === 'EVENTCOUNT') {
      const values = data.map((item) => Number(item[column.property]));
      const sum = values.reduce((prev, curr) => {
        const value = Number(curr);
        if (!isNaN(value)) {
          return prev + curr;
        } else {
          return prev;
        }
      }, 0);
      sums[index] = sum.toFixed(0); // 整数不保留小数
    }
  });

  return sums;
};

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  QueryUtils.initRule(dataQuery, "id2", id2Ref.value, "=");
  farm2Request.search('api/eventstats/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[]) => {
  Farm2Request.submit(
    'api/eventstats/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 打开数据更新窗口-事件
 * @param row 选定行数据
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row, id2: id2Ref.value } });
}

/**
 * 删除一条-事件
 * @param row 选定行数据
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID]);
    }).catch(() => { });
}

/**
 * 删除多条-事件
 * @param row
 */
const datasDeleteClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据，确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids);
    }).catch(() => { });
}

/**
 * 打开数据查看窗口-事件
 * @param row 选定行数据
 */
const dataViewClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
}

/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), id2: id2Ref.value } });
}

//---------------------------------------------------------
const openWin = (isOpen: boolean, id2: string) => {
  loadEnums();
  id2Ref.value = id2;
  //页面加载后调用默认查询事件
  doDataQuery();
  state.dialogVisible = isOpen;
}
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
defineExpose({
  openWin,
});
</script>
