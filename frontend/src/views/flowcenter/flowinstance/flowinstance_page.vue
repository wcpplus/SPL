<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <!--左侧：流程分类树（含子孙过滤实例；虚拟根=全部）-->
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="false" :treeReloadMittKey="TREE_RELOAD_KEY"
            :chooseNodeMittKey="TREE_CHOOSE_KEY" loadTreeUrl="api/flowcategory/tree" />
        </el-aside>
        <el-container>
          <el-header>
            <Data_querys placeholder="实例标题" :isShowQueryPlus="false"></Data_querys>
            <!--状态开关（右浮于搜索框左侧紧邻处）：开=仅运行中（默认），关=全部状态-->
            <span class="state-switch">
              <el-switch v-model="onlyRunning" active-text="仅运行中"
                inactive-text="全部状态" @change="onStateToggle" />
            </span>
            <!--批量操作（未选行时点击仅提示，不置灰；与流程管理页同款按钮区位）-->
            <div class="farm2-data-buttons-operators">
              <el-tooltip v-if="hasPerm('flowInstance.stop')" content="运行中实例置为已取消（终态），非运行中跳过"
                placement="bottom">
                <el-button type="warning" icon="CircleClose" plain
                  @click="onBatchStop">批量停止</el-button>
              </el-tooltip>
              <el-tooltip v-if="hasPerm('flowInstance.del')" content="仅非运行中实例可删（物理删除，不可恢复），运行中跳过"
                placement="bottom">
                <el-button type="danger" icon="Delete" plain
                  @click="onBatchDelete">批量删除</el-button>
              </el-tooltip>
            </div>
          </el-header>
          <el-main>
            <el-alert v-if="portalType" class="portal-preset" type="info" :closable="false" show-icon>
              <template #title>
                门户预选：{{ portalTypeLabel }}（按流程业务类型过滤）
                <el-button link type="primary" @click="clearPortalPreset">清除</el-button>
              </template>
            </el-alert>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                :highlight-current-row="true" class="table"
                @selection-change="(rows: InstanceRow[]) => selection = rows">
                <el-table-column type="selection" width="55" fixed="left" />
                <el-table-column prop="TITLE" label="实例标题" min-width="200"
                  show-overflow-tooltip />
                <el-table-column prop="FLOWKEY" label="流程标识" min-width="130" />
                <el-table-column label="发起人" min-width="110">
                  <template #default="scope">
                    {{ scope.row.STARTERNAME || scope.row.STARTERKEY }}
                  </template>
                </el-table-column>
                <el-table-column label="状态" min-width="150">
                  <template #default="scope">
                    <div class="state-cell">
                      <!--并行徽标（v0.10.0）：活跃支路数-->
                      <el-tag v-if="scope.row.PARALLELCOUNT > 0" size="small"
                        style="color:#7c3aed;border-color:#7c3aed;background:#f5f3ff;">
                        并行中×{{ scope.row.PARALLELCOUNT }}
                      </el-tag>
                      <el-tooltip v-if="scope.row.WAITTRIGERTIME" placement="top"
                        :content="'定时等待中，将于 '
                          + dic.formatTime14(scope.row.WAITTRIGERTIME) + ' 自动继续'">
                        <el-tag size="small" type="info">
                          <el-icon style="vertical-align: -2px;"><Timer /></el-icon>
                          定时等待中
                        </el-tag>
                      </el-tooltip>
                      <el-tag v-if="!scope.row.WAITTRIGERTIME" size="small"
                        :type="dic.instanceStateType(scope.row.STATE)">
                        {{ dic.instanceStateName(scope.row.STATE) }}
                      </el-tag>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column prop="CTIME" :formatter="formatCtime" label="发起时间"
                  min-width="150" />
                <el-table-column fixed="right" label="操作" width="90">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small"
                      @click="openDetail(scope.row)">详情</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <Data_page :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>

    <!--管理端详情抽屉（公共组件·管理形态：含停止/删除/追加指派/代位办理/变量）-->
    <Instance_detail_drawer mode="admin" ref="drawerRef" @changed="doDataQuery()" />
  </el-container>
</template>

<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import Instance_detail_drawer from '../components/instance_detail_drawer.vue';
import { onBeforeUnmount, onMounted, reactive, ref, computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import dic from '../utils/dictinarys';
import { Timer } from '@element-plus/icons-vue';
import { usePermission } from '@/hook/usePermission';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';

interface InstanceRow {
  ID: string;
  TITLE: string;
  STATE: string;
  STARTERKEY: string;
  STARTERNAME?: string;
  /**定时等待触发时间（非空=挂起在 TIMER 节点；后端列表装饰返回） */
  WAITTRIGERTIME?: string | null;
  /**v0.10.0 活跃支路数（>0 显示并行徽标） */
  PARALLELCOUNT?: number;
}

const TREE_CHOOSE_KEY = 'flowinstance_ctg_choose';
const TREE_RELOAD_KEY = 'flowinstance_ctg_reload';

const eventBus = provideEventBus();
const { hasPerm } = usePermission();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const drawerRef = ref();
/**当前分类过滤（NONE=全部；分类含子孙，后端口径） */
const categoryid = ref('');
/**状态开关：true=仅运行中（默认，查询带 state=1）；false=全部状态 */
const onlyRunning = ref(true);
/**门户深链预选：?portalType=<业务分组标识>（动态分组 key 前端不设白名单，合法性由后端校验；跨页保持） */
const route = useRoute();
const router = useRouter();
const portalType = ref(
  typeof route.query.portalType === 'string' ? route.query.portalType : '',
);
/**分组名称映射（api/flowdefine/portaltypes 拉取；无权限/失败时退化为显示原 key 文本） */
const portalTypeNames = ref<Record<string, string>>({});
const portalTypeLabel = computed(() => portalTypeNames.value[portalType.value] ?? portalType.value);
if (portalType.value) {
  farm2Request.submit('api/flowdefine/portaltypes', RequestTypeEnum.post)
    .then((resp) => {
      const options = (resp.data || []) as { key: string; name: string }[];
      portalTypeNames.value = Object.fromEntries(options.map(o => [o.key, o.name]));
    })
    .catch(() => { portalTypeNames.value = {}; });//不阻塞列表：标签退化显示 key
}
/**表格多选（批量停止/删除） */
const selection = ref<InstanceRow[]>([]);

const formatCtime = (_row: never, _column: never, cellValue: string) =>
  dic.formatTime14(cellValue);

const doDataQuery = (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //状态参数放在 rules 之外（与 categoryid 同），标题搜索/切分类都不会冲掉
  const params: string[] = [];
  if (categoryid.value) params.push('categoryid=' + encodeURIComponent(categoryid.value));
  if (onlyRunning.value) params.push('state=1');
  if (portalType.value) params.push('portalType=' + encodeURIComponent(portalType.value));
  const url = 'api/flowinstance/query' + (params.length ? '?' + params.join('&') : '');
  farm2Request.search(url, dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => notice.byError(msg));
};

/**切换状态开关：回到第一页重新查询（避免停在无数据的高页码） */
const onStateToggle = () => {
  doDataQuery({ rules: [], page: 1 });
};

/**清除门户业务类型预选（回到全量实例） */
const clearPortalPreset = () => {
  portalType.value = '';
  router.replace({ query: {} });
  doDataQuery({ rules: [], page: 1 });
};

const openDetail = (row: { ID: string }) => {
  drawerRef.value.openWin(true, row.ID);
};

//---------------- 批量停止/删除（跳过并汇报口径） ----------------

interface BatchResult { success: number; skipped: { id: string; reason: string }[] }

const reportBatch = (opName: string, result: BatchResult) => {
  const skipped = result.skipped?.length || 0;
  if (skipped === 0) {
    notice.bySuccess(`已${opName} ${result.success} 个实例`);
    return;
  }
  //有跳过：明细合并展示（原因通常同类，逐条列）
  const lines = result.skipped.map(s => `${s.reason}`).join('；');
  ElMessage({
    type: 'warning',
    duration: 6000,
    message: `已${opName} ${result.success} 个，跳过 ${skipped} 个（${lines}）`,
  });
};

const onBatchStop = () => {
  if (!selection.value.length) {
    notice.byInfo('请先勾选要停止的实例');
    return;
  }
  ElMessageBox.confirm(
    `确定停止选中的 ${selection.value.length} 个实例吗？运行中的将置为已取消（终态），非运行中的跳过。`,
    '批量停止', { type: 'warning', confirmButtonText: '停止', cancelButtonText: '取消' })
    .then(() => {
      farm2Request.submit('api/flowinstance/stop/batch', RequestTypeEnum.post, null,
        { ids: selection.value.map(r => r.ID) })
        .then(response => {
          reportBatch('停止', response.data as BatchResult);
          doDataQuery();
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};

const onBatchDelete = () => {
  if (!selection.value.length) {
    notice.byInfo('请先勾选要删除的实例');
    return;
  }
  ElMessageBox.confirm(
    `确定删除选中的 ${selection.value.length} 个实例吗？非运行中的将被物理删除（不可恢复），运行中的跳过。`,
    '批量删除', { type: 'error', confirmButtonText: '物理删除', cancelButtonText: '取消' })
    .then(() => {
      farm2Request.submit('api/flowinstance/del/batch', RequestTypeEnum.post, null,
        { ids: selection.value.map(r => r.ID) })
        .then(response => {
          reportBatch('删除', response.data as BatchResult);
          doDataQuery();
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  //分类树选择：虚拟根 NONE=全部；其余按分类（含子孙，后端口径）过滤
  eventBus.on(TREE_CHOOSE_KEY, (row) => {
    const node = row as { ID: string };
    categoryid.value = node.ID === 'NONE' ? '' : node.ID;
    doDataQuery({ rules: [] });
  });
});
onBeforeUnmount(() => eventBus.all.clear());
</script>

<style scoped>
/*与流程管理页同款：左侧树区不加边框线，靠内边距分隔*/
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
/*状态开关：右浮，紧邻搜索框左侧（DOM 在搜索框之后→右浮叠在其左侧）；与输入框顶对齐、同高*/
.portal-preset { margin: 0 0 8px; }
.state-switch {
  float: right;
  margin-right: 4px;
  margin-bottom: 20px;
  font-size: 13px;
}
/*状态列：并行徽标与状态标签横排*/
.state-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
</style>
