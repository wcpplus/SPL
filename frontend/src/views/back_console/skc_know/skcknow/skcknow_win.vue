<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="900px">
    <el-container>
      <el-header>
        <!--导航条 -->
        <div class="title" style="margin-bottom: 20px;padding: 0px;padding-left: 20px;">知识信息</div>
      </el-header>
      <el-main>
        <el-container>
          <el-aside v-if="false" width="284px" style="padding-left: 20px;;">
            <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
              :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/skctype/tree"></Data_tree>
          </el-aside>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称|ID" :isShowQueryPlus="true">
              </Data_querys>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="30" />
                  <el-table-column fixed="left" sortable="custom" prop="TITLE" label="标题" min-width="250"  show-overflow-tooltip />
                  <el-table-column sortable="custom" prop="STATE" label="状态" min-width="100"
                    :formatter="dic.formatSTATE">
                    <template #default="scope">
                      <el-tag v-if="scope.row.STATE == '1'" type="success" size="small">可用</el-tag>
                      <el-tag v-if="scope.row.STATE == '0'" type="info" size="small">禁用</el-tag>
                      <el-tag v-if="scope.row.STATE == '2'" type="info" size="small">待审核</el-tag>
                      <el-tag v-if="scope.row.STATE == '3'" type="info" size="small">归档</el-tag>
                      <el-tag v-if="scope.row.STATE == '4'" type="danger" size="small">审核拒绝</el-tag>
                      <el-tag v-if="scope.row.STATE == '9'" type="danger" size="small">删除</el-tag>
                    </template>
                  </el-table-column>
                  <el-table-column sortable="custom" prop="EDITPOP" label="编辑权" min-width="100"
                    :formatter="dic.formatEDITPOP" />
                  <el-table-column prop="TYPENUM" label="分类数" min-width="80">
                    <template #default="scope">
                      <span v-if="scope.row.TYPENUM > 0"> 分类({{ scope.row.TYPENUM }})</span>
                      <span v-if="scope.row.TYPENUM == 0">私有访问</span>
                    </template>
                  </el-table-column>
                  <el-table-column prop="FILENUM" label="附件数" min-width="80">
                    <template #default="scope">
                      {{ scope.row.FILENUM }}
                    </template>
                  </el-table-column>
                  <el-table-column prop="VERSIONNUM" label="版本数" min-width="80">
                    <template #default="scope">
                      {{ scope.row.VERSIONNUM }}
                    </template>
                  </el-table-column>
                  <el-table-column prop="TAGNUM" label="标签数" min-width="80">
                    <template #default="scope">
                      {{ scope.row.TAGNUM }}
                    </template>
                  </el-table-column>
                  <el-table-column sortable="custom" prop="KNOWMODEL" label="知识模型" min-width="120"
                    :formatter="dic.formatModel" />
                  <el-table-column sortable="custom" prop="AUTHOR" label="原作者" min-width="120" />
                  <el-table-column sortable="custom" prop="PUBTIME" label="发布时间" min-width="220"
                    :formatter="dic.formatTime" />
                  <el-table-column sortable="custom" prop="CTIME" label="创建时间" min-width="220"
                    :formatter="dic.formatTime" />
                  <el-table-column sortable="custom" prop="ETIME" label="修改时间" min-width="220"
                    :formatter="dic.formatTime" />
                  <el-table-column sortable="custom" prop="CUSERNAME" label="创建人" min-width="120" />
                  <el-table-column sortable="custom" prop="EUSERNAME" label="修改人" min-width="120" />
                  <el-table-column sortable="custom" prop="SYNCID" label="同步关键字" min-width="280" />
                  <el-table-column sortable="custom" prop="SNO" label="查询号" min-width="120"
                    :formatter="dic.formatSNO" />
                  <el-table-column sortable="custom" prop="VALIDITYS" label="有效期开始" min-width="120" />
                  <el-table-column sortable="custom" prop="VALIDITYE" label="有效期结束" min-width="120" />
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
  </el-drawer>
  <!--高级查询表单-->
  <Skcknow_form_query></SkcKnow_form_query>
</template>
<script setup lang="ts">
import Data_tree from '@/components/datas/data_tree.vue';
import dic from './utils/dictinarys'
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
import Skcknow_form_query from './components/skcknow_form_query.vue';
//---------------------------------------------------------
//路由信息：
//import skcknow_page from "@/views/system/skcknow/skcknow_page.vue";
// {
//     path: "skcknow",
//     name: "skcknow_page",
//     component: skcknow_page,
//     meta: { title: "知识" },
//   },
//---------------------------------------------------------
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const rulePlus = reactive({
  userkey: '' as string | undefined,
  stime: '' as string | undefined,
  etime: '' as string | undefined,
});
//---------------------------------------------------------
//---------------------------------------------------------
//---------------------------------------------------------
/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  if (dataQuery.rules && (rulePlus.userkey || rulePlus.stime || rulePlus.etime)) {
    //
    QueryUtils.removeRuleByKey(dataQuery.rules, "A.CUSERKEY");
    QueryUtils.removeRuleByKey(dataQuery.rules, "A.CTIME");
  }
  if (rulePlus.userkey) {
    QueryUtils.initRule(dataQuery, "A.CUSERKEY", rulePlus.userkey, "=");
  }
  if (rulePlus.stime) {
    QueryUtils.initRule(dataQuery, "A.CTIME", rulePlus.stime, ">=", true);
  }
  if (rulePlus.etime) {
    QueryUtils.initRule(dataQuery, "A.CTIME", rulePlus.etime, "<=", true);
  }
  farm2Request.search('api/skcknow/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}



// /**
//  * 打开数据更新窗口-事件
//  * @param row 选定行数据
//  */
// const dataEditClick = (row: { ID: string }) => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
// }



/**
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  doDataQuery({ rules: [{ key: 'parentid', value: row.ID, compara: '=' }] });
}


//---------------------------------------------------------
/*  {
  userkey: scope.row.USERKEY,
  stime: stime,
  etime: etime
}*/
const openWin = (isOpen: boolean, params?: { userkey?: string, stime?: string, etime?: string }) => {
  formCtrl.isDrawerOpen = isOpen;
  if (isOpen) {    //页面加载后调用默认查询事件
    rulePlus.userkey = "";
    rulePlus.stime = "";
    rulePlus.etime = "";
    if (params) {
      if (params.userkey) {
        rulePlus.userkey = params.userkey;
      }
      if (params.stime) {
        rulePlus.stime = params.stime;
      }
      if (params.etime) {
        rulePlus.etime = params.etime;
      }
    }
    doDataQuery();
  }
}
//---------------------------------------------------------
onMounted(() => {
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击树
  })
});
defineExpose({
  openWin,
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
