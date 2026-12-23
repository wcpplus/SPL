<template>
  <Portal_card icon="TrendCharts" title="近 6 月入离职趋势">
    <!--类名不用 legend：portal.css 全局 .spl-portal .legend 是 column 竖排会覆盖 scoped 样式-->
    <div class="trend-legend">
      <span><i class="d d-blue"></i>入职</span>
      <span><i class="d d-gray"></i>离职</span>
    </div>
    <svg class="trend" viewBox="0 0 260 102" preserveAspectRatio="xMidYMid meet">
      <g>
        <line v-for="y in GRID" :key="'g'+y" :x1="PAD_L" :x2="W - 6" :y1="y" :y2="y"
          stroke="#EEF2F8" stroke-width="1" />
      </g>
      <path :d="area(entryPts)" fill="rgba(77,112,206,.10)" />
      <path :d="line(entryPts)" fill="none" stroke="#4D70CE" stroke-width="2"
        stroke-linecap="round" stroke-linejoin="round" />
      <path :d="line(leavePts)" fill="none" stroke="#8A94A6" stroke-width="2"
        stroke-linecap="round" stroke-linejoin="round" />
      <circle v-for="(p,i) in entryPts" :key="'e'+i" :cx="p.x" :cy="p.y" r="2.6" fill="#4D70CE" stroke="#fff" stroke-width="1" />
      <circle v-for="(p,i) in leavePts" :key="'l'+i" :cx="p.x" :cy="p.y" r="2.6" fill="#8A94A6" stroke="#fff" stroke-width="1" />
      <text v-for="(m,i) in labels" :key="'m'+i" :x="xAt(i)" :y="H - 6" text-anchor="middle"
        font-size="9" fill="#909399">{{ m }}</text>
    </svg>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import { usePortalStore } from '@/store/usePortalStore';

defineOptions({ name: 'HrTrendChart' });
const portalStore = usePortalStore();
const trend = computed(() => portalStore.hrSummary!.monthlyTrend);
const months = computed(() => trend.value.months);
//真接口月份为 yyyyMM（跨年安全），坐标轴统一取末两位展示；6 月窗口内无歧义
const labels = computed(() => months.value.map((m) => (m && m.length >= 6 ? m.slice(4, 6) : m)));

const W = 260;
const H = 102;
const PAD_L = 10;
const TOP = 14;
const BOTTOM = 20;
const GRID = [TOP + 8, TOP + 23, TOP + 38, TOP + 53];

const maxV = computed(() =>
  Math.max(...trend.value.entry, ...trend.value.leave, 1),
);
const xAt = (i: number) =>
  PAD_L + (i / Math.max(months.value.length - 1, 1)) * (W - PAD_L - 8);
const yAt = (v: number) =>
  TOP + (1 - v / maxV.value) * (H - TOP - BOTTOM);

const entryPts = computed(() => trend.value.entry.map((v, i) => ({ x: xAt(i), y: yAt(v) })));
const leavePts = computed(() => trend.value.leave.map((v, i) => ({ x: xAt(i), y: yAt(v) })));

const line = (pts: { x: number; y: number }[]) => {
  if (pts.length < 2) return '';
  let d = `M ${pts[0].x} ${pts[0].y}`;
  for (let i = 1; i < pts.length; i++) d += ` L ${pts[i].x} ${pts[i].y}`;
  return d;
};
const area = (pts: { x: number; y: number }[]) =>
  pts.length ? `${line(pts)} L ${pts[pts.length - 1].x} ${H - BOTTOM + 2} L ${pts[0].x} ${H - BOTTOM + 2} Z` : '';
</script>
<style scoped>
.trend-legend{display:flex;justify-content:space-between;font-size:12px;color:#606266;margin:-2px 0 4px;padding:0 6px}
.trend-legend .d{display:inline-block;width:8px;height:8px;border-radius:50%;margin-right:5px}
.d-blue{background:#4D70CE}.d-gray{background:#8A94A6}
.trend{width:100%;height:auto;display:block}
</style>
