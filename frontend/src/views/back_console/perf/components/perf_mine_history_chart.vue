<template>
  <!--本人历次考核结果双轴折线图（结果窗专用，点码 149）：
      左轴分数线（品牌蓝渐变面积）＋右轴等次线（紫色方块，标尺=最新周期字典，对不上的历史档断档）；
      当前周期深蓝大点、归档周期菱形浅色点，悬停看等次/排名/归档标记-->
  <div v-loading="loading" class="mhc-box">
    <div v-if="points.length" ref="chartEl" class="mhc-chart" />
    <div v-else-if="!loading" class="mhc-empty">{{ failed ? '走势数据暂时不可用，请稍后再试' : '暂无可展示的历次考核结果' }}</div>
  </div>
</template>
<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { LineChart } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import type { MineHistoryView, MineHistoryPoint } from '../perfcycle/utils/perfresult';

echarts.use([LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);

defineOptions({ name: 'PerfMineHistoryChart' });
const props = defineProps<{
  view: MineHistoryView;
  /** 当前打开的周期 ID：该点深蓝加大高亮 */
  currentCycleId?: string | null;
  loading?: boolean;
  /** 历史接口请求失败：空态文案区分"无数据"与"故障" */
  failed?: boolean;
}>();

const BRAND = '#4D70CE';
const CURRENT = '#2B4A9C';
const ARCHIVED = '#9DB2E3';
const GRADE_COLOR = '#7C5CD6';
const GRADE_CURRENT = '#5B3BB0';

const points = computed<MineHistoryPoint[]>(() => props.view.points ?? []);
const gradeScale = computed(() => props.view.gradeScale ?? []);
/** 等次线可画的前提：最新周期给了有效标尺 */
const hasGradeAxis = computed(() => gradeScale.value.length > 0);

const chartEl = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRaf = 0;

/**yyyyMMdd → MM-dd（横轴类目，同月多周期可区分）；缺失时回落占位 */
const fmtMd = (d?: string | null): string => {
  if (!d || d.length < 8) return '—';
  return `${d.slice(4, 6)}-${d.slice(6, 8)}`;
};
/**yyyyMMdd → yyyy-MM-dd（悬停提示用完整日期） */
const fmtDate = (d?: string | null): string => {
  if (!d || d.length < 8) return '—';
  return `${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6, 8)}`;
};
//结果展示面统一两位小数（底层数据与算分过程仍保四位精度）
const scoreText = (v: number | null | undefined): string =>
  v == null ? '—' : Number(v).toFixed(2);

/**分数线单点外观：当前周期＞归档＞普通，三态可区分又同属蓝色系 */
const scorePoint = (p: MineHistoryPoint) => {
  if (p.cycleId === props.currentCycleId) {
    return { symbol: 'circle', symbolSize: 12, itemStyle: { color: CURRENT, borderColor: '#fff', borderWidth: 2 } };
  }
  if (p.archived) {
    return { symbol: 'diamond', symbolSize: 10, itemStyle: { color: ARCHIVED, borderColor: '#fff', borderWidth: 1.5 } };
  }
  return { symbol: 'circle', symbolSize: 8, itemStyle: { color: BRAND, borderColor: '#fff', borderWidth: 2 } };
};

/**等次线数据：grade key 落在最新标尺内才给档位名（类目轴值），否则 null 断档不连线 */
const gradeData = () => points.value.map((p) => {
  const g = gradeScale.value.find((s) => s.key === p.grade);
  if (!g) return { value: null };
  const isCurrent = p.cycleId === props.currentCycleId;
  return {
    value: g.name,
    symbolSize: isCurrent ? 13 : 9,
    itemStyle: { color: isCurrent ? GRADE_CURRENT : GRADE_COLOR, borderColor: '#fff', borderWidth: 1.5 },
  };
});

const buildOption = (): echarts.EChartsCoreOption => {
  const scale = gradeScale.value;
  const yAxis: echarts.EChartsCoreOption[] = [
    {
      type: 'value',
      scale: true,
      name: '总分',
      nameTextStyle: { color: '#909399', fontSize: 11 },
      splitLine: { lineStyle: { color: '#f2f4f9' } },
      axisLabel: { color: '#909399', fontSize: 11 },
    },
  ];
  const series: echarts.EChartsCoreOption[] = [
    {
      name: '综合总分',
      type: 'line',
      smooth: true,
      data: points.value.map((p) => ({ value: p.totalscore, ...scorePoint(p) })),
      lineStyle: { width: 2.5, color: BRAND },
      //品牌蓝渐变面积，与驾驶舱覆盖率图同尺
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(77,112,206,0.32)' },
          { offset: 1, color: 'rgba(77,112,206,0.03)' },
        ]),
      },
    },
  ];
  if (hasGradeAxis.value) {
    //右轴等次用类目轴：档位是离散档位而非连续数值。类目轴首项在底部，
    //按 sort 降序给 data，最高档（sort=1）自然落到顶部。
    //样式与左轴总分同尺：灰色常规小字、无轴线无刻度短线，紫色只留给等次线与图例
    yAxis.push({
      type: 'category',
      position: 'right',
      data: [...scale].sort((a, b) => b.sort - a.sort).map((s) => s.name),
      name: '等次',
      nameGap: 10,
      nameTextStyle: { color: '#909399', fontSize: 11 },
      splitLine: { show: false },
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: '#909399', fontSize: 11 },
    });
    series.push({
      name: '考核等次',
      type: 'line',
      yAxisIndex: 1,
      //标尺外的历史档为 null，断点不连线（connectNulls 默认 false）
      data: gradeData(),
      symbol: 'rect',
      lineStyle: { width: 2, color: GRADE_COLOR, type: 'solid' },
      itemStyle: { color: GRADE_COLOR },
    });
  }
  return {
    color: [BRAND, GRADE_COLOR],
    legend: {
      top: 0,
      icon: 'roundRect',
      itemWidth: 14,
      itemHeight: 6,
      textStyle: { color: '#606266', fontSize: 12 },
    },
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(255,255,255,0.98)',
      borderColor: 'rgba(0,0,0,0.06)',
      borderWidth: 1,
      padding: [10, 14],
      textStyle: { color: '#25396f', fontSize: 12 },
      extraCssText: 'box-shadow:0 4px 16px rgba(0,0,0,0.10);border-radius:8px;',
      formatter: (params: Array<{ dataIndex: number }>) => {
        const p = points.value[params[0]?.dataIndex ?? 0];
        if (!p) return '';
        const tags: { text: string; color: string }[] = [];
        if (p.cycleId === props.currentCycleId) tags.push({ text: '当前周期', color: '#4D70CE' });
        if (p.archived) tags.push({ text: '已归档', color: '#E6A23C' });
        if (p.special) tags.push({ text: '特殊处理', color: '#E6A23C' });
        const tagLine = tags.length
          ? tags.map((t) => `<span style="color:${t.color}">【${t.text}】</span>`).join('') + '<br/>' : '';
        //历史档不在最新标尺内：保留事实名并标注断档原因
        const outside = hasGradeAxis.value && p.grade && !scale.some((s) => s.key === p.grade);
        const gradeLine = `最终等次：${p.gradeName ?? '—'}`
          + (outside ? '<span style="color:#e6a23c">（最新标准外，等次线断档）</span>' : '');
        return `<b>${p.cycleName}</b><br/>考核期间：${fmtDate(p.beginDate)} ~ ${fmtDate(p.endDate)}<br/>`
          + tagLine
          + `综合总分：<b>${scoreText(p.totalscore)}</b><br/>`
          + gradeLine
          + (p.rankNo != null ? `<br/>排名：第 ${p.rankNo} 名` : '');
      },
    },
    grid: { left: 48, right: 48, top: 40, bottom: 32, containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: points.value.map((p) => fmtMd(p.endDate)),
      axisLine: { lineStyle: { color: '#e4e7ed' } },
      axisTick: { show: false },
      axisLabel: { color: '#909399', fontSize: 11 },
    },
    yAxis,
    series,
  };
};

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
watch(() => props.view, () => {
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
.mhc-box { min-height: 300px; }
.mhc-chart { width: 100%; height: 300px; }
.mhc-empty {
  height: 300px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
