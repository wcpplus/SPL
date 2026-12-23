<template>
  <div class="kpi-row">
    <div class="kpi kpi-lead" @click="openRoster({ title: '在职员工（含试用）', hrStatus: ['1', '2'] })">
      <span class="sq kpi-ico"><el-icon class="hi"><UserFilled /></el-icon></span>
      <span class="kpi-name">在职员工总数</span>
      <span class="kpi-num tnum">{{ kpi.activeTotal }}<small>人</small></span>
    </div>

    <div class="kpi" @click="openRoster({ title: '本月入职', preset: 'entryMonth' })">
      <span class="sq kpi-ico t-brand"><el-icon class="hi"><Briefcase /></el-icon></span>
      <span class="kpi-name">本月入职</span>
      <span class="kpi-num tnum">{{ kpi.entryThisMonth }}<small>人</small></span>
    </div>

    <div class="kpi" @click="openRoster({ title: '本月离职', preset: 'leaveMonth' })">
      <span class="sq kpi-ico t-brand"><el-icon class="hi"><SwitchButton /></el-icon></span>
      <span class="kpi-name">本月离职</span>
      <span class="kpi-num tnum">{{ kpi.leaveThisMonth }}<small>人</small></span>
    </div>

    <div class="kpi" @click="openInstance({ title: '转正待处理流程', portalType: 'regular' })">
      <span class="sq kpi-ico t-brand"><el-icon class="hi"><Medal /></el-icon></span>
      <span class="kpi-name">转正待处理<span class="rdot"></span></span>
      <span class="kpi-num tnum">{{ kpi.regularPending }}<small>件</small></span>
    </div>

    <div class="kpi" @click="openContract({ title: '合同到期（30 天内）', expireStatuses: ['2'] })">
      <span class="sq kpi-ico t-brand"><el-icon class="hi"><Document /></el-icon></span>
      <span class="kpi-name">合同到期-30天内<span class="rdot"></span></span>
      <span class="kpi-num tnum">{{ kpi.contractExpire30d }}<small>人</small></span>
    </div>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from './useHrDialogs';

defineOptions({ name: 'HrKpiRow' });
const portalStore = usePortalStore();
const { openRoster, openInstance, openContract } = useHrDialogs();
const kpi = computed(() => portalStore.hrSummary!.kpi);
</script>
