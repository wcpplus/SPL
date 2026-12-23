<template>
  <div class="sp-fade">
    <template v-if="portalStore.meSummary">
      <!-- P3 后台嵌入态：page-head 由宿主（home_portal_embed 胶囊+刷新条）替代 -->
      <div v-if="!embedded" class="page-head">
        <div>
          <h1>我的工作台</h1>
          <div class="sub">待办 · 申请 · 档案 · 合同，一屏掌握</div>
        </div>
        <div class="ph-right">
          <span class="date-pill"><el-icon class="hi"><Calendar /></el-icon>{{ today }}</span>
          <Portal_refresh_button :loading="refreshing" :busy="isBusy" @refresh="onRefresh" />
        </div>
      </div>

      <Me_hero_card />

      <div class="cols">
        <div class="stack">
          <Me_todo_card ref="todoCardRef" />
          <Me_message_feed />
          <Me_know_card show-search />
        </div>
        <div class="stack">
          <Me_quick_start />
          <!--P6-4 我的绩效卡：按拍板插在快捷发起与我的合同之间-->
          <Me_perf_card ref="perfCardRef" />
          <Me_contract_card />
        </div>
      </div>
    </template>

    <!-- 员工视图快捷流程弹窗（不跳后台；P6-9 待办二级弹窗废止，全量清单走来路入口直跳后台菜单） -->
    <Me_apply_dialog />

    <!-- P6-4 绩效直达办结窗：两张卡共用，统一挂组件树根；内部 teleport body，停用时主动关防游离 -->
    <Perfconfirm_scheme_win ref="schemeWinRef" v-model="perfDialogs.state.scheme.visible"
      @changed="onPerfChanged" />
    <Perfetask_score_win ref="scoreWinRef" v-model="perfDialogs.state.score.visible"
      @changed="onPerfChanged" />
    <Perfetask_shared_score_win ref="sharedWinRef" v-model="perfDialogs.state.shared.visible"
      @changed="onPerfChanged" />
    <Perfcheckin_win v-model="perfDialogs.state.checkin.visible" :row="perfDialogs.state.checkin.row" />
    <Perfconfirm_mine_result_win ref="resultWinRef" @closed="onResultClosed" />
    <Perfappeal_mine_win ref="appealWinRef" @changed="onPerfChanged" @closed="onAppealClosed" />
    <!--申诉待办直达：受理分派与处理办案复用后台原窗口，办结信号仍走 changedTick 全场对账-->
    <Perfappeal_assign_win ref="appealReceiptWinRef" @changed="onPerfChanged" @closed="onAppealReceiptClosed" />
    <Perfappeal_receipt_drawer ref="appealReceiptDrawerRef" @closed="onAppealReceiptClosed" />
    <Perfappeal_handle_win ref="appealTaskWinRef" @changed="onPerfChanged" @closed="onAppealTaskClosed" />
    <Perfinterview_edit_win ref="interviewWinRef" @changed="onPerfChanged" @closed="onInterviewClosed" />
  </div>
</template>
<script setup lang="ts">
import { onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { todayText } from '../../utils/format';
import Portal_refresh_button from '../../components/portal_refresh_button.vue';
import Me_hero_card from './me_hero_card.vue';
import Me_todo_card from './me_todo_card.vue';
import Me_know_card from './me_know_card.vue';
import Me_message_feed from './me_message_feed.vue';
import Me_quick_start from './me_quick_start.vue';
import Me_perf_card from './me_perf_card.vue';
import Me_contract_card from './me_contract_card.vue';
import Me_apply_dialog from './dialogs/me_apply_dialog.vue';
import Perfconfirm_scheme_win from
  '@/views/back_console/perf/perfconfirm/components/perfconfirm_scheme_win.vue';
import Perfetask_score_win from
  '@/views/back_console/perf/perfetask/components/perfetask_score_win.vue';
import Perfetask_shared_score_win from
  '@/views/back_console/perf/perfetask/components/perfetask_shared_score_win.vue';
import Perfcheckin_win from
  '@/views/back_console/perf/perfconfirm/components/perfcheckin_win.vue';
import Perfconfirm_mine_result_win from
  '@/views/back_console/perf/perfconfirm/components/perfconfirm_mine_result_win.vue';
import Perfappeal_mine_win from
  '@/views/back_console/perf/perfappeal/components/perfappeal_mine_win.vue';
import Perfappeal_assign_win from
  '@/views/back_console/perf/perfappeal/components/perfappeal_assign_win.vue';
import Perfappeal_receipt_drawer from
  '@/views/back_console/perf/perfappeal/components/perfappeal_receipt_drawer.vue';
import Perfappeal_handle_win from
  '@/views/back_console/perf/perfappeal/components/perfappeal_handle_win.vue';
import Perfinterview_edit_win from
  '@/views/back_console/perf/perfinterview/components/perfinterview_edit_win.vue';
import { useMeDialogs } from './useMeDialogs';
import { usePerfDialogs } from '../perf/usePerfDialogs';
import { usePortalTodoBadge } from '../usePortalTodoBadge';
import { notifyMsgRefresh } from '@/hook/useMsgRefresh';

defineOptions({ name: 'MeWorkbench' });
/** P3 后台嵌入：隐藏 page-head，刷新/忙判定经 expose 交宿主刷新条 */
defineProps<{ embedded?: boolean }>();
const portalStore = usePortalStore();
const taskRunStore = useTaskRunStore();
const { state: meDialogState } = useMeDialogs();
const perfDialogs = usePerfDialogs();
/** 顶栏待办角标单例：本视图手动/定时刷新时同步重查，onMounted 兜底 start 覆盖嵌入态 */
const { reload: reloadTodoBadge, start: startTodoBadge } = usePortalTodoBadge();
const today = todayText();
/** 刷新反馈态：仅驱动按钮图标旋转，保证至少转满 MIN_VISIBLE 毫秒 */
const refreshing = ref(false);
const todoCardRef = ref();
const perfCardRef = ref();
/** 绩效办结窗实例（openWin 驱动型弹窗的 ref） */
const schemeWinRef = ref();
const scoreWinRef = ref();
const sharedWinRef = ref();
const resultWinRef = ref();
const appealWinRef = ref();
const appealReceiptWinRef = ref();
const appealReceiptDrawerRef = ref();
const appealTaskWinRef = ref();
const interviewWinRef = ref();
const MIN_VISIBLE = 600;
onMounted(() => {
  portalStore.loadMe();
  //嵌入态（无顶栏）兜底启动角标单例；正常态顶栏已启动，start 幂等
  startTodoBadge();
  //切视图不触发路由离开守卫，由适配层在切换入口做脏检查；这里注册两个评价窗的草稿探测
  perfDialogs.registerDirtyChecker(() => scoreWinRef.value?.isDirty?.() ?? false);
  perfDialogs.registerDirtyChecker(() => sharedWinRef.value?.isDirty?.() ?? false);
  perfDialogs.registerDirtyChecker(() => appealTaskWinRef.value?.isDirty?.() ?? false);
});

/*---------------- 绩效弹窗 singleton 状态 → 组件实例接线 ----------------*/

watch(() => perfDialogs.state.scheme.visible, (v) => {
  if (v && perfDialogs.state.scheme.row) schemeWinRef.value?.openWin(perfDialogs.state.scheme.row);
});
watch(() => perfDialogs.state.score.visible, (v) => {
  if (v && perfDialogs.state.score.row) scoreWinRef.value?.openWin(perfDialogs.state.score.row);
});
watch(() => perfDialogs.state.shared.visible, (v) => {
  if (v && perfDialogs.state.shared.row) {
    const r = perfDialogs.state.shared.row;
    sharedWinRef.value?.openWin(r, false, r.OBJNAME ?? '', r.GROUPNAME ?? '', r.CYCLENAME ?? '');
  }
});
watch(() => perfDialogs.state.result.visible, (v) => {
  if (v) {
    resultWinRef.value?.openWin(
      perfDialogs.state.result.cycleId,
      perfDialogs.state.result.cycleName,
    );
  } else {
    resultWinRef.value?.closeWin();
  }
});
watch(() => perfDialogs.state.appeal.visible, (v) => {
  if (v && perfDialogs.state.appeal.row) {
    appealWinRef.value?.openWinForCycle(perfDialogs.state.appeal.row);
  } else {
    appealWinRef.value?.closeWin();
  }
});
watch(() => perfDialogs.state.appealReceipt.visible, (v) => {
  const slot = perfDialogs.state.appealReceipt;
  if (v && slot.row) {
    if (slot.mode === 'track') {
      appealReceiptDrawerRef.value?.openWin(slot.row.appealId);
    } else {
      appealReceiptWinRef.value?.openWin(slot.row);
    }
  } else {
    appealReceiptWinRef.value?.closeWin();
    appealReceiptDrawerRef.value?.closeWin();
  }
});
watch(() => perfDialogs.state.appealTask.visible, (v) => {
  if (v && perfDialogs.state.appealTask.row) {
    appealTaskWinRef.value?.openWin(perfDialogs.state.appealTask.row);
  } else {
    appealTaskWinRef.value?.closeWin();
  }
});
watch(() => perfDialogs.state.interview.visible, (v) => {
  if (v) {
    //P6-8：窗内按登录身份自判办理/只读，宿主只传记录 ID
    interviewWinRef.value?.openWin(
      true,
      perfDialogs.state.interview.id,
    );
  } else {
    interviewWinRef.value?.closeWin();
  }
});

/** 弹窗办结成功：适配层信号自增，两张卡各自 watch 重查，这里不直接调卡方法避免双向耦合 */
const onPerfChanged = () => perfDialogs.notifyChanged();

/** 三个自管 visible 弹窗（结果/申诉/点评面谈）内部关闭后回写 singleton，
 *  否则 state 停在 true，下次点入口无状态变化、watch 不触发导致"关后打不开" */
const onResultClosed = () => { perfDialogs.state.result.visible = false; };
const onAppealClosed = () => { perfDialogs.state.appeal.visible = false; };
const onAppealReceiptClosed = () => { perfDialogs.state.appealReceipt.visible = false; };
const onAppealTaskClosed = () => { perfDialogs.state.appealTask.visible = false; };
const onInterviewClosed = () => { perfDialogs.state.interview.visible = false; };

/** 手动/定时刷新（无遮罩无提示） */
const onRefresh = async () => {
  if (refreshing.value) return;
  refreshing.value = true;
  const started = Date.now();
  try {
    await portalStore.loadMe(true);
    //待办卡列表、消息流/未读角标均独立加载（非 summary 一部分），汇总刷新后显式驱动
    todoCardRef.value?.reload();
    //顶栏待办角标同为自治单例，手动/定时刷新同步重查，保持与卡头胶囊数字一致
    reloadTodoBadge();
    perfCardRef.value?.reload();
    notifyMsgRefresh();
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    const wait = MIN_VISIBLE - (Date.now() - started);
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    refreshing.value = false;
  }
};
//定时自动刷新忙时判定：快捷申请弹窗、绩效办结窗或流程办理窗打开时跳过本轮
//（P6-9 待办二级弹窗废止，todo 槽已移除）
const isBusy = () => meDialogState.apply.visible
  || perfDialogs.isAnyOpen()
  || taskRunStore.isOpen;
//快捷列表里办理完成：重取汇总，待办计数即时同步
watch(() => taskRunStore.savedTick, () => portalStore.loadMe(true));

/* keep-alive 切走（菜单跳转）：teleport 到 body 的弹窗不会随页签隐藏，主动关；
   路由离开的草稿确认仍由评价窗 onBeforeRouteLeave 兜底，这里只做停用清理。
   注意：停用不清 dirtyCheckers——缓存重激活不重跑 onMounted，清了脏检查会失效 */
onDeactivated(() => {
  perfDialogs.closeAll();
});
/* v-if 销毁/路由彻底离开：关窗并卸载脏检查器，防模块级单例闭包累积引用旧实例 */
onUnmounted(() => {
  perfDialogs.closeAll();
  perfDialogs.clearDirtyCheckers();
});

defineExpose({ onRefresh, isBusy });
</script>
