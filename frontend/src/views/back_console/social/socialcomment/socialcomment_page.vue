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

              <div style="float: left;margin-right: 10px;">
                <!--评论层级筛选：全部 / 一级评论 / 回复评论-->
                <el-select v-model="commentLevel" size="default" style="width: 130px; margin-right: 8px"
                  @change="onLevelFilterChange">
                  <el-option label="全部评论" value="all" />
                  <el-option label="一级评论" value="top" />
                  <el-option label="回复评论" value="reply" />
                </el-select>
                <!--仅展示无回复的评论：开启时强制只看一级评论中没有任何子回复的；层=回复时失效禁用-->
                <el-switch v-model="onlyLeaf" :disabled="commentLevel === 'reply'" inline-prompt active-text="仅无回复"
                  inactive-text="全部回复" @change="onOnlyLeafChange" />

              </div>
            </Data_querys>
            <div class="farm2-data-buttons-operators"><!---->
              <el-button v-if="false" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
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
                <el-table-column fixed="left" sortable="custom" prop="CONTENT" label="评论" min-width="350" />
                <el-table-column sortable="custom" prop="CUSERKEY" label="创建用户" min-width="120" />
                <el-table-column sortable="custom" prop="APPID" label="业务对象" min-width="120">
                  <template #default="scope">
                    <el-button link type="primary" icon="Search" size="small" @click="openAppInfoClick(scope.row)">
                      详情
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="APPMODEL" label="业务类型" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="STATE" label="状态" min-width="100" />
                <el-table-column sortable="custom" prop="CTIME" label="创建时间" :formatter="dic.formatTime"
                  min-width="180" />
                <el-table-column sortable="custom" prop="UPNUM" label="点赞数量" min-width="120" />
                <el-table-column sortable="custom" prop="DOWNNUM" label="点踩数量" min-width="120" />
                <el-table-column sortable="custom" prop="REPLYNUM" label="回复数量" min-width="100" />
                <el-table-column sortable="custom" prop="PARENTID" label="被回复评论ID" min-width="140" />
                <el-table-column sortable="custom" prop="RID" label="引用评论ID" min-width="120" />
                <el-table-column sortable="custom" prop="NOTE" label="备注" min-width="250" />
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
  <SocialComment_form_query></SocialComment_form_query>
  <!--数据实体表单-->
  <SocialComment_form_data></SocialComment_form_data>
  <!--业务详情弹窗-->
  <app_info_win ref="appInfoWinRef"></app_info_win>
</template>
<script setup lang="ts">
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
import SocialComment_form_query from './components/socialcomment_form_query.vue';
import SocialComment_form_data from './components/socialcomment_form_data.vue';
import app_info_win from './components/app_info_win.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import dic from './utils/dictinarys';
//---------------------------------------------------------
//路由信息：
//import socialcomment_page from "@/views/system/socialcomment/socialcomment_page.vue";
// {
//     path: "socialcomment",
//     name: "socialcomment_page",
//     component: socialcomment_page,
//     meta: { title: "评论表" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const appInfoWinRef = ref();//业务详情弹窗引用
// 评论层级筛选：all=全部 / top=一级评论（PARENTID='NONE'）/ reply=回复评论（PARENTID<> 'NONE'）
const commentLevel = ref<'all' | 'top' | 'reply'>('all');
// 仅展示无回复的评论（开启时强制只看一级评论中没有任何子回复的；后端 SQL 注入 NOT EXISTS 子查询）
const onlyLeaf = ref(false);
/**
 * 将虚拟筛选规则（COMMENTLEVEL / ONLYLEAF）按当前控件状态写入 dataQuery.rules，
 * 写入前先剔除已存在的同 key 规则，避免与高级查询 / 默认搜索叠加。
 */
const applyLevelFilter = () => {
  if (!dataQuery.rules) {
    dataQuery.rules = [];
  }
  dataQuery.rules = dataQuery.rules.filter(
    (r) => r.key !== 'COMMENTLEVEL' && r.key !== 'ONLYLEAF'
  );
  if (commentLevel.value !== 'all') {
    dataQuery.rules.push({ key: 'COMMENTLEVEL', value: commentLevel.value, compara: '=' });
  }
  if (onlyLeaf.value) {
    dataQuery.rules.push({ key: 'ONLYLEAF', value: 'true', compara: '=' });
  }
};
/**
 * 层级下拉变化：选回复时自动关闭"无回复"开关（无意义组合）
 */
const onLevelFilterChange = () => {
  if (commentLevel.value === 'reply' && onlyLeaf.value) {
    onlyLeaf.value = false;
  }
  applyLevelFilter();
  doDataQuery();
};
/**
 * 仅无回复开关变化
 */
const onOnlyLeafChange = () => {
  applyLevelFilter();
  doDataQuery();
};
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
  farm2Request.search('api/socialcomment/query', Object.assign(dataQuery, query), loadingFlag)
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
    'api/socialcomment/batch',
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
 * 打开业务详情窗口-事件
 * @param row 选定行数据
 */
const openAppInfoClick = (row: { APPID: string; APPMODEL: string }) => {
  if (appInfoWinRef.value) {
    appInfoWinRef.value.openWin(true, row.APPID, row.APPMODEL);
  }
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
  // 默认搜索框的"清空"按钮触发时，把虚拟筛选规则状态一起重置，避免 UI 与查询条件错位
  eventBus.on(PageEvent.query_form_clear, () => {
    commentLevel.value = 'all';
    onlyLeaf.value = false;
    applyLevelFilter();
    doDataQuery();
  });
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
