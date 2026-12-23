<template>
  <!--F2b 单个 360 组的圈定工作台（由详情窗内层 card 页签承载）：
      提示条/七维筛选/页内勾选+全选匹配/单条与批量状态机/模板入口，状态组内独立、切组即销毁重置。-->
  <div class="prp-pane">
    <!--当前被评人提示条：圈定档看已圈/直发档看可用，不足亮红（只提示不硬拦，开窗兜底是硬闸）-->
    <div v-if="raterSheetFilter" class="pd-pick-hint" :class="{ 'is-warn': pickUnderMin }">
      被评人「{{ raterSheetName }}」当前{{ stat.pickmode === '2' ? '已圈' : '可用' }}
      <b>{{ sheetPickCount }}</b> 人
      <span v-if="stat.ratercount">；建议人数 N={{ stat.ratercount }}</span>
      <span>；合规线 {{ hintThresholdLabel }}</span>
      <span v-if="pickUnderMin" class="pd-pick-warn">（未达合规线，开窗将触发失败兜底）</span>
    </div>

    <!--F2c-2 冻结警示：引用本组的 6 型单元关窗定格后名单只读，文案与后端冻结硬闸同口径-->
    <div v-if="isFrozen" class="pd-pick-frozen">
      引用本 360 组的评价人单元【{{ frozenUnitsText }}】已关窗定格，名单同步冻结；如需调整请强停后重启周期
    </div>

    <!--筛选器：底线三项 + 账号状态/机构/来源/不足警示（全平铺紧凑一行流，按钮跟流不孤悬）-->
    <div class="pd-ops pd-pick-filters">
      <el-select v-model="raterSheetFilter" placeholder="被评人" clearable filterable class="pd-filter"
        @change="onRaterFilterChange()">
        <el-option v-for="s in sheetOptions" :key="s.ID" :label="s.OBJNAME || s.OBJKEY" :value="s.ID" />
      </el-select>
      <el-select v-model="raterLstateFilter" placeholder="名单态" clearable class="pd-filter-sm"
        @change="onRaterFilterChange()">
        <el-option v-for="(v, k) in LSTATE_DICT" :key="k" :label="v.label" :value="k" />
      </el-select>
      <el-select v-model="raterHrStatuses" placeholder="账号状态" multiple collapse-tags collapse-tags-tooltip
        clearable class="pd-filter" @change="onRaterFilterChange()">
        <el-option v-for="(v, k) in HRSTATUS_DICT" :key="k" :label="v.label" :value="k" />
      </el-select>
      <el-tree-select v-model="raterOrgId" :props="orgTreeProps" node-key="ID" lazy :load="loadOrgNode"
        :default-expanded-keys="['NONE']" check-strictly filterable clearable
        placeholder="机构（含子树）" class="pd-filter" @change="onRaterFilterChange()" />
      <el-select v-model="raterAuditSource" placeholder="操作来源" clearable class="pd-filter-sm"
        @change="onRaterFilterChange()">
        <el-option v-for="o in AUDIT_SOURCE_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-checkbox v-model="raterUnderMin" @change="onRaterFilterChange()">不足警示</el-checkbox>
      <el-input v-model="raterKeyword" placeholder="姓名/登录名" clearable class="pd-filter-kw"
        @keyup.enter="reloadRaters()" @clear="reloadRaters()" />
      <el-button icon="Search" plain @click="reloadRaters()">查询</el-button>
      <el-button plain @click="resetRaterFilters()">重置</el-button>
    </div>

    <!--批量操作行：页内勾选/全选匹配双模式 + 模板入口（直发档不渲染圈入/模板）-->
    <div v-if="canPick" class="pd-pick-batch">
      <el-button v-if="stat.pickmode === '2'" type="primary" plain size="small" :disabled="!pickActionable"
        @click="batchPick('2')">批量圈入</el-button>
      <el-button plain size="small" :disabled="!pickActionable" @click="batchPick('1')">批量取消/撤销</el-button>
      <el-button type="warning" plain size="small" :disabled="!pickActionable" @click="batchAvoid()">批量回避</el-button>
      <!--模板必须有来源被评人：未选定被评人时不渲染，避免无效入口（openTemplate 内仍留兜底提示）；
          冻结时置灰（后端硬闸同口径拦截）-->
      <el-button v-if="stat.pickmode === '2' && raterSheetFilter" type="success" plain size="small"
        :disabled="isFrozen" @click="openTemplate()">
        圈定模板应用
      </el-button>
      <span v-if="raterSelection.length" class="pd-pick-sel">
        已选本页 {{ raterSelection.length }} 条，
        <el-link type="primary" underline="never" @click="selectAllMatched">
          点此选中全部匹配的 {{ ratersResult.totalSize }} 条
        </el-link>
      </span>
      <span v-else-if="pickAllMatched" class="pd-pick-sel">
        已选全部匹配的 {{ ratersResult.totalSize }} 条（按当前筛选条件服务端整批处理），
        <el-link type="primary" underline="never" @click="clearPickMode">改为只选本页</el-link>
      </span>
    </div>

    <div class="prp-table-wrap">
    <el-table v-loading="ratersLoading" :data="ratersResult.data as RaterListRow[]" stripe
      class="pd-table" height="100%" @selection-change="onRaterSelection">
      <!--勾选+被评人双列钉左：横向滚动时被评人始终可见，同被评人聚组后定位不丢-->
      <el-table-column v-if="canPick" type="selection" width="46" fixed="left"
        :selectable="raterSelectable" />
      <el-table-column label="被评人" min-width="100" fixed="left" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="{ 'prp-sheet-done': sheetReady(row) }">{{ row.OBJNAME || row.SHEETID }}</span>
        </template>
      </el-table-column>
      <el-table-column label="评价人" min-width="100" fixed="left" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="{ 'prp-cand-picked': candPicked(row) }">{{ row.CANDNAME || row.CANDIDATEKEY }}</span>
        </template>
      </el-table-column>
      <!--合规列（两档×两模式恒显）：圈定档看已选 PICKCNT、直发档看可用 READYCNT；达标绿字，被评人级状态组内同值-->
      <el-table-column label="合规" width="128" align="center" fixed="left">
        <template #default="{ row }">
          <span class="prp-compliance" :class="{ 'is-ok': sheetReady(row) }">
            {{ stat.pickmode === '2' ? '已选' : '可用' }}
            {{ readyCount(row) }} · {{ thresholdLabel(row) }}
          </span>
        </template>
      </el-table-column>
      <!--名单态紧随合规：行级状态与被评人级状态挨着，同属左固定区，扫读时选没选+齐没齐一眼看完；
          文案/配色按模式分叉（lstateView），圈定档走字典、直发档非回避即入选-->
      <el-table-column label="名单态" width="110" align="center" fixed="left">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="lstateView(row).type">
            {{ lstateView(row).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="CANDIDATEKEY" label="登录名" min-width="100" show-overflow-tooltip />
      <el-table-column label="账号状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="HRSTATUS_DICT[row.HRSTATUS ?? '']?.type ?? 'info'">
            {{ row.HRSTATUSNAME || '—' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="ORGNAME" label="主岗机构" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ row.ORGNAME || '—' }}</template>
      </el-table-column>
      <el-table-column label="原因/操作人" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.REASON || '—' }}</span>
          <span v-if="row.AUDITKEY && row.AUDITKEY !== 'NONE'" class="pd-pick-auditor">（{{ row.AUDITKEY }}）</span>
        </template>
      </el-table-column>
      <el-table-column v-if="canPick" label="操作" width="130" align="center" fixed="right">
        <template #default="{ row }">
          <span v-if="isFrozen" class="pd-pick-readonly">名单冻结·只读</span>
          <span v-else-if="isSystemUndrawn(row)" class="pd-pick-readonly">系统未中签·只读</span>
          <div v-else class="prp-row-ops">
            <el-link v-if="row.LSTATE === '1' && stat.pickmode === '2'" type="primary" underline="never"
              @click="singlePick(row, '2')">圈入</el-link>
            <el-link v-if="row.LSTATE === '2' && stat.pickmode === '2'" type="primary" underline="never"
              @click="singlePick(row, '1')">取消圈定</el-link>
            <el-link v-if="row.LSTATE !== '3'" type="warning" underline="never" @click="singleAvoid(row)">回避</el-link>
            <el-link v-if="row.LSTATE === '3'" type="primary" underline="never"
              @click="singlePick(row, '1')">撤销回避</el-link>
          </div>
        </template>
      </el-table-column>
    </el-table>
    </div>
    <div class="pd-pager">
      <el-pagination layout="total, prev, pager, next" :total="ratersResult.totalSize"
        v-model:current-page="raterPage" :page-size="raterPageSize" @current-change="loadRaters()" />
    </div>

    <Perfcycle_rater_template_win ref="raterTemplateRef" @applied="onRaterChanged" />
  </div>
</template>

<script setup lang="ts">
//单个 360 组的圈定工作台（F2b）。组间状态完全独立：页签切走即组件销毁、切回重建重置。
import { computed, onMounted, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import Perfcycle_rater_template_win from './perfcycle_rater_template_win.vue';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { LSTATE_DICT, HRSTATUS_DICT, AUDIT_SOURCE_OPTIONS, reconcileText } from '../utils/perfcycle';
import type {
  RaterStatRow, SheetRow, RaterListRow, RaterMatch, RaterStatePayload, RaterAvoidPayload,
  RaterPickResult, ReconcileSummary,
} from '../utils/perfcycle';

const props = defineProps<{
  cycleId: string;
  stat: RaterStatRow;
  canPick: boolean;
  sheetOptions: SheetRow[];
}>();
const emit = defineEmits<{ (e: 'changed'): void }>();

const ratersResult: DataResult = reactive(QueryUtils.getDefaultResult());
const ratersLoading = ref(false);
const raterPage = ref(1);
const raterPageSize = 20;
//筛选器七维（底线三项+账号状态/机构/来源/不足）
const raterSheetFilter = ref('');
const raterLstateFilter = ref('');
const raterHrStatuses = ref<string[]>([]);
const raterOrgId = ref('');
const raterAuditSource = ref<'' | 'system' | 'manual'>('');
const raterUnderMin = ref(false);
const raterKeyword = ref('');
//页内勾选与全选匹配双模式（不用 reserve-selection，翻页清勾选与计数天然一致）
const raterSelection = ref<RaterListRow[]>([]);
const pickAllMatched = ref(false);
const pickSaving = ref(false);
const raterTemplateRef = ref<InstanceType<typeof Perfcycle_rater_template_win>>();

/** 机构树懒加载（单值筛选，复用 api/localorg/tree，虚拟根 NONE 禁选） */
const orgTreeProps = {
  label: 'NAME', children: 'children', value: 'ID',
  disabled: (d: { ID: string }) => d.ID === 'NONE',
};
function loadOrgNode(node: { data?: { ID?: string } }, resolve: (data: unknown) => void) {
  const rules: { key: string; value: string; compara: string }[] = [];
  if (node.data?.ID) {
    rules.push({ key: 'parentid', value: node.data.ID, compara: '=' });
  }
  farm2Request.search('api/localorg/tree', { rules })
    .then((result: DataResult) => resolve(result.data || []))
    .catch(() => resolve([]));
}

/** 当前圈定筛选快照（查询分页与全选匹配批量共用，保证所见即所处理） */
function raterMatch(overrides: Partial<RaterMatch> = {}): RaterMatch {
  return {
    cycleid: props.cycleId,
    groupid: props.stat.groupId,
    sheetid: raterSheetFilter.value || undefined,
    lstate: raterLstateFilter.value || undefined,
    keyword: raterKeyword.value || undefined,
    hrstatuses: raterHrStatuses.value.length ? [...raterHrStatuses.value] : undefined,
    orgid: raterOrgId.value || undefined,
    auditsource: raterAuditSource.value || undefined,
    underMin: raterUnderMin.value || undefined,
    page: raterPage.value,
    pagesize: raterPageSize,
    ...overrides,
  };
}

function loadRaters() {
  ratersLoading.value = true;
  pickAllMatched.value = false;
  farm2Request.search('api/perfsheet/raterlist', raterMatch() as unknown as DataQuery, ratersLoading)
    .then((remote: DataResult) => Object.assign(ratersResult, remote))
    .catch((msg: Error) => notice.byError(msg.message));
}

function reloadRaters() {
  raterPage.value = 1;
  loadRaters();
}

/**
 * 当前被评人评价人数：直接取当页行自带的 SQL 聚合列（同 sheet 每行同值，跨页也正确），
 * 圈定档取已圈 PICKCNT、直发档取可用 READYCNT；省掉一次额外计数请求。
 */
const sheetPickCount = computed(() => {
  const rows = ratersResult.data as RaterListRow[];
  if (!rows?.length) {
    return 0;
  }
  return props.stat.pickmode === '2'
    ? Number(rows[0].PICKCNT ?? 0)
    : Number(rows[0].READYCNT ?? 0);
});

function onRaterFilterChange() {
  reloadRaters();
}

function resetRaterFilters() {
  raterSheetFilter.value = '';
  raterLstateFilter.value = '';
  raterHrStatuses.value = [];
  raterOrgId.value = '';
  raterAuditSource.value = '';
  raterUnderMin.value = false;
  raterKeyword.value = '';
  raterSelection.value = [];
  pickAllMatched.value = false;
  raterPage.value = 1;
  loadRaters();
}

const raterSheetName = computed(() =>
  props.sheetOptions.find((s) => s.ID === raterSheetFilter.value)?.OBJNAME || '');
/** 选定被评人时的合规线文案（取当页首行，同 sheet 每行阈值同值） */
const hintThresholdLabel = computed(() => {
  const rows = ratersResult.data as RaterListRow[];
  return rows?.length ? thresholdLabel(rows[0]) : '—';
});
const pickUnderMin = computed(() => {
  if (!raterSheetFilter.value) {
    return false;
  }
  const rows = ratersResult.data as RaterListRow[];
  return !!rows?.length && sheetPickCount.value < readyThreshold(rows[0]);
});
/** 当前有效人数：圈定档看已圈 PICKCNT，直发档看可用 READYCNT（候选+中签，回避出局） */
function readyCount(row: RaterListRow): number {
  return props.stat.pickmode === '2'
    ? Number(row.PICKCNT ?? 0)
    : Number(row.READYCNT ?? 0);
}

/**
 * 合规阈值三级回退（2026-11-05 拍板）：
 * ①配了最少有效票 M → M；②M 空但有评价人数 N → N（不少于 N 即合规，超员不违规）；
 * ③M/N 皆空（全员档）→ 候选总数 TOTALCNT，满员才合规，回避任何一人即破线。
 */
function readyThreshold(row: RaterListRow): number {
  if (props.stat.minvotes != null) {
    return props.stat.minvotes;
  }
  if (props.stat.ratercount != null) {
    return props.stat.ratercount;
  }
  return Number(row.TOTALCNT ?? 0);
}

/** 合规线文案：有 M 显“最少”，其余显“需” */
function thresholdLabel(row: RaterListRow): string {
  if (props.stat.minvotes != null) {
    return `最少 ${props.stat.minvotes}`;
  }
  if (props.stat.ratercount != null) {
    return `需 ${props.stat.ratercount}`;
  }
  return `需 ${Number(row.TOTALCNT ?? 0)}`;
}

/** 被评人评价班子是否达标（绿色信号，两档通用、总览/选定模式都生效） */
function sheetReady(row: RaterListRow): boolean {
  return readyCount(row) >= readyThreshold(row);
}
/** 系统随机未中签行只读：回避态且操作人=NONE（直接发卷档抽签落痕） */
function isSystemUndrawn(row: RaterListRow): boolean {
  return row.LSTATE === '3' && (!row.AUDITKEY || row.AUDITKEY === 'NONE');
}

/** F2c-2 冻结闸（D-47）：引用本组的 6 型单元关窗定格后，整份名单只读 */
const isFrozen = computed(() => !!props.stat.frozen);
/** 冻结单元点名（多个关窗单元顿号连接，与后端报错文案同口径） */
const frozenUnitsText = computed(() => (props.stat.frozenUnitNames ?? []).join('、'));

type TagType = 'primary' | 'success' | 'warning' | 'info' | 'danger';

/**
 * 名单态展示按模式分叉：
 * 圈定档走全局字典（候选/中签·圈定/回避·未中签）；
 * 直发档非回避即入选——态1「待发卷」、态2「中签」均绿，态3 细分人工回避(黄)/系统未中签(灰)。
 */
function lstateView(row: RaterListRow): { label: string; type: TagType } {
  if (props.stat.pickmode === '1') {
    if (row.LSTATE === '1') {
      return { label: '待发卷', type: 'success' };
    }
    if (row.LSTATE === '2') {
      return { label: '中签', type: 'success' };
    }
    return isSystemUndrawn(row)
      ? { label: '未中签', type: 'info' }
      : { label: '回避', type: 'warning' };
  }
  const dict = LSTATE_DICT[row.LSTATE];
  return { label: dict?.label ?? row.LSTATE, type: dict?.type ?? 'info' };
}

/** 评价人绿名：圈定档仅已圈（态2）；直发档非回避（态1/2）即入选发卷 */
function candPicked(row: RaterListRow): boolean {
  return props.stat.pickmode === '1' ? row.LSTATE !== '3' : row.LSTATE === '2';
}
function raterSelectable(row: RaterListRow): boolean {
  return props.canPick && !isFrozen.value && !isSystemUndrawn(row);
}
function onRaterSelection(rows: RaterListRow[]) {
  raterSelection.value = rows;
  if (rows.length === 0) {
    pickAllMatched.value = false;
  }
}
/** 批量按钮可用：未冻结且页内有勾选或处于全选匹配模式 */
const pickActionable = computed(() =>
  props.canPick && !isFrozen.value && (pickAllMatched.value || raterSelection.value.length > 0));

function selectAllMatched() {
  pickAllMatched.value = true;
}
function clearPickMode() {
  pickAllMatched.value = false;
}

/** 名单操作后的统一刷新：本页签重拉 + 通知父级刷新统计标签与宿主列表 */
function onRaterChanged() {
  loadRaters();
  emit('changed');
}

/*---------------- 写操作（F2b 状态机） ----------------*/

/** 解包圈定/回避响应（F2b-2 起 data 为 RaterPickResult） */
function unpackPickResult(resp: unknown): RaterPickResult {
  return (resp as { data?: RaterPickResult }).data ?? { changed: 0, reconcile: {} as ReconcileSummary };
}

/** 双模式请求体：全选匹配走 match 条件，页内勾选走行 ID */
function pickPayload(target: '1' | '2'): RaterStatePayload {
  if (pickAllMatched.value) {
    return {
      cycleid: props.cycleId, ratergroupid: props.stat.groupId, target,
      mode: 'match', match: raterMatch({ page: undefined, pagesize: undefined }),
    };
  }
  return {
    cycleid: props.cycleId, ratergroupid: props.stat.groupId, target, mode: 'ids',
    ids: raterSelection.value.map((r) => r.ID),
  };
}

function singlePick(row: RaterListRow, target: '1' | '2') {
  pickSaving.value = true;
  const payload: RaterStatePayload = {
    cycleid: props.cycleId, ratergroupid: props.stat.groupId, target, mode: 'ids', ids: [row.ID],
  };
  farm2Request.submit('api/perfsheet/rater/pick', RequestTypeEnum.post, pickSaving, payload, 0)
    .then((resp: unknown) => {
      const result = unpackPickResult(resp);
      notice.bySuccess(result.changed
        ? `已${target === '2' ? '圈入' : '退回候选'} ${result.changed} 行（记入审计）${reconcileText(result.reconcile)}`
        : '没有需要变更的行');
      onRaterChanged();
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function batchPick(target: '1' | '2') {
  const label = target === '2' ? '圈入' : '取消圈定/撤销回避';
  const scope = pickAllMatched.value
    ? `全部匹配的 ${ratersResult.totalSize} 条`
    : `勾选的 ${raterSelection.value.length} 条`;
  ElMessageBox.confirm(`确认对${scope}执行「${label}」？`, '批量操作确认',
    { type: 'info', confirmButtonText: '确认' })
    .then(() => farm2Request.submit('api/perfsheet/rater/pick', RequestTypeEnum.post, pickSaving,
      pickPayload(target), 0))
    .then((resp: unknown) => {
      const result = unpackPickResult(resp);
      notice.bySuccess(`已${label} ${result.changed} 行（记入审计）${reconcileText(result.reconcile)}`);
      raterSelection.value = [];
      onRaterChanged();
    })
    .catch((msg) => { if (msg instanceof Error) notice.byError(msg.message); });
}

function submitAvoid(payload: RaterAvoidPayload, label: string) {
  farm2Request.submit('api/perfsheet/rater/avoid', RequestTypeEnum.post, pickSaving, payload, 0)
    .then((resp: unknown) => {
      const result = unpackPickResult(resp);
      notice.bySuccess(result.changed
        ? `已回避 ${result.changed} 行（${label}，记入审计）${reconcileText(result.reconcile)}`
        : '没有需要变更的行');
      raterSelection.value = [];
      onRaterChanged();
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function promptAvoidReason(label: string, payloadFactory: (reason: string) => RaterAvoidPayload) {
  ElMessageBox.prompt(`回避原因（必填，≤512 字；${label}共用同一原因）`, '批量回避', {
    inputType: 'textarea',
    inputValidator: (v: string) => {
      const t = (v ?? '').trim();
      if (!t) return '回避原因必填';
      return t.length <= 512 || '不能超过 512 字';
    },
  }).then(({ value }) => submitAvoid(payloadFactory(value.trim()), label))
    .catch(() => { /*取消*/ });
}

function singleAvoid(row: RaterListRow) {
  promptAvoidReason('该行', (reason) => ({
    cycleid: props.cycleId, ratergroupid: props.stat.groupId, reason, mode: 'ids', ids: [row.ID],
  }));
}

function batchAvoid() {
  const scope = pickAllMatched.value
    ? `全部匹配的 ${ratersResult.totalSize} 条`
    : `勾选的 ${raterSelection.value.length} 条`;
  promptAvoidReason(scope, (reason) => pickAllMatched.value
    ? {
      cycleid: props.cycleId, ratergroupid: props.stat.groupId, reason, mode: 'match',
      match: raterMatch({ page: undefined, pagesize: undefined }),
    }
    : {
      cycleid: props.cycleId, ratergroupid: props.stat.groupId, reason, mode: 'ids',
      ids: raterSelection.value.map((r) => r.ID),
    });
}

function openTemplate() {
  if (!raterSheetFilter.value) {
    notice.byInfo('请先在「被评人」筛选中选定模板来源被评人');
    return;
  }
  const source = props.sheetOptions.find((s) => s.ID === raterSheetFilter.value);
  raterTemplateRef.value?.openWin(props.cycleId, props.stat.groupId, raterSheetFilter.value,
    source?.OBJNAME || raterSheetFilter.value, sheetPickCount.value);
}

onMounted(loadRaters);
</script>

<style scoped>
/*内层 card 页签内容盒：纵向 flex 填满页签，仅表格表体内滚，工具条/分页恒定*/
.prp-pane {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.prp-table-wrap {
  flex: 1;
  min-height: 0;
  min-width: 0;
}
.pd-ops {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
  flex: 0 0 auto;
}

.pd-filter {
  width: 118px;
}

.pd-filter-sm {
  width: 96px;
}

.pd-filter-kw {
  width: 124px;
}

.pd-pick-filters {
  row-gap: 6px;
}

.pd-pick-hint {
  margin-bottom: 8px;
  padding: 6px 12px;
  font-size: 13px;
  color: var(--el-text-color-regular);
  background: var(--el-fill-color-light);
  border-radius: 6px;
}

.pd-pick-hint.is-warn {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}

/*F2c-2 冻结警示条：红色浅底，与未达标提示同色系但独立成条，文案=后端硬闸同口径*/
.pd-pick-frozen {
  margin-bottom: 8px;
  padding: 6px 12px;
  font-size: 13px;
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
  border-radius: 6px;
}

.pd-pick-warn {
  font-weight: 600;
}

.pd-pick-batch {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.pd-pick-sel {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.pd-pick-readonly {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.pd-pick-auditor {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

/*行内操作链接：flex 固定间距，杜绝“圈入回避”粘连*/
.prp-row-ops {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

/*合规列：单行计数，默认次级灰；达标切成功绿加粗*/
.prp-compliance {
  font-size: 12px;
  white-space: nowrap;
  color: var(--el-text-color-secondary);
}

.prp-compliance.is-ok {
  color: var(--el-color-success);
}

/*达标被评人：绿色常规字=评价班子已配齐（已圈数过合规线，不加粗）*/
.prp-sheet-done {
  color: var(--el-color-success);
}

/*已圈评价人绿字（LSTATE=2），与名单态绿标签同色，常规字重*/
.prp-cand-picked {
  color: var(--el-color-success);
}

.pd-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 8px;
}
</style>
