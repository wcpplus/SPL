<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/skctype/tree">
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="名称" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" :disabled="isCurrentNodeUnmngable"
                title="请先选定有管理权限的分类节点" plain>创建</el-button>
              <el-button icon="Rank" type="primary" @click="openMoveFormClick" :disabled="isBatchOpDisabled"
                title="请先选定有管理权限的分类" plain>移动</el-button>
              <el-button icon="Sort" type="primary" @click="datasAutoSortClick" :disabled="isBatchOpDisabled"
                title="请先选定有管理权限的分类" plain>自动排序</el-button>
              <el-button v-if="false" icon="PriceTag" type="primary" @click="openTypeTagMngWin" plain>分类标签</el-button>
              <skcpermission_buttons :get-all-app-ids-handle="getAllChooseAppids" :disabled="isBatchOpDisabled"
                :perm-models="['KNOW_READ', 'KNOW_CREAT', 'FILE_VIEW', 'FILE_DOWNLOAD', 'KNOW_SHARE', 'TYPE_MNG']"
                :re-load-handle="doDataQuery" :show-button="true" app-model="TYPE" obj-model="ROLE">
              </skcpermission_buttons>
              <el-button icon="Delete" type="danger" @click="datasDeleteClick" :disabled="isBatchOpDisabled"
                title="请先选定有管理权限的分类" plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                :row-class-name="tableRowClassName"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="名称" min-width="150" />
                <el-table-column sortable="custom" prop="SORTCODE" label="排序" min-width="80" />
                <el-table-column prop="IMGID" v-if="false" label="图标" min-width="60">
                  <template #default="scope">
                    <img v-if="scope.row.IMGID" style="width: 24px;height: 24px;"
                      :src="Farm2Request.getFullPath('api/files/download/' + scope.row.IMGID)" />
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="KNOWNUM" label="知识" title="数量" min-width="80" />
                <el-table-column prop="TAGNUM" label="标签" title="数量" min-width="80">
                  <template #default="scope">
                    <el-button size="small" type="info" :disabled="scope.row.MNGABLE === false"
                      @click="openTypeTagMngWin(scope.row.ID, scope.row.NAME)">
                      {{ scope.row.TAGNUM }}
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="PERMNUM2" label="知识阅读" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM2 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_READ', scope.row.ID)">
                      {{ scope.row.PERMNUM2 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM2 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_READ', scope.row.ID)">
                      公开授权
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="PERMNUM1" label="知识发布" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM1 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_CREAT', scope.row.ID)">
                      {{ scope.row.PERMNUM1 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM1 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_CREAT', scope.row.ID)">
                      公开授权
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="PERMNUM3" label="附件预览" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM3 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('FILE_VIEW', scope.row.ID)">
                      {{ scope.row.PERMNUM3 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM3 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('FILE_VIEW', scope.row.ID)">
                      公开授权
                    </el-button>
                  </template>
                </el-table-column>

                <el-table-column prop="PERMNUM4" label="附件下载" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM4 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('FILE_DOWNLOAD', scope.row.ID)">
                      {{ scope.row.PERMNUM4 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM4 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('FILE_DOWNLOAD', scope.row.ID)">
                      公开授权
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="PERMNUM5" label="知识分享" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM5 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_SHARE', scope.row.ID)">
                      {{ scope.row.PERMNUM5 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM5 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('KNOW_SHARE', scope.row.ID)">
                      公开授权
                    </el-button>
                  </template>
                </el-table-column>

                <el-table-column prop="PERMNUM6" label="分类管理" min-width="110">
                  <template #default="scope">
                    <el-button v-if="scope.row.PERMNUM6 > 0" size="small" type="danger" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('TYPE_MNG', scope.row.ID)">
                      {{ scope.row.PERMNUM6 }}条授权
                    </el-button>
                    <el-button v-if="scope.row.PERMNUM6 <= 0" size="small" plain type="success" :disabled="scope.row.MNGABLE === false"
                      @click="permissionRef.openWin('TYPE_MNG', scope.row.ID)">
                      暂无授权
                    </el-button>
                  </template>
                </el-table-column>

                <el-table-column v-if="false" sortable="custom" prop="SORTMODEL" label="排序模式" min-width="130" />
                <el-table-column v-if="false" sortable="custom" prop="VIEWMODEL" label="视图模式" min-width="130" />
                <el-table-column fixed="right" label="操作" min-width="140">
                  <template #default="scope">
                    <el-button link type="primary" size="small" :disabled="scope.row.MNGABLE === false"
                      @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button link type="primary" size="small" :disabled="scope.row.MNGABLE === false"
                      @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
                    <el-button link type="danger" size="small" :disabled="scope.row.MNGABLE === false"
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
  <!--分类标签-->
  <skctypetag_mng ref="typeTagRef"></skctypetag_mng>
  <!--高级查询表单-->
  <SkcType_form_query></SkcType_form_query>
  <!--数据实体表单-->
  <SkcType_form_data></SkcType_form_data>
  <!--移动机构表单-->
  <el-dialog v-model="dialogMoveTreeVisible" title="请选择知识分类" width="280" :append-to-body="true">
    <Data_tree :isShowCtrl="false" loadTreeUrl="api/skctype/tree"
      :treeReloadMittKey="PageEvent.data_do_reload_tree_node" :chooseNodeMittKey="'moveTreeChooseNode'">
    </Data_tree>
  </el-dialog>
  <!--授权窗口-->
  <skcpermission_buttons :show-button="false" ref="permissionRef" :re-load-handle="doDataQuery" obj-model="ROLE"
    app-model="TYPE">
  </skcpermission_buttons>
</template>
<script setup lang="ts">
import skcpermission_buttons from '../skcpermission/skcpermission_buttons.vue';
import skctypetag_mng from '../skctypetag/skctypetag_mng.vue';
import Data_tree from '@/components/datas/data_tree.vue';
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
import SkcType_form_query from './components/skctype_form_query.vue';
import SkcType_form_data from './components/skctype_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import { useUserInfoStore } from '@/store/useUserInfoStore';
//---------------------------------------------------------
//路由信息：
//import skctype_page from "@/views/system/skctype/skctype_page.vue";
// {
//     path: "skctype",
//     name: "skctype_page",
//     component: skctype_page,
//     meta: { title: "知识分类" },
//   },
//---------------------------------------------------------
const typeTagRef = ref();//分类标签管理
const permissionRef = ref();
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const dialogMoveTreeVisible = ref(false)//移动树窗口
//缓存当前树节点；MNGABLE默认false（未选节点时"创建"禁用），点选树节点后按节点管理权更新
const currentTreeNode = reactive({ NAME: '', ID: '', MNGABLE: false });
const isSuperAdmin = ref(false);//是否超级管理员（管理员不受按钮禁用限制）
//当前树节点无管理权时禁用"创建"（创建子分类需对父分类有管理权；根分类仅管理员）
const isCurrentNodeUnmngable = computed(() => !isSuperAdmin.value && currentTreeNode.MNGABLE === false);
//批量操作按钮（移动/自动排序/批量授权/删除）：管理员始终可用；普通用户默认禁用，仅当选定记录且全部有管理权限时可用
const isBatchOpDisabled = computed(() => {
  if (isSuperAdmin.value) {
    return false;
  }
  const selection = multipleSelection.value as { MNGABLE?: boolean; }[];
  return selection.length === 0 || selection.some(item => item.MNGABLE === false);
});
/**
 * 无管理权限的分类行置灰
 */
const tableRowClassName = ({ row }: { row: { MNGABLE?: boolean } }) => {
  return row.MNGABLE === false ? 'type-row-unmngable' : '';
}
/**
 * 从选定行中筛出无管理权限的分类
 */
const getUnmngableSelection = () => {
  return (multipleSelection.value as { ID: string; NAME: string; MNGABLE?: boolean; }[])
    .filter(item => item.MNGABLE === false);
}
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 批量授权时获取当前选中的id列表（排除无管理权限的分类）
 */
const getAllChooseAppids = () => {
  const selection = multipleSelection.value as { ID: string; NAME: string; MNGABLE?: boolean; }[];
  const blocked = selection.filter(item => item.MNGABLE === false);
  if (blocked.length > 0) {
    notice.byError('以下分类无管理权限，已排除：' + blocked.map(item => item.NAME).join('、'));
  }
  return selection.filter(item => item.MNGABLE !== false).map(item => item.ID);
}


/**
 * 移动多条-事件
 * @param row
 */
const openMoveFormClick = () => {
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  if (idArray.length <= 0) {
    ElMessageBox.alert("必须至少选定一条记录！");
    return;
  }
  const blocked = getUnmngableSelection();
  if (blocked.length > 0) {
    ElMessageBox.alert('以下分类无管理权限，无法移动：' + blocked.map(item => item.NAME).join('、'));
    return;
  }
  dialogMoveTreeVisible.value = true;
}
/**
 * 打开分类标签管理窗口
 */
const openTypeTagMngWin = (typeid?: string, name?: string) => {
  if (typeid && name) {

  } else {
    const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
    const nameArray = (multipleSelection.value as { NAME: string; }[]).map(item => item.NAME);
    if (idArray.length != 1) {
      ElMessageBox.alert("请选定一条记录！");
      return;
    }
    typeid = idArray[0];
    name = nameArray[0];
  }
  typeTagRef.value.openWin(true, typeid, name);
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
  const blocked = getUnmngableSelection();
  if (blocked.length > 0) {
    ElMessageBox.alert('以下分类无管理权限，无法排序：' + blocked.map(item => item.NAME).join('、'));
    return;
  }
  Farm2Request.submit(
    'api/skctype/autosort',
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
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string, ID: string, MNGABLE?: boolean }) => {
  Object.assign(currentTreeNode, row);
  doDataQuery({ rules: [{ key: 'parentid', value: row.ID, compara: '=' }] });
}
/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/skctype/query', Object.assign(dataQuery, query), loadingFlag)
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
    'api/skctype/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
    eventBus.emit(PageEvent.data_do_reload_tree_node);//刷新树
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
  const selection: { ID: string; NAME: string; MNGABLE?: boolean; }[] = multipleSelection.value;
  const blocked = selection.filter(item => item.MNGABLE === false);
  if (blocked.length > 0) {
    ElMessageBox.alert('以下分类无管理权限，无法删除：' + blocked.map(item => item.NAME).join('、'));
    return;
  }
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
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { ID: currentTreeNode.ID, NAME: currentTreeNode.NAME } } });
}
/**
 * 移动树选中节点
 */
const moveTreeChooseNode = (row: { NAME: string, ID: string, MNGABLE?: boolean }) => {
  if (row.MNGABLE === false) {
    ElMessageBox.alert('对分类「' + row.NAME + '」无管理权限，不能移动到该分类下！');
    return;
  }
  //询问是否立即移动
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  ElMessageBox.confirm('是否立即移动这' + idArray.length + '条数据？', { icon: 'QuestionFilled' })
    .then(() => {
      //成功：关闭窗口，刷新树
      Farm2Request.submit(
        'api/skctype/move',
        RequestTypeEnum.post,
        loadingFlag, { ids: idArray, id: row.ID }
      ).then(() => {
        doDataQuery();
        dialogMoveTreeVisible.value = false;
        eventBus.emit(PageEvent.data_do_reload_tree_node);
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
}
//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //加载当前用户，识别超级管理员（type=3），管理员不受按钮禁用限制
  useUserInfoStore().getUser().then((user) => {
    isSuperAdmin.value = user?.type === '3';
  });
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击树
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
<style scoped>
/* 无管理权限的分类行置灰 */
:deep(.type-row-unmngable) {
  color: var(--el-text-color-disabled);
  background-color: var(--el-fill-color-light);
}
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
