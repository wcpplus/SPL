<template>
  <div ref="chartRef" class="dashboard-chart"></div>
</template>

<script setup lang="ts">
import * as echarts from 'echarts/core';
import { BarChart, LineChart, PieChart, TreemapChart } from 'echarts/charts';
import {
  GraphicComponent,
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  // 矩形树图（知识分类分布）；echarts 按需引入，不注册会渲染空白并在控制台报错
  TreemapChart,
  GraphicComponent,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
]);

const props = defineProps<{
  option: echarts.EChartsCoreOption;
}>();

const chartRef = ref<HTMLDivElement | null>(null);
let chart: echarts.ECharts | null = null;

const render = () => {
  if (!chart || !props.option) return;
  chart.setOption(props.option, true);
};

const handleResize = () => chart?.resize();

onMounted(() => {
  if (!chartRef.value) return;
  chart = echarts.init(chartRef.value);
  render();
  window.addEventListener('resize', handleResize);
});

watch(
  () => props.option,
  () => render(),
  { deep: true }
);

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize);
  chart?.dispose();
  chart = null;
});
</script>

<style scoped>
.dashboard-chart {
  width: 100%;
  height: 100%;
  min-height: 200px;
}
</style>
