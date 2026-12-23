<template>
  <div class="m-body">
    <template v-if="portalStore.meSummary">
      <M_me_hero />
      <M_me_todo ref="todoRef" />
      <M_me_quick_start @started="applyRef?.reload()" />
      <!--我的绩效（移动只读版：仅考核结果入口），位置与 PC 工作台相对顺序一致-->
      <M_me_perf ref="perfRef" />
      <M_me_apply ref="applyRef" />
    </template>
    <div v-else v-loading="true" class="m-loading"></div>

    <!-- 我的申请快捷弹窗（复用 PC 件，窄屏规则全局继承；P6-9 待办二级弹窗废止） -->
    <Me_apply_dialog />

    <!-- 绩效直达办结窗：待办卡与我的绩效卡共用，统一挂组件树根；内部 teleport body，卸载时主动关防游离 -->
    <Perfconfirm_scheme_win ref="schemeWinRef" v-model="perfDialogs.state.scheme.visible"
      @changed="onPerfChanged" />
    <Perfetask_score_win ref="scoreWinRef" v-model="perfDialogs.state.score.visible"
      @changed="onPerfChanged" />
    <Perfetask_shared_score_win ref="sharedWinRef" v-model="perfDialogs.state.shared.visible"
      @changed="onPerfChanged" />
    <Perfconfirm_mine_result_win ref="resultWinRef" @closed="onResultClosed" />
    <!--申诉待办直达：分派窗已收窄屏宽度，处理窗沿用现有移动适配-->
    <Perfappeal_assign_win ref="appealReceiptWinRef" @changed="onPerfChanged" @closed="onAppealReceiptClosed" />
    <Perfappeal_receipt_drawer ref="appealReceiptDrawerRef" @closed="onAppealReceiptClosed" />
    <Perfappeal_handle_win ref="appealTaskWinRef" @changed="onPerfChanged" @closed="onAppealTaskClosed" />
    <!-- P6-9：点评面谈待办直达办结窗（P6-6 时移动端无办理入口，本批随待办上线并做窄屏适配） -->
    <Perfinterview_edit_win ref="interviewWinRef" @changed="onPerfChanged" @closed="onInterviewClosed" />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图组合层：hero（我的信息）+ 我的待办（流程＋绩效＋申诉）+ 快捷发起 + 我的绩效（只读）+ 我的申请。
 * 数据复用 portalStore.meSummary（与 PC 同接口同口径）；知识卡/消息 feed 不上移动（消息走头栏铃铛）。
 * 绩效弹窗接线与 PC me_workbench 同尺：usePerfDialogs 模块级单例、watch 开窗、changedTick 驱动重查、
 * 两个评价窗注册草稿脏检查供头栏切视图 guardSwitch 调用。
 */
import { onMounted, onUnmounted, ref, watch } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import M_me_hero from './m_me_hero.vue';
import M_me_todo from './m_me_todo.vue';
import M_me_quick_start from './m_me_quick_start.vue';
import M_me_perf from './m_me_perf.vue';
import M_me_apply from './m_me_apply.vue';
import Me_apply_dialog from '../../pc/me/dialogs/me_apply_dialog.vue';
import Perfconfirm_scheme_win from
  '@/views/back_console/perf/perfconfirm/components/perfconfirm_scheme_win.vue';
import Perfetask_score_win from
  '@/views/back_console/perf/perfetask/components/perfetask_score_win.vue';
import Perfetask_shared_score_win from
  '@/views/back_console/perf/perfetask/components/perfetask_shared_score_win.vue';
import Perfconfirm_mine_result_win from
  '@/views/back_console/perf/perfconfirm/components/perfconfirm_mine_result_win.vue';
import Perfappeal_assign_win from
  '@/views/back_console/perf/perfappeal/components/perfappeal_assign_win.vue';
import Perfappeal_receipt_drawer from
  '@/views/back_console/perf/perfappeal/components/perfappeal_receipt_drawer.vue';
import Perfappeal_handle_win from
  '@/views/back_console/perf/perfappeal/components/perfappeal_handle_win.vue';
import Perfinterview_edit_win from
  '@/views/back_console/perf/perfinterview/components/perfinterview_edit_win.vue';
import { usePerfDialogs } from '../../pc/perf/usePerfDialogs';

defineOptions({ name: 'MMeWorkbench' });
const portalStore = usePortalStore();
const taskRunStore = useTaskRunStore();
const perfDialogs = usePerfDialogs();
const todoRef = ref();
const applyRef = ref();
const perfRef = ref();
/** 绩效办结窗实例（openWin 驱动型弹窗的 ref） */
const schemeWinRef = ref();
const scoreWinRef = ref();
const sharedWinRef = ref();
const resultWinRef = ref();
const appealReceiptWinRef = ref();
const appealReceiptDrawerRef = ref();
const appealTaskWinRef = ref();
const interviewWinRef = ref();

/**本组件注册的脏检查器反注册句柄（卸载时只摘自己的，勿用 clearDirtyCheckers 误伤缓存中的 PC 工作台）*/
const unregisterCheckers: Array<() => void> = [];
onMounted(() => {
  portalStore.loadMe();
  //切视图不触发路由离开守卫，由适配层在头栏切换入口做脏检查；这里注册两个评价窗的草稿探测
  unregisterCheckers.push(
    perfDialogs.registerDirtyChecker(() => scoreWinRef.value?.isDirty?.() ?? false),
  );
  unregisterCheckers.push(
    perfDialogs.registerDirtyChecker(() => sharedWinRef.value?.isDirty?.() ?? false),
  );
  unregisterCheckers.push(
    perfDialogs.registerDirtyChecker(() => appealTaskWinRef.value?.isDirty?.() ?? false),
  );
});

/*---------------- 绩效弹窗 singleton 状态 → 组件实例接线（与 PC 工作台同尺） ----------------*/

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
//P6-9：点评面谈窗内部按登录身份自判办理/只读，宿主只传记录 ID（与 PC 工作台同尺）
watch(() => perfDialogs.state.interview.visible, (v) => {
  if (v) {
    interviewWinRef.value?.openWin(true, perfDialogs.state.interview.id);
  } else {
    interviewWinRef.value?.closeWin();
  }
});

/** 弹窗办结成功：适配层信号自增，待办卡/绩效卡各自 watch 重查 */
const onPerfChanged = () => perfDialogs.notifyChanged();

/** 结果窗自管 visible，内部关闭后回写 singleton，否则下次点入口状态无变化、watch 不触发导致“关后打不开” */
const onResultClosed = () => { perfDialogs.state.result.visible = false; };
const onAppealReceiptClosed = () => { perfDialogs.state.appealReceipt.visible = false; };
const onAppealTaskClosed = () => { perfDialogs.state.appealTask.visible = false; };
/** 点评面谈窗关闭后回写 singleton，防“关后打不开” */
const onInterviewClosed = () => { perfDialogs.state.interview.visible = false; };

/**头栏手动刷新：强刷汇总，待办/申请/绩效卡列表重查（待办卡内部同时刷流程＋绩效两段）*/
const reload = async () => {
  await portalStore.loadMe(true);
  todoRef.value?.reload();
  applyRef.value?.reload();
  perfRef.value?.reload();
};

//办理完成（全局 savedTick 广播）：强刷汇总，hero 待办/申请计数即时同步（待办列表自身已 watch 重查）
watch(() => taskRunStore.savedTick, () => portalStore.loadMe(true));

/* 移动页 v-if 切视图即真卸载（无 keep-alive）：关窗并反注册本组件的脏检查器，
   防模块级单例闭包累积；不清全局检查器，避免误伤 keep-alive 缓存中的 PC 工作台 */
onUnmounted(() => {
  perfDialogs.closeAll();
  unregisterCheckers.splice(0).forEach((unregister) => unregister());
});

defineExpose({ reload });
</script>
