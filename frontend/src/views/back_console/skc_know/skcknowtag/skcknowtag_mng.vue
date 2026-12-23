<template><!-- 在标签管理中管理自定义标签-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false" size="900px">
    <el-container>
      <el-header>
        <div class="title" style="margin-bottom: 20px;">知识标签</div>
      </el-header>
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button icon="Plus" type="primary" @click="makeSysTagClick" plain>转为系统标签</el-button>
                <el-button icon="CopyDocument" type="success" @click="() => { tagNameDialogVisibleRef = true; }"
                  plain>替换标签</el-button>
                <el-button icon="Loading" type="success" @click="reFormatAllKnow" plain>格式化全部标签</el-button>
                <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除标签</el-button>
              </div>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="55" />
                  <el-table-column sortable="custom" prop="TITLE" label="标签名称" min-width="80" />
                  <el-table-column sortable="custom" prop="TAGKEY" label="标签关键字" min-width="120" />
                  <el-table-column sortable="custom" prop="TYPE" label="标签类型" :formatter="dic.formatType"
                    min-width="60" />
                  <el-table-column sortable="custom" prop="KNOWTITLE" label="知识名称" min-width="120" />
                  <el-table-column sortable="custom" prop="CTIME" label="创建时间" :formatter="dic.formatTime"
                    min-width="80" />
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
    <!--提交标签名称-->
    <el-dialog v-model="tagNameDialogVisibleRef" title="录入目标标签名称" width="500" :append-to-body="true">
      <template #footer>
        <el-input v-model="tagNameInputRef" style="width: 100%" :autosize="{ minRows: 1, maxRows: 4 }" type="textarea"
          placeholder="标签名称" />
        <div class="dialog-footer" style="margin-top: 20px;">
          <el-button @click="tagNameDialogVisibleRef = false">取消</el-button>
          <el-button @click="replaceTags" type="primary">提交</el-button>
        </div>
      </template>
    </el-dialog>
    <!--高级查询表单-->
    <SkcKnowTag_form_query></SkcKnowTag_form_query>
    <!--数据实体表单-->
    <SkcKnowTag_form_data></SkcKnowTag_form_data>
    <!--异步进度信息-->
    <process_wait ref="processWaitRef"></process_wait>
  </el-drawer>
</template>
<script setup lang="ts">
import process_wait from '@/components/utils/process_wait.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import dic from './utils/dictinarys'
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import SkcKnowTag_form_query from './components/skcknowtag_form_query.vue';
import SkcKnowTag_form_data from './components/skcknowtag_form_data.vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import type { DataResponse } from '@/types/commons/DataResponse';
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
const isOpenWin = ref(false);
const processWaitRef = ref();//后台process进度展示组件
const tagNameDialogVisibleRef = ref(false);//标签名称录入
const tagNameInputRef = ref('');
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
const openWin = () => {
  isOpenWin.value = true;
};
/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  //QueryUtils.initRule(dataQuery, "TYPE", "3", "=");
  farm2Request.search('api/skcknowtag/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}
/**
 * 格式化全部标签，删除失效的系统标签,转换已经注册的自定义标签为系统标签
 */
const reFormatAllKnow = () => {
  ElMessageBox.confirm('当前操作将处理全部知识标签需要较长时间，确认继续?', { icon: 'QuestionFilled' })
    .then(() => {
      Farm2Request.submit(
        'api/skcknowtag/reFormatAllKnow',
        RequestTypeEnum.post,
        loadingFlag
      ).then((response: DataResponse) => {
        const data = response.data as { key: string, type: string };
        processWaitRef.value.openWin(data.key, data.type);
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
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
 * 将自定义标签转为系统标签
 * @param row
 */
const makeSysTagClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,当前操作将标签转为系统标签，是否继续?', { icon: 'QuestionFilled' })
    .then(() => {
      Farm2Request.submit(
        'api/skcknowtag/toSystag',
        RequestTypeEnum.post,
        loadingFlag, { 'ids': ids }
      ).then(() => {
        doDataQuery();
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
}


/**
 * 批量替换标签
 * @param row
 */
const replaceTags = () => {
  tagNameDialogVisibleRef.value = false
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);

  if (ids.length <= 0 || !tagNameInputRef.value) {
    notice.byError("选定数据不能为空或替换标签不能为空！");
    return;
  }

  ElMessageBox.confirm('当前选定' + ids.length + '条数据,即将替换为标签"' + tagNameInputRef.value + '"，是否继续?', { icon: 'QuestionFilled' })
    .then(() => {
      Farm2Request.submit(
        'api/skcknowtag/replaceTag',
        RequestTypeEnum.post,
        loadingFlag, { 'ids': ids, 'id': tagNameInputRef.value }
      ).then(() => {
        doDataQuery();
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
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
