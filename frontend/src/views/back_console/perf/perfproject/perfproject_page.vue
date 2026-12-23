<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <!--项目分类树；项目数徽标=CATEGORYID 直属计数-->
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="TREE_RELOAD_KEY" :chooseNodeMittKey="TREE_CHOOSE_KEY"
            loadTreeUrl="api/perfptype/tree" countField="PROJECTCOUNT">
            <template #header-actions>
              <el-button v-if="hasPerm('perfPtype.add')" size="small" icon="Plus" round
                @click="ctgAdd">添加</el-button>
            </template>
            <template #node-actions="{ data }">
              <el-popover
                v-if="data.ID !== 'NONE' && (hasPerm('perfPtype.edit') || hasPerm('perfPtype.del') || hasPerm('perfPtype.move'))"
                trigger="click" placement="bottom" :width="120">
                <template #reference>
                  <el-button size="small" icon="MoreFilled" circle link @click.stop />
                </template>
                <div class="ctg-op-pop">
                  <el-button v-if="hasPerm('perfPtype.edit')" type="primary" size="small" round style="width: 100%;"
                    @click="ctgEdit(data)">修改分类</el-button>
                  <el-button v-if="hasPerm('perfPtype.move')" type="warning" size="small" round style="width: 100%;"
                    @click="ctgMove(data)">移动分类</el-button>
                  <el-button v-if="hasPerm('perfPtype.del')" type="danger" size="small" round style="width: 100%;"
                    @click="ctgDel(data)">删除分类</el-button>
                </div>
              </el-popover>
            </template>
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--关键字查询（default 映射 NAME/PROKEY）-->
            <Data_querys placeholder="项目名|标识" :isShowQueryPlus="false"></Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('perfProject.add')" type="primary" icon="Plus" plain
                @click="projAdd">新建项目</el-button>
              <el-button v-if="hasPerm('perfProject.copy')" type="warning" icon="CopyDocument" plain
                @click="projCopy">复制项目</el-button>
              <el-button v-if="hasPerm('perfProject.copy')" type="success" icon="Download" plain
                :loading="exportingFlag" @click="projExport">导出方案</el-button>
              <el-button v-if="hasPerm('perfProject.add')" type="info" icon="Upload" plain
                @click="projImport">导入方案</el-button>
              <el-button v-if="hasPerm('perfProject.del')" type="danger" icon="Delete" plain
                @click="projBatchDelete">删除</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" label="项目名称" min-width="260" show-overflow-tooltip>
                  <template #default="scope">
                    <!--名称点击进方案设计器（tooltip 列内可点文本用 inline span，防 nowrap 塌缩）-->
                    <span v-if="hasPerm('perfProject.query')" class="proj-design-link"
                      @click="openDesigner(scope.row)">{{ scope.row.NAME }}</span>
                    <span v-else>{{ scope.row.NAME }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="PROKEY" label="项目标识" min-width="170" show-overflow-tooltip />
                <el-table-column prop="CATEGORYNAME" label="分类" min-width="130" show-overflow-tooltip>
                  <template #default="scope">{{ scope.row.CATEGORYNAME || '未分类' }}</template>
                </el-table-column>
                <el-table-column label="周期" width="80">
                  <template #default="scope">{{ dic.formatCycle(scope.row.CYCLETYPE) }}</template>
                </el-table-column>
                <el-table-column label="不定档" width="80" align="center">
                  <template #default="scope">
                    <el-tag v-if="scope.row.NOGRADE === '1'" type="info" effect="plain" size="small">不定档</el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column label="发布状态" width="90" align="center">
                  <template #default="scope">
                    <el-tag :type="scope.row.PUBSTATE === '1' ? 'primary' : 'info'" effect="plain"
                      size="small">
                      {{ scope.row.PUBSTATE === '1' ? '已发布' : '草稿' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="创建时间" width="110">
                  <template #default="scope">{{ dic.formatDate14(scope.row.CTIME) }}</template>
                </el-table-column>
                <el-table-column fixed="right" label="操作" width="230">
                  <template #default="scope">
                    <el-button v-if="hasPerm('perfProject.query')" link type="success" size="small"
                      @click="openDesigner(scope.row)">设计</el-button>
                    <el-button v-if="hasPerm('perfProject.edit')" link type="primary" size="small"
                      @click="projEdit(scope.row)">编辑</el-button>
                    <el-button v-if="hasPerm('perfProject.publish')" link
                      :type="scope.row.PUBSTATE === '1' ? 'warning' : 'primary'" size="small"
                      @click="scope.row.PUBSTATE === '1' ? doUnpublish(scope.row) : doPublish(scope.row)">
                      {{ scope.row.PUBSTATE === '1' ? '撤回' : '发布' }}
                    </el-button>
                    <el-button v-if="hasPerm('perfProject.del')" link type="danger" size="small"
                      @click="projDelete(scope.row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <!--筛选条件变化时 key 递增强制回第 1 页（Data_page 页码是纯本地态）-->
            <Data_page :key="pageKey" :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
    <!--项目 新建/编辑抽屉-->
    <Perfproject_form_data ref="projFormRef" @saved="onProjSaved" />
    <!--项目复制窗（顶部工具栏入口；单勾选）-->
    <Perfproject_copy_win ref="copyWinRef" @saved="onCopied" />
    <!--导出预检窗（确认后才下载）-->
    <Perfproject_export_preview_win ref="exportPreviewRef" @confirm="onExportConfirm" />
    <!--导入窗（选文件→预检→确认导入）-->
    <Perfproject_import_win ref="importWinRef" @imported="onImported" />
    <!--方案设计器（95% 大抽屉，列表页不卸载、不进顶部页签）-->
    <Perfproject_design_win ref="designWinRef" @closed="onDesignClosed" />
    <!--项目分类 新建/编辑窗口-->
    <Perfptype_form_win ref="formWinRef" @saved="onPtypeSaved" />
    <!--移动分类：选择目标父分类（内嵌分类树）-->
    <el-dialog v-model="moveDialogVisible" :title="'移动分类「' + movingNode.NAME + '」到'" width="300"
      :append-to-body="true" :close-on-click-modal="false">
      <Data_tree :isShowCtrl="false" loadTreeUrl="api/perfptype/tree" :treeReloadMittKey="TREE_RELOAD_KEY"
        :chooseNodeMittKey="MOVE_CHOOSE_KEY"></Data_tree>
    </el-dialog>
  </el-container>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//考核项目管理（P2-F1）：左项目分类树 + 右侧项目列表五件套；名称进设计器入口 F2 开放
import { onBeforeUnmount, onMounted, nextTick, provide, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import mitt from 'mitt';
import { ElMessageBox } from 'element-plus';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataRule } from '@/types/commons/DataRule';
import dic from './utils/perfproject';
import type { ProjectRow } from './utils/perfproject';
import Perfproject_form_data from './components/perfproject_form_data.vue';
import Perfproject_design_win from './components/perfproject_design_win.vue';
import Perfproject_copy_win from './components/perfproject_copy_win.vue';
import Perfproject_export_preview_win from './components/perfproject_export_preview_win.vue';
import Perfproject_import_win from './components/perfproject_import_win.vue';
import Perfptype_form_win from './components/perfptype_form_win.vue';

const TREE_CHOOSE_KEY = 'perfproject_ctg_choose';
const TREE_RELOAD_KEY = 'perfproject_ctg_reload';
const MOVE_CHOOSE_KEY = 'perfproject_ctg_move_choose';

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();
/**方案设计器（95% 无头大抽屉，蓝本 flowdesign_win）*/
const designWinRef = ref<InstanceType<typeof Perfproject_design_win>>();
const openDesigner = (row: ProjectRow) => designWinRef.value?.openWin(true, row);

//---------------- 右侧项目列表 ----------------
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const multipleSelection = ref<ProjectRow[]>([]);
/**Data_page 重挂载 key（筛选条件变化时递增，页码视觉回到第 1 页） */
const pageKey = ref(0);
const projFormRef = ref<InstanceType<typeof Perfproject_form_data>>();

const handleSelectionChange = (selection: ProjectRow[]) => { multipleSelection.value = selection; };

/**
 * 列表查询：合并条件后重注 CATEGORYID（左树选中分类，虚拟根/空=全部）。
 * 规则类查询（关键字/点树）会整体替换 rules，故 CATEGORYID 每次按当前选中分类重注。
 */
const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  const rules = ((dataQuery.rules ?? []) as DataRule[]).filter((r) => r.key !== 'CATEGORYID');
  if (currentCtg.ID && currentCtg.ID !== 'NONE') {
    rules.push({ key: 'CATEGORYID', value: currentCtg.ID, compara: '=' });
  }
  dataQuery.rules = rules;
  farm2Request.search('api/perfproject/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

/**规则类查询（非翻页）：回第 1 页并重挂载分页器 */
const doFilterQuery = (query?: DataQuery) => {
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery(query);
};

/**新建：左树选中具体分类时预选分类（虚拟根/未选=不带入）*/
const projAdd = () => {
  projFormRef.value?.openCreate(
    currentCtg.ID && currentCtg.ID !== 'NONE' ? { categoryId: currentCtg.ID } : undefined);
};
const projEdit = (row: ProjectRow) => projFormRef.value?.openEdit(row.ID);
/**发布：服务端强制校验，有错返回中文原因（进设计器可看完整校验报告）*/
const doPublish = (row: ProjectRow) => {
  farm2Request.submit('api/perfproject/' + row.ID + '/publish', RequestTypeEnum.post, loadingFlag)
    .then(() => {
      notice.bySuccess(`项目「${row.NAME}」已发布`);
      doDataQuery();
    })
    .catch((msg: Error) => notice.byError(msg.message));
};
/**撤回：只拦新周期，在跑周期不受影响（确认框只写真后果）*/
const doUnpublish = (row: ProjectRow) => {
  ElMessageBox.confirm('撤回后不能启动新周期，已在跑的考核周期不受影响。确认撤回？', '撤回发布',
    { type: 'warning', confirmButtonText: '仍要撤回' })
    .then(() => farm2Request.submit('api/perfproject/' + row.ID + '/unpublish',
      RequestTypeEnum.post, loadingFlag))
    .then(() => {
      notice.bySuccess(`项目「${row.NAME}」已撤回为草稿`);
      doDataQuery();
    })
    .catch(() => { });
};
/**设计器关闭后刷新（结构改动虽不影响列表行，保持与列表数据一致；蓝本 flow 页 closed 刷新）*/
const onDesignClosed = () => doDataQuery();
const onProjSaved = () => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);//分类项目数徽标变化
};
const projDelete = (row: ProjectRow) => {
  ElMessageBox.confirm(`确认删除项目「${row.NAME}」？项目内全部配置将级联物理删除，不可恢复`,
    '确认', { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doProjDelete([row.ID]))
    .catch(() => { });
};
const projBatchDelete = () => {
  const ids = multipleSelection.value.map((r) => r.ID);
  if (ids.length === 0) { notice.byError('请先勾选要删除的项目'); return; }
  ElMessageBox.confirm(`当前选定 ${ids.length} 个项目，确认删除？全部配置将级联物理删除，不可恢复`, '确认',
    { type: 'warning', confirmButtonText: '仍要删除' })
    .then(() => doProjDelete(ids))
    .catch(() => { });
};
const doProjDelete = (ids: string[]) => {
  farm2Request.submit('api/perfproject/batch', RequestTypeEnum.delete, loadingFlag, ids)
    .then(() => {
      doDataQuery();
      eventBus.emit(TREE_RELOAD_KEY);
    })
    .catch((msg: Error) => notice.byError(msg.message));
};
/**项目复制：仅允许单勾选，弹窗收新名/新标识/分类/是否带试算样本*/
const copyWinRef = ref<InstanceType<typeof Perfproject_copy_win>>();
const projCopy = () => {
  if (multipleSelection.value.length === 0) {
    notice.byError('请先勾选要复制的项目');
    return;
  }
  if (multipleSelection.value.length > 1) {
    notice.byError('一次只能复制一个项目');
    return;
  }
  copyWinRef.value?.openWin(multipleSelection.value[0]);
};
/**复制成功：刷新列表与分类计数，并直接打开副本设计器（设计器仅消费 ID/NAME）*/
const onCopied = (payload: { id: string; name: string }) => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);
  openDesigner({ ID: payload.id, NAME: payload.name } as ProjectRow);
};
/**方案导入：不需勾选项目，开窗选文件走预检→确认流程*/
const importWinRef = ref<InstanceType<typeof Perfproject_import_win>>();
const projImport = () => importWinRef.value?.openWin();
/**导入成功：刷新列表与分类计数，直达新项目设计器*/
const onImported = (payload: { id: string; name: string }) => {
  doDataQuery();
  eventBus.emit(TREE_RELOAD_KEY);
  openDesigner({ ID: payload.id, NAME: payload.name } as ProjectRow);
};

/**方案导出：单勾选→先开预检窗，确认后才下载（文件名用预检返回的建议名）*/
const exportingFlag = ref(false);
const exportPreviewRef = ref<InstanceType<typeof Perfproject_export_preview_win>>();
const projExport = () => {
  if (multipleSelection.value.length === 0) {
    notice.byError('请先勾选要导出的项目');
    return;
  }
  if (multipleSelection.value.length > 1) {
    notice.byError('一次只能导出一个项目');
    return;
  }
  exportPreviewRef.value?.openWin(multipleSelection.value[0]);
};
/**预检窗确认后执行真正的文件下载*/
const onExportConfirm = (payload: { filename: string; includeTestData: boolean }) => {
  const row = multipleSelection.value[0];
  farm2Request.downloadReport(`api/perfproject/${row.ID}/export`,
    { includeTestData: payload.includeTestData }, payload.filename,
    () => { exportingFlag.value = true; },
    () => { exportingFlag.value = false; notice.bySuccess('导出成功'); })
    .catch(async (err: Error & { response?: { data?: Blob } }) => {
      exportingFlag.value = false;
      //403 等非 2xx 错误体是 Blob，手动解包中文 msg（2xx 业务错误 downloadReport 已解析）
      let msg: string | undefined = err instanceof Error ? err.message : undefined;
      try {
        const text = await err?.response?.data?.text?.();
        const json = text ? JSON.parse(text) : null;
        msg = json?.msg || json?.message || msg;
      } catch {
        //非 JSON 错误体沿用 err.message
      }
      notice.byError(msg || '导出失败');
    });
};

//---------------- 左侧分类树（维护功能） ----------------
const currentCtg = reactive<{ ID: string; NAME: string }>({ ID: '', NAME: '' });
const moveDialogVisible = ref(false);
const movingNode = reactive({ ID: '', NAME: '' });
const formWinRef = ref<InstanceType<typeof Perfptype_form_win>>();

const ctgAdd = () => {
  formWinRef.value?.openCreate(currentCtg.ID ? currentCtg : { ID: 'NONE', NAME: '项目分类' });
};
const ctgEdit = (node: { ID: string; NAME: string }) => formWinRef.value?.openEdit(node);
const onPtypeSaved = () => eventBus.emit(TREE_RELOAD_KEY);
const ctgMove = (node: { ID: string; NAME: string }) => {
  movingNode.ID = node.ID;
  movingNode.NAME = node.NAME;
  moveDialogVisible.value = true;
};
const moveTreeChooseNode = (row: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('确认把分类「' + movingNode.NAME + '」移动到「' + row.NAME + '」下？', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/perfptype/move', RequestTypeEnum.post, null,
        { ids: [movingNode.ID], id: row.ID })
        .then(() => {
          moveDialogVisible.value = false;
          eventBus.emit(TREE_RELOAD_KEY, 'ALL');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};
const ctgDel = (node: { ID: string; NAME: string }) => {
  ElMessageBox.confirm('删除分类「' + node.NAME + '」？', '确认', { type: 'warning' })
    .then(() => {
      farm2Request.submit('api/perfptype/' + node.ID, RequestTypeEnum.delete)
        .then(() => {
          if (currentCtg.ID === node.ID) {
            currentCtg.ID = '';
            currentCtg.NAME = '';
            doFilterQuery({ rules: [] });
          }
          eventBus.emit(TREE_RELOAD_KEY, 'ALL');
        })
        .catch((msg: Error) => notice.byError(msg.message));
    }).catch(() => { });
};

const route = useRoute();

onMounted(() => {
  doDataQuery();
  //外链直达：?designer=<项目ID>（指标管理"方案引用"弹窗跳转），挂载后自动开设计器；
  //设计器只消费 ID，名称由内部拉详情补全；无查询权限不开（接口本身也会 403，前端先兜底）
  const designerId = route.query.designer;
  if (typeof designerId === 'string' && designerId && hasPerm('perfProject.query')) {
    nextTick(() => openDesigner({ ID: designerId, NAME: '' } as ProjectRow));
  }
  eventBus.on(PageEvent.data_do_query, (query) => {
    //翻页事件只带 page/pageSize（保留规则）；关键字/点树带 rules，回第 1 页
    const q = query as DataQuery;
    if (q.rules) {
      doFilterQuery(q);
    } else {
      doDataQuery(q);
    }
  });
  eventBus.on(TREE_CHOOSE_KEY, (row) => {
    const node = row as { ID: string; NAME: string };
    currentCtg.ID = node.ID;
    currentCtg.NAME = node.NAME;
    doFilterQuery();
  });
  eventBus.on(MOVE_CHOOSE_KEY, (row) => {
    moveTreeChooseNode(row as { ID: string; NAME: string });
  });
});
onBeforeUnmount(() => eventBus.all.clear());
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

.ctg-op-pop .el-button+.el-button {
  margin-left: 0;
  margin-top: 6px;
}

/*项目名称可点（进设计器）：inline span 交 .cell 省略号，hover 主色下划线*/
.proj-design-link {
  color: var(--el-color-primary);
  cursor: pointer;
}

.proj-design-link:hover {
  text-decoration: underline;
}
</style>
