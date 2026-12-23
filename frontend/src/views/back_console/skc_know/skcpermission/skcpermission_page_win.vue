<template>
  <el-container style="height: 500px;">
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="名称" :isShowQueryPlus="false">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" @click="openDataFormClick()" type="primary"
                plain>角色授权</el-button>
              <el-button icon="Delete" @click="datasDeleteClick()" type="danger" plain>删除授权</el-button>
              <el-switch v-if="props.appModel == 'TYPE'" style="margin-left: 20px;top:-10px;"
                v-model="isLoadToSubTypesRef" active-text="同步到子分类" inactive-text="" />
              <el-switch v-if="props.appModel == 'TYPE'" style="margin-left: 20px;top:-10px;"
                v-model="isLoadToParentTypesRef" active-text="同步到所有上级分类" inactive-text="" />
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column  prop="OBJTITLE"
                  label="角色名称" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="APPMODEL" label="业务类型" min-width="120" />
                <el-table-column sortable="custom" prop="PERMMODEL" label="权限类型" min-width="120" />
                <el-table-column v-if="props.appModel == 'TYPE'" sortable="custom" prop="APPTITLE" label="业务名称"
                  min-width="180" />
                <el-table-column v-if="false" sortable="custom" prop="OBJMODEL" label="对象类型" min-width="120" />
                <el-table-column fixed="right" label="操作" min-width="100">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button v-if="false" link type="primary" size="small" @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
                    <el-button link type="danger" @click="dataDeleteClick(scope.row)" size="small">删除</el-button>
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
  <SkcPermission_form_query></SkcPermission_form_query>
  <!--数据实体表单-->
  <SkcPermission_form_data></SkcPermission_form_data>
  <!--选择角色-->
  <role_choose :choosehandle="postChooseHandle" ref="postChooseRef"></role_choose>
  <!--选择流程-->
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
import SkcPermission_form_query from './components/skcpermission_form_query.vue';
import SkcPermission_form_data from './components/skcpermission_form_data.vue';
import { getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import farmQueryUtils from '@/hook/farmQueryUtils';
import role_choose from '@/views/system/role/role_choose.vue';
const postChooseRef = ref();
const props = defineProps({
  appId: {//绑定业务id，如分类id
    type: String,
    required: true,
  },
  appModel: {//绑定的业务类型，如type表示分类
    type: String,
    required: true,
  },
  objModel: {//绑定目标对象类型，如POST表示角色
    type: String,
    required: true,
  },
  permModel: {//绑定权限类型，'KNOW_READ'
    type: String,
    required: true,
  },
  reLoadHandle: {
    type: Function,
    required: true,
  }
});
//---------------------------------------------------------
//路由信息：
//import skcpermission_page from "@/views/system/skcpermission/skcpermission_page.vue";
// {
//     path: "skcpermission",
//     name: "skcpermission_page",
//     component: skcpermission_page,
//     meta: { title: "授权信息" },
//   },
//---------------------------------------------------------
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const isLoadToSubTypesRef = ref(true);
const isLoadToParentTypesRef = ref(false);
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//---------------------------------------------------------
//---------------------------------------------------------


/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  postChooseRef.value.openWin();
}

/**
 * 选中该角色时的回调方法
 * @param keys
 */
const postChooseHandle = (keys: [string]) => {
  //后台添加权限角色
  farm2Request.submit('api/skcpermission', RequestTypeEnum.post, loadingFlag,
    {
      objkey: keys.join(','),
      objmodel: props.objModel,
      appid: props.appId,
      appmodel: props.appModel,
      permmodel: props.permModel,
      isLoadSub: isLoadToSubTypesRef.value,
      isLoadParent: isLoadToParentTypesRef.value
    }).then(() => {
      doDataQuery({});
      notice.bySuccess('添加成功');
      props.reLoadHandle();
    }).catch((msg: string) => {
      notice.byError(msg);//报错
    });
}


/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  if (!query) {
    query = {};
  }
  farmQueryUtils.initRule(query, "APPID", props.appId, "=");
  farmQueryUtils.initRule(query, "APPMODEL", props.appModel, "=");
  farmQueryUtils.initRule(query, "PERMMODEL", props.permModel, "=");
  farm2Request.search('api/skcpermission/query', Object.assign(dataQuery, query), loadingFlag)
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
    'api/skcpermission/batch',
    RequestTypeEnum.delete,
    loadingFlag, { 'ids': ids, isLoadSub: isLoadToSubTypesRef.value, isLoadParent: isLoadToParentTypesRef.value }).then(() => {
      doDataQuery();
      props.reLoadHandle();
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
