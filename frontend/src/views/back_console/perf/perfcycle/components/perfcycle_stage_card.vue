<template>
  <!--周期阶段状态卡（R2c）：七段步骤条+阶段相关信息到点展示；数据全部来自详情，不发新请求-->
  <div class="psc">
    <div v-if="isStopped" class="psc-stop-banner">
      <el-icon><CircleCloseFilled /></el-icon>
      <span>周期已停止，结果与公示入口关闭；过程数据仍可在各页签查看</span>
    </div>

    <div class="psc-head">
      <div class="psc-title">
        <span class="psc-name">{{ detail?.cycle.name ?? '—' }}</span>
        <el-tag v-if="detail?.cycle.islatest === '1'" type="success" effect="plain" size="small">最新周期</el-tag>
      </div>
      <div class="psc-head-right">
        <div class="psc-meta">
          <span>{{ detail?.cycle.projectName ?? '—' }}</span>
          <el-divider direction="vertical" />
          <span>{{ fmtDate8(detail?.cycle.begindate) }} 至 {{ fmtDate8(detail?.cycle.enddate) }}</span>
        </div>
        <!--考核对象统计：数字前置的紧凑胶囊，避免在卡内单独占行-->
        <div class="psc-stats">
          <span class="psc-stat psc-stat--primary">
            <b>{{ detail?.sheetStats.total ?? 0 }}</b><i>考核对象</i>
          </span>
          <!--确认期：确认进度胶囊（仅 CSTATE=2 且走目标确认的周期）-->
          <span v-if="cstate === '2' && detail?.cycle.needConfirm" class="psc-stat"
            :class="{ 'psc-stat--warning': (detail.confirmStats?.pendingCount ?? 0) > 0 }">
            <b>{{ detail.confirmStats?.doneCount ?? 0 }}/{{ detail.confirmStats?.dueTotal ?? 0 }}</b><i>已确认</i>
          </span>
          <span v-if="(detail?.sheetStats.exempt ?? 0) > 0" class="psc-stat psc-stat--warning">
            <b>{{ detail?.sheetStats.exempt }}</b><i>特殊处理</i>
          </span>
          <span v-if="cstate === '6' || cstate === '7'" class="psc-stat">
            <b>{{ detail?.sheetStats.publicityTotal ?? 0 }}</b><i>已公示</i>
          </span>
          <span v-for="sc in sheetStateStats" :key="sc.state" class="psc-stat">
            <b>{{ sc.count }}</b><i>{{ sstateName(sc.state) }}</i>
          </span>
        </div>
      </div>
    </div>

    <!--七段步骤条：已完成实心勾、当前脉冲高亮、未来灰色；停止态全灰并在中断位挂红叉-->
    <div class="psc-steps" :class="{ 'psc-steps--stopped': isStopped }">
      <template v-for="(stage, idx) in STAGES" :key="stage.state">
        <div class="psc-step" :class="stepClass(idx)">
          <div class="psc-dot-wrap">
            <span class="psc-dot">
              <el-icon v-if="isDone(idx)"><Check /></el-icon>
              <!--停止态红叉统一挂第一步，避免误导具体中断阶段-->
              <el-icon v-else-if="isStopped && idx === 0"><Close /></el-icon>
              <span v-else class="psc-dot-index">{{ idx + 1 }}</span>
            </span>
          </div>
          <span class="psc-step-name">{{ stage.name }}</span>
          <!--评价期：当前阶段时在名称下方展示交卷率（已交评价任务 ÷ 应评真人任务）-->
          <el-tooltip v-if="stage.state === '4' && cstate === '4' && evalRate !== null"
            effect="light" placement="bottom">
            <template #content>
              <div>交卷率 = 已交评价任务 ÷ 应评真人任务</div>
              <div>跳过（NONE 占位）不计入；关窗未交的关闭任务计入分母</div>
            </template>
            <span class="psc-step-rate" :class="`is-${evalRateTone}`">{{ evalRate }}%</span>
          </el-tooltip>
        </div>
        <div v-if="idx < STAGES.length - 1" class="psc-line" :class="{ 'psc-line--done': isDone(idx + 1) }" />
      </template>
    </div>

    <!--阶段相关信息：到点才出现（考核对象统计已上收至右上角）-->
    <div class="psc-body">
      <!--确认期：目标确认操作区（仅 CSTATE=2 且走目标确认的周期；从周期管理页签上收）-->
      <div v-if="cstate === '2' && detail?.cycle.needConfirm" class="psc-section psc-confirm">
        <span class="psc-section-title">
          目标确认（{{ detail.cycle.needMgrConfirm === false ? '仅本人确认' : '本人+上级双签' }}）
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div>应确认=正常考核表总数（特殊处理另计，不进分母）；已完成=两签齐；待确认=仍停在待目标确认态。</div>
              <div>点数字可下钻到人；超期只提醒不阻断确认。</div>
            </template>
            <el-icon class="psc-info-icon"><InfoFilled /></el-icon>
          </el-tooltip>
        </span>
        <span class="psc-deadline">
          <span class="psc-label">确认截止</span>
          <template v-if="!editingDeadline">
            <span v-if="detail.cycle.confirmdeadline" :class="{ 'psc-overdue': confirmOverdue }">
              {{ fmtDate8(detail.cycle.confirmdeadline) }}
            </span>
            <span v-else class="psc-none">不限期</span>
            <el-button v-if="canAdvance" link type="primary" @click="startEditDeadline">调整</el-button>
          </template>
          <template v-else>
            <el-date-picker v-model="deadlineDraft" type="date" size="small" value-format="YYYYMMDD"
              :disabled-date="disablePastDate" placeholder="选择截止日" style="width: 150px"
              popper-class="psc-calendar" />
            <el-button size="small" type="primary" plain :loading="savingDeadline"
              :disabled="!deadlineDraft" @click="saveDeadline">保存</el-button>
            <el-button size="small" plain @click="cancelEditDeadline">取消</el-button>
          </template>
        </span>
        <span v-for="c in confirmCapsules" :key="c.filter" class="psc-chip"
          :class="[`is-${c.tone}`, { 'is-clickable': c.count > 0 }]"
          @click="c.count > 0 && emit('drill', c.filter)">
          <b>{{ c.count }}</b><i>{{ c.label }}</i>
        </span>
        <span class="psc-exempt">
          特殊处理
          <span :class="{ 'psc-link': (detail.confirmStats?.exemptCount ?? 0) > 0 }"
            @click="(detail.confirmStats?.exemptCount ?? 0) > 0 && emit('drill', 'exempt')">
            {{ detail.confirmStats?.exemptCount ?? 0 }} 人
          </span>
        </span>
        <el-button v-if="canAdvance" size="small" type="warning" plain class="psc-advance"
          @click="forceAdvance">强制推进周期</el-button>
      </div>

      <!--考核期：操作引导（防用户不知道在哪发起评价）；点击直达「评价窗口」页签-->
      <div v-if="cstate === '3'" class="psc-section psc-guide">
        <el-icon class="psc-guide-icon"><InfoFilled /></el-icon>
        <span>
          当前为考核期，请在下方
          <el-link type="primary" underline="never" class="psc-guide-link" @click="emit('goto-tab', 'overview')">
            「评价窗口」
          </el-link>
          页签为各评价人单元建窗、开窗；开窗后系统按规则物化评价任务，员工与评价人即可开展评价
        </span>
      </div>

      <!--评价期：收口护栏+阶段推进动作（从考核结果 tab 上收，第一眼可操作；单行紧凑布局）-->
      <div v-if="cstate === '4' && canCloseEval" class="psc-section psc-guard">
        <div class="psc-guard-grid">
          <Perfcycle_stat_tag :text="`未关窗口 ${guard?.openWindowCount ?? '—'}`"
            :type="guard?.openWindowCount ? 'danger' : 'success'" tip="评价收口前全部评价窗口必须关闭" />
          <Perfcycle_stat_tag :text="`待评任务 ${guard?.pendingTaskCount ?? '—'}`"
            :type="guard?.pendingTaskCount ? 'danger' : 'success'" tip="仍存在待评价任务时不能收口" />
          <Perfcycle_stat_tag :text="`阻断缺采 ${guard?.blockedExtractCount ?? '—'}`"
            :type="guard?.blockedExtractCount ? 'danger' : 'success'" tip="阻断型数据提取缺采必须先处理" />
          <Perfcycle_stat_tag :text="`活跃台账 ${guard?.activeFailCount ?? '—'}`"
            :type="guard?.activeFailCount ? 'danger' : 'success'" tip="活跃失败台账不能悬挂漏评" />
          <Perfcycle_stat_tag :text="`未终结重算 ${guard?.unfinishedRecalcCount ?? '—'}`"
            :type="guard?.unfinishedRecalcCount ? 'danger' : 'success'" tip="评价期重算必须全部终结" />
          <Perfcycle_stat_tag :text="`外部引用阻断 ${guard?.blockedExternalCount ?? '—'}`"
            :type="guard?.blockedExternalCount ? 'danger' : 'success'" tip="阻断型历史引用缺失时不能生成基线" />
        </div>
        <!--未通过时阻断原因折到第二行；可自动补关的窗口项不阻断，改显绿色引导-->
        <el-alert v-if="guard && !guard.allowed && !guard.autoClosable" type="warning" :closable="false" show-icon
           :description="guard.blockers.join('；')" class="psc-guard-alert" />
        <!--方案 A：票交齐后窗口未关不再阻断，收口时自动补关；有待评票才需先处理-->
        <el-tooltip v-if="guard?.autoClosable" effect="light" placement="top">
          <template #content>
            <div>真人评价票已交齐；点「评价收口」时系统会在同一事务内自动补关剩余窗口、推进考核表，</div>
            <div>随后重新检查全部收口条件；已开窗走完整定格、未开窗直接置已关。</div>
          </template>
          <span class="psc-guard-hint">评价票已交齐，剩余 {{ guard.openWindowCount }} 个窗口将在收口时自动关闭</span>
        </el-tooltip>
        <div class="psc-guard-actions">
          <el-button size="small" plain :loading="guardLoading" @click="loadGuard">重新检查</el-button>
          <el-button size="small" type="primary"
            :disabled="!(guard?.allowed || guard?.autoClosable)" :loading="entering"
            @click="enterCalibration">
            评价收口
          </el-button>
        </div>
      </div>

      <!--校准期：校准状态+预演期限，完成校准/开始公示动作收口到本卡-->
      <div v-if="cstate === '5'" class="psc-section psc-section--inline">
        <span class="psc-section-title">校准与公示</span>
        <el-tag size="small" :type="calibrationDone ? 'success' : 'warning'" effect="plain">
          {{ calibrationDone ? '校准已完成，直接校准入口锁定' : '校准进行中，完成后才可开始公示' }}
        </el-tag>
        <el-tag v-if="detail?.cycle.resultRev != null" size="small" type="info" effect="plain">
          结果版本 v{{ detail.cycle.resultRev }}
        </el-tag>
        <el-tag v-if="calibrationDone && detail?.cycle.calibtime" size="small" type="success" effect="plain">
          完成于 {{ fmt14(detail.cycle.calibtime) }}
        </el-tag>
        <template v-if="calibrationDone">
          <el-tag size="small" type="info" effect="plain">
            公示截止（预演）{{ fmt14(detail?.cycle.projectedPublishEnd) }}
          </el-tag>
          <el-tag size="small" type="info" effect="plain">
            申诉受理截止（预演）{{ fmt14(detail?.cycle.projectedAppealEnd) }}
          </el-tag>
        </template>
        <div class="psc-guard-actions">
          <el-button size="small" plain @click="refreshCalibration">刷新</el-button>
          <!--方案 A：完成校准即同事务自动进入公示，不再单独提供开始公示按钮-->
          <el-button v-if="canCompleteCalibration && !calibrationDone" size="small" type="success" plain
            :loading="completing" @click="completeCalibration">完成校准并公示</el-button>
        </div>
      </div>

      <!--公示期/已发布：双期限-->
      <div v-if="cstate === '6' || cstate === '7'" class="psc-section psc-section--inline">
        <span class="psc-section-title">公示与申诉期限</span>
        <el-tag size="small" :type="publishPassed ? 'info' : 'warning'" effect="plain">
          公示截止 {{ fmt14(detail?.cycle.publishEnd) }}
          {{ publishPassed ? '（已到期，名单冻结不撤下）' : '' }}
        </el-tag>
        <el-tag size="small" :type="appealPassed ? 'info' : 'warning'" effect="plain">
          申诉受理截止 {{ fmt14(detail?.cycle.appealEnd) }}
          {{ appealPassed ? '（已到期）' : '' }}
        </el-tag>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { Check, Close, CircleCloseFilled, InfoFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import {
  fmtDate8, SSTATE_DICT, type ConfirmFilter, type CycleDetailView,
} from '../utils/perfcycle';
import { fmt14 } from '../utils/perfpublic';
import { calibrationApi, type CalibrationGuard } from '../utils/perfcalibration';
import Perfcycle_stat_tag from './perfcycle_stat_tag.vue';

const props = defineProps<{
  detail: CycleDetailView | null;
  /** 083 perfCycle.advance 点码：控制截止日调整与强制推进按钮 */
  canAdvance: boolean;
  /** 评价期交卷率（已交/应评，百分比整数；无应评任务为 null） */
  evalRate?: number | null;
  /** 122 perfCalibration.edit 点码：控制评价收口按钮 */
  canCloseEval?: boolean;
  /** 123 perfCalibration.complete 点码：控制完成校准按钮 */
  canCompleteCalibration?: boolean;
}>();
const emit = defineEmits<{
  (e: 'drill', filter: ConfirmFilter): void;
  (e: 'changed'): void;
  (e: 'calibration-refresh'): void;
  (e: 'goto-tab', tab: string): void;
}>();

const STAGES = [
  { state: '1', name: '未启动' },
  { state: '2', name: '确认期' },
  { state: '3', name: '考核期' },
  { state: '4', name: '评价期' },
  { state: '5', name: '校准期' },
  { state: '6', name: '公示期' },
  { state: '7', name: '已发布' },
] as const;

const cstate = computed(() => props.detail?.cycle.cstate ?? '');
/**6/7 阶段用 PERF_PUBLIC 真名单人数替换 SSTATE=6 阶段人数，避免“2 公示中”误读为 2 人已入选。 */
const sheetStateStats = computed(() => {
  const rows = props.detail?.sheetStats.bySstate ?? [];
  return ['6', '7'].includes(cstate.value) ? rows.filter((row) => row.state !== '6') : rows;
});
const isStopped = computed(() => cstate.value === '8');
const currentIndex = computed(() => STAGES.findIndex((s) => s.state === cstate.value));

/*--------------------------------- 评价收口（评价期，从考核结果 tab 上收） ---------------------------------*/

const guard = ref<CalibrationGuard | null>(null);
const guardLoading = ref(false);
const entering = ref(false);
let guardRequestSeq = 0;

function loadGuard() {
  if (!props.detail) { return; }
  const requestCycleId = props.detail.cycle.id;
  const requestSeq = ++guardRequestSeq;
  guardLoading.value = true;
  calibrationApi.guard(requestCycleId)
    .then((data) => {
      if (requestSeq === guardRequestSeq && props.detail?.cycle.id === requestCycleId) {
        guard.value = data;
      }
    })
    .catch((e: Error) => {
      if (requestSeq === guardRequestSeq && props.detail?.cycle.id === requestCycleId) {
        notice.byError(e.message);
      }
    })
    .finally(() => {
      if (requestSeq === guardRequestSeq) { guardLoading.value = false; }
    });
}
function enterCalibration() {
  if (!props.detail) { return; }
  ElMessageBox.confirm('确认评价收口？',
    '评价收口', { type: 'warning', confirmButtonText: '确认收口' }).then(() => {
      entering.value = true;
      calibrationApi.enter(props.detail!.cycle.id)
        .then(() => {
          notice.bySuccess('评价收口完成，已生成全场结果基线');
          emit('changed');
        })
        .catch((e: Error) => notice.byError(e.message))
        .finally(() => { entering.value = false; });
    }).catch(() => { /*取消*/ });
}
/** 详情窗在进入评价期/周期刷新时调它装载护栏 */
function activate() {
  if (cstate.value === '4' && props.canCloseEval) {
    loadGuard();
  }
}
defineExpose({ activate });

/*周期或阶段任一变化都作废旧护栏；同一 watch 合并处理，避免异步 detail 到位时重复发两路。*/
watch([() => props.detail?.cycle.id, cstate], () => {
  guardRequestSeq++;
  guard.value = null;
  guardLoading.value = false;
  if (props.detail && cstate.value === '4' && props.canCloseEval) {
    loadGuard();
  }
});
/*同周期内权限变化也补一次；撤权后旧响应不得再写回。*/
watch(() => props.canCloseEval, (allowed) => {
  if (allowed && cstate.value === '4' && !guard.value) {
    loadGuard();
  } else if (!allowed) {
    guardRequestSeq++;
    guard.value = null;
    guardLoading.value = false;
  }
});
/** 交卷率配色：100% 绿、0% 灰、进行中蓝 */
const evalRateTone = computed<'success' | 'info' | 'primary'>(() => {
  const r = props.evalRate ?? null;
  if (r === null || r === 0) { return 'info'; }
  return r >= 100 ? 'success' : 'primary';
});

function isDone(idx: number): boolean {
  if (isStopped.value) { return false; }
  //已发布是正常流程终点：节点自身也完成，同时仍由 current 保留当前阶段提示。
  if (cstate.value === '7') { return currentIndex.value >= 0 && idx <= currentIndex.value; }
  return currentIndex.value >= 0 && idx < currentIndex.value;
}
function stepClass(idx: number): Record<string, boolean> {
  return {
    'psc-step--done': isDone(idx),
    'psc-step--current': !isStopped.value && idx === currentIndex.value,
    'psc-step--pending': !isStopped.value && idx > currentIndex.value,
    'psc-step--stopped': isStopped.value,
  };
}
function sstateName(state: string): string {
  return SSTATE_DICT[state]?.label ?? state;
}

/*--------------------------------- 目标确认（确认期，从周期管理页签上收） ---------------------------------*/

const confirmCapsules = computed(() => {
  const stats = props.detail?.confirmStats;
  return [
    { filter: 'due' as ConfirmFilter, label: '应确认', count: stats?.dueTotal ?? 0, tone: 'primary' },
    { filter: 'done' as ConfirmFilter, label: '已完成', count: stats?.doneCount ?? 0, tone: 'success' },
    { filter: 'pending' as ConfirmFilter, label: '待确认', count: stats?.pendingCount ?? 0, tone: 'warning' },
  ];
});
const confirmOverdue = computed(() => {
  const d8 = props.detail?.cycle.confirmdeadline;
  if (cstate.value !== '2' || !d8 || d8.length !== 8) { return false; }
  const today = new Date();
  const d = new Date(Number(d8.slice(0, 4)), Number(d8.slice(4, 6)) - 1, Number(d8.slice(6, 8)));
  return d < new Date(today.getFullYear(), today.getMonth(), today.getDate());
});

/** 截止日内联编辑 */
const editingDeadline = ref(false);
const deadlineDraft = ref('');
const savingDeadline = ref(false);

function startEditDeadline() {
  deadlineDraft.value = props.detail?.cycle.confirmdeadline ?? '';
  editingDeadline.value = true;
}
function cancelEditDeadline() {
  editingDeadline.value = false;
  deadlineDraft.value = '';
}
/** 禁选今天之前（与后端 changeDeadline 护栏同口径） */
function disablePastDate(cell: Date): boolean {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return cell.getTime() < today.getTime();
}
function saveDeadline() {
  if (!deadlineDraft.value || !props.detail) { return; }
  farm2Request.submit('api/perfcycle/confirm-deadline', RequestTypeEnum.post, savingDeadline, {
    cycleId: props.detail.cycle.id,
    deadline: deadlineDraft.value,
  }).then(() => {
    notice.bySuccess('确认截止日已调整（记入审计）');
    editingDeadline.value = false;
    emit('changed');
  }).catch((e: Error) => notice.byError(e.message));
}

/** 强制推进：先代齐待确认签位再推进周期（方案 A，逐人记审计） */
function forceAdvance() {
  if (!props.detail) { return; }
  const pending = props.detail.confirmStats?.pendingCount ?? 0;
  const detail = pending > 0
    ? `当前仍有 ${pending} 人未确认，确认后系统将代其完成确认并强制推进周期。确认强制推进？`
    : '确认强制推进周期？';
  ElMessageBox.confirm(
    detail,
    '强制推进周期', { type: 'warning', confirmButtonText: '确认强制推进' })
    .then(() => {
      farm2Request.submit('api/perfcycle/confirm-advance', RequestTypeEnum.post, undefined, {
        cycleId: props.detail!.cycle.id,
      }).then(() => {
        notice.bySuccess(pending > 0
          ? `已代 ${pending} 人完成强制确认，周期推进到进行中（记入审计）`
          : '周期已强制推进到进行中（记入审计）');
        emit('changed');
      }).catch((e: Error) => notice.byError(e.message));
    }).catch(() => { /*取消*/ });
}

const calibrationDone = computed(() => !!props.detail?.cycle.calibtime);

/*--------------------------------- 完成校准（校准期，从考核结果 tab 上收） ---------------------------------*/

const completing = ref(false);

function completeCalibration() {
  if (!props.detail) { return; }
  ElMessageBox.confirm(
    '确认完成校准并进入公示期？',
    '完成校准并公示', { type: 'warning', confirmButtonText: '确认完成' }).then(() => {
      completing.value = true;
      calibrationApi.complete(props.detail!.cycle.id)
        .then(() => {
          notice.bySuccess('已完成校准并自动进入公示期');
          emit('changed');
        })
        .catch((e: Error) => notice.byError(e.message))
        .finally(() => { completing.value = false; });
    }).catch(() => { /*取消*/ });
}
/** 刷新：宿主同时重载详情与考核结果表（阶段卡本身随 detail 响应式更新） */
function refreshCalibration() {
  emit('calibration-refresh');
}

function now14(): string {
  const d = new Date();
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
}
const publishPassed = computed(() => {
  const end = props.detail?.cycle.publishEnd;
  return !!end && now14() > end;
});
const appealPassed = computed(() => {
  const end = props.detail?.cycle.appealEnd;
  return !!end && now14() > end;
});
</script>

<style scoped>
.psc {
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  padding: 16px 20px 14px;
  margin-bottom: 14px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.psc-stop-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
  border: 1px solid var(--el-color-danger-light-7);
  border-radius: 8px;
  padding: 8px 12px;
  margin-bottom: 14px;
  font-size: 13px;
  font-weight: 600;
}
.psc-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 16px;
  margin-bottom: 18px;
}
.psc-title { display: inline-flex; align-items: center; gap: 10px; padding-top: 4px; }
.psc-name { font-size: 16px; font-weight: 700; color: var(--el-text-color-primary); }
.psc-head-right { display: flex; flex-direction: column; align-items: flex-end; gap: 8px; }
.psc-meta { font-size: 13px; color: var(--el-text-color-secondary); }
.psc-stats { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 8px; }
.psc-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 4px 12px;
  border-radius: 999px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
}
.psc-stat b { font-size: 15px; font-weight: 700; font-style: normal; color: var(--el-color-primary); }
.psc-stat i { font-style: normal; font-size: 12px; color: var(--el-text-color-secondary); }
.psc-stat--primary {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-7);
}
.psc-stat--warning {
  background: var(--el-color-warning-light-9);
  border-color: var(--el-color-warning-light-7);
}
.psc-stat--warning b { color: var(--el-color-warning); }
@media (max-width: 760px) {
  .psc-head-right { align-items: flex-start; }
  .psc-stats { justify-content: flex-start; }
}

.psc-steps {
  display: flex;
  align-items: flex-start;
  margin: 4px 4px 16px;
}
.psc-step { display: flex; flex-direction: column; align-items: center; gap: 8px; min-width: 74px; }
.psc-dot-wrap { display: flex; align-items: center; justify-content: center; height: 32px; }
.psc-dot {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  border: 2px solid var(--el-border-color);
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  transition: all 0.25s ease;
}
.psc-line {
  flex: 1;
  height: 2px;
  margin-top: 15px;
  background: var(--el-border-color);
  transition: background 0.25s ease;
}
.psc-line--done { background: var(--el-color-primary); }
.psc-step--done .psc-dot {
  background: var(--el-color-primary);
  border-color: var(--el-color-primary);
  color: #fff;
}
.psc-step--current .psc-dot {
  transform: scale(1.12);
  animation: psc-pulse 1.8s ease-in-out infinite;
}
.psc-step--current:not(.psc-step--done) .psc-dot {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary);
  color: var(--el-color-primary);
}
/*已发布同时具有 done/current：保留完成态实心勾和呼吸，不再放大圆圈。*/
.psc-step--current.psc-step--done .psc-dot { transform: none; }
.psc-step--current .psc-step-name {
  color: var(--el-color-primary);
  font-weight: 700;
}
.psc-step--pending .psc-step-name { color: var(--el-text-color-placeholder); }
.psc-step--stopped .psc-dot {
  border-color: var(--el-border-color);
  color: var(--el-text-color-placeholder);
}
.psc-step-name { font-size: 13px; color: var(--el-text-color-regular); white-space: nowrap; }
/*评价期交卷率：名称下方紧凑百分比，随完成度变色；tooltip 悬停看口径*/
.psc-step-rate {
  font-size: 12px;
  font-weight: 700;
  line-height: 1.2;
  padding: 1px 8px;
  border-radius: 999px;
  white-space: nowrap;
}
.psc-step-rate.is-primary { color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.psc-step-rate.is-success { color: var(--el-color-success); background: var(--el-color-success-light-9); }
.psc-step-rate.is-info { color: var(--el-text-color-secondary); background: var(--el-fill-color); }
.psc-steps--stopped .psc-step--stopped:first-child .psc-dot {
  border-color: var(--el-color-danger);
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}
@keyframes psc-pulse {
  0%, 100% { box-shadow: 0 0 0 0 rgba(64, 158, 255, 0.35); }
  50% { box-shadow: 0 0 0 7px rgba(64, 158, 255, 0); }
}

.psc-body { display: flex; flex-direction: column; gap: 10px; }
.psc-section {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  background: var(--el-fill-color-lighter);
  border-radius: 8px;
  padding: 10px 12px;
}
.psc-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
  margin-right: 4px;
}
.psc-confirm { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; flex: 1; }
.psc-info-icon { color: var(--el-text-color-secondary); cursor: help; margin-left: 2px; }
.psc-deadline { display: inline-flex; align-items: center; gap: 6px; font-size: 13px; }
.psc-label { color: var(--el-text-color-secondary); }
.psc-overdue { color: var(--el-color-warning); font-weight: 600; }
.psc-none { color: var(--el-text-color-secondary); }
/*确认数字薄片（与右上角统计胶囊区分：带边框、可点击下钻）*/
.psc-chip {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 4px 12px;
  border-radius: 8px;
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-bg-color);
}
.psc-chip.is-clickable { cursor: pointer; }
.psc-chip.is-clickable:hover { box-shadow: 0 1px 6px rgba(0, 0, 0, 0.08); }
.psc-chip b { font-size: 17px; font-weight: 700; line-height: 1.2; }
.psc-chip i { font-style: normal; font-size: 13px; color: var(--el-text-color-regular); }
.psc-chip.is-primary b { color: var(--el-color-primary); }
.psc-chip.is-success b { color: var(--el-color-success); }
.psc-chip.is-warning b { color: var(--el-color-warning); }
.psc-exempt { font-size: 13px; color: var(--el-text-color-secondary); }
.psc-link { color: var(--el-color-primary); cursor: pointer; font-weight: 600; }
.psc-advance { margin-left: auto; }
/*评价收口护栏：单行流式布局，窄屏自动换行；阻断原因与按钮另起行*/
.psc-guard { gap: 10px; }
.psc-guard-grid { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; min-width: 0; flex: 1; }
.psc-guard-alert { padding: 4px 10px; flex-basis: 100%; }
/*紧凑护栏：统一 alert 图标与正文尺寸，避免默认 16px 图标在单行里显大*/
.psc-guard-alert :deep(.el-alert__icon) {
  font-size: 14px;
  width: 14px;
  margin-right: 6px;
}
.psc-guard-alert :deep(.el-alert__content) {
  font-size: 13px;
  line-height: 1.5;
}
.psc-guard-alert :deep(.el-alert__description) {
  margin: 0;
  color: var(--el-text-color-regular);
}
.psc-guard-hint {
  flex-basis: 100%;
  font-size: 12px;
  color: var(--el-color-success);
}
.psc-guard-actions { display: flex; flex: 0 0 auto; gap: 8px; margin-left: auto; }
/*考核期操作引导：浅蓝信息底，页签名做成可点击链接*/
.psc-guide {
  gap: 8px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
}
.psc-guide-icon { color: var(--el-color-primary); flex: 0 0 auto; }
.psc-guide-link { font-size: inherit; font-weight: 600; padding: 0 2px; }
</style>
