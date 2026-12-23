<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="1000px">
    <el-container>
      <el-header>
        <!--导航条 -->
        <div class="title" style="margin-bottom: 20px;">选择系统标签</div>
      </el-header>
      <el-main>
        <el-container>
          <el-aside width="320px" >
            <div style="padding-left: 20px;">
              <!--标签类别（含标签分级筛选），点击类别过滤标签-->
              <Tagcategory_left :is-view="true" :choose-handle="categoryChooseHandle"></Tagcategory_left>
          </div>
         </el-aside>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button icon="Plus" type="primary" @click="datasChooseClick" plain>添加选定</el-button>
                <el-button icon="Plus" type="success" @click="openDataFormClick" v-if="props.hasMng"
                  plain>创建</el-button>
                <el-button icon="Delete" type="danger" @click="datasDeleteClick" v-if="props.hasMng"
                  plain>批量删除</el-button>
              </div>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="55" />
                  <el-table-column fixed="left" sortable="custom" prop="NAME" label="名称" min-width="140" />
                  <el-table-column prop="CATEGORYNAMES" label="标签类别" min-width="140">
                    <template #default="scope">
                      <span v-if="scope.row.CATEGORYNAMES">{{ scope.row.CATEGORYNAMES }}</span>
                      <span v-else style="color:#999;">无</span>
                    </template>
                  </el-table-column>
                  <el-table-column prop="TAGLEVEL" label="标签分级" min-width="100">
                    <template #default="scope">
                      <el-tag v-if="scope.row.TAGLEVEL" size="small" :type="tagLevelType(scope.row.TAGLEVEL)">
                        {{ tagLevelLabel(scope.row.TAGLEVEL) }}</el-tag>
                      <span v-else style="color:#999;">未分级</span>
                    </template>
                  </el-table-column>
                  <el-table-column v-if="false" sortable="custom" prop="TAGKEY" label="关键字" min-width="120" />
                  <el-table-column v-if="false" sortable="custom" prop="STATE" label="状态" :formatter="dic.formatSTATE"
                    min-width="90" />
                  <el-table-column v-if="false" sortable="custom" prop="NOTE" label="索引词" min-width="180" />
                  <el-table-column fixed="right" label="操作" min-width="90">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="datasChooseOneClick(scope.row)">
                        添加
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
    <SkcTag_form_query></SkcTag_form_query>
    <!--数据实体表单（创建标签，名称中可用逗号分隔批量创建，创建时绑定当前选定类别）-->
    <SkcTag_form_data :category="categoryInfo"></SkcTag_form_data>
  </el-drawer>
</template>
<script setup lang="ts">
import SkcTag_form_data from './components/skctag_form_data.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import dic from './utils/dictinarys';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import SkcTag_form_query from './components/skctag_form_query.vue';
import { ElMessageBox } from 'element-plus';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { getCreatType, type FormParam } from '@/types/commons/FormType';
import Tagcategory_left from '../skctagcategory/tagcategory_left.vue';
import { tagLevelLabel, tagLevelType } from '../utils/tagLevels';
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const categoryInfo = reactive({//当前选定的标签类别
  id: '',
  name: '',
});
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//页面控制
const formCtrl = reactive({
  isDrawerOpen: false,//当前窗口是否打开
});
//---------------------------------------------------------
//---------------------------------------------------------
const props = defineProps({
  chooseHandle: {
    type: Function,
    required: true,
  },
  hasMng: {//是否包含管理功能，如删除和创建
    type: Boolean,
    required: false,
    default: true
  }
});

/**
 * 打开数据创建窗口-事件（名称中可用逗号分隔批量创建）
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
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
 * 左侧类别选定-事件（按类别过滤标签）
 * @param categoryId 类别id（空串为清除过滤）
 * @param name 类别名称
 */
const categoryChooseHandle = (categoryId: string, name: string) => {
  categoryInfo.id = categoryId;
  categoryInfo.name = name;
  doDataQuery();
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
 * 选中一条-事件
 * @param row 选定行数据
 */
const datasChooseOneClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认选中?', { icon: 'QuestionFilled' })
    .then(() => {
      props.chooseHandle([row.ID]);
    }).catch(() => { });
}

/**
 *选中多条-事件
 * @param row
 */
const datasChooseClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认继续?', { icon: 'QuestionFilled' })
    .then(() => {
      props.chooseHandle(ids);
    }).catch(() => { });
}
/**
 * 出口演示函数
 * 该函数用于展示导出功能的示例，具体实现细节根据需求而定
 */
const openWin = (isOpen: boolean) => {
  formCtrl.isDrawerOpen = isOpen;
  if (isOpen) {
    //页面加载后调用默认查询事件
    doDataQuery();
  }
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
