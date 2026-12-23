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
            <Data_querys placeholder="业务ID" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="false" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Star" type="warning" @click="evaluDetailsClick" plain>评价明细</el-button>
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
                <el-table-column fixed="left"  prop="OBJ_TITLE" label="对象标题" show-overflow-tooltip min-width="200" />
                <el-table-column fixed="left"  prop="APPMODEL_ALT" label="业务模型" min-width="120" />
                <el-table-column sortable="custom" prop="COMMENTNUM" label="评论数" min-width="120" />
                <el-table-column sortable="custom" prop="EVALUNUM" label="评价数" min-width="120" />
                <el-table-column sortable="custom" prop="EVALUSUM" label="评价总分" min-width="120" />
                <el-table-column sortable="custom" prop="VISITNUM" label="访问数" min-width="120" />
                <el-table-column sortable="custom" prop="JOINNUM" label="收藏数" min-width="120" />
                <el-table-column sortable="custom" prop="BOOKNUM" label="书签数" min-width="120" />
                <el-table-column sortable="custom" prop="FAVORNUM" label="点赞数" min-width="120" />
                <el-table-column sortable="custom" prop="APPID" label="业务ID" show-overflow-tooltip min-width="280" />
                <el-table-column sortable="custom" v-if="false" prop="NOTE" label="备注" min-width="250" />
                <el-table-column fixed="right" label="操作" min-width="100">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button v-if="false" link type="primary" icon="Edit" size="small"
                      @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
                    <el-button v-if="false" link type="danger" icon="Delete" size="small"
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
  <SocialInfo_form_query></SocialInfo_form_query>
  <!--数据实体表单-->
  <SocialInfo_form_data></SocialInfo_form_data>
  <!--评价明细弹窗-->
  <el-dialog v-model="evaluDialogVisible" :title="evaluDialogTitle" width="720px" append-to-body>
    <el-table v-loading="evaluLoading" :data="evaluResult.data" :stripe="true" max-height="420">
      <el-table-column prop="USERNAME" label="评价用户" min-width="140" show-overflow-tooltip />
      <el-table-column label="评分" min-width="200">
        <template #default="scope">
          <el-rate :model-value="scope.row.POINT" disabled :max="10" size="small" />
          <span style="margin-left: 8px;color: #e6a23c;">{{ scope.row.POINT }}分</span>
        </template>
      </el-table-column>
      <el-table-column label="评价时间" min-width="160">
        <template #default="scope">{{ tableUtils.formatDateTime(scope.row.CTIME) }}</template>
      </el-table-column>
      <el-table-column label="修改时间" min-width="160">
        <template #default="scope">{{ tableUtils.formatDateTime(scope.row.ETIME) }}</template>
      </el-table-column>
    </el-table>
    <div style="display: flex;justify-content: flex-end;margin-top: 12px;">
      <el-pagination v-model:current-page="evaluPage" v-model:page-size="evaluPageSize" :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next" :total="evaluResult.totalSize" background
        @size-change="handleEvaluSizeChange" @current-change="(p: number) => doEvaluQuery(p)" />
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { computed, onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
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
import SocialInfo_form_query from './components/socialinfo_form_query.vue';
import SocialInfo_form_data from './components/socialinfo_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
//---------------------------------------------------------
//路由信息：
//import socialinfo_page from "@/views/system/socialinfo/socialinfo_page.vue";
// {
//     path: "socialinfo",
//     name: "socialinfo_page",
//     component: socialinfo_page,
//     meta: { title: "社交属性信息" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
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
  farm2Request.search('api/social/infoQuery', Object.assign(dataQuery, query), loadingFlag)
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
    'api/socialinfo/batch',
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

//---------------------------------------------------------
// 评价明细弹窗
//---------------------------------------------------------
const evaluDialogVisible = ref(false);//评价明细弹窗是否打开
const evaluLoading = ref(false);//评价明细加载中
const evaluResult: DataResult = reactive(QueryUtils.getDefaultResult());//评价明细分页结果
const evaluPage = ref(1);//评价明细当前页
const evaluPageSize = ref(10);//评价明细分页大小
//当前查看的业务对象（APPID/APPMODEL 为查询条件，OBJ_TITLE/APPMODEL_ALT 用于标题展示）
const evaluTarget = reactive<{ APPID?: string; APPMODEL?: string; APPMODEL_ALT?: string; OBJ_TITLE?: string }>({});
const evaluDialogTitle = computed(() => '评价明细' + (evaluTarget.OBJ_TITLE ? ' - ' + evaluTarget.OBJ_TITLE : ''));

/**
 * 评价明细分页查询--HTTP(POST)
 * @param page 页码
 */
const doEvaluQuery = (page?: number) => {
  if (page) {
    evaluPage.value = page;
  }
  const query: DataQuery = {
    page: evaluPage.value,
    pageSize: evaluPageSize.value,
    rules: [
      { key: 'APPID', value: evaluTarget.APPID || '', compara: '=' },
      { key: 'APPMODEL', value: evaluTarget.APPMODEL || '', compara: '=' },
    ],
  };
  farm2Request.search('api/social/evaluDetails', query, evaluLoading)
    .then((remoteResult: DataResult) => {
      Object.assign(evaluResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 评价明细-每页条数变化
 */
const handleEvaluSizeChange = (size: number) => {
  evaluPageSize.value = size;
  doEvaluQuery(1);
}

/**
 * 查看所选行对象的评价明细（必须且只能选择一条）
 */
const evaluDetailsClick = () => {
  const selection: { APPID: string; APPMODEL: string; APPMODEL_ALT?: string; OBJ_TITLE?: string }[] = multipleSelection.value;
  if (selection.length !== 1) {
    notice.byInfo('请选择一条数据查看评价明细');
    return;
  }
  Object.assign(evaluTarget, selection[0]);
  evaluDialogVisible.value = true;
  doEvaluQuery(1);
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
