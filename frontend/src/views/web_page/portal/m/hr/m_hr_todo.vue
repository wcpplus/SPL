<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico"><el-icon class="hi"><List /></el-icon></span>
      <h2>今日 HR 待办</h2>
      <span class="m-sec-more" @click="openTodo({ title: '当前待办' })">全部<el-icon class="hi"><ArrowRight /></el-icon></span>
    </div>
    <div class="m-todo-card">
      <template v-if="groups.length">
        <div v-for="g in groups" :key="g.group" class="m-todo-row" :class="{ 'm-todo-zero': g.count === 0 }"
          @click="openGroup(g)">
          <span class="m-todo-ico"><el-icon class="hi"><component :is="meta(g).icon" /></el-icon></span>
          <div class="m-todo-main">
            <div class="m-todo-title">{{ g.title }}</div>
            <div class="m-todo-sub">{{ meta(g).sub }}</div>
          </div>
          <span class="m-todo-cnt tnum">{{ g.count }}<small>{{ unitText(g.kind) }}</small></span>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
      </template>
      <div v-else class="m-todo-empty">暂无待处理事项</div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 移动 HR 视图待办分组（启用业务分组动态铺出，零项淡化仍可点）。
 * 分组下钻逻辑与 PC hr_todo_groups 完全一致：流程组→待办弹窗（portalType 后端直发）、
 * OTHER→otherOnly、合同组→合同弹窗、绩效组→进行中周期只读列表（操作引导 PC 端）。
 */
import { computed } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from '../../pc/hr/useHrDialogs';
import type { PortalTodoGroup, TodoKind } from '../../types/portal';

defineOptions({ name: 'MHrTodo' });
const portalStore = usePortalStore();
const { openTodo, openContract, openPerfCycle } = useHrDialogs();

/** 图标/副标题：取后端分组表下发值；OTHER/CONTRACT 兜底组与未配图标的自建组走前端兜底 */
interface GroupMeta { icon: string; sub: string }
const FALLBACK_META: Record<string, GroupMeta> = {
  OTHER: { icon: 'MoreFilled', sub: '其他审批流程待处理' },
  CONTRACT_EXPIRE: { icon: 'Calendar', sub: '员工合同 60 天内到期' },
  PERF: { icon: 'DataAnalysis', sub: '进行中的绩效考核周期' },
};
const meta = (g: PortalTodoGroup): GroupMeta => ({
  icon: g.icon || FALLBACK_META[g.group]?.icon || 'List',
  sub: g.note || FALLBACK_META[g.group]?.sub || '',
});
/** 单位文案：流程=件、合同=项、绩效周期=个（与 PC hr_todo_groups 同尺） */
const unitText = (kind: TodoKind): string =>
  kind === 'CONTRACT' ? '项' : kind === 'PERF' ? '个' : '件';

// 启用业务分组动态铺出（后端按分组表排序号下发，含 OTHER/合同兜底组）；零项行淡化但仍可点入下钻
const groups = computed<PortalTodoGroup[]>(
  () => portalStore.hrSummary?.todoGroups ?? [],
);

/** 流程组 → 全员待办弹窗（portalType 由后端随组直发）；其他组反选启用标签；合同组 → 快捷合同列表（30+60 天到期，在职口径）；
 *  绩效组 → 进行中周期只读列表弹窗（移动侧无办理入口，操作引导 PC 端，弹窗内 readonly 控制） */
const openGroup = (g: PortalTodoGroup) => {
  if (g.kind === 'CONTRACT') {
    openContract({ title: '合同到期（60 天内）', expireStatuses: ['2', '3'] });
    return;
  }
  if (g.kind === 'PERF') {
    openPerfCycle({ title: g.title });
    return;
  }
  if (g.group === 'OTHER') {
    openTodo({ title: g.title, otherOnly: true });
    return;
  }
  if (!g.portalType) {
    //后端下发的流程分组缺 portalType 时，不静默退化成"全部待办"
    console.warn('门户待办流程分组缺少 portalType，已忽略:', g.group);
    return;
  }
  openTodo({ title: g.title, portalType: g.portalType });
};
</script>
