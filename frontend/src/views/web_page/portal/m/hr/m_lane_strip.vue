<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico"><el-icon class="hi"><Compass /></el-icon></span>
      <h2>员工生命周期</h2>
    </div>
    <div class="m-lane-card">
      <div v-for="n in stages" :key="n.stage" class="m-lane-item" @click="go(n)">
        <div class="m-ln-ico"><el-icon class="hi"><component :is="ICON[n.stage]" /></el-icon></div>
        <div class="m-ln-num tnum">{{ n.count }}</div>
        <div class="m-ln-name">{{ n.stageName }}<span v-if="n.monthOnly" class="m-ln-mo">本月</span></div>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 移动 HR 视图生命周期整卡五等分（走查拍板：不滑动一屏全见）。
 * 节点口径与点击下钻（openRoster hrStatus/preset）同 PC hr_lifecycle_lane 一致。
 */
import { computed } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from '../../pc/hr/useHrDialogs';
import type { LifecycleStage } from '../../types/portal';

defineOptions({ name: 'MLaneStrip' });
const { openRoster } = useHrDialogs();
const portalStore = usePortalStore();
const stages = computed<LifecycleStage[]>(() => portalStore.hrSummary!.lifecycle);

const ICON: Record<string, string> = {
  NOT_ONBOARD: 'CirclePlusFilled',
  PROBATION: 'Timer',
  REGULAR: 'UserFilled',
  LEAVE_THIS_MONTH: 'SwitchButton',
  ARCHIVED: 'Box',
};

const go = (n: LifecycleStage) => {
  openRoster({
    title: `${n.stageName}员工`,
    hrStatus: n.statusCodes,
    preset: n.monthOnly ? 'leaveMonth' : undefined,
  });
};
</script>
