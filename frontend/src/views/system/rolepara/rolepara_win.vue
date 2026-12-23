<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" style="background-color: rgb(248, 248, 250);"
    v-model="state.dialogVisible" width="800" @closed="closeHandle">
    <el-container style="height: 500px;">
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
              <Data_querys placeholder="名称" :isShowQueryPlus="true">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>添加参数</el-button>
                <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除参数</el-button>
              </div>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column fixed="left" type="selection" width="55" />
                  <el-table-column fixed="left" sortable="custom" prop="NAME" label="名称" min-width="180" />
                  <el-table-column sortable="custom" prop="PKEY" label="参数key" min-width="270" />
                  <el-table-column sortable="custom" prop="PVALUE" label="参数值" min-width="200">
                    <template #default="scope">
                      <el-link type="primary" @click="dataEditClick(scope.row)" underline="never" target="_blank">{{
                        scope.row.PVALUE
                        }}</el-link>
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
    <RolePara_form_query></RolePara_form_query>
    <!--数据实体表单-->
    <RolePara_form_data></RolePara_form_data>
    <!--系统参数选择对话框-->
    <RolePara_form_sel ref="paraSelRef" :choose-handle="onParaSelected"></RolePara_form_sel>
  </el-dialog>
</template>
<script setup lang="ts">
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
import RolePara_form_query from './components/rolepara_form_query.vue';
import RolePara_form_data from './components/rolepara_form_data.vue';
import RolePara_form_sel from './components/rolepara_form_sel.vue';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
//---------------------------------------------------------
//路由信息：
//import rolepara_page from "@/views/system/rolepara/rolepara_page.vue";
// {
//     path: "rolepara",
//     name: "rolepara_page",
//     component: rolepara_page,
//     meta: { title: "角色参数" },
//   },
//---------------------------------------------------------
const state = reactive({
  dialogVisible: false
})
const roleIdRef = ref('');
const postKeyRef = ref('');
const props = defineProps({
  refreshHandle: {
    type: Function,
    required: false,
    default: () => { }
  }
});
/**
 * 窗口关闭事件：通知父级刷新角色列表以回显参数数量
 */
const closeHandle = () => {
  if (props.refreshHandle) {
    props.refreshHandle();
  }
}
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
  Object.assign(dataQuery, query)
  //QueryUtils.initRule(dataQuery, "parentid", chooseTreeIdRef.value, "=");
  QueryUtils.initRule(dataQuery, "ROLEID", roleIdRef.value, "=");
  farm2Request.search('api/rolepara/query', dataQuery, loadingFlag)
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
    'api/rolepara/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}


// /**
//  * 打开数据更新窗口-事件
//  * @param row 选定行数据
//  */
// const dataEditClick = (row: { ID: string }) => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row, id2: roleIdRef.value } });
// }

// /**
//  * 删除一条-事件
//  * @param row 选定行数据
//  */
// const dataDeleteClick = (row: { ID: string }) => {
//   ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
//     .then(() => {
//       doDataDelete([row.ID]);
//     }).catch(() => { });
// }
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
 * 打开设置（更新）窗口-事件
 * @param row 选定行数据
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row }
  });
}

// /**
//  * 删除一条-事件
//  * @param row 选定行数据
//  */
// const dataDeleteClick = (row: { ID: string }) => {
//   ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
//     .then(() => {
//       doDataDelete([row.ID]);
//     }).catch(() => { });
// }



// /**
//  * 打开数据查看窗口-事件
//  * @param row 选定行数据
//  */
// const dataViewClick = (row: { ID: string }) => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
// }


/**
 * 打开系统参数选择窗口-事件
 */
const paraSelRef = ref();
const openDataFormClick = () => {
  paraSelRef.value.openWin();
}

/**
 * 选择系统参数后，打开角色参数创建窗口并预填充数据
 * @param para 选中的系统参数数据
 */
const onParaSelected = (para: { NAME: string; PKEY: string; PVALUE: string; DESCRIBES?: string; VTYPE?: string }) => {
  eventBus.emit(PageEvent.data_form_open, {
    isOpen: true,
    type: <FormParam>{
      type: getCreatType(),
      data: {
        name: para.NAME,
        pkey: para.PKEY,
        pvalue: para.PVALUE,
        describes: para.DESCRIBES || '',
        vtype: para.VTYPE || '1',
        note: '',
        roleid: roleIdRef.value,
        postkey: postKeyRef.value,
      }
    }
  });
}

//---------------------------------------------------------
const openWin = (isOpen: boolean, roleId: string, postKey?: string) => {
  roleIdRef.value = roleId;
  postKeyRef.value = postKey || '';
  //页面加载后调用默认查询事件
  doDataQuery();
  state.dialogVisible = isOpen;
}
//---------------------------------------------------------
onMounted(() => {
  //页面加载后调用默认查询事件
  // doDataQuery();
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
});
defineExpose({
  openWin,
});
</script>
