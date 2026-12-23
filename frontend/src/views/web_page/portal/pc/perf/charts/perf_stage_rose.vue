<template>
  <Portal_card icon="PieChart" title="绩效阶段分布">
    <template #head>
      绩效阶段分布
      <span class="card-sub">南丁格尔玫瑰·半径表周期数</span>
    </template>
    <div v-loading="loading" class="rose-box">
      <template v-if="total">
        <div class="rose-ring">
          <div ref="chartEl" class="rose-chart" />
          <!-- 中心合计 HTML 叠层（echarts title 定位实测偏，沿用环图同方案） -->
          <div class="rose-center">
            <b class="tnum">{{ total }}</b>
            <span>在途周期</span>
          </div>
        </div>
        <div class="rose-legend">
          <div v-for="s in stages" :key="s.stage" class="lg-row"
            :class="{ clickable: s.count > 0 }" @click="onDrill(s)">
            <span class="dot" :style="{ background: COLORS[s.stage] }"></span>
            <span class="nm">{{ s.stageName }}</span>
            <span class="va tnum">{{ s.count }}</span>
            <span class="pc tnum">{{ pct(s.count) }}%</span>
          </div>
        </div>
      </template>
      <div v-else-if="!loading" class="empty-mini" style="margin:auto;margin-top:0px;">暂无进行中绩效周期</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { PieChart } from 'echarts/charts';
import { TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import Portal_card from '../../../components/portal_card.vue';
import type { PerfStage } from '../../../types/portal';

echarts.use([PieChart, TooltipComponent, CanvasRenderer]);

defineOptions({ name: 'PerfStageRose' });
/** 受控数据：吃 E5 summary 内嵌六档，组件自身不发请求 */
const props = defineProps<{ stages: PerfStage[]; loading?: boolean }>();
/** 点扇区/图例下钻：回传整档，由座舱联动周期平铺卡筛选（不开二级弹窗） */
const emit = defineEmits<{ (e: 'drill', stage: PerfStage): void }>();

//六档语义色（与 HR 环图同语言）：确认=琥珀、执行=蓝、评价=紫、校准=青、公示=红、发布=绿
const COLORS: Record<string, string> = {
  '2': '#E6A23C',
  '3': '#4D70CE',
  '4': '#7C5CD6',
  '5': '#13B5B1',
  '6': '#F56C6C',
  '7': '#3FA46A',
};

const total = computed(() => props.stages.reduce((sum, s) => sum + s.count, 0));
const pct = (v: number) => (total.value ? Math.round((v / total.value) * 100) : 0);

const chartEl = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRaf = 0;

const buildOption = (): echarts.EChartsCoreOption => ({
  tooltip: {
    trigger: 'item',
    formatter: '{b}<br/>{c} 个周期（{d}%）',
    backgroundColor: 'rgba(255,255,255,0.98)',
    borderColor: 'rgba(0,0,0,0.06)',
    borderWidth: 1,
    padding: [8, 12],
    textStyle: { color: '#25396f', fontSize: 12 },
    extraCssText: 'box-shadow:0 4px 16px rgba(0,0,0,0.10);border-radius:8px;',
  },
  series: [
    {
      type: 'pie',
      //南丁格尔玫瑰：半径随数值变化，比等角环图更有层次张力
      roseType: 'radius',
      radius: ['28%', '82%'],
      center: ['50%', '50%'],
      avoidLabelOverlap: true,
      itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
      label: { show: false },
      labelLine: { show: false },
      emphasis: { scaleSize: 6, itemStyle: { shadowBlur: 14, shadowColor: 'rgba(0,0,0,0.18)' } },
      data: props.stages
        .filter((s) => s.count > 0)
        .map((s) => ({
          name: s.stageName,
          value: s.count,
          stage: s,
          itemStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 1, 1, [
              { offset: 0, color: COLORS[s.stage] },
              { offset: 1, color: COLORS[s.stage] + 'BB' },
            ]),
          },
        })),
    },
  ],
});

const renderChart = () => {
  if (!chartEl.value || total.value === 0) return;
  if (!chart) {
    chart = echarts.init(chartEl.value);
    chart.on('click', (params) => {
      const data = params.data as { stage?: PerfStage } | undefined;
      if (data?.stage && data.stage.count > 0) emit('drill', data.stage);
    });
  }
  chart.setOption(buildOption(), true);
};

const scheduleResize = () => {
  cancelAnimationFrame(resizeRaf);
  resizeRaf = requestAnimationFrame(() => chart?.resize());
};

const onDrill = (s: PerfStage) => {
  if (s.count > 0) emit('drill', s);
};

onMounted(() => {
  renderChart();
  if (chartEl.value) {
    resizeObserver = new ResizeObserver(scheduleResize);
    resizeObserver.observe(chartEl.value);
  }
  window.addEventListener('resize', scheduleResize);
});
watch(() => props.stages, () => {
  if (!chart && total.value > 0) renderChart();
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
/* 父级 chart-row stretch 拉高等高时，卡片改 flex 列、内容区占满并垂直居中，避免底部留白 */
:deep(.card) {
  display: flex;
  flex-direction: column;
}
.rose-box { display: flex; align-items: center; gap: 14px; min-height: 220px; flex: 1; }
.rose-ring { position: relative; width: 220px; height: 220px; flex: none; }
.rose-chart { width: 100%; height: 100%; }
.rose-center { position: absolute; inset: 0; display: flex; flex-direction: column;
  align-items: center; justify-content: center; gap: 2px; pointer-events: none; }
.rose-center b { font-size: 26px; line-height: 30px; font-weight: 800; color: #25396F; }
.rose-center span { font-size: 11px; color: #909399; }
.rose-legend { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 4px; }
.lg-row { display: flex; align-items: center; gap: 8px; font-size: 12.5px; color: #606266;
  height: 28px; border-radius: 8px; padding: 0 6px; }
.lg-row.clickable { cursor: pointer; }
.lg-row.clickable:hover { background: #f5f7fa; }
.lg-row .dot { width: 8px; height: 8px; border-radius: 50%; flex: none; }
.lg-row .nm { flex: 1; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.lg-row .va { font-weight: 700; color: #25396F; min-width: 28px; text-align: right; }
.lg-row .pc { color: #909399; width: 40px; text-align: right; }
.card-sub { font-size: 11px; font-weight: 500; color: #909399; margin-left: 8px; }
</style>
