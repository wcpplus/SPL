<template>
  <div class="m-body">
    <template v-if="portalStore.hrSummary">
      <div class="m-date"><el-icon class="hi"><Calendar /></el-icon>{{ today }}</div>
      <!-- 初始化清单卡（v0.21 首次登录引导，全完成自动隐藏；窄屏纵排由组件内媒体查询处理） -->
      <Hr_init_checklist />
      <M_kpi_grid />
      <M_lane_strip />
      <M_hr_todo />
    </template>
    <div v-else v-loading="true" class="m-loading"></div>

    <!-- HR 门户列表弹窗（与 PC 同一批组件，窄屏适配在 portal_dialog.css 媒体查询内） -->
    <Hr_roster_dialog />
    <Hr_todo_dialog />
    <Hr_instance_dialog />
    <Hr_contract_dialog />
    <!-- 绩效考核组下钻：进行中周期只读列表（移动侧无办理入口，弹窗内提示操作请登录 PC 端） -->
    <Hr_perf_cycle_dialog readonly />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动 HR 驾驶舱组合层：KPI 横滑 + 生命周期横滑 + HR 待办（用户 2026-10-15 拍板三件套）。
 * 数据复用 portalStore.hrSummary（与 PC 同接口同口径）；图表/知识卡/消息 feed 等 PC 看板件不上移动。
 */
import { onMounted, watch } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { todayText } from '../../utils/format';
import M_kpi_grid from './m_kpi_grid.vue';
import Hr_init_checklist from '../../pc/hr/hr_init_checklist.vue';
import M_lane_strip from './m_lane_strip.vue';
import M_hr_todo from './m_hr_todo.vue';
import Hr_roster_dialog from '../../pc/hr/dialogs/hr_roster_dialog.vue';
import Hr_todo_dialog from '../../pc/hr/dialogs/hr_todo_dialog.vue';
import Hr_instance_dialog from '../../pc/hr/dialogs/hr_instance_dialog.vue';
import Hr_contract_dialog from '../../pc/hr/dialogs/hr_contract_dialog.vue';
import Hr_perf_cycle_dialog from '../../pc/hr/dialogs/hr_perf_cycle_dialog.vue';

defineOptions({ name: 'MHrCockpit' });
const portalStore = usePortalStore();
const taskRunStore = useTaskRunStore();
const today = todayText();

onMounted(() => portalStore.loadHr());
//快捷列表里办理完成：强制重取汇总，待办分组计数/KPI 即时同步（与 PC 同机制）
watch(() => taskRunStore.savedTick, () => portalStore.loadHr(true));
</script>
