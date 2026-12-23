<template>
  <div class="pdc-box">
    <div class="pdc-ring">
      <div ref="chartEl" class="pdc-chart" />
      <!-- 中心文字用 HTML 绝对定位盖在圆心（echarts title 按文本框度量定位会偏），pointer-events 穿透不挡扇区点击/悬停 -->
      <div class="pdc-center">
        <b class="tnum">{{ centerText ?? total }}</b>
        <span v-if="centerSubtext">{{ centerSubtext }}</span>
      </div>
    </div>
    <div class="pdc-legend">
      <div v-for="(it, i) in items" :key="it.code ?? it.name" class="pdc-row"
        :class="{ clickable: drillable && it.value > 0 }"
        @click="onLegendClick(it)">
        <span class="dot" :style="{ background: colorOf(it, i) }"></span>
        <span class="nm">{{ it.name }}</span>
        <span class="va tnum">{{ it.value }}</span>
        <span class="pc tnum">{{ pct(it.value) }}%</span>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 门户通用环图（echarts 按需注册，替代原手写 SVG 虚线环）：
 * 左标准圆角扇形环（中心合计）＋右门户同款 HTML 图例（圆点/名称/值/百分比）。
 * 每档可自带 color，未带色时回退通用调色板；drillable 时图例与扇区均可点击下钻。
 * 零值档不画扇区但图例保留（满足"档位恒显、缺档为 0"）；全零由父级空态兜底，本件不 init。
 */
import { computed, onActivated, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { PieChart } from 'echarts/charts';
import { TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';

echarts.use([PieChart, TooltipComponent, CanvasRenderer]);

export interface DonutItem {
  /** 业务档码（如 CSTATE 2~7），下钻事件原样回传；无码场景用 name 兜底 */
  code?: string;
  name: string;
  value: number;
  /** 档位语义色；不给则按序回退 PALETTE */
  color?: string;
}

const props = withDefaults(defineProps<{
  items: DonutItem[];
  /** 中心小字（如"周期"/"在职"）；中心大字默认取各档合计 */
  centerSubtext?: string;
  /** 自定义中心大字（默认合计） */
  centerText?: string;
  /** 图例/扇区是否可点击下钻 */
  drillable?: boolean;
}>(), {
  centerSubtext: '',
  centerText: undefined,
  drillable: false,
});

const emit = defineEmits<{ (e: 'drill', item: DonutItem): void }>();

//通用多色调色板（与 chart_options PALETTE 同语言，无自定义色的维度环图按序取色）
const PALETTE = ['#4379c6', '#4fbe87', '#e6a23c', '#ef6d59', '#9b59b6', '#36cfc9', '#f1c40f', '#7f8fa6'];
const colorOf = (it: DonutItem, i: number) => it.color || PALETTE[i % PALETTE.length];

const total = computed(() => props.items.reduce((sum, it) => sum + (it.value || 0), 0));
const pct = (v: number) => (total.value ? Math.round((v / total.value) * 100) : 0);

const chartEl = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;
let resizeObserver: ResizeObserver | null = null;
let resizeRaf = 0;

const buildOption = (): echarts.EChartsCoreOption => ({
  tooltip: {
    trigger: 'item',
    formatter: '{b}<br/>{c} ({d}%)',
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
      radius: ['56%', '80%'],
      center: ['50%', '50%'],
      avoidLabelOverlap: true,
      itemStyle: { borderRadius: 4, borderColor: '#fff', borderWidth: 2 },
      label: { show: false },
      labelLine: { show: false },
      emphasis: { scaleSize: 6, itemStyle: { shadowBlur: 12, shadowColor: 'rgba(0,0,0,0.15)' } },
      data: props.items.map((it, i) => ({
        name: it.name,
        value: it.value,
        donutItem: it,
        itemStyle: it.color ? { color: it.color } : { color: PALETTE[i % PALETTE.length] },
      })),
    },
  ],
});

const renderChart = () => {
  if (!chartEl.value || total.value === 0) return;
  if (!chart) {
    chart = echarts.init(chartEl.value);
    //扇区点击下钻：数据项里挂了原始 DonutItem，回传给父级（与图例点击同口径）
    chart.on('click', (params) => {
      if (!props.drillable) return;
      const data = params.data as { donutItem?: DonutItem } | undefined;
      if (data?.donutItem && data.donutItem.value > 0) emit('drill', data.donutItem);
    });
  }
  chart.setOption(buildOption(), true);
};

const scheduleResize = () => {
  cancelAnimationFrame(resizeRaf);
  resizeRaf = requestAnimationFrame(() => chart?.resize());
};

const onLegendClick = (it: DonutItem) => {
  if (props.drillable && it.value > 0) emit('drill', it);
};

onMounted(() => {
  renderChart();
  if (chartEl.value) {
    resizeObserver = new ResizeObserver(scheduleResize);
    resizeObserver.observe(chartEl.value);
  }
  window.addEventListener('resize', scheduleResize);
});

//数据变化（含零→非零补初始化）：已实例化全量重绘，未实例化时补 init
watch(() => props.items, () => {
  if (!chart && total.value > 0) renderChart();
  else chart?.setOption(buildOption(), true);
}, { deep: true });

//keep-alive 切回时 canvas 可能需要重新适配容器尺寸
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
.pdc-box{display:flex;align-items:center;gap:14px;min-height:132px}
.pdc-ring{position:relative;width:132px;height:132px;flex:none}
.pdc-chart{width:100%;height:100%}
/* flex 列布局让 b/span 两行作为整体紧凑垂直居中（grid 会把两个子元素拆成两个格子上下平分高度，导致分家） */
.pdc-center{position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;
  gap:2px;text-align:center;pointer-events:none}
.pdc-center b{font-size:22px;line-height:26px;font-weight:800;color:#25396F}
.pdc-center span{font-size:11px;color:#909399}
.pdc-legend{flex:1;min-width:0;display:flex;flex-direction:column;gap:2px}
.pdc-row{display:flex;align-items:center;gap:7px;font-size:12px;color:#606266;height:24px;border-radius:6px;padding:0 4px}
.pdc-row.clickable{cursor:pointer}
.pdc-row.clickable:hover{background:#f5f7fa}
.pdc-row .dot{width:7px;height:7px;border-radius:50%;flex:none}
.pdc-row .nm{flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.pdc-row .va{font-weight:700;color:#25396F;min-width:28px;text-align:right}
.pdc-row .pc{color:#909399;width:34px;text-align:right}
</style>
