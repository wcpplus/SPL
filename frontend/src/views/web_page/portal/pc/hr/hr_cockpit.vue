<template>
  <div class="sp-fade">
    <template v-if="portalStore.hrSummary">
      <!-- P3 后台嵌入态：page-head 由宿主（home_portal_embed 胶囊+刷新条）替代 -->
      <div v-if="!embedded" class="page-head">
        <div>
          <h1>HR 智能驾驶舱</h1>
          <div class="sub">人员全景 · 待办聚合 · 异动洞察</div>
        </div>
        <div class="ph-right">
          <span class="date-pill"><el-icon class="hi"><Calendar /></el-icon>{{ today }}</span>
          <Portal_refresh_button :loading="refreshing" :busy="isBusy" @refresh="onRefresh" />
          <button class="btn btn-ghost" @click="router.push('/system/hremproster')">
            <el-icon class="hi"><OfficeBuilding /></el-icon>员工管理
          </button>
          <button class="btn btn-primary" @click="startOnboard">
            <el-icon class="hi"><Promotion /></el-icon>发起入职
          </button>
        </div>
      </div>

      <!-- 初始化清单卡（v0.21 首次登录引导，全完成自动隐藏） -->
      <Hr_init_checklist />

      <Hr_kpi_row />

      <div class="hr-overview">
        <Hr_todo_groups class="hr-ov-todo" />
        <div class="hr-charts">
          <Hr_structure_donut />
          <Hr_trend_chart />
          <!-- D3 拍板：员工状态分布卡直接替换为绩效阶段分布（不保留原图），图例点击下钻周期列表 -->
          <Hr_perf_stage_pie ref="perfStageRef" @drill="openPerfStage" />
          <Hr_monthly_bars />
          <!--档案维度分布（性别/学历）：功能已就绪，暂时隐藏（2026-10-15 用户要求，恢复时取消注释即可；
              模板未配字段时后端下发 null，卡片自动隐藏；count=0 的选项前端不展示）
          <Hr_dist_donut v-if="portalStore.hrSummary.genderDist"
            icon="User" title="性别分布" :items="portalStore.hrSummary.genderDist" />
          <Hr_dist_donut v-if="portalStore.hrSummary.educationDist"
            icon="Reading" title="学历分布" :items="portalStore.hrSummary.educationDist" />-->
        </div>
      </div>

      <Hr_lifecycle_lane />

      <!-- 底部两列：知识库＋目标分解矩形树图（原"我的待办"卡 2026-12 下线后由目标图补位） -->
      <div class="grid-2 grid-stretch">
        <Me_know_card show-search />
        <Hr_target_treemap ref="targetTreemapRef" />
      </div>
    </template>

    <!-- HR 门户列表弹窗（不跳后台） -->
    <Hr_roster_dialog />
    <Hr_todo_dialog />
    <Hr_instance_dialog />
    <Hr_contract_dialog />
    <Hr_perf_cycle_dialog @changed="perfStageRef?.reload()" />

    <!-- 入职流程直启弹窗 -->
    <Flow_start_dialog ref="startDialogRef" @started="onFlowStarted" />
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { usePortalStore } from '@/store/usePortalStore';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { notifyMsgRefresh } from '@/hook/useMsgRefresh';
import { todayText } from '../../utils/format';
import Flow_start_dialog from '@/views/flowcenter/flowstart/components/flow_start_dialog.vue';
import type { StartableFlow } from '@/views/flowcenter/types';
import { useHrDialogs } from './useHrDialogs';
import Hr_kpi_row from './hr_kpi_row.vue';
import Hr_init_checklist from './hr_init_checklist.vue';
import Hr_todo_groups from './hr_todo_groups.vue';
import Hr_structure_donut from './hr_structure_donut.vue';
import Hr_trend_chart from './hr_trend_chart.vue';
import Hr_perf_stage_pie from './hr_perf_stage_pie.vue';
import Hr_monthly_bars from './hr_monthly_bars.vue';
// 暂隐卡（性别/学历分布，2026-10-15 走查）预留 import，恢复模板注释时即重新启用
// eslint-disable-next-line @typescript-eslint/no-unused-vars
import Hr_dist_donut from './hr_dist_donut.vue';
import Hr_lifecycle_lane from './hr_lifecycle_lane.vue';
import Hr_target_treemap from './hr_target_treemap.vue';
import Me_know_card from '../me/me_know_card.vue';
import Portal_refresh_button from '../../components/portal_refresh_button.vue';
import { usePortalTodoBadge } from '../usePortalTodoBadge';
import Hr_roster_dialog from './dialogs/hr_roster_dialog.vue';
import Hr_todo_dialog from './dialogs/hr_todo_dialog.vue';
import Hr_instance_dialog from './dialogs/hr_instance_dialog.vue';
import Hr_contract_dialog from './dialogs/hr_contract_dialog.vue';
import Hr_perf_cycle_dialog from './dialogs/hr_perf_cycle_dialog.vue';
import type { PerfStage } from '../../types/portal';

defineOptions({ name: 'HrCockpit' });
/** P3 后台嵌入：隐藏 page-head，刷新/忙判定经 expose 交宿主刷新条 */
defineProps<{ embedded?: boolean }>();
const router = useRouter();
const portalStore = usePortalStore();
const taskRunStore = useTaskRunStore();
const startDialogRef = ref();
const today = todayText();
const { state: hrDialogState, openPerfCycle } = useHrDialogs();

/** 环图图例下钻：带阶段档码与中文名开周期列表弹窗（标题随档变化） */
const openPerfStage = (s: PerfStage) => {
  openPerfCycle({ title: `${s.stageName}周期`, cstate: s.stage });
};
/** 刷新反馈态：仅驱动按钮图标旋转，保证至少转满 MIN_VISIBLE 毫秒，避免本地快接口一闪而过 */
const refreshing = ref(false);
const perfStageRef = ref();
const targetTreemapRef = ref();
/** 顶栏待办角标单例：手动/定时刷新时同步重查（办结广播由 hook 内部自接） */
const { reload: reloadTodoBadge, start: startTodoBadge } = usePortalTodoBadge();
const MIN_VISIBLE = 600;
onMounted(() => {
  portalStore.loadHr();
  //嵌入态（宿主不挂门户顶栏）由本视图兜底启动角标单例；正常态顶栏已启动，start 幂等
  startTodoBadge();
});
/** 手动/定时刷新入口（无遮罩无提示，反馈只有图标旋转） */
const onRefresh = async () => {
  if (refreshing.value) return;
  refreshing.value = true;
  const started = Date.now();
  try {
    await portalStore.loadHr(true);
    //顶栏"员工视图"待办角标为自治单例（非 hrSummary 一部分），汇总刷新后显式驱动重查
    reloadTodoBadge();
    //绩效阶段环图同为自治卡（E3 独立端点），手动刷新同步重查
    perfStageRef.value?.reload();
    //目标分解矩形树图同为自治卡，手动刷新同步重查
    targetTreemapRef.value?.reload();
    //同步重查顶栏未读消息角标
    notifyMsgRefresh();
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    const wait = MIN_VISIBLE - (Date.now() - started);
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    refreshing.value = false;
  }
};
//快捷列表里办理完成：强制重取汇总，待办分组计数/KPI 即时同步
watch(() => taskRunStore.savedTick, () => portalStore.loadHr(true));
/** 入职流程直启发起成功：强刷 HR 汇总（KPI/待办分组即时同步），消息角标一并刷新 */
const onFlowStarted = () => {
  portalStore.loadHr(true);
  notifyMsgRefresh();
};
//定时自动刷新忙时判定：HR 列表弹窗或流程办理窗打开时跳过本轮（组件内部 10 秒后重试）
const isBusy = () => hrDialogState.roster.visible || hrDialogState.todo.visible
  || hrDialogState.instance.visible || hrDialogState.contract.visible
  || hrDialogState.perfCycle.visible
  || taskRunStore.isOpen;

defineExpose({ onRefresh, isBusy });

/** 直启 onboard 流程：有唯一可发起的入职流程则原地弹窗，否则回退发起中心 */
const startOnboard = async () => {
  try {
    const resp = await farm2Request.submit(
      'api/flowstart/startable?portalType=onboard', RequestTypeEnum.get, null);
    const flow = resp.data as StartableFlow | null;
    if (flow?.flowkey) {
      startDialogRef.value?.openWin(flow);
      return;
    }
  } catch (msg) {
    notice.byError(typeof msg === 'string' ? msg : '暂无可发起的入职流程');
  }
  notice.byInfo('未配置您可发起的入职流程，请在发起中心选择');
  router.push('/system/flowcenter/flowstart');
};
</script>
