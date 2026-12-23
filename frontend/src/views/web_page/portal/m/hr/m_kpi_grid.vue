<template>
  <div class="m-kpi-grid">
    <div class="m-kpi m-kpi-lead" @click="openRoster({ title: '在职员工（含试用）', hrStatus: ['1', '2'] })">
      <span class="m-kpi-name">在职员工总数</span>
      <span class="m-kpi-num tnum">{{ kpi.activeTotal }}<small>人</small></span>
    </div>

    <div class="m-kpi" @click="openRoster({ title: '本月入职', preset: 'entryMonth' })">
      <span class="m-kpi-name">本月入职</span>
      <span class="m-kpi-num tnum">{{ kpi.entryThisMonth }}<small>人</small></span>
    </div>

    <div class="m-kpi" @click="openRoster({ title: '本月离职', preset: 'leaveMonth' })">
      <span class="m-kpi-name">本月离职</span>
      <span class="m-kpi-num tnum">{{ kpi.leaveThisMonth }}<small>人</small></span>
    </div>

    <div class="m-kpi" @click="openInstance({ title: '转正待处理流程', portalType: 'regular' })">
      <span class="m-kpi-name">转正待处理</span>
      <span class="m-kpi-num tnum">{{ kpi.regularPending }}<small>件</small></span>
    </div>

    <div class="m-kpi" @click="openContract({ title: '合同到期（30 天内）', expireStatuses: ['2'] })">
      <span class="m-kpi-name">合同到期-30天内</span>
      <span class="m-kpi-num tnum">{{ kpi.contractExpire30d }}<small>人</small></span>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 移动 HR 视图 KPI 紧凑栅格（首卡通栏横条 + 四卡 2×2，走查拍板：不滑动一屏全见）。
 * 五卡与点击下钻查询同 PC hr_kpi_row 完全一致（D1：全部可下钻）。
 */
import { computed } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from '../../pc/hr/useHrDialogs';

defineOptions({ name: 'MKpiGrid' });
const portalStore = usePortalStore();
const { openRoster, openInstance, openContract } = useHrDialogs();
const kpi = computed(() => portalStore.hrSummary!.kpi);
</script>
