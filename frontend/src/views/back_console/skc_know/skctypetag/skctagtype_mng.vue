<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="800px">
    <el-container>
      <el-header>
        <!--导航条 -->
        <div class="title" style="margin-bottom: 20px;">分类标签&nbsp;<span style="color:coral;font-size: 12px;">控制知识发布时标签选中权限</span> </div>
      </el-header>
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button icon="Plus" type="primary" @click="showChooseFormClick" plain>添加分类</el-button>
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
                  <el-table-column sortable="custom" prop="TYPENAME" label="分类名称" min-width="120" />
                  <el-table-column sortable="custom" prop="TAGNAME" label="标签名称" min-width="120" />
                  <el-table-column fixed="right" label="操作" min-width="150">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                        查看
                      </el-button>
                      <!--  <el-button link type="primary" icon="Edit" size="small" @click="dataEditClick(scope.row)">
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
    <SkcTypeTag_form_query></SkcTypeTag_form_query>
    <!--数据实体表单-->
    <SkcTypeTag_form_data></SkcTypeTag_form_data>
    <!--分类选中-->
    <skctype_choose :choose-handle="chooseTypeHandle" ref="skcTypeChooseWin"></skctype_choose>
  </el-drawer>
</template>
<script setup lang="ts">
import skctype_choose from '../skctype/skctype_choose.vue';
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
import SkcTypeTag_form_query from './components/skctypetag_form_query.vue';
import SkcTypeTag_form_data from './components/skctypetag_form_data.vue';
import { getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import queryUtils from '@/hook/farmQueryUtils';
//---------------------------------------------------------
//路由信息：
//import skctypetag_page from "@/views/system/skctypetag/skctypetag_page.vue";
// {
//     path: "skctypetag",
//     name: "skctypetag_page",
//     component: skctypetag_page,
//     meta: { title: "分类标签" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const skcTypeChooseWin = ref();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
//分类信息
const tagInfo = reactive({
  id: '',
  name: '',
  reloadFunc: () => { },
})
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 添加分类标签
 * @param tagids
 */
const chooseTypeHandle = (typeid: string) => {
  farm2Request.submit('api/skctypetag', RequestTypeEnum.post, null, { ids: [tagInfo.id], id: typeid }).then(() => {
    doDataQuery();
    notice.bySuccess('添加成功');
    if (tagInfo.reloadFunc) {
      tagInfo.reloadFunc();
    }
  }).catch((msg: string) => {
    notice.byError(msg);//报错
  });
}

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  queryUtils.initRule(dataQuery, "TAGID", tagInfo.id, "=");
  farm2Request.search('api/skctypetag/query', dataQuery, loadingFlag)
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
    'api/skctypetag/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
    if (tagInfo.reloadFunc) {
      tagInfo.reloadFunc();
    }
  }).catch((msg: string) => {
    notice.byError(msg);
  });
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
// const openDataFormClick = () => {
//   //eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
// }
/**
 * 打开数据创建窗口-事件
 */
const showChooseFormClick = () => {
  skcTypeChooseWin.value.openWin();
}
/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (tagid: string, tagname: string, reLoadFunc?: () => void) => {
  formCtrl.isDrawerOpen = true;
  tagInfo.id = tagid;
  tagInfo.name = tagname;
  if (reLoadFunc) {
    tagInfo.reloadFunc = reLoadFunc;
  }
  //页面加载后调用默认查询事件
  doDataQuery();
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
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
