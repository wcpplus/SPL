<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <!--左侧分类树（懒加载）-->
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/demotype/tree">
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="名称" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('demoType.add')" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Rank" type="primary" @click="openMoveFormClick" plain>移动</el-button>
              <el-button icon="Sort" type="primary" @click="datasAutoSortClick" plain>自动排序</el-button>
              <el-button v-if="hasPerm('demoType.del')" icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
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
                <el-table-column sortable="custom" prop="CODE" label="编码" min-width="120" />
                <el-table-column sortable="custom" prop="SORTCODE" label="排序" min-width="80" />
                <el-table-column sortable="custom" prop="STATE" :formatter="dic.formatSTATE" label="状态"
                  min-width="100" />
                <!--列级权限：无 demoType.viewNote 不展示备注列-->
                <el-table-column v-if="hasPerm('demoType.viewNote')" sortable="custom" prop="NOTE" label="备注" min-width="200" />
                <el-table-column fixed="right" label="操作" min-width="220">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button v-if="hasPerm('demoType.edit')" link type="success" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                      编辑
                    </el-button>
                    <el-button v-if="hasPerm('demoType.del')" link type="danger" icon="Delete" size="small"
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
  <Demotype_form_query></Demotype_form_query>
  <!--数据实体表单-->
  <Demotype_form_data></Demotype_form_data>
  <!--移动分类表单（内嵌目标分类树）-->
  <el-dialog v-model="dialogMoveTreeVisible" title="请选择演示分类" width="280" :append-to-body="true">
    <Data_tree :isShowCtrl="false" loadTreeUrl="api/demotype/tree"
      :treeReloadMittKey="PageEvent.data_do_reload_tree_node" :chooseNodeMittKey="MittKeysEnum.moveTreeChooseNode">
    </Data_tree>
  </el-dialog>
</template>
<script setup lang="ts">
import Data_tree from '@/components/datas/data_tree.vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import dic from './utils/dictinarys';
import { PageEvent } from '@/types/commons/PageEvent';
import { MittKeysEnum } from './utils/mittKeys';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import Demotype_form_query from './components/demotype_form_query.vue';
import Demotype_form_data from './components/demotype_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
//---------------------------------------------------------
//路由信息：
// {
//     path: "demotype",
//     name: "demotype_page",
//     component: () => import("@/views/back_console/demo/demotype/demotype_page.vue"),
//     meta: { title: "演示分类" },
//   },
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const { hasPerm } = usePermission();//按钮/列级权限判定
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const dialogMoveTreeVisible = ref(false)//移动树窗口
//缓存当前树节点（"先点树、再点创建"决定父节点）
const currentTreeNode = reactive({ NAME: '', ID: '' });
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/demotype/query', Object.assign(dataQuery, query), loadingFlag)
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
  farm2Request.submit(
    'api/demotype/batch',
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
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  Object.assign(currentTreeNode, row);
  doDataQuery({ rules: [{ key: 'parentid', value: row.ID, compara: '=' }] });
}

/**
 * 移动多条-事件（打开目标分类选择弹窗）
 */
const openMoveFormClick = () => {
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  if (idArray.length <= 0) {
    ElMessageBox.alert("必须至少选定一条记录！");
    return;
  }
  dialogMoveTreeVisible.value = true;
}

/**
 * 移动树选中节点（确认后提交移动）
 */
const moveTreeChooseNode = (row: { NAME: string, ID: string }) => {
  //询问是否立即移动
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  ElMessageBox.confirm('是否立即移动这' + idArray.length + '条数据？', { icon: 'QuestionFilled' })
    .then(() => {
      //成功：关闭窗口，刷新树
      farm2Request.submit(
        'api/demotype/move',
        RequestTypeEnum.post,
        loadingFlag, { ids: idArray, id: row.ID }
      ).then(() => {
        doDataQuery();
        dialogMoveTreeVisible.value = false;
        eventBus.emit(PageEvent.data_do_reload_tree_node);//刷新树
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
}

/**
 * 自动排序--HTTP(POST)
 */
const datasAutoSortClick = () => {
  const idArray = (multipleSelection.value as { ID: string; }[]).map(item => item.ID);
  if (idArray.length <= 0) {
    ElMessageBox.alert("必须至少选定一条记录！");
    return;
  }
  farm2Request.submit(
    'api/demotype/autosort',
    RequestTypeEnum.post,
    loadingFlag, idArray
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
 * 删除多条-事件（空选择保护：未选定记录时提示并中止）
 */
const datasDeleteClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要删除的数据');
    return;
  }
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
 * 打开数据创建窗口-事件（把当前树节点作为上级分类传给表单）
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { ID: currentTreeNode.ID, NAME: currentTreeNode.NAME } } });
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
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击树
  })
  eventBus.on(MittKeysEnum.moveTreeChooseNode, (row) => {
    moveTreeChooseNode(row as { NAME: string, ID: string });//用户点击移动树
  })
});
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
