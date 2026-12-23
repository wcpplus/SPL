<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <Data_querys placeholder="注册名称" :isShowQueryPlus="true"></Data_querys>
            <!--状态开关（范式同我的评价页 perfetask_page：右浮搜索框左侧）：
                开（默认）=可用档（STATE 1/0），关=回收站（STATE=9）-->
            <span class="state-switch">
              <el-switch v-model="activeMode" active-text="可用" inactive-text="回收站"
                @change="switchMode" />
            </span>
            <div class="farm2-data-buttons-operators">
              <template v-if="activeMode">
                <el-button v-if="hasPerm('perfDataRegister.add')" icon="Plus" type="primary" plain
                  @click="openCreate">新增注册</el-button>
                <el-button v-if="hasPerm('perfDataRegister.add')" icon="Upload" plain
                  :disabled="multipleSelection.length === 0" @click="excelWinOpen = true">Excel 导入</el-button>
                <el-button v-if="hasPerm('perfDataBatch.query')" icon="Tickets" plain
                  @click="openBatchLogWin">批次日志</el-button>
                <el-button v-if="hasPerm('perfDataRegister.del')" icon="Delete" type="danger" plain
                  @click="batchDelete">删除</el-button>
              </template>
              <el-button v-else-if="hasPerm('perfDataRegister.del')" icon="Delete" type="danger" plain
                @click="batchPurge">物理删除（{{ multipleSelection.length }}）</el-button>
            </div>
          </el-header>
          <el-main>
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" stripe
                @selection-change="handleSelectionChange" :highlight-current-row="true"
                @sort-change="(data: SortInfo) => doDataQuery(tableUtils.getSortQuery(data))">
                <el-table-column fixed="left" type="selection" width="52" />
                <el-table-column fixed="left" sortable="custom" prop="REGNAME" label="注册名称" min-width="180"
                  show-overflow-tooltip />
                <el-table-column fixed="left" prop="REGKEY" label="注册Key" min-width="200">
                  <template #default="{ row }">
                    <el-tooltip content="点击复制" placement="top">
                      <span class="reg-key-cell" @click="copyRegKey(row.REGKEY)">{{ row.REGKEY }}</span>
                    </el-tooltip>
                    <el-tag size="small" type="info" effect="plain" class="pdr-type-tag">
                      {{ VALUETYPE_LABEL[row.VALUETYPE] ?? row.VALUETYPE }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="SUBJECTTYPE" :formatter="fmtSubject" label="主体类型"
                  width="106" />
                <el-table-column prop="RETAINDAYS" label="保留期(天)" width="100" />
                <el-table-column label="推送窗口" width="100">
                  <template #default="{ row }">{{ row.PUSHWINDOWDAYS ?? '不限' }}</template>
                </el-table-column>
                <el-table-column label="允许账号" min-width="140" show-overflow-tooltip>
                  <template #default="{ row }">{{ formatAllowedUsers(row.ALLOWEDUSERS) }}</template>
                </el-table-column>
                <el-table-column label="事件绑定" min-width="160" show-overflow-tooltip>
                  <template #default="{ row }">
                    <span v-if="row.EVENTKEY">{{ row.EVENTKEY }}</span>
                    <span v-else class="pdr-muted">—</span>
                  </template>
                </el-table-column>
                <el-table-column label="数据量" width="90" align="center">
                  <template #default="{ row }">
                    <el-tooltip content="池中有效（未作废）数据行数" placement="top">
                      <span :class="{ 'pdr-muted': !row.DATACOUNT }">{{ row.DATACOUNT ?? 0 }}</span>
                    </el-tooltip>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag :type="row.STATE === '1' ? 'success' : 'info'" size="small">
                      {{ dic.formatSTATE(row) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column v-if="activeMode" label="健康度" width="110">
                  <template #default="{ row }">
                    <el-tooltip v-if="row.ZOMBIE === '1'" :content="zombieText(row.ZOMBIEFLAGS)" placement="top">
                      <el-tag type="danger" size="small">僵尸</el-tag>
                    </el-tooltip>
                    <el-tag v-else type="success" size="small" effect="plain">健康</el-tag>
                  </template>
                </el-table-column>
                <el-table-column fixed="right" label="操作" width="270">
                  <template #default="scope">
                    <template v-if="activeMode">
                      <el-button link type="primary" icon="View" size="small"
                        @click="openView(scope.row)">查看</el-button>
                      <el-button v-if="hasPerm('perfDataRegister.query')" link type="primary" icon="DataLine"
                        size="small" @click="openValuesWin(scope.row)">数据</el-button>
                      <el-button v-if="hasPerm('perfDataRegister.edit')" link type="success" icon="Edit"
                        size="small" @click="openEdit(scope.row)">编辑</el-button>
                      <el-button v-if="hasPerm('perfDataRegister.del')" link type="danger" icon="Delete"
                        size="small" @click="singleDelete(scope.row)">删除</el-button>
                    </template>
                    <el-button v-else-if="hasPerm('perfDataRegister.del')" link type="danger" icon="Delete"
                      size="small" @click="singlePurge(scope.row)">物理删除</el-button>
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
  </el-container>

  <!--高级查询抽屉-->
  <RegisterFormQuery></RegisterFormQuery>
  <!--新建/编辑/查看表单-->
  <RegisterFormData></RegisterFormData>
  <!--池数据查询与作废（独立事件总线抽屉，ref 开窗）-->
  <RegisterValuesWin ref="valuesWinRef"></RegisterValuesWin>
  <!--推送批次日志（独立事件总线抽屉，ref 开窗）-->
  <RegisterBatchlogWin ref="batchlogWinRef"></RegisterBatchlogWin>
  <!--F6-2 Excel 单阶段导入（勾选注册行限定模板范围）-->
  <PerfDataExcelWin v-model="excelWinOpen" :register-ids="selectedIds" :register-names="selectedNames"
    @success="doDataQuery" />
</template>

<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import QueryUtils from '@/hook/farmQueryUtils';
import tableUtils from '@/hook/farmTableUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import useClipboard from 'vue-clipboard3';
import { PageEvent } from '@/types/commons/PageEvent';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataRule } from '@/types/commons/DataRule';
import type { RegisterRow } from './utils/perfdataregister';
import { VALUETYPE_LABEL, deleteRegisters, purgeRegisters } from './utils/perfdataregister';
import dic, { SUBJECT_MAP, zombieText } from './utils/dictinarys';
import RegisterFormQuery from './components/perfdataregister_form_query.vue';
import RegisterFormData from './components/perfdataregister_form_data.vue';
import RegisterValuesWin from './components/perfdataregister_values_win.vue';
import PerfDataExcelWin from './components/perfdata_excel_win.vue';
import RegisterBatchlogWin from './components/perfdataregister_batchlog_win.vue';

const eventBus = provideEventBus();
const { hasPerm } = usePermission();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({ rules: [] });
const loadingFlag = ref(true);
const multipleSelection = ref<RegisterRow[]>([]);
const valuesWinRef = ref<InstanceType<typeof RegisterValuesWin>>();
const batchlogWinRef = ref<InstanceType<typeof RegisterBatchlogWin>>();
/**列表分档开关：true=可用（STATE 1/0，后端默认排除 9，默认）；false=回收站（仅 STATE=9）*/
const activeMode = ref(true);
/**F6-2 Excel 导入弹窗（弹窗内含模板下载，无需顶部独立按钮）*/
const excelWinOpen = ref(false);
/**勾选注册行的 ID/名称（模板与导入同范围闭环）*/
const selectedIds = computed(() => multipleSelection.value.map((r) => r.ID));
const selectedNames = computed(() => multipleSelection.value.map((r) => r.REGNAME));

/**注册 key 一键复制（HTTP/Excel 定位用）；useClipboard 带 execCommand 兜底，兼容非安全上下文 */
const { toClipboard } = useClipboard();
const copyRegKey = async (regKey?: string) => {
  if (!regKey) {
    return;
  }
  try {
    await toClipboard(regKey);
    ElMessage.success('注册Key 已复制');
  } catch {
    notice.byError('复制失败，请手动选择文本复制');
  }
};

const handleSelectionChange = (selection: RegisterRow[]) => {
  multipleSelection.value = selection;
};

const fmtSubject = (row: RegisterRow) => SUBJECT_MAP[row.SUBJECTTYPE] ?? row.SUBJECTTYPE;
const formatAllowedUsers = (raw?: string | null) => {
  if (!raw) {
    return '任意账号';
  }
  try {
    return (JSON.parse(raw) as string[]).join('，');
  } catch {
    return raw;
  }
};

/**按当前档规范化 STATE 规则：回收站（开关关）强制 STATE=9；可用档移除 9 规则（启用/停用筛选留给高级查询）*/
const normalizeStateRules = () => {
  const kept = (dataQuery.rules ?? []).filter((r) => r.key !== 'STATE');
  if (!activeMode.value) {
    kept.push({ key: 'STATE', value: '9', compara: '=' } as DataRule);
  }
  dataQuery.rules = kept;
};

const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  normalizeStateRules();
  farm2Request.search('api/perfdataregister/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => Object.assign(dataResult, remoteResult))
    .catch((msg: Error) => notice.byError(msg.message));
};

const switchMode = () => {
  //切档清勾选并回第一页，避免对不可见行执行操作
  multipleSelection.value = [];
  doDataQuery({ page: 1 });
};

const openCreate = () => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getCreatType() } });
};
const openEdit = (row: RegisterRow) => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
};
const openView = (row: RegisterRow) => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
};
/**行内「数据」入口：整行传入，抽屉锁定该注册行（无顶部入口，row 必传）*/
const openValuesWin = (row: RegisterRow) => {
  valuesWinRef.value?.openWin(true, row);
};
const openBatchLogWin = () => batchlogWinRef.value?.openWin(true);

const doDelete = (ids: string[]) => {
  deleteRegisters(ids, loadingFlag).then(() => {
    notice.bySuccess('已删除');
    doDataQuery();
  }).catch((msg: Error) => notice.byError(msg.message));
};
const singleDelete = (row: RegisterRow) => {
  ElMessageBox.confirm('确认删除该注册行？', '删除确认', { type: 'warning' })
    .then(() => doDelete([row.ID])).catch(() => { });
};
const batchDelete = () => {
  const ids = multipleSelection.value.map((r) => r.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要删除的数据');
    return;
  }
  ElMessageBox.confirm(`当前选定 ${ids.length} 条注册行，确认删除？`, '批量删除', { type: 'warning' })
    .then(() => doDelete(ids)).catch(() => { });
};

/*--------------------------------- 回收站物理删除 ---------------------------------*/

const PURGE_CONFIRM = '物理删除将清除该注册行名下的全部池数据，不可恢复。';

const doPurge = (ids: string[]) => {
  purgeRegisters(ids, loadingFlag).then(() => {
    notice.bySuccess('已物理删除');
    doDataQuery();
  }).catch((msg: Error) => notice.byError(msg.message));
};
const singlePurge = (row: RegisterRow) => {
  ElMessageBox.confirm(`${PURGE_CONFIRM}\n确认物理删除「${row.REGNAME}」？`, '物理删除确认', {
    type: 'error', confirmButtonText: '确认物理删除',
  }).then(() => doPurge([row.ID])).catch(() => { });
};
const batchPurge = () => {
  const ids = multipleSelection.value.map((r) => r.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要物理删除的数据');
    return;
  }
  ElMessageBox.confirm(`${PURGE_CONFIRM}\n当前选定 ${ids.length} 条，确认全部物理删除？`, '批量物理删除', {
    type: 'error', confirmButtonText: '确认物理删除',
  }).then(() => doPurge(ids)).catch(() => { });
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => doDataQuery(query as DataQuery));
});
</script>

<style scoped>
.pdr-type-tag {
  margin-left: 8px;
}
/* 状态开关：右浮紧邻搜索框左侧（范式同 perfetask_page.state-switch）*/
.state-switch {
  float: right;
  margin-right: 4px;
  margin-bottom: 20px;
  font-size: 13px;
}
.pdr-muted {
  color: var(--el-text-color-placeholder);
}
.reg-key-cell {
  font-family: Consolas, Monaco, monospace;
  font-size: 12px;
  cursor: pointer;
  color: var(--el-color-primary);
}
.reg-key-cell:hover {
  text-decoration: underline;
}
</style>
