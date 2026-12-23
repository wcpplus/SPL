<template>
  <!--F1b 确认下钻窗（蓝本 perfcycle_etask_drill_win：v-if 随开窗重建，预设/分页/勾选零残留）。
      列表走 perfsheet/query+confirmFilter（扩1，与卡片四数同口径）；强制动作仅 CSTATE=2 可用。-->
  <Farm_section_dialog :model-value="modelValue" :title="drillTitle"
    width="min(1040px, calc(100vw - 16px))" :show-save="false" body-max-height="72vh"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <Farm_dialog_section>
      <el-alert v-if="readonly" type="info" :closable="false" show-icon class="pcd-readonly"
        title="目标确认已结束，本窗只读：可查看知情卡与签字状态，不能强制确认。" />
      <div class="pcd-toolbar">
        <div class="pcd-toolbar-left">
          <el-select v-model="filter" class="pcd-filter" @change="reload()">
            <el-option v-for="o in FILTER_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-input v-model="keyword" placeholder="姓名/登录名" clearable class="pcd-search"
            @keyup.enter="reload()" @clear="reload()" />
          <el-button icon="Search" type="info" plain @click="reload()">查询</el-button>
        </div>
        <el-button v-if="!readonly" type="warning" plain :disabled="!selection.length"
          @click="batchForce()">
          {{ selection.length ? `批量强制确认（${selection.length}）` : '批量强制确认' }}
        </el-button>
      </div>

      <el-table v-loading="loading" :data="rows" stripe class="pcd-table" row-key="ID"
        max-height="max(300px, calc(72vh - 260px))" @selection-change="onSelectionChange">
        <el-table-column v-if="!readonly" type="selection" width="48" :selectable="forceable" />
        <el-table-column label="被考核人" min-width="140" fixed="left" show-overflow-tooltip>
          <template #default="{ row }">
            <span>{{ row.OBJNAME || row.OBJKEY }}</span>
            <span class="pcd-login">（{{ row.OBJKEY }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="表态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="SSTATE_DICT[row.SSTATE]?.type ?? 'info'">
              {{ SSTATE_DICT[row.SSTATE]?.label ?? row.SSTATE }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="本人确认" min-width="170">
          <template #default="{ row }">
            <el-tag v-if="row.SELFCONFIRM === '1'" size="small" type="success" effect="light">
              已确认<i class="pcd-time">{{ formatD14(row.SELFCONFIRMTIME) }}</i>
            </el-tag>
            <el-tag v-else size="small" type="info" effect="plain">待确认</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="上级复核" min-width="180">
          <template #default="{ row }">
            <!--双签模式且无直属上级：黄标提醒，该员只能管理员强制（边界矩阵 L2）-->
            <el-tag v-if="needMgrConfirm && row.MGRKEY === 'NONE'" size="small" type="warning" effect="light">
              无直属上级
            </el-tag>
            <el-tag v-else-if="isNoMgrMode(row)" size="small" type="info" effect="plain">无需复核</el-tag>
            <el-tag v-else-if="row.MGRCONFIRM === '1' && row.MGRCONFIRMTIME" size="small" type="success" effect="light">
              已复核<i class="pcd-time">{{ formatD14(row.MGRCONFIRMTIME) }}</i>
            </el-tag>
            <el-tag v-else size="small" type="info" effect="plain">待复核</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openScheme(row)">知情卡</el-button>
            <el-button v-if="!readonly && forceable(row)" link type="warning"
              @click="singleForce(row)">强制确认</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="emptyText" :image-size="80" />
        </template>
      </el-table>
      <div class="pcd-pager">
        <el-pagination layout="total, prev, pager, next" :total="total"
          v-model:current-page="page" :page-size="pageSize" @current-change="load()" />
      </div>
    </Farm_dialog_section>

    <!--管理员知情卡（admin 端点旁路，无 footer 签字控件）-->
    <Perfconfirm_scheme_win ref="schemeWinRef" v-model="schemeOpen" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Perfconfirm_scheme_win from '../../perfconfirm/components/perfconfirm_scheme_win.vue';
import { SSTATE_DICT, formatD14, type ConfirmRow } from '../../perfconfirm/utils/perfconfirm';
import type { ConfirmFilter, SheetRow } from '../utils/perfcycle';

const props = defineProps<{
  modelValue: boolean;
  cycleId: string;
  /** 入口胶囊的预设过滤（开窗后可在窗内改选） */
  initialFilter: ConfirmFilter;
  /** 快照开关：true=双签（显无上级黄标/双签文案），false=仅本人 */
  needMgrConfirm: boolean;
  /** CSTATE≠2 只读：隐勾选与强制按钮 */
  readonly: boolean;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'changed'): void;
}>();

const FILTER_OPTIONS: Array<{ value: ConfirmFilter; label: string }> = [
  { value: 'due', label: '应确认' },
  { value: 'done', label: '已完成' },
  { value: 'pending', label: '待确认' },
  { value: 'exempt', label: '特殊处理' },
];
const FILTER_LABEL: Record<ConfirmFilter, string> = {
  due: '应确认', done: '已完成', pending: '待确认', exempt: '特殊处理',
};

const filter = ref<ConfirmFilter>(props.initialFilter);
const keyword = ref('');
const page = ref(1);
const pageSize = 20;
const loading = ref(false);
const result: DataResult = reactive(QueryUtils.getDefaultResult());
const selection = ref<SheetRow[]>([]);
const schemeWinRef = ref<InstanceType<typeof Perfconfirm_scheme_win>>();
const schemeOpen = ref(false);

const rows = computed<SheetRow[]>(() => (result.data ?? []) as SheetRow[]);
const total = computed(() => result.totalSize ?? 0);
const drillTitle = computed(() => `确认下钻·${FILTER_LABEL[filter.value]}`);
const emptyText = computed(() =>
  keyword.value ? `未找到匹配「${keyword.value}」的考核对象` : '该口径下暂无考核对象');

/** 仅本人模式占位：MGR=1 但无复核时间=无需复核（与员工列表同判定） */
function isNoMgrMode(row: SheetRow): boolean {
  return row.MGRCONFIRM === '1' && !row.MGRCONFIRMTIME;
}
/** 可强制=待目标确认态（SSTATE=1）；其余态服务端也会拦，前端先收窄入口 */
function forceable(row: SheetRow): boolean {
  return row.SSTATE === '1';
}
function onSelectionChange(rows2: SheetRow[]) {
  selection.value = rows2;
}
function reload() {
  page.value = 1;
  load();
}
function load() {
  loading.value = true;
  farm2Request.search('api/perfsheet/query', {
    cycleid: props.cycleId,
    confirmFilter: filter.value,
    keyword: keyword.value || undefined,
    page: page.value,
    pagesize: pageSize,
  } as unknown as DataQuery, loading)
    .then((remote: DataResult) => Object.assign(result, remote))
    .catch((e: Error) => notice.byError(e.message));
}
//v-if 重建保证开窗即查（组件只在 modelValue 时由宿主挂载）
load();

function openScheme(row: SheetRow) {
  schemeWinRef.value?.openWin(row as unknown as ConfirmRow, true);
}

/*---------------- 单/批强制确认（083，两套二次确认文案） ----------------*/

/** 双签/仅本人两套文案（D-73）：只讲明代置哪个签位，不解释流程去向 */
function confirmText(n: number): string {
  return props.needMgrConfirm
    ? `将代以下 ${n} 人完成本人确认与上级复核双签，确认强制确认？`
    : `将代以下 ${n} 人完成本人确认，确认强制确认？`;
}

function singleForce(row: SheetRow) {
  ElMessageBox.confirm(confirmText(1).replace('以下 1 人', `「${row.OBJNAME || row.OBJKEY}」`),
    '强制确认', { type: 'warning', confirmButtonText: '确认强制' })
    .then(() => submitForce([row.ID]))
    .catch(() => { /*取消*/ });
}
function batchForce() {
  const ids = selection.value.map((r) => r.ID);
  if (!ids.length) { return; }
  ElMessageBox.confirm(confirmText(ids.length), '批量强制确认',
    { type: 'warning', confirmButtonText: '确认强制' })
    .then(() => submitForce(ids))
    .catch(() => { /*取消*/ });
}
function submitForce(ids: string[]) {
  farm2Request.submit('api/perfsheet/force-confirm', RequestTypeEnum.post, loading, { ids })
    .then((resp: unknown) => {
      const r = (resp as { data?: { total: number; succeeded: number; items: Array<{ unitName: string; success: boolean; error?: string }> } }).data;
      if (!r) { return; }
      const failed = r.items.filter((i) => !i.success);
      if (!failed.length) {
        notice.bySuccess(`强制确认完成：${r.succeeded} 人已补齐签位（记入审计）`);
      } else {
        const lines = failed.map((i) => `· ${i.unitName}：${i.error ?? '未知错误'}`).join('\n');
        ElMessageBox.alert(
          `成功 ${r.succeeded} 人、失败 ${failed.length} 人（成功的已生效，失败的不影响其余人）：\n${lines}`,
          '强制确认·部分失败', { type: 'warning', confirmButtonText: '知道了' }).catch(() => undefined);
      }
      selection.value = [];
      load();
      emit('changed');
    })
    .catch((e: Error) => notice.byError(e.message));
}
</script>

<style scoped>
.pcd-readonly {
  margin-bottom: 12px;
}
.pcd-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.pcd-toolbar-left {
  display: flex;
  gap: 8px;
  align-items: center;
}
.pcd-filter {
  width: 130px;
}
.pcd-search {
  width: 200px;
}
.pcd-login {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.pcd-time {
  font-style: normal;
  font-weight: 400;
  margin-left: 6px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.pcd-pager {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}
</style>
