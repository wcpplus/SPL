<template>
  <!--我的绩效·本人考核结果（126 点码；CSTATE=6/7+OBJKEY 本人双闸由后端硬保证）。
      纯只读结果窗（无表单/无保存动作）：显式允许点遮罩关闭（外壳默认 false）-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="min(880px, calc(100vw - 16px))"
    :show-save="false" :close-on-click-modal="true">
    <template #footer>
      <el-button @click="visible = false">关 闭</el-button>
    </template>
    <div v-loading="loading">
      <template v-if="view">
        <Farm_dialog_section title="结果概览">
          <el-alert v-if="view.appealAdjusted" type="success" :closable="false" show-icon class="mr-alert"
            :title="`因申诉处理于 ${fmt14(view.appealAdjustedTime)} 重算，以下为重算后的最新结果`" />
          <el-alert v-if="!view.inPublicList" type="info" :closable="false" show-icon class="mr-alert"
            title="你不在本次对外公示名单中，但不影响查看本人完整结果与后续申诉。" />

          <!--KPI 卡行：视觉语言对齐门户绩效驾驶舱（主卡品牌蓝渐变，余卡白底软图标）-->
          <div class="mr-kpi-row">
            <div class="mr-kpi mr-kpi-lead">
              <span class="mr-kpi-ico"><el-icon><Trophy /></el-icon></span>
              <div class="mr-kpi-body">
                <span class="mr-kpi-name">综合总分</span>
                <span class="mr-kpi-num tnum">{{ scoreText(view.totalscore) }}</span>
              </div>
            </div>
            <div class="mr-kpi">
              <span class="mr-kpi-ico ico-soft"><el-icon><Medal /></el-icon></span>
              <div class="mr-kpi-body">
                <span class="mr-kpi-name">最终等次</span>
                <span class="mr-kpi-val">
                  <el-tag v-if="view.gradeName" size="small" effect="dark" disable-transitions>
                    {{ view.gradeName }}
                  </el-tag>
                  <span v-else class="mr-kpi-num tnum">—</span>
                </span>
              </div>
            </div>
            <div class="mr-kpi">
              <span class="mr-kpi-ico ico-soft"><el-icon><Rank /></el-icon></span>
              <div class="mr-kpi-body">
                <span class="mr-kpi-name">排名</span>
                <span class="mr-kpi-num tnum">
                  <template v-if="view.rankNo != null">{{ view.rankNo }}<small>/{{ view.rosterSize ?? '—' }}</small></template>
                  <template v-else>—</template>
                </span>
              </div>
            </div>
            <div class="mr-kpi">
              <span class="mr-kpi-ico ico-soft"><el-icon><User /></el-icon></span>
              <div class="mr-kpi-body">
                <span class="mr-kpi-name">人员状态</span>
                <span class="mr-kpi-val tnum">{{ statusText }}</span>
              </div>
            </div>
          </div>
          <!--考核方案信息盒：上半区竖排信息项三列对齐，下半区时限条收口；
              员工看得懂的方案要点，全部从本场 scheme 现算，零额外接口-->
          <div v-if="schemeStats" class="mr-scheme">
            <div class="mr-scheme-grid">
              <div v-if="otherMode" class="mr-scheme-item">
                <span class="mr-scheme-label">考核对象</span>
                <b class="mr-scheme-value">{{ view.objname || '—' }}</b>
              </div>
              <div class="mr-scheme-item">
                <span class="mr-scheme-label">考核期间</span>
                <b class="mr-scheme-value" :title="periodText">{{ periodText }}</b>
              </div>
              <div class="mr-scheme-item">
                <span class="mr-scheme-label">所属机构</span>
                <b class="mr-scheme-value" :title="view.orgname || ''">{{ view.orgname || '—' }}</b>
              </div>
              <div class="mr-scheme-item">
                <span class="mr-scheme-label">方案构成</span>
                <b class="mr-scheme-value"
                  :title="`${schemeStats.evalGroupCount} 个评价组 · ${schemeStats.unitCount} 个评分单元 · ${schemeStats.indicatorCount} 项指标`">
                  {{ schemeStats.evalGroupCount }} 个评价组 · {{ schemeStats.unitCount }} 个评分单元 · {{ schemeStats.indicatorCount }} 项指标
                </b>
              </div>
              <div class="mr-scheme-item">
                <span class="mr-scheme-label">评价方式</span>
                <b class="mr-scheme-value" :title="schemeStats.evalTypes.join('、')">
                  {{ schemeStats.evalTypes.join('、') || '—' }}
                </b>
              </div>
              <div class="mr-scheme-item">
                <span class="mr-scheme-label">评价身份</span>
                <b class="mr-scheme-value" :title="schemeStats.anonText">{{ schemeStats.anonText }}</b>
              </div>
              <div v-if="view.noGrade" class="mr-scheme-item">
                <span class="mr-scheme-label">档位模式</span>
                <b class="mr-scheme-value"><el-tag size="small" type="info" effect="plain">不定档项目</el-tag></b>
              </div>
            </div>
            <!--公示/申诉时限收口进盒内底栏，与方案信息分区不混排-->
            <div class="mr-scheme-deadline">
              <span class="mr-dl-item">
                <el-icon><Clock /></el-icon>公示截止：<b>{{ fmt14(view.publishEnd) }}</b>
              </span>
              <span class="mr-dl-item">
                <el-icon><Clock /></el-icon>申诉受理截止：<b>{{ fmt14(view.appealEnd) }}</b>
              </span>
            </div>
          </div>

          <el-alert v-if="view.result?.output && !view.result.output.computable" type="warning"
            :closable="false" show-icon class="mr-alert"
            :title="pendingText(view.result.output.pendingReason) || '当前结果尚不可计算'" />
        </Farm_dialog_section>

        <!--历次考核结果双轴折线图：本人模式走 149 本人序列，他人模式走同方案按人序列（147），组件同一只换数据源-->
        <Farm_dialog_section title="历次考核结果">
          <Perf_mine_history_chart :view="historyView" :current-cycle-id="currentCycleId"
            :loading="historyLoading" :failed="historyFailed" />
        </Farm_dialog_section>

        <!--P6-8 点评面谈卡片：点评人已提交才渲染，无记录/未完成整个卡片不出现；本人 126、他人 147 权限后端硬闸-->
        <Farm_dialog_section v-if="interviewCard" title="点评面谈">
          <div class="mr-interview-head">
            <span class="mr-iv-item">点评人：<b>{{ interviewCard.interviewerName || '—' }}</b></span>
            <span class="mr-iv-item">点评面谈日期：<b>{{ fmtDate8(interviewCard.intvDate ?? undefined) }}</b></span>
          </div>
          <div class="farm-content farm-view-content mr-interview-content"
            v-html="interviewCard.raterContent || ''"></div>
        </Farm_dialog_section>

        <Farm_dialog_section title="算分依据">
          <Perf_score_drill_tree v-if="view.result?.output" :output="view.result.output" :structure="treeStructure" />
          <div v-else class="mr-empty">当前尚无落库结果可展示</div>
          <div v-if="timeline.length" class="mr-timeline">
            <div class="mr-subhead">定档时间线</div>
            <Perf_grade_timeline :steps="timeline" />
          </div>
        </Farm_dialog_section>
      </template>
    </div>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Clock, Medal, Rank, Trophy, User } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_score_drill_tree from '../../components/perf_score_drill_tree.vue';
import Perf_mine_history_chart from '../../components/perf_mine_history_chart.vue';
import Perf_grade_timeline from '../../perfproject/designer/perf_grade_timeline.vue';
import { pendingText, structureFromCalibration, type ScoreTreeStructure }
  from '../../components/perfScoreTree';
import notice from '@/components/msg/FarmNotice';
import { fmt14 } from '../../perfcycle/utils/perfpublic';
import { EVALTYPE_DICT, fmtDate8 } from '../../perfcycle/utils/perfcycle';
import { perfcycleAnalysisApi } from '../../perfcycle/utils/perfcycleAnalysis';
import {
  resultApi,
  type MineResultView,
  type MineHistoryView,
} from '../../perfcycle/utils/perfresult';
import { interviewApi, type InterviewResultCard } from '../../perfinterview/utils/perfinterview';

const EMPTY_HISTORY: MineHistoryView = { points: [], gradeScale: [] };

const visible = ref(false);
//P6-4 门户挂载：自管弹窗关闭即通知宿主复位 singleton 状态，防"关后打不开"（后台页不监听则为空操作）
const emit = defineEmits<{ (e: 'closed'): void }>();
watch(visible, (v) => { if (!v) emit('closed'); });
const loading = ref(false);
const view = ref<MineResultView | null>(null);
const cycleLabel = ref('');
/**
 * 他人模式（分析钻取人员明细→姓名链接）：按 sheetId 走 147 端点，
 * 隐藏本人专属的历次走势区（看某人历史走势请走用户详情「绩效考核」tab）
 */
const otherMode = ref(false);
/** 当前开窗周期 ID：折线图对应点高亮（history 数据可能先于本场结果返回，单独持有） */
const currentCycleId = ref<string | null>(null);

/*---------------- 历次结果视图（独立加载/静默失败，点码 149） ----------------*/

const historyView = ref<MineHistoryView>(EMPTY_HISTORY);
const historyLoading = ref(false);
const historyFailed = ref(false);

/*---------------- 点评面谈卡片（P6-8：仅已完成点评返回，无则 null 不渲染） ----------------*/

const interviewCard = ref<InterviewResultCard | null>(null);
let interviewRequestSeq = 0;

function loadInterviewCard(sheetId: string | null | undefined) {
  const requestSeq = ++interviewRequestSeq;
  interviewCard.value = null;
  if (!sheetId) return;
  //故障隔离：卡片加载失败静默为空，不拖垮结果窗主数据
  interviewApi.resultCard(sheetId)
    .then((card) => {
      if (requestSeq === interviewRequestSeq && visible.value) { interviewCard.value = card; }
    })
    .catch(() => {
      if (requestSeq === interviewRequestSeq) { interviewCard.value = null; }
    });
}

function loadHistory() {
  historyLoading.value = true;
  historyFailed.value = false;
  resultApi
    .history()
    .then((data) => { historyView.value = data ?? EMPTY_HISTORY; })
    .catch(() => {
      //故障隔离：走势区显独立空态，本场结果与算分依据不受影响
      historyView.value = EMPTY_HISTORY;
      historyFailed.value = true;
    })
    .finally(() => { historyLoading.value = false; });
}

/** 当前周期在历史序列中的点：取考核期间等方案侧信息 */
const currentPoint = computed(() =>
  historyView.value.points.find((p) => p.cycleId === currentCycleId.value) ?? null);
const periodText = computed(() => {
  //本人模式优先历史点；他人模式无历史加载，回落视图自带的周期起止日
  const beginRaw = currentPoint.value?.beginDate ?? view.value?.beginDate;
  const endRaw = currentPoint.value?.endDate ?? view.value?.endDate;
  const begin = fmtDate8(beginRaw ?? undefined) || '—';
  const end = fmtDate8(endRaw ?? undefined) || '—';
  return `${begin} ~ ${end}`;
});

/** 考核方案可读信息（全部从本场 scheme 现算，零额外接口） */
const schemeStats = computed(() => {
  const scheme = view.value?.scheme;
  if (!scheme) return null;
  //评价组口径=实际挂了评分单元的组：简单方案单元直挂根组时，根组即评价组，避免显 0
  const evalGroupCount = scheme.groups.filter((g) =>
    scheme.units.some((u) => u.groupId === g.id)).length;
  const indicatorCount = new Set(scheme.gitems.map((g) => g.indkey)).size;
  const evalTypes = [...new Set(
    scheme.units.map((u) => u.evaltype).filter((k): k is string => !!k),
  )].map((k) => EVALTYPE_DICT[k] ?? k);
  const anonCount = scheme.units.filter((u) => u.anonymous === '1').length;
  const anonText = scheme.units.length === 0 ? '—'
    : anonCount === 0 ? '实名评价'
      : anonCount === scheme.units.length ? '匿名评价' : '含匿名评价';
  return { evalGroupCount, unitCount: scheme.units.length, indicatorCount, evalTypes, anonText };
});

const winTitle = computed(() =>
  `${otherMode.value ? '考核结果' : '我的考核结果'}${cycleLabel.value ? ` · ${cycleLabel.value}` : ''}`);
const treeStructure = computed<ScoreTreeStructure>(() =>
  view.value ? structureFromCalibration(view.value.scheme)
    : { groups: [], units: [], gitems: [] });
const timeline = computed(() => view.value?.result?.output?.grade?.timeline ?? []);
const statusText = computed(() => {
  if (!view.value) { return '—'; }
  if (view.value.exempttype && view.value.exempttype !== '0') { return '特殊处理'; }
  if (view.value.resigned) { return '离职冻结'; }
  return '正常参评';
});

function scoreText(value?: number | null): string {
  //概览卡面向员工展示 trim 到两位；底层数据与算分树仍保四位精度，图表悬停也维持四位
  return value == null ? '—' : Number(value).toFixed(2);
}

let resultRequestSeq = 0;

function openWin(cycleId: string, cycleName?: string | null) {
  const requestSeq = ++resultRequestSeq;
  visible.value = true;
  view.value = null;
  otherMode.value = false;
  currentCycleId.value = cycleId;
  cycleLabel.value = cycleName ?? '';
  loading.value = true;
  loadHistory();
  resultApi.mine(cycleId)
    .then((data) => {
      if (requestSeq === resultRequestSeq && visible.value) {
        view.value = data;
        loadInterviewCard(data.sheetId);
      }
    })
    .catch((error: Error) => {
      if (requestSeq === resultRequestSeq && visible.value) { notice.byError(error.message); }
    })
    .finally(() => {
      if (requestSeq === resultRequestSeq) { loading.value = false; }
    });
}

/**
 * 他人模式开窗（分析钻取人员明细姓名链接）：按考核表 ID 取完整结果，
 * 并加载该人员同方案历次走势（147 端点）；周期名用于标题，人员姓名随视图返回展示在 KPI 区。
 */
function openSheetWin(sheetId: string, cycleName?: string | null) {
  const requestSeq = ++resultRequestSeq;
  visible.value = true;
  view.value = null;
  otherMode.value = true;
  currentCycleId.value = null;
  cycleLabel.value = cycleName ?? '';
  historyView.value = EMPTY_HISTORY;
  loading.value = true;
  loadSheetHistory(sheetId, requestSeq);
  //他人模式：入参即考核表 ID，卡片与主结果并行加载（147 权限由后端硬闸）
  loadInterviewCard(sheetId);
  perfcycleAnalysisApi.sheetResult(sheetId)
    .then((data) => {
      if (requestSeq === resultRequestSeq && visible.value) {
        view.value = data;
        //当前周期高亮：他人序列里用本场 cycleId 定位
        currentCycleId.value = data.cycleId;
        //调用方未显式传周期名时，用视图自带周期名补标题
        if (!cycleLabel.value) { cycleLabel.value = data.cycleName ?? ''; }
      }
    })
    .catch((error: Error) => {
      if (requestSeq === resultRequestSeq && visible.value) { notice.byError(error.message); }
    })
    .finally(() => {
      if (requestSeq === resultRequestSeq) { loading.value = false; }
    });
}

/**
 * 点评人模式开窗（P7-2 面谈窗「查看完整结果」）：按面谈记录 ID 走记录级授权口，
 * 一个请求拿剥票行的本场结果+同方案历史（点评人不持 147，不能走 sheetResult/sheetHistory）；
 * 不加载点评卡片（126/147 点码点评人不持有，且当前记录就是其本人在办的面谈）。
 * UI 复用他人模式（标题「考核结果」+ 显考核对象项）。
 */
function openRaterWin(interviewId: string, cycleName?: string | null) {
  const requestSeq = ++resultRequestSeq;
  visible.value = true;
  view.value = null;
  otherMode.value = true;
  currentCycleId.value = null;
  cycleLabel.value = cycleName ?? '';
  historyView.value = EMPTY_HISTORY;
  interviewCard.value = null;
  loading.value = true;
  interviewApi.interviewResult(interviewId)
    .then((bundle) => {
      if (requestSeq === resultRequestSeq && visible.value) {
        view.value = bundle.result;
        historyView.value = bundle.history ?? EMPTY_HISTORY;
        currentCycleId.value = bundle.result.cycleId;
        if (!cycleLabel.value) { cycleLabel.value = bundle.result.cycleName ?? ''; }
      }
    })
    .catch((error: Error) => {
      if (requestSeq === resultRequestSeq && visible.value) { notice.byError(error.message); }
    })
    .finally(() => {
      if (requestSeq === resultRequestSeq) { loading.value = false; }
    });
}

/** 他人模式历史走势：独立加载、故障隔离，失败不拖垮本场结果 */
function loadSheetHistory(sheetId: string, requestSeq: number) {
  historyLoading.value = true;
  historyFailed.value = false;
  perfcycleAnalysisApi.sheetHistory(sheetId)
    .then((data) => {
      if (requestSeq === resultRequestSeq) { historyView.value = data ?? EMPTY_HISTORY; }
    })
    .catch(() => {
      if (requestSeq === resultRequestSeq) {
        historyView.value = EMPTY_HISTORY;
        historyFailed.value = true;
      }
    })
    .finally(() => {
      if (requestSeq === resultRequestSeq) { historyLoading.value = false; }
    });
}
watch(visible, (open) => {
  if (!open) {
    //关闭即令在途响应失效，防止随后打开另一周期时旧结果写入新窗口
    resultRequestSeq++;
    interviewRequestSeq++;
    interviewCard.value = null;
    loading.value = false;
  }
});
/** P6-4 门户 keep-alive 停用时主动关窗，防 teleport 弹窗游离 */
function closeWin() {
  visible.value = false;
}
defineExpose({ openWin, openSheetWin, openRaterWin, closeWin });
</script>

<style scoped>
.mr-alert { margin-bottom: 10px; }
.mr-empty { color: var(--el-text-color-secondary); padding: 16px 0; text-align: center; }
.mr-interview-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 32px;
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.mr-iv-item b { color: var(--el-text-color-regular); font-weight: 600; }
.mr-interview-content {
  min-height: 48px;
  max-height: 260px;
  overflow: auto;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f7f8fc;
  overflow-wrap: anywhere;
}
.mr-timeline { margin-top: 14px; }
.mr-subhead { font-size: 12px; font-weight: 600; color: var(--el-text-color-secondary); margin-bottom: 6px; }

/* KPI 卡行（对齐门户驾驶舱 perf_kpi_row 视觉语言，弹窗内自包含样式） */
.mr-kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.mr-kpi {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  /*白卡在白底外层上靠浅蓝描边+柔和下投影浮起，参数与驾驶舱 mkpi 同尺*/
  border: 1px solid rgba(214, 226, 242, 0.75);
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 4px 18px -12px rgba(31, 58, 104, 0.25);
}
.mr-kpi-lead {
  color: #fff;
  border-color: transparent;
  background: linear-gradient(135deg, #4D70CE 0%, #2B4A9C 100%);
  box-shadow: 0 12px 26px -12px rgba(52, 89, 188, 0.55);
}
.mr-kpi-ico {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.18);
  color: #fff;
  font-size: 19px;
}
.mr-kpi-ico.ico-soft {
  background: var(--perf-bg, #eef2fc);
  color: #4D70CE;
}
.mr-kpi-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.mr-kpi-name {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.mr-kpi-lead .mr-kpi-name { color: rgba(255, 255, 255, 0.78); }
.mr-kpi-num {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--el-text-color-primary);
}
.mr-kpi-lead .mr-kpi-num { color: #fff; }
.mr-kpi-num small { font-size: 13px; font-weight: 500; }
.mr-kpi-val {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
}
/* 考核方案信息盒：浅灰底圆角；上半区竖排信息项固定三列，下半区时限条顶部分隔收口 */
.mr-scheme {
  margin-top: 12px;
  padding: 14px 16px 12px;
  border-radius: 10px;
  background: #f7f8fc;
}
.mr-scheme-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px 24px;
}
.mr-scheme-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.mr-scheme-label {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
.mr-scheme-value {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mr-scheme-deadline {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #e8ebf3;
  display: flex;
  flex-wrap: wrap;
  gap: 8px 32px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.mr-dl-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.mr-dl-item .el-icon { color: #4d70ce; }
.mr-dl-item b { color: var(--el-text-color-regular); font-weight: 600; }
@media (max-width: 900px) {
  .mr-scheme-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 900px) {
  .mr-kpi-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
/* 手机门户档：方案信息盒压 1 列；KPI 卡留白/字号收紧，两列栅格保留 */
@media (max-width: 639px) {
  .mr-scheme-grid { grid-template-columns: minmax(0, 1fr); gap: 10px 16px; }
  .mr-kpi-row { gap: 8px; }
  .mr-kpi { gap: 8px; padding: 10px 12px; border-radius: 12px; }
  .mr-kpi-ico { width: 32px; height: 32px; font-size: 16px; }
  .mr-kpi-num { font-size: 19px; }
  .mr-scheme { padding: 12px; }
  .mr-scheme-deadline { gap: 6px 16px; }
}
</style>
