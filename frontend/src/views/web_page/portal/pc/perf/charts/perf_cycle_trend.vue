<template>
  <Portal_card icon="TrendCharts" title="绩效覆盖率">
    <template #head>
      绩效覆盖率
      <span class="card-sub">各周期员工覆盖率（按当前在职总数计算）· 悬停查看参与人次</span>
    </template>
    <div v-loading="loading" class="trend-box">
      <div v-if="points.length" ref="chartEl" class="trend-chart" />
      <div v-else class="empty-mini">暂无周期趋势数据</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { LineChart } from 'echarts/charts';
import { GridComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import Portal_card from '../../../components/portal_card.vue';
import type { CycleTrendPoint } from '../../../types/portal';

echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer]);

defineOptions({ name: 'PerfCycleTrend' });
const props = defineProps<{ points: CycleTrendPoint[]; loading?: boolean }>();

const chartEl = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRaf = 0;

//X 轴类目用考核期间止日（MM-dd）更干净，周期全名进 tooltip
const fmtMd = (d: string | null): string => {
  if (!d || d.length < 8) return '—';
  return `${d.slice(4, 6)}-${d.slice(6, 8)}`;
};
const points = computed(() => props.points ?? []);
const categories = computed(() => points.value.map((p) => fmtMd(p.endDate)));

const buildOption = (): echarts.EChartsCoreOption => ({
  color: ['#4D70CE'],
  tooltip: {
    trigger: 'axis',
    backgroundColor: 'rgba(255,255,255,0.98)',
    borderColor: 'rgba(0,0,0,0.06)',
    borderWidth: 1,
    padding: [10, 14],
    textStyle: { color: '#25396f', fontSize: 12 },
    extraCssText: 'box-shadow:0 4px 16px rgba(0,0,0,0.10);border-radius:8px;',
    //覆盖率为主展示，参与人次作为辅助明细同行给出（两者线性等价，不另画一条线）
    formatter: (params: Array<{ dataIndex: number }>) => {
      const idx = params[0]?.dataIndex ?? 0;
      const p = points.value[idx];
      if (!p) return '';
      return `<b>${p.cycleName}</b><br/>考核期间止：${fmtMd(p.endDate)}`
        + `<br/>员工覆盖率：<b>${p.coverageRate}%</b><br/>参与人次：${p.memberCount} 人`;
    },
  },
  grid: { left: 44, right: 24, top: 24, bottom: 28, containLabel: true },
  xAxis: {
    type: 'category',
    boundaryGap: false,
    data: categories.value,
    axisLine: { lineStyle: { color: '#e4e7ed' } },
    axisTick: { show: false },
    axisLabel: { color: '#909399', fontSize: 11 },
  },
  yAxis: {
    type: 'value',
    min: 0,
    max: 100,
    name: '覆盖率',
    nameTextStyle: { color: '#909399', fontSize: 11 },
    splitLine: { lineStyle: { color: '#f2f4f9' } },
    axisLabel: { color: '#909399', fontSize: 11, formatter: '{value}%' },
  },
  series: [
    {
      name: '员工覆盖率',
      type: 'line',
      smooth: true,
      symbol: 'circle',
      symbolSize: 8,
      data: points.value.map((p) => p.coverageRate),
      lineStyle: { width: 2.5, color: '#4D70CE' },
      itemStyle: { color: '#4D70CE', borderColor: '#fff', borderWidth: 2 },
      //品牌蓝渐变面积，强化覆盖率走势的视觉量感
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(77,112,206,0.32)' },
          { offset: 1, color: 'rgba(77,112,206,0.03)' },
        ]),
      },
    },
  ],
});

const renderChart = () => {
  if (!chartEl.value || !points.value.length) return;
  if (!chart) chart = echarts.init(chartEl.value);
  chart.setOption(buildOption(), true);
};
const scheduleResize = () => {
  cancelAnimationFrame(resizeRaf);
  resizeRaf = requestAnimationFrame(() => chart?.resize());
};

onMounted(() => {
  renderChart();
  if (chartEl.value) {
    resizeObserver = new ResizeObserver(scheduleResize);
    resizeObserver.observe(chartEl.value);
  }
  window.addEventListener('resize', scheduleResize);
});
watch(points, () => {
  if (!chart && points.value.length) renderChart();
  else chart?.setOption(buildOption(), true);
}, { deep: true });
onActivated(() => chart?.resize());
onBeforeUnmount(() => {
  cancelAnimationFrame(resizeRaf);
  resizeObserver?.disconnect();
  window.removeEventListener('resize', scheduleResize);
  chart?.dispose();
  chart = null;
});
</script>
<style scoped>
.trend-box { min-height: 260px; }
.trend-chart { width: 100%; height: 260px; }
.card-sub { font-size: 11px; font-weight: 500; color: #909399; margin-left: 8px; }
</style>
