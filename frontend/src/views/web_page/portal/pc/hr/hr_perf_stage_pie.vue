<template>
  <Portal_card icon="PieChart" title="绩效阶段分布">
    <div v-loading="loading" class="pdc-wrap">
      <Portal_donut_chart v-if="total" :items="donutItems" center-subtext="周期" drillable
        @drill="onDrill" />
      <div v-else-if="!loading" class="empty-mini">暂无进行中绩效周期</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import Portal_donut_chart, { type DonutItem } from '../components/portal_donut_chart.vue';
import portalPerfService from '../../service/portalPerfService';
import type { PerfStage } from '../../types/portal';

defineOptions({ name: 'HrPerfStagePie' });
/** 图例/扇区下钻：抛出整档（档码＋中文名），由宿主组件开周期列表弹窗 */
const emit = defineEmits<{ (e: 'drill', stage: PerfStage): void }>();

//六档语义色：确认=琥珀、执行=品牌蓝、评价=绩效紫、校准=青、公示=红（注意力焦点）、发布=绿（完成态）
const COLORS: Record<string, string> = {
  '2': '#E6A23C',
  '3': '#4D70CE',
  '4': '#7C5CD6',
  '5': '#13B5B1',
  '6': '#F56C6C',
  '7': '#3FA46A',
};

//卡片自治加载 E3：独立端点、失败静默显空态，不拖垮 HR 主 summary（架构决策·故障隔离）
const loading = ref(false);
const stages = ref<PerfStage[]>([]);
const load = () => {
  loading.value = true;
  portalPerfService
    .hrPerfStage()
    .then((list) => {
      stages.value = list;
    })
    .catch(() => {
      stages.value = [];
    })
    .finally(() => {
      loading.value = false;
    });
};
onMounted(load);
/** 座舱手动刷新时显式驱动（同 me_perf_card 自治卡范式） */
defineExpose({ reload: load });

const total = computed(() => stages.value.reduce((sum, r) => sum + r.count, 0));
const donutItems = computed<DonutItem[]>(() =>
  stages.value.map((s) => ({ code: s.stage, name: s.stageName, value: s.count, color: COLORS[s.stage] })),
);
/** 通用环图回传 DonutItem，转回 E3 原始档位对象保持本卡对外契约不变 */
const onDrill = (item: DonutItem) => {
  const stage = stages.value.find((s) => s.stage === item.code);
  if (stage) emit('drill', stage);
};
</script>
<style scoped>
.pdc-wrap{min-height:132px}
</style>
