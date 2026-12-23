<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <!--R48 项目导航树：分类文件夹（只展开不过滤）→项目叶子（点击按 PROJECTID 过滤右表）-->
        <el-aside class="aside_left_tree" >
          <div class="farm2-tree cyc-nav-card">
            <div class="cyc-nav-header">
              <div class="cyc-nav-title">当前：{{ currentNavLabel }}</div>
              <el-button size="small" type="default" icon="Refresh" circle title="刷新项目树"
                @click="refreshNav()" />
            </div>
            <div class="cyc-nav-body">
              <el-tree ref="navTreeRef" :data="navTree" node-key="id" :props="TREE_PROPS"
                :default-expanded-keys="[NAV_ROOT_ID]" :expand-on-click-node="false"
                highlight-current class="cyc-nav-tree" @node-click="onNavClick">
                <template #default="{ data }">
                  <span class="cyc-nav-node" :class="'is-' + data.kind">
                    <el-icon class="cyc-nav-ico">
                      <Folder v-if="data.kind === 'category'" />
                      <Document v-else-if="data.kind === 'project'" />
                      <Files v-else />
                    </el-icon>
                    <span class="cyc-nav-label" :title="data.label">{{ data.label }}</span>
                    <span v-if="data.count" class="cyc-nav-count">（{{ data.count }}）</span>
                  </span>
                </template>
              </el-tree>
            </div>
          </div>
        </el-aside>
        <el-container>
          <el-header>
            <Data_querys placeholder="周期名" :isShowQueryPlus="false"></Data_querys>
            <span class="cycle-archive-switch">
              <el-switch v-model="normalArchiveScope" active-text="非归档" inactive-text="已归档"
                @change="onArchiveScopeToggle" />
            </span>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="normalArchiveScope && hasPerm('perfCycle.start')" type="primary" icon="VideoPlay" plain
                @click="openWizard()">启动周期</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true" class="table">
                <el-table-column prop="NAME"  fixed="left" label="周期名称" min-width="220" show-overflow-tooltip />
                <el-table-column label="所属项目" min-width="250" show-overflow-tooltip>
                  <template #default="{ row }">{{ projectNameMap[row.PROJECTID] ?? row.PROJECTID }}</template>
                </el-table-column>
                <el-table-column label="考核期间" min-width="200">
                  <template #default="{ row }">{{ fmtDate8(row.BEGINDATE) }} 至 {{ fmtDate8(row.ENDDATE) }}</template>
                </el-table-column>
                <el-table-column label="状态" width="120">
                  <template #default="{ row }">
                    <el-tag v-if="isArchived(row)" type="info" size="small" effect="plain">已归档</el-tag>
                    <el-tag v-else :type="CSTATE_DICT[row.CSTATE]?.type ?? 'info'" size="small" effect="plain">
                      {{ CSTATE_DICT[row.CSTATE]?.label ?? row.CSTATE }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="最新" width="80" align="center">
                  <template #default="{ row }">
                    <el-tag v-if="row.ISLATEST === '1'" type="success" size="small">最新</el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column label="创建时间" width="160">
                  <template #default="{ row }">{{ dic.formatDate14(row.CTIME) }}</template>
                </el-table-column>
                <el-table-column label="操作" width="300" align="center" fixed="right">
                  <template #default="{ row }">
                    <el-button v-if="analyzable(row)" type="primary" link @click="openAnalysis(row)">查看报表</el-button>
                    <el-button v-if="!isArchived(row)" type="primary" link @click="openDetail(row)">考核管理</el-button>
                    <el-button v-if="archivable(row)" type="danger" link @click="openArchive(row)">归档</el-button>
                    <el-button v-if="stoppable(row)" type="danger" link @click="openStop(row)">强停</el-button>
                    <el-button v-if="deletable(row)" type="danger" link @click="onDelete(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <Data_page :key="pageKey" :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
    <!--四步启动向导（F1-4c）+ 周期详情四区/强停（F1-5）-->
    <Perfcycle_start_wizard ref="wizardRef" @success="onStarted" />
    <Perfcycle_detail_win ref="detailRef" @changed="doDataQuery()" />
    <Perfcycle_analysis_win ref="analysisRef" />
    <Perfcycle_stop_win ref="stopRef" @stopped="doDataQuery()" />
    <Perfcycle_archive_win ref="archiveRef" @archived="onArchived" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { Document, Files, Folder } from '@element-plus/icons-vue';
import mitt from 'mitt';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { usePermission } from '@/hook/usePermission';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataRule } from '@/types/commons/DataRule';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { CycleRow, CycleNavFilter, CycleNavNode, NavProjectRow, PtypeRow } from './utils/perfcycle';
import { buildCycleNavTree, CSTATE_DICT, fmtDate8, NAV_ROOT_ID, withCycleCounts } from './utils/perfcycle';
import Perfcycle_start_wizard from './components/perfcycle_start_wizard.vue';
import Perfcycle_detail_win from './components/perfcycle_detail_win.vue';
import Perfcycle_analysis_win from './components/analysis/perfcycle_analysis_win.vue';
import Perfcycle_stop_win from './components/perfcycle_stop_win.vue';
import Perfcycle_archive_win from './components/perfcycle_archive_win.vue';
//项目页字典复用 formatDate14
import dic from '../perfproject/utils/perfproject';

const eventBus = mitt();
provide('eventBus', eventBus);
const { hasPerm } = usePermission();

const TREE_PROPS = { label: 'label', children: 'children' };

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(false);
const pageKey = ref(0);
/**项目 ID→名称 内存映射（列表行只存 PROJECTID） */
const projectNameMap = reactive<Record<string, string>>({});
const wizardRef = ref<InstanceType<typeof Perfcycle_start_wizard>>();
const detailRef = ref<InstanceType<typeof Perfcycle_detail_win>>();
const analysisRef = ref<InstanceType<typeof Perfcycle_analysis_win>>();
const stopRef = ref<InstanceType<typeof Perfcycle_stop_win>>();
const archiveRef = ref<InstanceType<typeof Perfcycle_archive_win>>();
/** true=非归档（默认），false=已归档；参考“我的绩效”二态开关。 */
const normalArchiveScope = ref(true);

/*---------------- R48 左树：分类→项目导航 ----------------*/

const categories = ref<PtypeRow[]>([]);
const projects = ref<NavProjectRow[]>([]);
/**R48 项目 ID→有效周期数（navstats 全局口径） */
const cycleStats = ref<Record<string, number>>({});
/**当前导航过滤（root=全部周期） */
const currentFilter = ref<CycleNavFilter>({ kind: 'root', id: '' });
/**与统一 Data_tree 一致的蓝色标题栏当前节点名称 */
const currentNavLabel = ref('全部周期');
const navTree = computed<CycleNavNode[]>(() =>
  withCycleCounts(buildCycleNavTree(categories.value, projects.value), cycleStats.value));

/**
 * 列表查询：重注导航规则（PROJECTID/CATEGORYID 二选一，root=不加）。
 * 规则类查询（关键字/点树）会整体替换 rules，故每次按当前过滤重注（蓝本=项目页 CATEGORYID）。
 * CATEGORYID 由后端拦截改写为子树项目 IN（周期表无分类列）。
 */
const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  const rules = ((dataQuery.rules ?? []) as DataRule[])
    .filter((r) => r.key !== 'PROJECTID' && r.key !== 'CATEGORYID' && r.key !== 'ARCHSTATE');
  rules.push({ key: 'ARCHSTATE', value: normalArchiveScope.value ? '0' : '1', compara: '=' });
  if (currentFilter.value.kind === 'project') {
    rules.push({ key: 'PROJECTID', value: currentFilter.value.id, compara: '=' });
  } else if (currentFilter.value.kind === 'category') {
    rules.push({ key: 'CATEGORYID', value: currentFilter.value.id, compara: '=' });
  }
  dataQuery.rules = rules;
  farm2Request.search('api/perfcycle/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

const doFilterQuery = (query?: DataQuery) => {
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery(query);
};

const navTreeRef = ref();
/**
 * 树点击：项目叶子=PROJECTID 过滤；分类=名称也切换展开并按 CATEGORYID 过滤子树；
 * 虚拟根=恢复全量；再次点击已选节点=取消过滤回全量。
 */
const onNavClick = (node: CycleNavNode) => {
  if (node.kind === 'category') {
    const treeNode = navTreeRef.value?.store?.getNode(node.id);
    if (treeNode) { treeNode.expanded = !treeNode.expanded; }
  }
  const nextId = node.kind === 'root' ? '' : (node.projectId ?? node.id.replace(/^ctg:/, ''));
  //再点已选节点=取消过滤，树高亮同步回虚拟根
  if (currentFilter.value.kind === node.kind && currentFilter.value.id === nextId) {
    currentFilter.value = { kind: 'root', id: '' };
    navTreeRef.value?.setCurrentKey(NAV_ROOT_ID);
  } else {
    currentFilter.value = { kind: node.kind, id: nextId };
  }
  currentNavLabel.value = currentFilter.value.kind === 'root' ? '全部周期' : node.label;
  doFilterQuery();
};

/**导航数据：分类扁平行+项目行（各自容错，一树失败不阻塞另一树与右表） */
const loadNavData = () => {
  farm2Request.search('api/perfptype/query', { page: 1, pageSize: 500 })
    //通用 query 含停用分类（STATE=9），左树与项目页树接口同口径只留启用
    .then((remote: DataResult) => {
      categories.value = ((remote.data ?? []) as PtypeRow[]).filter((c) => c.STATE !== '9');
    })
    .catch(() => { categories.value = []; });
  farm2Request.search('api/perfproject/query', { page: 1, pageSize: 500 })
    .then((remote: DataResult) => {
      const rows = (remote.data ?? []) as NavProjectRow[];
      projects.value = rows;
      //同时维护列表"所属项目"列的名称映射
      for (const row of rows) { projectNameMap[row.ID] = row.NAME; }
    })
    .catch(() => { projects.value = []; });
};

/**R48 周期数徽标（GROUP BY 全量映射；失败显 0 不阻塞） */
const loadNavStats = () => {
  farm2Request.submit('api/perfcycle/navstats?archiveScope=' + (normalArchiveScope.value ? '0' : '1'),
    RequestTypeEnum.get, undefined)
    .then((resp: unknown) => {
      cycleStats.value = ((resp as { data?: Record<string, number> }).data) ?? {};
    })
    .catch(() => { cycleStats.value = {}; });
};

/**标题栏刷新只重取树结构和周期数，保留当前筛选节点与右表页码（同 Data_tree 刷新职责） */
const refreshNav = () => {
  loadNavData();
  loadNavStats();
};

const openWizard = () => wizardRef.value?.openWin();
/**启动后右表、左树结构与周期数徽标一同刷新（新增周期改变计数）*/
const onStarted = () => { doDataQuery(); loadNavData(); loadNavStats(); };

/**F1-5：详情四区 + 强停（仅 2~6 态且持点码者可见强停入口；终态护栏服务端兜底） */
const isArchived = (row: CycleRow) => row.ARCHSTATE === '1';
const openDetail = (row: CycleRow) => {
  if (!isArchived(row)) detailRef.value?.openWin(row.ID);
};
const openAnalysis = (row: CycleRow) => analysisRef.value?.openWin(row.ID);
const archivable = (row: CycleRow) => !isArchived(row) && row.CSTATE === '7' && hasPerm('perfCycle.archive');
const openArchive = (row: CycleRow) => archiveRef.value?.openWin(row.ID);
const onArchiveScopeToggle = () => {
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery();
  loadNavStats();
};
const onArchived = () => {
  //归档后当前行从非归档档移除，统一回第一页，避免末页只剩这一条时显示误导性空表。
  dataQuery.page = 1;
  pageKey.value++;
  doDataQuery();
  loadNavStats();
};
const analyzable = (row: CycleRow) => row.CSTATE === '7'
  && hasPerm('perfCycle.query') && hasPerm('perfAnalysis.view');
const openStop = (row: CycleRow) => stopRef.value?.openWin(row.ID, row.NAME);
const stoppable = (row: CycleRow) =>
  hasPerm('perfCycle.stop') && ['2', '3', '4', '5', '6'].includes(row.CSTATE);
/**R49：仅未启动(1)/已强停(8) 可物理删除，运行中与已发布服务端硬拒 */
const deletable = (row: CycleRow) =>
  hasPerm('perfCycle.delete') && ['1', '8'].includes(row.CSTATE);

const onDelete = (row: CycleRow) => {
  ElMessageBox.confirm(
    `确认永久删除周期「${row.NAME}」？删除后不可恢复。`,
    '删除周期确认',
    { type: 'warning', confirmButtonText: '仍要删除', cancelButtonText: '取消' },
  )
    .then(() => farm2Request.submit('api/perfcycle/' + row.ID, RequestTypeEnum.delete))
    .then(() => {
      notice.bySuccess('已删除');
      doDataQuery();
      loadNavStats();
    })
    .catch((msg?: unknown) => {
      //取消动作无 msg；业务失败统一由请求拦截器提示，这里只吞取消
      if (msg instanceof Error) { notice.byError(msg.message); }
    });
};

onMounted(() => {
  doDataQuery();
  loadNavData();
  loadNavStats();
  eventBus.on(PageEvent.data_do_query, (query) => {
    const q = query as DataQuery;
    if (q.rules) {
      doFilterQuery(q);
    } else {
      doDataQuery(q);
    }
  });
});
onBeforeUnmount(() => eventBus.all.clear());
</script>
<style scoped>
.cycle-archive-switch {
  float: right;
  margin-right: 12px;
  margin-bottom: 20px;
  font-size: 13px;
}
/*R48 左树右表：外壳、蓝色当前节点栏与树区留白统一项目页 Data_tree 规范*/
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
.cyc-nav-card {
  height: auto;
  max-height: 100%;
  min-height: 0;
  flex: 0 1 auto;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 0;
  overflow: hidden;
  background: #fff;
  border-radius: 1em;
}
.cyc-nav-header {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 15px 20px 12px;
  color: #fff;
  background: var(--el-skc-theme-color);
}
.cyc-nav-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
}
.cyc-nav-header .el-button { margin-left: auto; flex: none; }
.cyc-nav-body {
  flex: 0 1 auto;
  min-height: 0;
  padding: 20px;
  overflow: auto;
}
.cyc-nav-tree { background: transparent; }
.cyc-nav-tree :deep(.el-tree-node__content) { overflow: hidden; }
.cyc-nav-node { display: flex; align-items: center; gap: 6px; min-width: 0; flex: 1; }
.cyc-nav-ico { flex: none; font-size: 14px; color: var(--el-text-color-secondary); }
.cyc-nav-node.is-project .cyc-nav-ico { color: var(--el-color-success); }
.cyc-nav-node.is-root .cyc-nav-ico { color: var(--el-color-primary); }
.cyc-nav-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.is-project .cyc-nav-label { color: var(--el-text-color-regular); }
/*周期数沿用统一树的灰色括号徽标，0 不显示以减噪*/
.cyc-nav-count {
  flex: none;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
</style>
