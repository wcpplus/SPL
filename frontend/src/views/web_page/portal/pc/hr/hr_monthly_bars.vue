<template>
  <Portal_card icon="TrendCharts" title="本月人事变动">
    <div class="bars">
      <div v-for="b in bars" :key="b.key" class="bar-col">
        <div class="bar-val tnum">{{ b.value }}</div>
        <div class="bar-track">
          <div class="bar-fill" :class="b.cls" :style="{ height: barH(b.value) + '%' }"></div>
        </div>
        <div class="bar-name">{{ b.name }}</div>
      </div>
    </div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import { usePortalStore } from '@/store/usePortalStore';

defineOptions({ name: 'HrMonthlyBars' });
const portalStore = usePortalStore();
const mc = computed(() => portalStore.hrSummary!.monthlyChanges);

const bars = computed(() => [
  { key: 'entry', name: '入职', value: mc.value.entry, cls: 'c-green' },
  { key: 'regular', name: '转正', value: mc.value.regular, cls: 'c-blue' },
  { key: 'transfer', name: '调岗', value: mc.value.transfer, cls: 'c-blue' },
  { key: 'leave', name: '离职', value: mc.value.leave, cls: 'c-red' },
]);
const maxV = computed(() => Math.max(...bars.value.map((b) => b.value), 1));
const barH = (v: number) => Math.max((v / maxV.value) * 100, v > 0 ? 6 : 0);
</script>
<style scoped>
.bars{display:flex;align-items:flex-end;justify-content:space-around;height:150px;padding-top:6px}
.bar-col{flex:1;display:flex;flex-direction:column;align-items:center;height:100%}
.bar-val{font-size:15px;font-weight:700;color:#25396F;margin-bottom:6px}
.bar-track{flex:1;width:26px;display:flex;align-items:flex-end;background:#F2F6FC;border-radius:8px;overflow:hidden}
.bar-fill{width:100%;border-radius:8px 8px 0 0;transition:height .3s}
.c-green{background:#3EA571}
.c-blue{background:#4D70CE}
.c-red{background:#D5543F}
.bar-name{font-size:12px;color:#909399;margin-top:8px}
</style>
