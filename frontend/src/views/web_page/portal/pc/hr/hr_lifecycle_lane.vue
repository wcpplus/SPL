<template>
  <div class="card lane-card">
    <div class="card-head">
      <h3><span class="h-ico"><el-icon class="hi"><Compass /></el-icon></span>员工全生命周期</h3>
      <span class="more">点击节点查看员工<el-icon class="hi"><ArrowRight /></el-icon></span>
    </div>
    <div class="lane">
      <div v-for="n in stages" :key="n.stage" class="lane-node" @click="go(n)">
        <div class="ln-ico"><el-icon class="hi"><component :is="ICON[n.stage]" /></el-icon></div>
        <div class="ln-name">{{ n.stageName }}</div>
        <div class="ln-sub">{{ n.monthOnly ? '本月' : SUB[n.stage] }}</div>
        <div class="ln-num tnum">{{ n.count }}</div>
      </div>
    </div>
    <div class="lane-note">
      人数取自任职台账与生命周期事件聚合，各阶段口径与员工管理列表共源；“未入职”不含管理员账号；“离职/退休”为当月发生，“离职员工库”为历史全量。
    </div>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from './useHrDialogs';
import type { LifecycleStage } from '../../types/portal';

defineOptions({ name: 'HrLifecycleLane' });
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
const SUB: Record<string, string> = {
  NOT_ONBOARD: '账号已建 · 未办入职',
  PROBATION: '试用中',
  REGULAR: '正式员工',
  ARCHIVED: '历史保留',
};

const go = (n: LifecycleStage) => {
  openRoster({
    title: `${n.stageName}员工`,
    hrStatus: n.statusCodes,
    preset: n.monthOnly ? 'leaveMonth' : undefined,
  });
};
</script>
