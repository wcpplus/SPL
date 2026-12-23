<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree">
          <Tagcategory_left ref="leftCategoryRef" :choose-handle="categoryChooseHandle"></Tagcategory_left>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="名称" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="PriceTag" type="primary" @click="knowTagMngClick" plain>知识标签</el-button>
              <el-button icon="Postcard" type="primary" @click="tagCategoryMngClick()" plain>标签类别</el-button>
              <el-button icon="Sort" type="success" @click="datasAutoSortClick" plain>排序</el-button>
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
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="名称" min-width="150" />
                <el-table-column sortable="custom" prop="TAGKEY" label="关键字" min-width="150" />
                <el-table-column prop="CATEGORYNUM" label="标签类别" min-width="120">
                  <template #default="scope">
                    <el-button v-if="scope.row.CATEGORYNUM == 0" size="small" type="info"
                      @click="tagCategoryMngClick(scope.row.ID)">
                      无
                    </el-button>
                    <el-button v-if="scope.row.CATEGORYNUM > 0" size="small" type="success"
                      @click="tagCategoryMngClick(scope.row.ID)">
                      {{ scope.row.CATEGORYNUM }}类别
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="IMGID" v-if="false" label="图标" min-width="60">
                  <template #default="scope">
                    <img v-if="scope.row.IMGID" style="width: 24px;height: 24px;"
                      :src="Farm2Request.getFullPath('api/files/download/' + scope.row.IMGID)" />
                  </template>
                </el-table-column>

                <el-table-column prop="TYPENUM" label="分类绑定" min-width="120">
                  <template #default="scope">
                    <el-button v-if="scope.row.TYPENUM == 0" size="small" type="success"
                      @click="openTagTypeMngWin(scope.row.ID, scope.row.NAME)">
                      公开
                    </el-button>
                    <el-button v-if="scope.row.TYPENUM > 0" size="small" type="danger"
                      @click="openTagTypeMngWin(scope.row.ID, scope.row.NAME)">
                      绑定 {{ scope.row.TYPENUM }}
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="SORTCODE" label="排序" min-width="80" />
                <el-table-column sortable="custom" prop="ETIME" label="更新时间" :formatter="dic.formatTime"
                  min-width="160" />
                <el-table-column sortable="custom" prop="STATE" label="状态" :formatter="dic.formatSTATE"
                  min-width="100" />
                <el-table-column sortable="custom" prop="NOTE" label="索引词" min-width="250" />
                <el-table-column fixed="right" label="操作" min-width="200">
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
  <!--标签分类管理-->
  <skctagtype_mng ref="skctagtypeWin"></skctagtype_mng>
  <!--高级查询表单-->
  <SkcTag_form_query></SkcTag_form_query>
  <!--数据实体表单-->
  <SkcTag_form_data :category="categoryInfo"></SkcTag_form_data>
  <!--管理自定义标签-->
  <skcknowtag_mng ref="skcknowtagMngRef"></skcknowtag_mng>
  <!--标签类别管理-->
  <Skctagcategoryrel_mng ref="tagCategoryMngRef"></Skctagcategoryrel_mng>
</template>
<script setup lang="ts">
import skcknowtag_mng from '../skcknowtag/skcknowtag_mng.vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import dic from './utils/dictinarys';
import { PageEvent } from '@/types/commons/PageEvent';
import skctagtype_mng from '@/views/back_console/skc_know/skctypetag/skctagtype_mng.vue';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import SkcTag_form_query from './components/skctag_form_query.vue';
import SkcTag_form_data from './components/skctag_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import Tagcategory_left from '../skctagcategory/tagcategory_left.vue';
import Skctagcategoryrel_mng from '../skctagcategoryrel/skctagcategoryrel_mng.vue';
//---------------------------------------------------------
//路由信息：
//import skctag_page from "@/views/system/skctag/skctag_page.vue";
// {
//     path: "skctag",
//     name: "skctag_page",
//     component: skctag_page,
//     meta: { title: "系统标签" },
//   },
//---------------------------------------------------------
const leftCategoryRef = ref();
const eventBus = mitt();//事件总线
const skcknowtagMngRef = ref();//自定义标签
const tagCategoryMngRef = ref();//自定义标签
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const skctagtypeWin = ref();
const categoryInfo = reactive({
  id: '',
  name: '',
});
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//---------------------------------------------------------
//---------------------------------------------------------
const categoryChooseHandle = (categoryId: string, name: string) => {
  categoryInfo.id = categoryId;
  categoryInfo.name = name;
  doDataQuery();
}
const openTagTypeMngWin = (tagId: string, tagname: string) => {
  skctagtypeWin.value.openWin(tagId, tagname, () => {
    doDataQuery();
  });
}
/**
 * 格式化排序--HTTP(DELETE)
 * @param ids
 */
const datasAutoSortClick = () => {
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  if (idArray.length <= 0) {
    ElMessageBox.alert("必须至少选定一条记录！");
    return;
  }
  Farm2Request.submit(
    'api/skctag/autosort',
    RequestTypeEnum.post,
    loadingFlag, idArray
  ).then(() => {
    doDataQuery();
    eventBus.emit(PageEvent.data_do_reload_tree_node);
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 自定义标签管理
 */
const knowTagMngClick = () => {
  skcknowtagMngRef.value.openWin();
}

/**
 * 类别设置
 */
const tagCategoryMngClick = (tagid?: string) => {
  if (tagid) {
    tagCategoryMngRef.value.openWin(true, [tagid]);
  } else {
    const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
    if (idArray.length <= 0) {
      ElMessageBox.alert("必须至少选定一条记录！");
      return;
    } tagCategoryMngRef.value.openWin(true, idArray);
  }
}

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  if (categoryInfo.id) {
    QueryUtils.initRule(dataQuery, "categoryId", categoryInfo.id, "=");
  } else {
    if (dataQuery.rules) {
      QueryUtils.removeRuleByKey(dataQuery.rules, "categoryId");
    }
  }
  farm2Request.search('api/skctag/query', dataQuery, loadingFlag)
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
    'api/skctag/batch',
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
