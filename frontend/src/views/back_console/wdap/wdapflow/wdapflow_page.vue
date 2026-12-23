<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="流程名" :isShowQueryPlus="true">
            </Data_querys>
            <div style="float: right;margin-right: 10px;">
              <!--扩展名筛选（选项为当前流程中已配置过的扩展名）-->
              <el-select v-model="exnameFilter" placeholder="扩展名:全部" clearable style="width: 150px; margin-left: 8px;"
                @change="exnameFilterChange">
                <el-option v-for="exname in exnameOptions" :key="exname" :label="exname" :value="exname" />
              </el-select>
            </div>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column sortable="custom" prop="NAME" label="流程名" min-width="220" />
                <el-table-column sortable="custom" prop="EXNAME" label="扩展名" min-width="120" />
                <el-table-column sortable="custom" prop="SIZEMIN" label="最小文件" :formatter="dic.formatFileSize"
                  min-width="120" />
                <el-table-column sortable="custom" prop="SIZEMAX" label="最大文件" :formatter="dic.formatFileSize"
                  min-width="120" />
                <el-table-column sortable="custom" prop="STATE" label="状态" min-width="100">
                  <template #default="scope">
                    <el-button :type="scope.row.STATE == '1' ? 'success' : 'info'" size="small"
                      @click="toggleStatus(scope.row.ID)">
                      {{ scope.row.STATE == '1' ? '可用' : '禁用' }}
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="NOTE" label="备注" min-width="250" />
                <el-table-column fixed="right" label="操作" width="340">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button link type="primary" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
                    <el-button link type="success" icon="Share" size="small" @click="flowEditClick(scope.row)">
                      流程配置
                    </el-button>
                    <el-button link type="warning" icon="CopyDocument" size="small"
                      @click="dataCopyClick(scope.row)">复制</el-button>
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
  <WdapFlow_form_query></WdapFlow_form_query>
  <!--数据实体表单-->
  <WdapFlow_form_data></WdapFlow_form_data>
  <!--流程设计-->
  <wdapflow_flow_design ref="flowWinRef"></wdapflow_flow_design>
</template>
<script setup lang="ts">
import wdapflow_flow_design from './components/wdapflow_flow_design.vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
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
import farmClientUtils from '@/hook/farmClientUtils';
import WdapFlow_form_query from './components/wdapflow_form_query.vue';
import WdapFlow_form_data from './components/wdapflow_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import dic from './utils/dictinarys'
//---------------------------------------------------------
//路由信息：
//import wdapflow_page from "@/views/system/wdapflow/wdapflow_page.vue";
// {
//     path: "wdapflow",
//     name: "wdapflow_page",
//     component: wdapflow_page,
//     meta: { title: "转换流程" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const flowWinRef = ref();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const exnameFilter = ref('');//扩展名筛选（空为全部）
const exnameOptions = ref<string[]>([]);//扩展名筛选选项（当前流程中已配置过的扩展名）
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //扩展名筛选：选中时按EXNAME模糊匹配，清除时移除该条件
  if (exnameFilter.value) {
    QueryUtils.initRule(dataQuery, 'EXNAME', exnameFilter.value, 'like');
  } else if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'EXNAME');
  }
  farm2Request.search('api/wdapflow/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
      loadExnameOptions();//列表刷新后同步刷新扩展名选项（流程可能增删改）
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 加载扩展名筛选项（当前流程中已配置过的扩展名）--HTTP(POST)
 */
const loadExnameOptions = () => {
  farmClientUtils.postObject('api/wdapflow/configedExnames', {}, (data) => {
    exnameOptions.value = data as string[];
  });
}

/**
 * 扩展名筛选变更-事件
 */
const exnameFilterChange = () => {
  doDataQuery();
}

/**
 * 切换流程启用/禁用状态--HTTP(POST)
 * @param id 流程id
 */
const toggleStatus = (id: string) => {
  farmClientUtils.postObject('api/wdapflow/toggleStatus', { id: id }, () => {
    doDataQuery();
  });
}

/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[]) => {
  Farm2Request.submit(
    'api/wdapflow/batch',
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
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 打开流程设计窗口
 * @param row 选定行数据
 */
const flowEditClick = (row: { ID: string }) => {
  flowWinRef.value.openWin(row.ID);
}


/**
 * 复制一条-事件（含流程节点和连线，副本默认禁用）
 * @param row 选定行数据
 */
const dataCopyClick = (row: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('确认复制流程【' + row.NAME + '】（含流程配置）?', { icon: 'QuestionFilled' })
    .then(() => {
      farmClientUtils.postObject('api/wdapflow/copy', { id: row.ID }, () => {
        doDataQuery();
      });
    }).catch(() => { });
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
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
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
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
}

//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //页面加载后调用默认查询事件
  doDataQuery();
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
})
</script>
