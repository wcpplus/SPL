<template>
  <div ref="rootEl" class="pa-trend__workspace" :class="{ 'is-refreshing': loading && !!trend }">
    <section class="pa-trend__card pa-trend__main">
      <div class="pa-trend__card-head">
        <div class="pa-trend__title-group">
          <i class="pa-trend__title-mark" />
          <div>
            <div class="pa-trend__card-title">同项目历史趋势</div>
            <div class="pa-trend__card-subtitle">按期间、发布时间与周期 ID 排序；平均分只使用非空总分，不用 0 分补空</div>
          </div>
        </div>
      </div>

      <div class="pa-trend__summary">
        <article><span>当前平均分</span><b>{{ fmtAnalysisScore(currentCycle?.averageScore) }}<small>分</small></b><em>仅非空总分参与</em></article>
        <article><span>较上期均分</span><b>{{ fmtAnalysisDelta(currentCycle?.averageScoreDelta, ' 分') }}</b><em>相邻已发布周期</em></article>
        <article><span>历史范围</span><b>{{ trend?.cycles.length ?? '—' }}<small>期</small></b><em>含当前已发布周期</em></article>
      </div>

      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon>
        <template #default><el-button link type="primary" @click="emit('reload')">重试</el-button></template>
      </el-alert>
      <div v-else v-loading="loading" class="pa-trend__content">
        <template v-if="trend">
          <section class="pa-trend__chart-section">
            <div class="pa-trend__section-head"><b>平均分走势</b><span>空分数保留断点</span></div>
            <div v-if="hasScores" ref="lineEl" class="pa-trend__line-chart" aria-label="历史平均分折线图" />
            <div v-else class="pa-trend__empty">所有历史周期均无非空总分，暂不能形成平均分趋势</div>
          </section>

          <div class="pa-trend__cycle-list" aria-label="可钻取的历史周期">
            <button v-for="cycle in trend.cycles" :key="cycle.cycleId" type="button"
              :class="{ current: cycle.current }" :title="cycleTitle(cycle)" @click="openCycle(cycle)">
              <span>{{ cycle.cycleName }}<i v-if="cycle.current">当前</i></span>
              <b>{{ fmtAnalysisScore(cycle.averageScore) }} 分</b>
              <small>正式参与 {{ cycle.participantCount }} 人 · 查看人员 →</small>
            </button>
          </div>

          <section class="pa-trend__chart-section pa-trend__structure">
            <div class="pa-trend__section-head"><b>等次结构变化</b><span>图例按最新周期等次对齐 · 各期分母＝本周期进入定档人数</span></div>
            <div v-if="showStructureChart" ref="barEl" class="pa-trend__bar-chart" aria-label="历史等次结构占比图" />
            <div v-else class="pa-trend__structure-note">
              <el-icon><InfoFilled /></el-icon><span>{{ structureNote }}</span>
            </div>
          </section>
        </template>
        <div v-else-if="!loading" class="pa-trend__empty">暂无历史周期数据</div>
      </div>
    </section>

    <aside class="pa-trend__side">
      <section class="pa-trend__card pa-trend__side-card">
        <div class="pa-trend__side-head">
          <div class="pa-trend__side-title"><el-icon><Aim /></el-icon>趋势观察</div>
          <span class="pa-trend__side-count">{{ observations.length }} 项</span>
        </div>
        <div v-if="observations.length" class="pa-trend__insights">
          <button v-for="(item, index) in observations" :key="item.key" type="button" @click="openCycle(item.cycle)">
            <span class="pa-trend__insight-top">
              <span class="pa-trend__insight-name"><span class="pa-trend__rank">0{{ index + 1 }}</span>{{ item.title }}</span>
              <span class="pa-trend__insight-value">{{ item.value }}</span>
            </span>
            <span class="pa-trend__insight-detail"><span>{{ item.cycle.cycleName }}</span><span>查看人员 →</span></span>
          </button>
        </div>
        <div v-else class="pa-trend__side-empty">暂无可比较的历史数据</div>
      </section>
      <section class="pa-trend__card pa-trend__side-card">
        <div class="pa-trend__side-head"><div class="pa-trend__side-title"><el-icon><Location /></el-icon>当前范围</div></div>
        <div class="pa-trend__context-rows">
          <div><span>绩效项目</span><b :title="trend?.projectName">{{ trend?.projectName || '—' }}</b></div>
          <div><span>已发布周期</span><b>{{ trend?.cycles.length ?? 0 }} 期</b></div>
          <div><span>等次结构</span><b>{{ structureStatusText }}</b></div>
          <div><span>当前周期</span><b :title="currentCycle?.cycleName">{{ currentCycle?.cycleName || '—' }}</b></div>
        </div>
        <div class="pa-trend__scope-note">图例以最新周期等次为准按 key 对齐，新增档老周期留空、取消档不进图例；各周期悬停仍显示自己的冻结名称与档位。</div>
      </section>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { Aim, InfoFilled, Location } from '@element-plus/icons-vue';
import * as echarts from 'echarts/core';
import { BarChart, LineChart } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import {
  fmtAnalysisDelta, fmtAnalysisPercent, fmtAnalysisScore,
  type AnalysisTrend, type AnalysisTrendCycle, type TrendPersonQuery,
} from '../../utils/perfcycleAnalysis';

echarts.use([LineChart, BarChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer]);

const props = withDefaults(defineProps<{
  trend: AnalysisTrend | null;
  loading?: boolean;
  error?: string;
}>(), { loading: false, error: '' });
const emit = defineEmits<{
  reload: [];
  people: [payload: { title: string; subtitle: string; query: TrendPersonQuery }];
}>();

const rootEl = ref<HTMLDivElement>();
const lineEl = ref<HTMLDivElement>();
const barEl = ref<HTMLDivElement>();
const gradeColors = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17', '#6a4ce2', '#ec4647'];
let lineChart: echarts.ECharts | null = null;
let barChart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let renderRaf = 0;
let resizeRaf = 0;

const currentCycle = computed(() => props.trend?.cycles.find((cycle) => cycle.current) ?? null);
const hasScores = computed(() => props.trend?.cycles.some((cycle) => cycle.averageScore != null) ?? false);
const hasGradeValues = computed(() => props.trend?.cycles.some((cycle) => (cycle.gradedCount ?? 0) > 0) ?? false);
/** 图例基准（最新周期）档位映射，用于识别各期被取消的旧档 */
const baselineGradeMap = computed(() => new Map(
  (props.trend?.structureGrades ?? []).map((grade) => [grade.key, grade])));
const showStructureChart = computed(() => !!props.trend?.comparable
  && props.trend.structureGrades.length <= gradeColors.length && hasGradeValues.value);
const structureStatusText = computed(() => {
  const trend = props.trend;
  if (!trend) return '—';
  return trend.comparable ? '按最新方案对齐' : '最新周期不定档';
});
const structureNote = computed(() => {
  const trend = props.trend;
  if (!trend) return '';
  if (!trend.comparable) return trend.structureMessage;
  if (trend.structureGrades.length > gradeColors.length) {
    return '等次超过 8 档，为避免颜色混淆，请通过数据表查看各周期完整结构';
  }
  if (!hasGradeValues.value) return '各周期均无人进入定档，暂无等次结构占比';
  return trend.structureMessage;
});
const observations = computed(() => {
  const cycles = props.trend?.cycles ?? [];
  const current = currentCycle.value;
  const list: { key: string; title: string; value: string; cycle: AnalysisTrendCycle }[] = [];
  if (current?.averageScoreDelta != null) {
    list.push({
      key: 'score-delta', title: '当前均分较上期',
      value: fmtAnalysisDelta(current.averageScoreDelta, ' 分'), cycle: current,
    });
  }
  const highest = cycles.filter((cycle) => cycle.averageScore != null)
    .sort((a, b) => Number(b.averageScore) - Number(a.averageScore))[0];
  if (highest) {
    list.push({ key: `highest-${highest.cycleId}`, title: '历史最高平均分',
      value: `${fmtAnalysisScore(highest.averageScore)} 分`, cycle: highest });
  }
  if (current?.participantDelta != null) {
    list.push({ key: 'participant-delta', title: '当前人数较上期',
      value: fmtAnalysisDelta(current.participantDelta, ' 人'), cycle: current });
  }
  return list.slice(0, 3);
});

function cycleTitle(cycle: AnalysisTrendCycle) {
  return `${cycle.cycleName}；平均分 ${fmtAnalysisScore(cycle.averageScore)}；正式参与 ${cycle.participantCount} 人；点击查看人员`;
}
function openCycle(cycle: AnalysisTrendCycle) {
  emit('people', {
    title: `${cycle.cycleName} · 人员明细`,
    subtitle: `正式参与 ${cycle.participantCount} 人 · 平均分 ${fmtAnalysisScore(cycle.averageScore)} · 历史已发布周期`,
    query: { drillType: 'TREND', targetCycleId: cycle.cycleId },
  });
}
function cycleName(cycleId: string) {
  const name = props.trend?.cycles.find((cycle) => cycle.cycleId === cycleId)?.cycleName ?? cycleId;
  return name.length > 12 ? `${name.slice(0, 12)}…` : name;
}
function escapeHtml(value: unknown) {
  return String(value ?? '').replace(/[&<>"']/g, (char) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  }[char] ?? char));
}
function lineTooltip(params: unknown) {
  const list = params as { dataIndex?: number }[];
  const cycle = props.trend?.cycles[list[0]?.dataIndex ?? -1];
  if (!cycle) return '';
  return `<b>${escapeHtml(cycle.cycleName)}</b><br>平均分：${fmtAnalysisScore(cycle.averageScore)} 分`
    + `<br>正式参与：${cycle.participantCount} 人<br>有总分：${cycle.scoreCount} 人`
    + `<br>较上期：${fmtAnalysisDelta(cycle.averageScoreDelta, ' 分')}`;
}
function structureTooltip(params: unknown) {
  const list = params as { dataIndex?: number }[];
  const cycle = props.trend?.cycles[list[0]?.dataIndex ?? -1];
  if (!cycle) return '';
  if (cycle.noGrade) {
    return `<b>${escapeHtml(cycle.cycleName)}</b><br>不定档周期，等次结构留空`
      + `<br>正式参与：${cycle.participantCount} 人`;
  }
  const ownMap = new Map(cycle.grades.map((grade) => [grade.key, grade]));
  const legend = props.trend?.structureGrades ?? [];
  const dot = (index: number) => `<i style="display:inline-block;width:8px;height:8px;border-radius:50%;`
    + `background:${gradeColors[index]};margin-right:5px"></i>`;
  // 图例档（最新周期口径）：本期缺失明确说“未设置”，与 0 人区分；改名档补最新名称
  const rows = legend.map((grade, index) => {
    const own = ownMap.get(grade.key);
    if (!own) {
      return `<div style="display:flex;justify-content:space-between;gap:20px;color:#97a1b3">`
        + `<span>${dot(index)}${escapeHtml(grade.key)} · ${escapeHtml(grade.name)}</span><b>本期未设置</b></div>`;
    }
    const nameHtml = own.renamed
      ? `${escapeHtml(own.key)} · ${escapeHtml(own.name)}<small>（最新名：${escapeHtml(grade.name)}）</small>`
      : `${escapeHtml(own.key)} · ${escapeHtml(own.name)}`;
    return `<div style="display:flex;justify-content:space-between;gap:20px">`
      + `<span>${dot(index)}${nameHtml}</span>`
      + `<b>${own.count} 人 / ${fmtAnalysisPercent(own.percentage)}</b></div>`;
  }).join('');
  // 最新方案已取消的旧档：不进图例，但人数在悬停里交代清楚，不算数据消失
  const droppedRows = cycle.grades
    .filter((grade) => !baselineGradeMap.value.has(grade.key))
    .map((grade) => `<div style="display:flex;justify-content:space-between;gap:20px;color:#97a1b3">`
      + `<span>${escapeHtml(grade.key)} · ${escapeHtml(grade.name)}（最新方案已取消）</span>`
      + `<b>${grade.count} 人 · 不参与对比</b></div>`).join('');
  return `<b>${escapeHtml(cycle.cycleName)}</b><br>进入定档：${cycle.gradedCount ?? '—'} 人${rows}${droppedRows}`;
}
function buildLineOption(): echarts.EChartsCoreOption {
  const cycles = props.trend?.cycles ?? [];
  return {
    animationDuration: 250,
    grid: { left: 18, right: 24, top: 28, bottom: 42, containLabel: true },
    tooltip: { trigger: 'axis', confine: true, formatter: lineTooltip },
    xAxis: {
      type: 'category', data: cycles.map((cycle) => cycle.cycleId), triggerEvent: true,
      axisLabel: { color: '#6b778b', formatter: (value: string) => cycleName(value), interval: 0, hideOverlap: true },
      axisLine: { lineStyle: { color: '#dfe4eb' } }, axisTick: { show: false },
    },
    yAxis: {
      type: 'value', scale: true, name: '平均分', nameTextStyle: { color: '#7a8699' },
      axisLabel: { color: '#7a8699' }, splitLine: { lineStyle: { color: '#edf0f4' } },
    },
    series: [{
      name: '平均分', type: 'line', data: cycles.map((cycle) => cycle.averageScore == null ? null : Number(cycle.averageScore)),
      connectNulls: false, symbol: 'circle', symbolSize: 8, showSymbol: true,
      lineStyle: { width: 2, color: '#457ac8' }, itemStyle: { color: '#457ac8' },
      emphasis: { scale: 1.4 },
    }],
  };
}
function buildStructureOption(): echarts.EChartsCoreOption {
  const trend = props.trend;
  const cycles = trend?.cycles ?? [];
  const grades = trend?.structureGrades ?? [];
  return {
    animationDuration: 250,
    color: gradeColors.slice(0, grades.length),
    legend: { bottom: 0, itemWidth: 12, itemHeight: 8, textStyle: { color: '#606b7f', fontSize: 10 } },
    grid: { left: 15, right: 20, top: 25, bottom: 62, containLabel: true },
    tooltip: { trigger: 'axis', confine: true, formatter: structureTooltip },
    xAxis: {
      type: 'category', data: cycles.map((cycle) => cycle.cycleId), triggerEvent: true,
      axisLabel: { color: '#6b778b', formatter: (value: string) => cycleName(value), interval: 0, hideOverlap: true },
      axisLine: { lineStyle: { color: '#dfe4eb' } }, axisTick: { show: false },
    },
    yAxis: {
      type: 'value', min: 0, max: 100, name: '定档占比（%）', nameTextStyle: { color: '#7a8699' },
      axisLabel: { color: '#7a8699', formatter: '{value}%' }, splitLine: { lineStyle: { color: '#edf0f4' } },
    },
    series: grades.map((grade, gradeIndex) => ({
      name: `${grade.key} · ${grade.name}`, type: 'bar' as const, stack: 'grade-structure',
      barMaxWidth: 48,
      data: cycles.map((cycle) => {
        const value = cycle.grades.find((item) => item.key === grade.key)?.percentage;
        return value == null ? null : Number(value);
      }),
      itemStyle: { color: gradeColors[gradeIndex], borderRadius: gradeIndex === grades.length - 1 ? [3, 3, 0, 0] : 0 },
      label: {
        show: true, position: 'inside', fontSize: 10,
        color: gradeColors[gradeIndex] === '#f2a600' ? '#191919' : '#ffffff',
        formatter: (params: unknown) => {
          const value = Number((params as { value?: number }).value ?? 0);
          return value >= 12 ? `${value.toFixed(0)}%` : '';
        },
      },
    })),
  };
}
function chartCycle(params: unknown) {
  const event = params as { componentType?: string; dataIndex?: number; value?: string | number };
  if (event.componentType === 'xAxis') {
    return props.trend?.cycles.find((cycle) => cycle.cycleId === String(event.value)) ?? null;
  }
  return props.trend?.cycles[event.dataIndex ?? -1] ?? null;
}
function onChartClick(params: unknown) {
  const cycle = chartCycle(params);
  if (cycle) openCycle(cycle);
}
function disposeLine() {
  lineChart?.dispose();
  lineChart = null;
}
function disposeBar() {
  barChart?.dispose();
  barChart = null;
}
function renderCharts() {
  if (props.error || !props.trend) {
    disposeLine();
    disposeBar();
    return;
  }
  if (hasScores.value && lineEl.value) {
    lineChart = lineChart ?? echarts.init(lineEl.value);
    lineChart.setOption(buildLineOption(), true);
  } else {
    disposeLine();
  }
  if (showStructureChart.value && barEl.value) {
    barChart = barChart ?? echarts.init(barEl.value);
    barChart.setOption(buildStructureOption(), true);
  } else {
    disposeBar();
  }
}
function scheduleRender() {
  cancelAnimationFrame(renderRaf);
  void nextTick(() => {
    renderRaf = requestAnimationFrame(() => {
      renderCharts();
      lineChart?.off('click', onChartClick);
      barChart?.off('click', onChartClick);
      lineChart?.on('click', onChartClick);
      barChart?.on('click', onChartClick);
    });
  });
}
function scheduleResize() {
  cancelAnimationFrame(resizeRaf);
  resizeRaf = requestAnimationFrame(() => {
    lineChart?.resize();
    barChart?.resize();
  });
}

watch(() => props.trend, scheduleRender);
watch(() => props.error, scheduleRender);
watch(hasScores, scheduleRender);
watch(showStructureChart, scheduleRender);
onMounted(() => {
  scheduleRender();
  if (typeof ResizeObserver !== 'undefined' && rootEl.value) {
    resizeObserver = new ResizeObserver(scheduleResize);
    resizeObserver.observe(rootEl.value);
  }
  window.addEventListener('resize', scheduleResize);
});
onBeforeUnmount(() => {
  cancelAnimationFrame(renderRaf);
  cancelAnimationFrame(resizeRaf);
  resizeObserver?.disconnect();
  window.removeEventListener('resize', scheduleResize);
  disposeLine();
  disposeBar();
});
</script>

<style scoped>
.pa-trend__workspace { display: grid; grid-template-columns: minmax(0, 1fr) 274px; gap: 12px; transition: opacity .15s; }
.pa-trend__workspace.is-refreshing { opacity: .65; }
.pa-trend__card { background: var(--el-bg-color); border: 1px solid var(--el-border-color); border-radius: 10px; box-shadow: 0 1px 2px rgba(37,57,111,.015); }
.pa-trend__main { padding: 16px 17px 14px; min-width: 0; }
.pa-trend__card-head { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 13px; }
.pa-trend__title-group { display: flex; align-items: flex-start; gap: 9px; }
.pa-trend__title-mark { width: 3px; height: 17px; border-radius: 2px; background: var(--el-color-primary); margin-top: 2px; }
.pa-trend__card-title { font-size: 15px; color: #35415a; font-weight: 600; }
.pa-trend__card-subtitle { font-size: 11px; color: var(--el-text-color-secondary); margin-top: 5px; }
.pa-trend__summary { display: grid; grid-template-columns: repeat(3,1fr); gap: 8px; margin-bottom: 12px; }
.pa-trend__summary article { border: 1px solid var(--el-border-color-lighter); border-radius: 7px; padding: 9px 12px; display: grid; grid-template-columns: 1fr auto; align-items: center; background: #fafbfc; }
.pa-trend__summary span { font-size: 11px; color: var(--el-text-color-secondary); }
.pa-trend__summary b { grid-row: span 2; font-size: 21px; color: #354b6e; font-weight: 600; white-space: nowrap; }
.pa-trend__summary small { font-size: 10px; font-weight: 400; margin-left: 3px; color: var(--el-text-color-secondary); }
.pa-trend__summary em { font-size: 10px; font-style: normal; color: var(--el-text-color-secondary); margin-top: 3px; }
.pa-trend__content { min-height: 260px; }
.pa-trend__chart-section { border: 1px solid var(--el-border-color-lighter); border-radius: 8px; padding: 10px 10px 5px; }
.pa-trend__section-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 0 4px; }
.pa-trend__section-head b { color: #4a586f; font-size: 12px; font-weight: 600; }
.pa-trend__section-head span { color: var(--el-text-color-secondary); font-size: 10px; }
.pa-trend__line-chart { height: 230px; width: 100%; }
.pa-trend__bar-chart { height: 285px; width: 100%; }
.pa-trend__cycle-list { display: grid; grid-template-columns: repeat(auto-fit,minmax(170px,1fr)); gap: 7px; margin: 10px 0; }
.pa-trend__cycle-list button { min-width: 0; border: 1px solid var(--el-border-color-lighter); border-radius: 7px; background: #fafbfc; padding: 9px 10px; text-align: left; cursor: pointer; }
.pa-trend__cycle-list button:hover,.pa-trend__cycle-list button:focus-visible { border-color: #9bb7df; background: #f4f8fd; outline: none; }
.pa-trend__cycle-list button.current { border-color: #b7c9e5; background: #f3f7fd; }
.pa-trend__cycle-list span { display: block; color: #536178; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-trend__cycle-list i { font-style: normal; color: var(--el-color-primary); font-size: 9px; margin-left: 5px; }
.pa-trend__cycle-list b { display: block; color: #354b6e; font-size: 17px; margin-top: 4px; }
.pa-trend__cycle-list small { display: block; color: var(--el-text-color-secondary); font-size: 9px; margin-top: 3px; }
.pa-trend__structure { margin-top: 10px; }
.pa-trend__structure-note { min-height: 95px; display: flex; align-items: center; justify-content: center; gap: 8px; padding: 20px; text-align: center; color: var(--el-text-color-secondary); font-size: 11px; line-height: 1.8; }
.pa-trend__structure-note .el-icon { color: #8ba5ca; font-size: 18px; flex: 0 0 auto; }
.pa-trend__side { display: grid; grid-template-rows: minmax(0,1.25fr) minmax(0,.9fr); gap: 12px; }
.pa-trend__side-card { padding: 15px 15px 12px; min-width: 0; }
.pa-trend__side-head { display: flex; align-items: center; justify-content: space-between; padding-bottom: 11px; border-bottom: 1px solid var(--el-border-color-lighter); }
.pa-trend__side-title { font-size: 14px; color: #3e4b63; font-weight: 600; display: flex; align-items: center; gap: 6px; }
.pa-trend__side-title .el-icon { color: #8294b2; }
.pa-trend__side-count { font-size: 10px; color: var(--el-text-color-secondary); }
.pa-trend__insights { padding-top: 3px; }
.pa-trend__insights button { display: block; width: 100%; border: 1px solid transparent; border-radius: 7px; padding: 12px 9px; margin: 3px -4px 0; background: transparent; text-align: left; cursor: pointer; }
.pa-trend__insights button:hover,.pa-trend__insights button:focus-visible { background: #f5f8fd; border-color: #e0e9f6; outline: none; }
.pa-trend__insight-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.pa-trend__insight-name { font-size: 11px; color: #69748a; display: flex; align-items: center; gap: 7px; }
.pa-trend__rank { color: #9aa8bd; font-size: 10px; }
.pa-trend__insight-value { font-size: 17px; color: #344869; font-weight: 600; white-space: nowrap; }
.pa-trend__insight-detail { font-size: 10px; color: var(--el-text-color-secondary); margin-top: 5px; display: flex; justify-content: space-between; gap: 5px; }
.pa-trend__context-rows { padding-top: 6px; }
.pa-trend__context-rows > div { min-height: 36px; display: flex; align-items: center; justify-content: space-between; gap: 8px; border-bottom: 1px solid #f0f2f5; font-size: 11px; }
.pa-trend__context-rows span { color: var(--el-text-color-secondary); flex: 0 0 auto; }
.pa-trend__context-rows b { font-weight: 500; color: #566278; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-trend__scope-note { color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; margin-top: 10px; }
.pa-trend__empty,.pa-trend__side-empty { padding: 65px 20px; text-align: center; color: var(--el-text-color-secondary); font-size: 12px; }
.pa-trend__side-empty { padding: 35px 8px; }
@container (max-width: 900px) {
  .pa-trend__workspace { grid-template-columns: 1fr; }
  .pa-trend__side { grid-template-columns: 1fr 1fr; grid-template-rows: auto; }
}
@container (max-width: 600px) {
  .pa-trend__side { grid-template-columns: 1fr; }
  .pa-trend__summary { grid-template-columns: 1fr; }
  .pa-trend__section-head { align-items: flex-start; flex-direction: column; }
}
</style>
