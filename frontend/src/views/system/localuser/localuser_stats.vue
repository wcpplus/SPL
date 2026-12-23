<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/localorg/tree"
            countField="USERTOTAL" :expandDepth="2"></Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="姓名|登录名" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators" v-if="!props.userType">
              <el-button v-if="false" type="primary" icon="Plus" plain>创建</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" style="width: 100%" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="姓名" min-width="150px" />
                <el-table-column sortable="custom" prop="ORGNAME" label="组织机构" min-width="120" />
                <el-table-column sortable="custom" prop="LOGINTIME" :formatter="dic.formatTime" label="登录时间"
                  min-width="180" />
                <el-table-column v-if="showColumn.know" sortable="custom" prop="KNOWCOUNT" label="发布知识数量"
                  min-width="140">
                  <template #default="scope">
                    <el-link type="primary" underline="never" @click="() => {
                      const stime = QueryUtils.getRuleValueByKey(dataQuery.rules, 'a.start_time');
                      const etime = QueryUtils.getRuleValueByKey(dataQuery.rules, 'a.end_time');
                      skcNowWinRef.openWin(true, {
                        userkey: scope.row.LOGINNAME,
                        stime: stime,
                        etime: etime
                      });
                    }" target="_blank"> {{ scope.row.KNOWCOUNT }}</el-link>
                  </template>
                </el-table-column>
                <el-table-column v-if="showColumn.know" sortable="custom" prop="QUESTIONCOUNT" label="问答提问数量"
                  min-width="140" />
                <el-table-column v-if="showColumn.know" sortable="custom" prop="ANSWERCOUNT" label="问答回答数量"
                  min-width="140" />
                <!--还可以添加 完成任务-->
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
  <Skcknow_win ref="skcNowWinRef"></Skcknow_win>
  <!--高级查询表单-->
  <User_form_query_dates></User_form_query_dates>
  <!--数据实体表单-->
  <User_form_data></User_form_data>
  <!--修改密码-->
  <User_from_password update-url="api/localuser/resetpassword" ref="rePasswordForm"></user_from_password>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import farmConfig from '@/hook/farmConfig';
import tableUtils from '@/hook/farmTableUtils';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import dic from './utils/dictinarys';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import User_form_data from './components/user_form_data.vue';
import User_from_password from './components/user_form_password.vue';
import User_form_query_dates from './components/user_form_query_dates.vue';
import Skcknow_win from '@/views/back_console/skc_know/skcknow/skcknow_win.vue';
//---------------------------------------------------------
//路由信息：
//import user_page from "@/views/home/user/user_page.vue";
// {
//     path: "user",
//     name: "user_page",
//     component: user_page,
//     meta: { title: "用户管理" },
//   },
//---------------------------------------------------------
const orgIdRef = ref('');
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const skcNowWinRef = ref();
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//栏目开关：控制统计列显隐（知识含问答）
const showColumn = reactive({
  know: false,
});
//修改密码窗口
const rePasswordForm = ref();
const props = defineProps({
  userType: {
    type: String,
    required: false,
  }
});
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询用户--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  if (props.userType) {
    QueryUtils.initRule(dataQuery, "A.TYPE", props.userType, "=");
  }
  farm2Request.search('api/wuserstats/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}





/**
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  orgIdRef.value = row.ID;
  doDataQuery({ rules: [{ key: 'ORGID', value: row.ID, compara: '=' }] });
}

//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //加载栏目开关，控制统计列显隐
  farmConfig.loadPara('farm2.config.column.head.show.know', (val) => {
    showColumn.know = val as boolean;
  });
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击树
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
<style scoped>
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
</style>
