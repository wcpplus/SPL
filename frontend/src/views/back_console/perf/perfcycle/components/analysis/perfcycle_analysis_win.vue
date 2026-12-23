<template>
  <el-drawer v-model="visible" class="pa-main" direction="rtl" size="95%" append-to-body destroy-on-close
    :with-header="false" :close-on-press-escape="!drillVisible" :close-on-click-modal="!drillVisible"
    @opened="onOpened" @close="onMainClose" @closed="onMainClosed">
    <div class="pa-main__shell">
      <header class="pa-main__header">
        <div class="pa-main__heading">
          <span class="pa-main__title">绩效分析 · {{ overview?.cycleName || '正在加载' }}</span>
          <el-tag type="success" effect="plain" size="small">已发布</el-tag>
          <span class="pa-main__meta">{{ headerMeta }}</span>
        </div>
        <div class="pa-main__header-actions">
          <el-button size="small" plain type="primary" icon="Refresh"
            :loading="overviewLoading || distributionLoading || adjustmentLoading || trendLoading"
            @click="refresh">刷新</el-button>
          <el-button size="small" @click="visible = false">关闭</el-button>
        </div>
      </header>

      <div v-if="opened" class="pa-main__body">
        <el-alert v-if="overviewError" :title="overviewError" type="error" :closable="false" show-icon class="pa-main__alert">
          <template #default><el-button link type="primary" @click="loadOverview">重试摘要</el-button></template>
        </el-alert>
        <section class="pa-main__summary" aria-label="周期分析摘要">
          <article class="pa-main__kpi">
            <div class="pa-main__kpi-label">正式参与<span class="pa-main__kpi-icon"><el-icon><User /></el-icon></span></div>
            <div class="pa-main__kpi-value">{{ overview?.participantCount ?? '—' }}<small>人</small></div>
            <div class="pa-main__kpi-delta">{{ participantDeltaText }}</div>
          </article>
          <article class="pa-main__kpi is-score">
            <div class="pa-main__kpi-label">平均分<span class="pa-main__kpi-icon"><el-icon><TrendCharts /></el-icon></span></div>
            <div class="pa-main__kpi-value">{{ fmtAnalysisScore(overview?.averageScore) }}<small>分</small></div>
            <div class="pa-main__kpi-delta is-positive">{{ scoreDeltaText }}</div>
          </article>
          <article class="pa-main__kpi">
            <div class="pa-main__kpi-label">进入定档<span class="pa-main__kpi-icon"><el-icon><Grid /></el-icon></span></div>
            <div class="pa-main__kpi-value">{{ overview?.noGrade ? '—' : (overview?.gradedCount ?? '—') }}<small>人</small></div>
            <div class="pa-main__kpi-delta">{{ gradedRateText }}</div>
          </article>
          <article class="pa-main__kpi" :title="calibrationDetailText">
            <div class="pa-main__kpi-label">校准净变化<span class="pa-main__kpi-icon"><el-icon><Switch /></el-icon></span></div>
            <div class="pa-main__kpi-value">{{ overview?.noGrade ? '—' : (overview?.changeCount ?? '—') }}<small>人</small></div>
            <div class="pa-main__kpi-delta">{{ calibrationText }}</div>
          </article>
        </section>

        <div class="pa-main__tabs-toolbar">
          <div class="pa-main__tabs" role="tablist" aria-label="分析视图">
            <button v-for="tab in tabs" :key="tab.key" type="button" role="tab" class="pa-main__tab"
              :class="{ active: activeTab === tab.key }" :aria-selected="activeTab === tab.key"
              @click="selectTab(tab.key)">{{ tab.label }}</button>
          </div>
          <div v-if="activeTab === 'distribution'" class="pa-main__tools">
            <el-select v-model="segmentKey" class="pa-main__segment-select" size="small" clearable filterable
              placeholder="全部计算分组" @change="onSegmentChange">
              <el-option v-for="segment in distributionSegments" :key="segment.key"
                :label="segment.name" :value="segment.key" />
            </el-select>
            <el-button size="small" icon="User"
              :disabled="!distribution || distribution.noGrade || distributionLoading || !!distributionError"
              @click="openCurrentPeople">人员明细</el-button>
            <el-button size="small" icon="Tickets"
              :disabled="!distribution || distribution.noGrade || distributionLoading || !!distributionError"
              @click="openDataTable">数据表</el-button>
          </div>
          <div v-if="activeTab === 'calibration'" class="pa-main__tools">
            <el-radio-group v-model="adjustmentScope" size="small" aria-label="结果调整比较口径">
              <el-radio-button value="FULL">全程净变化</el-radio-button>
              <el-radio-button value="CALIBRATION">仅校准</el-radio-button>
              <el-radio-button value="APPEAL">仅申诉处理</el-radio-button>
            </el-radio-group>
            <el-button size="small" icon="User" :disabled="!adjustment || adjustment.noGrade"
              @click="openAdjustmentPeople">人员明细</el-button>
            <el-button size="small" icon="Tickets" :disabled="!adjustment || adjustment.noGrade"
              @click="openAdjustmentTable">数据表</el-button>
          </div>
          <div v-if="activeTab === 'trend'" class="pa-main__tools">
            <el-button size="small" icon="User" :disabled="!trend?.cycles.length"
              @click="openTrendPeople(cycleId)">当前周期人员</el-button>
            <el-button size="small" icon="Tickets" :disabled="!trend" @click="openTrendTable">数据表</el-button>
          </div>
        </div>

        <AnalysisDistributionPane v-if="activeTab === 'distribution'" :distribution="distribution"
          :loading="distributionLoading" :error="distributionError" :selected-segment-label="selectedSegmentLabel"
          @reload="loadDistribution" @people="openPeople" />
        <AnalysisCalibrationPane v-else-if="activeTab === 'calibration'" :adjustment="adjustment"
          :view="currentAdjustmentView" :scope="adjustmentScope" :loading="adjustmentLoading" :error="adjustmentError"
          @reload="loadAdjustment" @people="openPeople" />
        <AnalysisTrendPane v-else :trend="trend" :loading="trendLoading" :error="trendError"
          @reload="loadTrend" @people="openPeople" />
      </div>
    </div>
  </el-drawer>

  <AnalysisDrillDrawer v-model:visible="drillVisible" :mode="drillMode" :title="drillTitle"
    :subtitle="drillSubtitle" :cycle-id="cycleId" :distribution="distribution" :query="drillQuery"
    :adjustment="adjustment" :adjustment-scope="adjustmentScope" :trend="trend" />
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { Grid, Switch, TrendCharts, User } from '@element-plus/icons-vue';
import { fmtDate8 } from '../../utils/perfcycle';
import {
  fmtAnalysisDelta, fmtAnalysisPercent, fmtAnalysisScore, fmtAnalysisTime, perfcycleAnalysisApi,
  type AnalysisAdjustment, type AnalysisAdjustmentScope, type AnalysisDistribution, type AnalysisOverview,
  type AnalysisPersonQuery, type AnalysisSegment, type AnalysisTrend,
} from '../../utils/perfcycleAnalysis';
import AnalysisCalibrationPane from './analysis_calibration_pane.vue';
import AnalysisDistributionPane from './analysis_distribution_pane.vue';
import AnalysisDrillDrawer from './analysis_drill_drawer.vue';
import AnalysisTrendPane from './analysis_trend_pane.vue';

type PersonQuery = AnalysisPersonQuery;
const tabs = [
  { key: 'distribution', label: '等次分布' },
  { key: 'calibration', label: '结果调整对比' },
  { key: 'trend', label: '历年趋势' },
];
const visible = ref(false);
const opened = ref(false);
const cycleId = ref('');
const generation = ref(0);
const overviewSeq = ref(0);
const distributionSeq = ref(0);
const adjustmentSeq = ref(0);
const trendSeq = ref(0);
const overview = ref<AnalysisOverview | null>(null);
const distribution = ref<AnalysisDistribution | null>(null);
const distributionSegments = ref<AnalysisSegment[]>([]);
const adjustment = ref<AnalysisAdjustment | null>(null);
const trend = ref<AnalysisTrend | null>(null);
const overviewLoading = ref(false);
const distributionLoading = ref(false);
const adjustmentLoading = ref(false);
const trendLoading = ref(false);
const overviewError = ref('');
const distributionError = ref('');
const adjustmentError = ref('');
const trendError = ref('');
const activeTab = ref('distribution');
const segmentKey = ref('');
const adjustmentScope = ref<AnalysisAdjustmentScope>('FULL');

const drillVisible = ref(false);
const drillMode = ref<'table' | 'people'>('table');
const drillTitle = ref('');
const drillSubtitle = ref('');
const drillQuery = ref<PersonQuery>({ drillType: 'DISTRIBUTION' });

const headerMeta = computed(() => {
  if (!overview.value) return '';
  return `${overview.value.projectName}　/　${fmtDate8(overview.value.beginDate)} — ${fmtDate8(overview.value.endDate)}　/　发布于 ${fmtAnalysisTime(overview.value.publishTime)}`;
});
const selectedSegmentLabel = computed(() => {
  if (!segmentKey.value) return '全部计算分组';
  return distributionSegments.value.find((segment) => segment.key === segmentKey.value)?.name || segmentKey.value;
});
const currentAdjustmentView = computed(() => {
  const data = adjustment.value;
  if (!data) return null;
  if (adjustmentScope.value === 'CALIBRATION') return data.calibration;
  if (adjustmentScope.value === 'APPEAL') return data.appeal;
  return data.full;
});
const participantDeltaText = computed(() => overview.value?.participantDelta == null
  ? '暂无已发布上期' : `较上期 ${fmtAnalysisDelta(overview.value.participantDelta, ' 人')}`);
const scoreDeltaText = computed(() => overview.value?.averageScoreDelta == null
  ? '较上期 —' : `较上期 ${fmtAnalysisDelta(overview.value.averageScoreDelta, ' 分')}`);
const gradedRateText = computed(() => {
  const data = overview.value;
  if (data?.noGrade) return '本项目不定档';
  if (!data || data.gradedCount == null || data.participantCount <= 0) return '参与定档 —';
  return `${fmtAnalysisPercent(data.gradedCount / data.participantCount * 100)} 参与定档`;
});
const calibrationText = computed(() => {
  const data = overview.value;
  if (data?.noGrade) return '本项目不定档';
  if (!data || data.upCount == null || data.downCount == null) return '整个校准阶段 —';
  return `上调 ${data.upCount} · 下调 ${data.downCount}`;
});
const calibrationDetailText = computed(() => {
  const data = overview.value;
  if (!data || data.noGrade || data.changeCount == null) return '';
  return `评价收口基线 → 最后校准，不含申诉；上调 ${data.upCount}，下调 ${data.downCount}，调入定档 ${data.enterGradeCount}，调出定档 ${data.exitGradeCount}，未变化 ${data.unchangedCount}`;
});

function valid(session: number, requestCycleId: string, seq: number, currentSeq: number) {
  return visible.value && opened.value && generation.value === session
    && cycleId.value === requestCycleId && seq === currentSeq;
}
async function loadOverview() {
  if (!visible.value || !opened.value || !cycleId.value) return;
  const session = generation.value;
  const requestCycleId = cycleId.value;
  const seq = ++overviewSeq.value;
  overviewLoading.value = true;
  overviewError.value = '';
  try {
    const remote = await perfcycleAnalysisApi.overview(requestCycleId);
    if (!valid(session, requestCycleId, seq, overviewSeq.value)) return;
    overview.value = remote;
  } catch (reason) {
    if (!valid(session, requestCycleId, seq, overviewSeq.value)) return;
    overviewError.value = reason instanceof Error ? reason.message : String(reason);
  } finally {
    if (valid(session, requestCycleId, seq, overviewSeq.value)) overviewLoading.value = false;
  }
}
async function loadDistribution() {
  if (!visible.value || !opened.value || !cycleId.value) return;
  const session = generation.value;
  const requestCycleId = cycleId.value;
  const seq = ++distributionSeq.value;
  distributionLoading.value = true;
  distributionError.value = '';
  try {
    const remote = await perfcycleAnalysisApi.distribution(
      requestCycleId, segmentKey.value || undefined);
    if (!valid(session, requestCycleId, seq, distributionSeq.value)) return;
    distribution.value = remote;
    distributionSegments.value = remote.segments;
  } catch (reason) {
    if (!valid(session, requestCycleId, seq, distributionSeq.value)) return;
    distributionError.value = reason instanceof Error ? reason.message : String(reason);
  } finally {
    if (valid(session, requestCycleId, seq, distributionSeq.value)) distributionLoading.value = false;
  }
}
function onSegmentChange() {
  distribution.value = null;
  distributionError.value = '';
  loadDistribution();
}
async function loadAdjustment() {
  if (!visible.value || !opened.value || !cycleId.value) return;
  const session = generation.value;
  const requestCycleId = cycleId.value;
  const seq = ++adjustmentSeq.value;
  adjustmentLoading.value = true;
  adjustmentError.value = '';
  try {
    const remote = await perfcycleAnalysisApi.adjustment(requestCycleId);
    if (!valid(session, requestCycleId, seq, adjustmentSeq.value)) return;
    adjustment.value = remote;
  } catch (reason) {
    if (!valid(session, requestCycleId, seq, adjustmentSeq.value)) return;
    adjustmentError.value = reason instanceof Error ? reason.message : String(reason);
  } finally {
    if (valid(session, requestCycleId, seq, adjustmentSeq.value)) adjustmentLoading.value = false;
  }
}
async function loadTrend() {
  if (!visible.value || !opened.value || !cycleId.value) return;
  const session = generation.value;
  const requestCycleId = cycleId.value;
  const seq = ++trendSeq.value;
  trendLoading.value = true;
  trendError.value = '';
  try {
    const remote = await perfcycleAnalysisApi.trend(requestCycleId);
    if (!valid(session, requestCycleId, seq, trendSeq.value)) return;
    trend.value = remote;
  } catch (reason) {
    if (!valid(session, requestCycleId, seq, trendSeq.value)) return;
    trendError.value = reason instanceof Error ? reason.message : String(reason);
  } finally {
    if (valid(session, requestCycleId, seq, trendSeq.value)) trendLoading.value = false;
  }
}
function selectTab(key: string) {
  activeTab.value = key;
  if (key === 'calibration' && !adjustment.value && !adjustmentLoading.value) loadAdjustment();
  if (key === 'trend' && !trend.value && !trendLoading.value) loadTrend();
}
function openWin(id: string) {
  if (!id) return;
  generation.value++;
  overviewSeq.value++;
  distributionSeq.value++;
  adjustmentSeq.value++;
  trendSeq.value++;
  cycleId.value = id;
  overview.value = null;
  distribution.value = null;
  distributionSegments.value = [];
  adjustment.value = null;
  trend.value = null;
  overviewError.value = '';
  distributionError.value = '';
  adjustmentError.value = '';
  trendError.value = '';
  overviewLoading.value = false;
  distributionLoading.value = false;
  adjustmentLoading.value = false;
  trendLoading.value = false;
  activeTab.value = 'distribution';
  segmentKey.value = '';
  adjustmentScope.value = 'FULL';
  drillVisible.value = false;
  opened.value = false;
  visible.value = true;
}
function onOpened() {
  opened.value = true;
  loadOverview();
  loadDistribution();
}
function onMainClose() {
  drillVisible.value = false;
  generation.value++;
  overviewSeq.value++;
  distributionSeq.value++;
  adjustmentSeq.value++;
  trendSeq.value++;
  overviewLoading.value = false;
  distributionLoading.value = false;
  adjustmentLoading.value = false;
  trendLoading.value = false;
}
function onMainClosed() {
  opened.value = false;
  cycleId.value = '';
  overview.value = null;
  distribution.value = null;
  distributionSegments.value = [];
  adjustment.value = null;
  trend.value = null;
}
function refresh() {
  loadOverview();
  if (activeTab.value === 'distribution') loadDistribution();
  if (activeTab.value === 'calibration') loadAdjustment();
  if (activeTab.value === 'trend') loadTrend();
}
function openCurrentPeople() {
  const data = distribution.value;
  if (!data || distributionLoading.value || distributionError.value) return;
  openPeople({
    title: `${selectedSegmentLabel.value} · 人员明细`,
    subtitle: '与当前矩阵使用同一冻结分组计算范围',
    query: { drillType: 'DISTRIBUTION', segmentKey: data.segmentKey || undefined },
  });
}
function openDataTable() {
  if (!distribution.value || distributionLoading.value || distributionError.value) return;
  drillMode.value = 'table';
  drillTitle.value = '等次分布 · 数据表';
  drillSubtitle.value = '与当前矩阵使用同一份聚合结果和机构筛选范围';
  drillQuery.value = { drillType: 'DISTRIBUTION' };
  drillVisible.value = true;
}
function openAdjustmentPeople() {
  const view = currentAdjustmentView.value;
  if (!view) return;
  openPeople({
    title: `${view.scope === 'FULL' ? '全程净变化' : view.scope === 'CALIBRATION' ? '仅校准' : '仅申诉处理'} · 人员明细`,
    subtitle: `正常正式参与 ${view.participantCount} 人 · 净变化 ${view.changeCount} 人 · 未变化 ${view.unchangedCount} 人`,
    query: { drillType: 'CALIBRATION', scope: adjustmentScope.value },
  });
}
function openAdjustmentTable() {
  if (!currentAdjustmentView.value) return;
  drillMode.value = 'table';
  drillTitle.value = '结果调整对比 · 数据表';
  drillSubtitle.value = '与当前矩阵使用同一批正常正式参与人和同一比较口径';
  drillQuery.value = { drillType: 'CALIBRATION', scope: adjustmentScope.value };
  drillVisible.value = true;
}
function openTrendPeople(targetCycleId: string) {
  const target = trend.value?.cycles.find((cycle) => cycle.cycleId === targetCycleId);
  if (!target) return;
  openPeople({
    title: `${target.cycleName} · 人员明细`,
    subtitle: `正式参与 ${target.participantCount} 人 · 平均分 ${fmtAnalysisScore(target.averageScore)} · 历史已发布周期`,
    query: { drillType: 'TREND', targetCycleId },
  });
}
function openTrendTable() {
  if (!trend.value) return;
  drillMode.value = 'table';
  drillTitle.value = '历年趋势 · 数据表';
  drillSubtitle.value = '同项目全部已发布周期；平均分、人数和等次人数均来自同一趋势结果';
  drillQuery.value = { drillType: 'TREND', targetCycleId: cycleId.value };
  drillVisible.value = true;
}
function openPeople(payload: { title: string; subtitle: string; query: PersonQuery }) {
  drillMode.value = 'people';
  drillTitle.value = payload.title;
  drillSubtitle.value = payload.subtitle;
  drillQuery.value = { ...payload.query };
  drillVisible.value = true;
}

defineExpose({ openWin });
</script>

<style>
.pa-main { max-width: 1200px; container-type: inline-size; }
.pa-main .el-drawer__body { padding: 0; overflow: hidden; }
.pa-main__shell { height: 100%; min-height: 0; display: flex; flex-direction: column; background: var(--el-farms-win-bg-color); color: var(--el-text-color-regular); }
.pa-main__header { height: 62px; flex: 0 0 auto; background: var(--el-bg-color); border-bottom: 1px solid var(--el-border-color-lighter); display: flex; align-items: center; justify-content: space-between; padding: 0 20px; gap: 12px; }
.pa-main__heading { display: flex; align-items: center; gap: 11px; min-width: 0; }
.pa-main__title { font-size: 16px; font-weight: 600; color: #303c55; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pa-main__meta { font-size: 12px; color: var(--el-text-color-secondary); padding-left: 3px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pa-main__header-actions { display: flex; gap: 8px; flex: 0 0 auto; }
.pa-main__body { flex: 1; min-height: 0; overflow: auto; padding: 14px 16px 20px; }
.pa-main__alert { margin-bottom: 10px; }
.pa-main__summary { background: var(--el-bg-color); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; display: grid; grid-template-columns: repeat(4,1fr); padding: 6px 0; margin-bottom: 11px; }
.pa-main__kpi { min-height: 92px; min-width: 0; padding: 14px 20px; border-right: 1px solid var(--el-border-color-lighter); position: relative; }
.pa-main__kpi:last-child { border: 0; }
.pa-main__kpi-label { font-size: 12px; color: var(--el-text-color-secondary); display: flex; align-items: center; justify-content: space-between; }
.pa-main__kpi-icon { width: 27px; height: 27px; border-radius: 6px; background: #f3f7fd; color: #7d9ac9; display: grid; place-items: center; }
.pa-main__kpi-value { font-size: 29px; line-height: 1.35; font-weight: 600; color: var(--el-text-color-primary); letter-spacing: -.5px; margin-top: 2px; }
.pa-main__kpi.is-score .pa-main__kpi-value { color: var(--el-color-primary); }
.pa-main__kpi-value small { font-size: 12px; font-weight: 400; color: var(--el-text-color-secondary); margin-left: 4px; letter-spacing: 0; }
.pa-main__kpi-delta { font-size: 11px; color: var(--el-text-color-secondary); margin-top: 1px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pa-main__kpi-delta.is-positive { color: #5298c9; }
.pa-main__tabs-toolbar { min-height: 48px; display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.pa-main__tabs { align-self: stretch; display: flex; gap: 28px; }
.pa-main__tab { border: 0; background: transparent; padding: 0 2px; color: #606b7f; font-size: 13px; position: relative; cursor: pointer; }
.pa-main__tab.active { color: var(--el-color-primary); font-weight: 550; }
.pa-main__tab.active::after { content: ''; position: absolute; left: 0; right: 0; bottom: 0; height: 2px; background: var(--el-color-primary); border-radius: 2px; }
.pa-main__tab:focus-visible { outline: 2px solid rgba(67,121,198,.25); outline-offset: 2px; }
.pa-main__tools { display: flex; gap: 10px; align-items: center; }
.pa-main__segment-select { width: 220px; }
@container (max-width: 900px) {
  .pa-main__meta { display: none; }
  .pa-main__summary { grid-template-columns: repeat(2,1fr); }
  .pa-main__kpi { padding: 14px 16px; border-bottom: 1px solid var(--el-border-color-lighter); }
  .pa-main__kpi:nth-child(2n) { border-right: 0; }
  .pa-main__kpi:nth-last-child(-n+2) { border-bottom: 0; }
  .pa-main__tabs-toolbar { align-items: flex-start; flex-direction: column; padding: 8px 0; }
  .pa-main__tabs { min-height: 34px; width: 100%; }
  .pa-main__tools { align-self: flex-end; flex-wrap: wrap; justify-content: flex-end; }
}
</style>
