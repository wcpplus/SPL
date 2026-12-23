<template>
  <Portal_card icon="PieChart" title="岗位序列结构">
    <Portal_donut_chart v-if="structure.items.length" :items="donutItems" center-subtext="在职" />
    <div v-else class="empty-mini">暂无岗位序列数据</div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import Portal_donut_chart, { type DonutItem } from '../components/portal_donut_chart.vue';
import { usePortalStore } from '@/store/usePortalStore';

defineOptions({ name: 'HrStructureDonut' });
const portalStore = usePortalStore();
const structure = computed(() => portalStore.hrSummary!.seriesStructure);

// 扁平化纯色环：蓝/绿/紫/青四色相 + 蓝绿浅阶（无红橙警戒色、无渐变）
const SEG_COLORS = ['#4D70CE', '#3FA46A', '#7E6BC4', '#3FA7D6', '#9EB1E3', '#8FCDA8'];

const donutItems = computed<DonutItem[]>(() =>
  structure.value.items.map((it, i) => ({
    code: it.seriesid,
    name: it.seriesname,
    value: it.count,
    color: SEG_COLORS[i % SEG_COLORS.length],
  })),
);
</script>
