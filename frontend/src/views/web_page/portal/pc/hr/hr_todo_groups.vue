<template>
  <Portal_card icon="List" title="今日 HR 待办（全局）" more-text="全部待办" @more-click="goTodoCenter">
    <template v-if="groups.length">
      <div v-for="g in groups" :key="g.group" class="todo clickable" :class="{ 'todo-zero': g.count === 0 }" @click="openGroup(g)">
        <span class="sq t-brand" style="width:40px;height:40px">
          <el-icon class="hi" style="width:19px;height:19px"><component :is="meta(g).icon" /></el-icon>
        </span>
        <div class="todo-main">
          <div class="todo-title">{{ g.title }}</div>
          <div class="todo-sub">{{ meta(g).sub }}</div>
        </div>
        <span class="todo-cnt tnum">{{ g.count }}<small>{{ unitText(g.kind) }}</small></span>
        <span v-if="g.count > 0" class="pill" :class="pillClass(g.priority)">{{ priorityText(g.priority) }}</span>
        <a class="link-act" @click.stop="openGroup(g)">查看</a>
      </div>
    </template>
    <div v-else class="empty-mini">暂无待处理事项</div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import Portal_card from '../../components/portal_card.vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useHrDialogs } from './useHrDialogs';
import type { PortalTodoGroup, TodoKind, TodoPriority } from '../../types/portal';

defineOptions({ name: 'HrTodoGroups' });
const portalStore = usePortalStore();
const { openTodo, openContract, openPerfCycle } = useHrDialogs();

/** 图标/副标题：取后端分组表下发值；OTHER/CONTRACT/PERF 兜底组与未配图标的自建组走前端兜底 */
interface GroupMeta { icon: string; sub: string }
const FALLBACK_META: Record<string, GroupMeta> = {
  OTHER: { icon: 'MoreFilled', sub: '其他审批流程待处理' },
  CONTRACT_EXPIRE: { icon: 'Calendar', sub: '员工合同 60 天内到期' },
  PERF: { icon: 'DataAnalysis', sub: '进行中的绩效考核周期' },
};

/** 单位文案：流程=件、合同=项、绩效周期=个 */
const unitText = (kind: TodoKind): string =>
  kind === 'CONTRACT' ? '项' : kind === 'PERF' ? '个' : '件';
const meta = (g: PortalTodoGroup): GroupMeta => ({
  icon: g.icon || FALLBACK_META[g.group]?.icon || 'List',
  sub: g.note || FALLBACK_META[g.group]?.sub || '',
});

// 启用业务分组动态铺出（后端按分组表排序号下发，含 OTHER/合同兜底组）；零项行挂 todo-zero 淡化但仍可点入下钻
const groups = computed<PortalTodoGroup[]>(
  () => portalStore.hrSummary?.todoGroups ?? [],
);

const pillClass = (p: TodoPriority): string =>
  p === 'URGENT' ? 'pill-red' : p === 'IMPORTANT' ? 'pill-orange' : 'pill-blue';
const priorityText = (p: TodoPriority): string =>
  p === 'URGENT' ? '紧急' : p === 'IMPORTANT' ? '重要' : '一般';

const goTodoCenter = () => openTodo({ title: '当前待办' });

/** 流程组 → 全员待办弹窗（portalType 由后端随组直发）；其他组反选启用标签；合同组 → 快捷合同列表；绩效组 → 进行中周期列表 */
const openGroup = (g: PortalTodoGroup) => {
  if (g.kind === 'CONTRACT') {
    openContract({ title: '合同到期（60 天内）', expireStatuses: ['2', '3'] });
    return;
  }
  if (g.kind === 'PERF') {
    //绩效任务不进 FLOW_TASK，走 E4 独立周期弹窗（六档全量，单档下钻在环图图例）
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
