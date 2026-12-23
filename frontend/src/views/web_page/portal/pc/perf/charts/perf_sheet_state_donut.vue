<template>
  <Portal_card icon="RefreshRight" title="考核表状态">
    <div v-loading="loading" class="sd-box">
      <Portal_donut_chart v-if="total" :items="items" center-subtext="考核表" />
      <div v-else-if="!loading" class="empty-mini" style="margin:auto;margin-top:0px;">暂无在途考核表</div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../../components/portal_card.vue';
import Portal_donut_chart, { type DonutItem } from '../../components/portal_donut_chart.vue';
import { SSTATE_DICT } from
  '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { SheetStateCount } from '../../../types/portal';

defineOptions({ name: 'PerfSheetStateDonut' });
const props = defineProps<{ states: SheetStateCount[]; loading?: boolean }>();

//表态语义色：待确认=琥珀、执行=绿、待评=中蓝、评价=紫、校准=青、公示/特殊=红、
//已发布=品牌深蓝（终态，与执行中的绿明确区分；待评价为浅一档中蓝 #4D70CE，深浅可辨）、跟踪完成=浅绿
const COLORS: Record<string, string> = {
  '1': '#E6A23C',
  '2': '#3FA46A',
  '3': '#4D70CE',
  '4': '#7C5CD6',
  '5': '#13B5B1',
  '6': '#F56C6C',
  '7': '#2B4A9C',
  '8': '#85CE61',
  '9': '#F56C6C',
};
const FALLBACK = '#909399';

const items = computed<DonutItem[]>(() =>
  props.states
    .filter((s) => s.count > 0)
    .map((s) => ({
      code: s.sstate,
      name: SSTATE_DICT[s.sstate]?.label ?? `状态${s.sstate}`,
      value: s.count,
      color: COLORS[s.sstate] ?? FALLBACK,
    })),
);
const total = computed(() => items.value.reduce((sum, it) => sum + it.value, 0));
</script>
<style scoped>
.sd-box { min-height: 220px; display: flex; align-items: center; }
.sd-box :deep(.pdc-box) { width: 100%; }
</style>
