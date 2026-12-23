<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="800px">
    <el-container>
      <el-header>
        <!--导航条 -->
        <div class="title" style="margin-bottom: 20px;">知识分类，选中{{ knowInfo.ids.length }}条知识</div>
      </el-header>
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true"></Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button icon="Plus" type="primary" @click="openChooseTreeClick" plain>添加知识分类</el-button>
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
                  <el-table-column sortable="custom" prop="KNOWTITLE" label="知识名称" min-width="270" />
                  <el-table-column sortable="custom" prop="TYPENAME" label="分类名称" min-width="150" />
                  <el-table-column fixed="right" label="操作" min-width="200">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                        查看
                      </el-button>
                      <!--
                      <el-button link type="primary" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                        修改
                      </el-button>-->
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
    <SkcTypeKnow_form_query></SkcTypeKnow_form_query>
    <!--数据实体表单-->
    <SkcTypeKnow_form_data></SkcTypeKnow_form_data>
    <!--移动机构表单-->
    <el-dialog v-model="dialogMoveTreeVisible" title="请选择知识分类" width="280" :append-to-body="true">
      <Data_tree :isShowCtrl="false" loadTreeUrl="api/skctype/tree"
        :treeReloadMittKey="PageEvent.data_do_reload_tree_node" :chooseNodeMittKey="'moveTreeChooseNode'">
      </Data_tree>
    </el-dialog>
  </el-drawer>
</template>
<script setup lang="ts">
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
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
import SkcTypeKnow_form_query from './components/skctypeknow_form_query.vue';
import SkcTypeKnow_form_data from './components/skctypeknow_form_data.vue';
import { getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import queryUtils from '@/hook/farmQueryUtils'
//---------------------------------------------------------
//路由信息：
//import skctypeknow_page from "@/views/system/skctypeknow/skctypeknow_page.vue";
// {
//     path: "skctypeknow",
//     name: "skctypeknow_page",
//     component: skctypeknow_page,
//     meta: { title: "知识分类" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const dialogMoveTreeVisible = ref(false)//移动树窗口
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});

//分类信息
const knowInfo = reactive({
  ids: []
})
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  queryUtils.initRule(dataQuery, "KNOWIDS", knowInfo.ids.join("_"), "=");
  farm2Request.search('api/skcknowtype/query', dataQuery, loadingFlag)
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
    'api/skcknowtype/batch',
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
// const dataEditClick = (row: { ID: string }) => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
// }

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
 * 打开选择分类窗口
 */
const openChooseTreeClick = () => {
  dialogMoveTreeVisible.value = true;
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
// const openDataFormClick = () => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
// }

/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean, ids: []) => {
  formCtrl.isDrawerOpen = isOpen;
  knowInfo.ids = ids;
  //页面加载后调用默认查询事件
  doDataQuery();
}
/**
 * 移动树选中节点
 */
const moveTreeChooseNode = (row: { NAME: string, ID: string }) => {
  ElMessageBox.confirm('是否为当前选定' + knowInfo.ids.length + '条数据添加分类？', { icon: 'QuestionFilled' })
    .then(() => {
      //成功：关闭窗口，刷新树
      Farm2Request.submit(
        'api/skcknowtype',
        RequestTypeEnum.post,
        loadingFlag, { ids: knowInfo.ids, id: row.ID }
      ).then(() => {
        doDataQuery();
        dialogMoveTreeVisible.value = false;
      }).catch((msg: string) => {
        notice.byError(msg);
        dialogMoveTreeVisible.value = false;
      });
    }).catch(() => { });
}
//---------------------------------------------------------
//---------------------------------------------------------
// 暴露方法给父组件
defineExpose({
  openWin,
});
onMounted(() => {
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
  eventBus.on('moveTreeChooseNode', (row) => {
    moveTreeChooseNode(row as { NAME: string, ID: string });//用户点击移动树
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
