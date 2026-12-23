<template><!-- 在知识管理中管理知识标签-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="900px">
    <el-container>
      <el-header>
        <div class="title" style="margin-bottom: 20px;">知识标签，选中{{ knowInfo.ids.length }}条知识</div>
      </el-header>
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button v-if="false" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
                <el-button icon="Plus" type="primary" @click="addTagsClick" plain>添加标签</el-button>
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
                  <el-table-column sortable="custom" prop="KNOWTITLE" label="知识名称" min-width="180" />
                  <el-table-column sortable="custom" prop="TITLE" label="标签名称" min-width="100" />
                  <el-table-column sortable="custom" prop="TAGKEY" label="标签关键字" min-width="120" />
                  <el-table-column sortable="custom" prop="TYPE" label="标签类型" :formatter="dic.formatType"
                    min-width="80" />
                  <el-table-column fixed="right" label="操作" min-width="100">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                        查看
                      </el-button>
                      <el-button link v-if="false" type="primary" icon="Edit" size="small"
                        @click="dataEditClick(scope.row)">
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
    <SkcKnowTag_form_query></SkcKnowTag_form_query>
    <!--数据实体表单-->
    <SkcKnowTag_form_data></SkcKnowTag_form_data>
  </el-drawer>

  <!--标签选中表单-->
  <skctag_choose :has-mng="false" :choose-handle="chooseTagHandle" ref="skcTagChooseRef"></skctag_choose>
</template>
<script setup lang="ts">
const isOpenWin = ref(false);
import skctag_choose from '../skctag/skctag_choose.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import dic from './utils/dictinarys'
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import SkcKnowTag_form_query from './components/skcknowtag_form_query.vue';
import SkcKnowTag_form_data from './components/skcknowtag_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
//---------------------------------------------------------
//路由信息：
//import skcknowtag_page from "@/views/system/skcknowtag/skcknowtag_page.vue";
// {
//     path: "skcknowtag",
//     name: "skcknowtag_page",
//     component: skcknowtag_page,
//     meta: { title: "知识标签" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const skcTagChooseRef = ref();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//分类信息
const knowInfo = reactive({
  ids: []
})
//---------------------------------------------------------
//---------------------------------------------------------
/**
 * 添加标签
 */
const addTagsClick = () => {
  skcTagChooseRef.value.openWin(true);
}
/**
 * 添加知识标签回调
 * @param tagids
 */
const chooseTagHandle = (tagids: [string]) => {
  skcTagChooseRef.value.openWin(false);
  farm2Request.submit('api/skcknowtag', RequestTypeEnum.post, null, { ids1: tagids, ids2: knowInfo.ids }).then(() => {
    doDataQuery();
    notice.bySuccess('添加成功');
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}


const openWin = (ids: []) => {
  knowInfo.ids = ids;
  isOpenWin.value = true;
  doDataQuery();
};
/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  QueryUtils.initRule(dataQuery, "KNOWIDS", knowInfo.ids.join("_"), "=");
  farm2Request.search('api/skcknowtag/query', dataQuery, loadingFlag)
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
    'api/skcknowtag/batch',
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
defineExpose({
  openWin
});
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
