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
            <Data_querys placeholder="名称" :isShowQueryPlus="true">
              <!--只看启用模型开关，默认开启-->
              <el-switch v-model="onlyEnabled" inline-prompt active-text="启用" inactive-text="全部"
                @change="onOnlyEnabledChange"
                style="margin-right: 8px; margin-bottom: 20px; vertical-align: middle; --el-switch-on-color: var(--el-color-success);" />
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
              <el-button icon="Monitor" type="success" @click="userTestClick" plain>测试模型加载</el-button>
              <el-dropdown style="margin-left: 12px;">
                <el-button type="primary">
                  批量设置<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="setState(null, true)">批量启用</el-dropdown-item>
                    <el-dropdown-item @click="setState(null, false)">批量禁用</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" sortable="custom" prop="TITLE" label="标题" min-width="200" />
                <el-table-column :formatter="dic.formatSTATE" sortable="custom" prop="STATE" label="状态" min-width="80">
                  <template #default="scope">
                    <el-button size="small" v-if="scope.row.STATE == '0'" type="danger"
                      @click="setState(scope.row)">禁用</el-button>
                    <el-button size="small" v-if="scope.row.STATE == '1'" type="success"
                      @click="setState(scope.row)">启用</el-button>
                  </template>
                </el-table-column>
                <el-table-column  prop="MODELLEVEL" label="优先级" min-width="100">
                  <template #header>
                    <el-tooltip content="组件配置&quot;自动适配&quot;模型时，优先选用高优先级接口" placement="top">
                      <span>优先级<el-icon style="vertical-align: middle;"><QuestionFilled /></el-icon></span>
                    </el-tooltip>
                  </template>
                  <template #default="scope">
                    <el-select size="small" style="width: 70px;" :model-value="scope.row.MODELLEVEL == null ? 0 : scope.row.MODELLEVEL"
                      @change="(val: number) => setModellevel(scope.row, val)">
                      <el-option label="低" :value="0" />
                      <el-option label="中" :value="1" />
                      <el-option label="高" :value="2" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="FUNCKEY" label="模型类型" min-width="140">
                  <template #default="scope">
                    <span>{{ dic.formatFunckey(null, null, scope.row.FUNCKEY) }}</span>
                    <!--支持工具调用（TOOLABLE=1）：类型文字后追加绿色图标，便于Agent选型一眼识别-->
                    <el-tooltip v-if="scope.row.TOOLABLE === '1'" content="支持工具调用" placement="top">
                      <el-icon style="color: #67c23a; margin-left: 5px; vertical-align: -2px"><Tools /></el-icon>
                    </el-tooltip>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="MODELKEY" label="MODELKEY" min-width="250" />
                <el-table-column v-if="false" sortable="custom" prop="APPTITLES" label="指令类型" min-width="250" />
                <el-table-column v-if="false" sortable="custom" prop="ETIME" label="修改时间" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="ROLES" label="授权角色" min-width="400" />
                <el-table-column :formatter="dic.formatImplClass" sortable="custom" prop="IMPLCLASS" label="实现类CLASS"
                  min-width="400" />
                <el-table-column v-if="false" sortable="custom" prop="APIKEY" label="APIKEY" min-width="250" />
                <el-table-column v-if="false" sortable="custom" prop="BASEURL" label="BASEURL" min-width="450" />
                <el-table-column v-if="false" sortable="custom" prop="TOKENSIZE" label="TOKENSIZE" min-width="120" />
                <el-table-column sortable="custom" prop="PROXYIP" label="代理IP" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="PROXYPORT" label="代理端口" min-width="120" />
                <el-table-column fixed="right" label="操作" min-width="180">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button link type="success" size="small" @click="dataEditClick(scope.row)">
                      参数
                    </el-button>
                    <el-button v-if="false" link type="success" size="small" @click="postClientSetting(scope.row)">
                      角色授权
                    </el-button>
                    <el-button link type="warning" size="small" @click="dataCopyClick(scope.row)">复制</el-button>
                    <el-button v-if="false" link type="success" size="small" @click="setState(scope.row)">启|禁用</el-button>
                    <el-button link type="success" size="small" @click="testInter(scope.row)">测试</el-button>
                    <el-button v-if="false" link type="danger" size="small"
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
  <LlmClient_form_query></LlmClient_form_query>
  <!--数据实体表单-->
  <LlmClient_form_data></LlmClient_form_data>
  <!--角色客户端权限-->
  <llmclientrole_page ref="ClientPostRef"></llmclientrole_page>
  <!--模型接口测试组件-->
  <llmclient_inter_test ref="InterTestWinRef"></llmclient_inter_test>
  <!--用户模型测试组件-->
  <llmclient_user_test ref="UserTestWinRef"></llmclient_user_test>
</template>
<script setup lang="ts">
import llmclient_user_test from './components/llmclient_user_test.vue';
import llmclientrole_page from '../llmclientrole/llmclientrole_page.vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import dic from './utils/dictinarys'
import { Tools } from '@element-plus/icons-vue'
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import LlmClient_form_query from './components/llmclient_form_query.vue';
import LlmClient_form_data from './components/llmclient_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import llmclient_inter_test from './components/llmclient_inter_test.vue';
const InterTestWinRef = ref();
const UserTestWinRef = ref();
//---------------------------------------------------------
//路由信息：
//import llmclient_page from "@/views/system/llmclient/llmclient_page.vue";
// {
//     path: "llmclient",
//     name: "llmclient_page",
//     component: llmclient_page,
//     meta: { title: "大模型接口" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const onlyEnabled = ref(true);//只看启用模型开关（默认开启）
const ClientPostRef = ref();
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//---------------------------------------------------------
//---------------------------------------------------------

/**
 *启用或禁用接口
 */
const setState = (row: { ID: string } | null, able?: boolean) => {
  if (row) {
    farm2Request.submit('api/llmclient/state', RequestTypeEnum.post, null, { id: row.ID }).then(() => {
      doDataQuery();
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
  } else {
    const selection: { ID: string; }[] = multipleSelection.value;
    const ids = selection.map(item => item.ID);
    ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认更新状态?', { icon: 'QuestionFilled' })
      .then(() => {
        farm2Request.submit('api/llmclient/state', RequestTypeEnum.post, null, { ids: ids, state: able ? "1" : "0" }).then(() => {
          doDataQuery();
        }).catch((msg: string) => {
          notice.byError(msg);//报错
        });
      }).catch(() => { });
  }
}

/**
 * 修改自动选择优先级（低:0/中:1/高:2）
 * @param row 选定行数据
 * @param level 优先级档位
 */
const setModellevel = (row: { ID: string }, level: number) => {
  farm2Request.submit('api/llmclient/modellevel', RequestTypeEnum.post, null, { id: row.ID, modellevel: level }).then(() => {
    doDataQuery();//重新查询（同时触发后端清理自动选择缓存）
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 设置角色客户端权限
 */
const postClientSetting = (row: { ID: string }) => {
  ClientPostRef.value.openWin(row.ID);
}

/**
 * 复制一条接口-事件（含角色授权，副本默认禁用）
 * @param row 选定行数据
 */
const dataCopyClick = (row: { ID: string; TITLE: string }) => {
  ElMessageBox.confirm('确认复制接口【' + row.TITLE + '】（含角色授权）?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/llmclient/copy', RequestTypeEnum.post, null, { id: row.ID }).then(() => {
        doDataQuery();
      }).catch((msg: string) => {
        notice.byError(msg);//报错
      });
    }).catch(() => { });
}

/**
 * 测试模型接口
 */
const testInter = (row: { ID: string, TITLE: string, MODELKEY?: string, IMPLCLASS?: string }) => {
  InterTestWinRef.value.openWin(true, row.ID, row.TITLE, row.MODELKEY, row.IMPLCLASS);
}
/**
 * 测试用户模型
 */
const userTestClick = () => {
  UserTestWinRef.value.openWin(true);
}

/**
 * 切换"只看启用"开关-事件
 */
const onOnlyEnabledChange = () => {
  doDataQuery();
}

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //根据开关维护"只看启用"规则（其他查询事件可能整体覆盖rules，需在此兜底）
  if (onlyEnabled.value) {
    QueryUtils.initRule(dataQuery, 'STATE', '1', '=');
  } else if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'STATE');
  }
  farm2Request.search('api/llmclient/query', dataQuery, loadingFlag)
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
    'api/llmclient/batch',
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
