<template>
  <Portal_card :icon="icon" :title="title">
    <Portal_donut_chart v-if="total > 0" :items="donutItems" center-subtext="在职" />
    <div v-else class="empty-mini">暂无在职数据</div>
  </Portal_card>
</template>
<script setup lang="ts">
//档案维度分布环图（性别/学历共用）：数据由父级从 hrSummary 的 dist 传入；
//含"未填"桶时一并展示，让用户知道字段采集缺口
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import Portal_donut_chart, { type DonutItem } from '../components/portal_donut_chart.vue';
import type { DistItem } from '../../types/portal';

defineOptions({ name: 'HrDistDonut' });
const props = defineProps<{
  icon: string;
  title: string;
  items: DistItem[];
}>();

// 扁平化纯色环：蓝/绿/紫/青四色相 + 蓝绿浅阶（与序列结构环图同一语言，无红橙警戒色、无渐变）
const SEG_COLORS = ['#4D70CE', '#3FA46A', '#7E6BC4', '#3FA7D6', '#9EB1E3', '#8FCDA8'];

/**计数为 0 的选项不展示（环图与图例都跳过；未填桶为 0 同样隐藏），避免长图例空项占位 */
const shownItems = computed(() => props.items.filter((it) => it.count > 0));
const total = computed(() => shownItems.value.reduce((acc, it) => acc + it.count, 0));
const donutItems = computed<DonutItem[]>(() =>
  shownItems.value.map((it, i) => ({
    code: it.code,
    name: it.label,
    value: it.count,
    color: SEG_COLORS[i % SEG_COLORS.length],
  })),
);
</script>
