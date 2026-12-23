<template>
  <!--测试数据录入窗（R38 宿主壳）：环评=样本卡体/共评=通道分区体/引用=引用分体/事件记录=人级事件体，四类体装进同一弹窗。
      单组开窗（原 perfgroup_preview_win 测试弹窗/perftdata_ref_win 两路径合一）现统一附事件记录页=两页签形态；
      聚合组（含根组）开窗=顶部 tab 一组一页（环评=绿粗字/共评=绿常规字/引用=橙常规字区分类型，事件记录页保留紫点沉底并带条数），
      各页独立草稿（el-tabs 切换=显隐不卸载）、独立「存入测试数据」（按人整体覆盖语义随组走）。
      2026-12 卡片视觉统一：共评/引用/提取卡全部对齐环评样本卡（pte-* 共享主题，见本文件非 scoped 样式块）。-->
  <el-dialog v-model="isOpen" :title="title" width="880px" append-to-body
    :close-on-click-modal="false" class="farm-section-dialog perf-test-entry">
    <!--多页模式底部：一键存入全部页（各页内按钮只存当前页，避免误以为已全存）-->
    <template v-if="tabs.length > 1" #footer>
      <div class="gtw-footer">
        <span class="gtw-footer-hint">各页内的「存入测试数据」只存当前页；切页草稿不会丢失</span>
        <el-button type="success" style="margin-right: -4px;" :loading="savingAll" size="large" @click="saveAllGroups">
          全部保存 {{ tabs.length }} 页
        </el-button>
      </div>
    </template>
    <!--批模式：一组一页，el-tabs 非懒全挂载=切页不卸载、草稿常驻-->
    <el-tabs v-if="tabs.length > 1" v-model="activeTab" class="gtw-tabs">
      <el-tab-pane v-for="t in tabs" :key="t.groupId" :name="t.groupId">
        <template #label>
          <span class="gtw-tab" :class="`gtw-tab--${t.kind}`">
            <!--2026-12 拍板：不挂 tag，类型靠文字颜色/字重区分——环评=绿粗、共评=绿常规、引用=橙常规；
                事件页保留紫圆点。颜色字重显式挂在内层 span 上，不随 el-tabs 选中态变蓝/加粗-->
            <i v-if="t.kind === 'event'" class="gtw-dot event" />
            {{ t.kind === 'event' ? `${t.name} (${eventCount})` : t.name }}
          </span>
        </template>
        <Perf_test_eval_body v-if="t.kind === 'eval'" :ref="(el) => setBody(t.groupId, el)"
          @saved="onBodySaved" />
        <Perf_test_shared_body v-else-if="t.kind === 'shared'" :ref="(el) => setBody(t.groupId, el)"
          @saved="onBodySaved" />
        <Perf_test_event_body v-else-if="t.kind === 'event'" :ref="(el) => setBody(t.groupId, el)"
          @saved="onBodySaved" @count-change="onEventCount" />
        <Perf_test_ref_body v-else :ref="(el) => setBody(t.groupId, el)"
          @saved="onBodySaved" />
      </el-tab-pane>
    </el-tabs>
    <!--单组模式：无 tab 条，体即整窗（还原原两窗形态；存入即关窗）。
        带事件页时 tabs.length=2 自动走上侧页签模式，故事件体不会落到此分支，保留分支仅为防御-->
    <template v-else-if="tabs.length === 1">
      <Perf_test_eval_body v-if="tabs[0].kind === 'eval'" :ref="(el) => setBody(tabs[0].groupId, el)"
        @saved="onBodySaved" />
      <Perf_test_shared_body v-else-if="tabs[0].kind === 'shared'"
        :ref="(el) => setBody(tabs[0].groupId, el)" @saved="onBodySaved" />
      <Perf_test_event_body v-else-if="tabs[0].kind === 'event'"
        :ref="(el) => setBody(tabs[0].groupId, el)" @saved="onBodySaved"
        @count-change="onEventCount" />
      <Perf_test_ref_body v-else :ref="(el) => setBody(tabs[0].groupId, el)"
        @saved="onBodySaved" />
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//测试数据录入窗壳（R38）：tab 切组的一站式录入（聚合组/根组=子树全部评价组+引用组各一页）。
//体=perf_test_eval_body/perf_test_ref_body（原两窗逻辑原样迁体，单组路径行为/标题/e2e 锚点不变）；
//存入后关窗只发生在单组模式（e2e 既有口径），批模式存完留在原页便于逐页录完。
import { ref, computed, nextTick } from 'vue';
import type { ComponentPublicInstance } from 'vue';
import Perf_test_eval_body from './perf_test_eval_body.vue';
import Perf_test_ref_body from './perf_test_ref_body.vue';
import Perf_test_shared_body from './perf_test_shared_body.vue';
import Perf_test_event_body from './perf_test_event_body.vue';
import type { GitemNode, UnitNode, RefGroupView } from '../utils/perfproject';
import { makeEventTab, type EntryTab } from '../utils/perfTestEntry';
import type { TdataEvent } from '../utils/perfTdata';

const emit = defineEmits<{ saved: [] }>();

//EntryTab（一页=一组的录入配置）已收口到 utils/perfTestEntry.ts，测试抽屉与等次测试卡共用

const isOpen = ref(false);
const tabs = ref<EntryTab[]>([]);
const activeTab = ref('');
/**一键全存进行中（期间各体 saved 事件不向宿主冒泡，结束后统一刷新一次）*/
const savingAll = ref(false);
/**进标题的组名（单组=组名；批=聚合组名，页签名才是各子组）*/
const batchName = ref('');
/**锁定的被评人（人卡入口恒有；进标题）*/
const lockedPerson = ref('');
/**事件记录页当前条数（事件体 count-change 实时回传；开窗时按入参 events 初始化）*/
const eventCount = ref(0);
const onEventCount = (n: number): void => { eventCount.value = n; };
/**体实例收集（function ref；批模式非懒渲染=开窗即全挂载，逐体 init）*/
const bodies = new Map<string, ComponentPublicInstance | null>();
const setBody = (groupId: string, el: unknown) => {
  bodies.set(groupId, (el as ComponentPublicInstance) || null);
};

const title = computed(() => {
  const active = tabs.value.find((t) => t.groupId === activeTab.value);
  if (active?.kind === 'event') {
    return '事件记录-' + batchName.value + (lockedPerson.value ? ' · ' + lockedPerson.value : '');
  }
  if (active?.kind === 'ref') {
    const person = active.params.edit?.objkey || lockedPerson.value;
    return (active.params.edit ? '修改' : '录入') + '引用分-' + (active.name || '')
      + (person ? ' · ' + person : '');
  }
  const person = lockedPerson.value;
  return '录入测试数据-' + batchName.value + (person ? ' · ' + person : '');
});

/**存入回调：单组关窗（原两窗口径）；批模式留窗逐页续录；上层刷新数据*/
const onBodySaved = () => {
  if (savingAll.value) { return; }//全存流程统一在 saveAllGroups 收尾冒泡
  emit('saved');
  if (tabs.value.length <= 1) { isOpen.value = false; }
};

/**
 * 批模式一键全存：按 tab 序串行调各体 saveGroup（保留各体自己的确认弹窗与校验），
 * 任一被取消/失败即中断并跳到该分组；全部成功后统一刷新宿主并关窗。
 */
const saveAllGroups = async () => {
  if (savingAll.value) { return; }
  savingAll.value = true;
  try {
    //按组件实例去重：同一录入体即使被多个 tab 键引用，确认框与保存也只执行一次
    const invoked = new Set<object>();
    for (const t of tabs.value) {
      const body = bodies.get(t.groupId) as unknown as
        { saveGroup?: () => Promise<boolean> } | undefined;
      if (!body || invoked.has(body)) { continue; }
      invoked.add(body);
      const ok = await body?.saveGroup?.();
      if (!ok) {
        activeTab.value = t.groupId;//定位到未存入的分组，便于处理
        return;
      }
    }
    emit('saved');
    isOpen.value = false;
  } finally {
    savingAll.value = false;
  }
};

/**单组入口的事件页注入参数（person 为空=兜底手填入口，不附事件页）*/
interface EventCtx { tdataId: string; person: string; events: TdataEvent[] }

/**单组·评价组入口（原 openTestWin 签名尾部增 refViews 透传 R51、events 透传 2026-11-27、
 * skippedUnitIds 透传 7 型 skip 模拟回显）*/
const openTestWin = (name: string, items: GitemNode[], aggr: string, units: UnitNode[],
  ctx: { tdataId: string; groupId: string },
  personCtx?: { person: string; tickets: unknown[]; focus?: string; skippedUnitIds?: string[] },
  refViews?: RefGroupView[],
  events?: TdataEvent[]) => {
  batchName.value = name;
  lockedPerson.value = personCtx?.person || '';
  openTabs([{
    kind: 'eval', groupId: ctx.groupId, name,
    params: { items, aggr, units, ctx, personCtx, refViews },
  }], personCtx?.person ? { tdataId: ctx.tdataId, person: personCtx.person, events: events || [] } : undefined);
};

/**单组·引用组入口（原 perftdata_ref_win.openWin 签名原样，尾部增 events 透传）*/
const openRefWin = (name: string, refLines: { prokey: string; name: string; instaggr: string }[],
  ctx: { tdataId: string; groupId: string },
  edit?: { objkey: string; lines: Record<string, number[]> },
  events?: TdataEvent[]) => {
  batchName.value = name;
  lockedPerson.value = edit?.objkey || '';
  openTabs([{ kind: 'ref', groupId: ctx.groupId, name, params: { refLines, ctx, edit } }],
    edit?.objkey ? { tdataId: ctx.tdataId, person: edit.objkey, events: events || [] } : undefined);
};

/**批模式入口（R38）：聚合组/根组人卡「数据录入」——子树各叶组一页+事件记录页（list 已在 utils 拼好），person 全程锁定*/
const openBatchWin = (aggName: string, person: string, list: EntryTab[]) => {
  batchName.value = aggName;
  lockedPerson.value = person;
  openTabs(list);
};

/**单组·共评组入口（F7-S2）：每人每组合成票一张，体内部整体覆盖本人票、保留他人票；
 * units=评价人通道（按 RATABLEJSON 分工矩阵在体内分区，SHOWVALUEJSON 槽只读回显）*/
const openSharedWin = (name: string, items: GitemNode[], units: UnitNode[],
  ctx: { tdataId: string; groupId: string },
  personCtx: { person: string; sharedTickets: unknown[] },
  events?: TdataEvent[]) => {
  batchName.value = name;
  lockedPerson.value = personCtx.person;
  openTabs([{
    kind: 'shared', groupId: ctx.groupId, name,
    params: {
      items, units, ctx,
      personCtx: { person: personCtx.person, tickets: [], sharedTickets: personCtx.sharedTickets },
    },
  }], { tdataId: ctx.tdataId, person: personCtx.person, events: events || [] });
};

/**统一开窗：建 tabs→开窗→nextTick 逐体 init（批模式非懒渲染保证体已挂载）。
 *  按 groupId 去重：同一分组只保留一页，杜绝上游叶子重复导致的体实例/确认框双弹；
 *  eventCtx 存在时末尾附人级事件记录页（伪 id __event__，去重天然只留一页）。*/
const openTabs = (list: EntryTab[], eventCtx?: EventCtx) => {
  const full = eventCtx?.person
    ? [...list, makeEventTab(eventCtx.tdataId, eventCtx.person, eventCtx.events)]
    : list;
  const uniq = new Map<string, EntryTab>();
  for (const t of full) {
    if (!uniq.has(t.groupId)) { uniq.set(t.groupId, t); }
  }
  const dedup = [...uniq.values()];
  bodies.clear();
  tabs.value = dedup;
  //页签初始计数：开窗即显条数，后续由事件体 count-change 实时刷新
  eventCount.value = dedup.find((t) => t.kind === 'event')?.params.personCtx?.events?.length ?? 0;
  activeTab.value = dedup[0]?.groupId || '';
  isOpen.value = true;
  void nextTick(() => {
    for (const t of dedup) {
      const body = bodies.get(t.groupId);
      const init = (body as unknown as { init?: (p: unknown) => void })?.init;
      if (init) { init(t.params); }
    }
  });
};

defineExpose({ openTestWin, openRefWin, openBatchWin, openSharedWin });
</script>
<style scoped>
/*tab 条（灰画布上）：不挂 tag，类型靠文字颜色/字重区分——环评=绿粗、共评=绿常规、引用=橙常规；事件页=紫点+常规字*/
.gtw-tabs { --el-tabs-header-height: 36px; }
.gtw-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
/*显式颜色字重挂内层 span：覆盖 el-tabs 选中态的主题蓝/加粗与 hover 变色，切页签不改变类型色*/
.gtw-tab--eval {
  color: var(--el-color-success);
  font-weight: 700;
}
/*2026-12 共评视觉归并环评绿（与环评同色，靠常规字重区分）*/
.gtw-tab--shared {
  color: var(--el-color-success);
  font-weight: 400;
}
.gtw-tab--ref {
  color: var(--el-color-warning);
  font-weight: 400;
}
.gtw-tab--event {
  color: var(--el-text-color-primary);
  font-weight: 400;
}
/*事件记录页=人级非分组：按拍板保留紫色点（绩效域岗位紫同色 #7E6BC4）*/
.gtw-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}
.gtw-dot.event { background: #7E6BC4; }
/*批模式底部：范围说明+一键全存*/
.gtw-footer {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  width: 100%;
}
.gtw-footer-hint { font-size: 12px; color: var(--el-text-color-secondary); }
</style>

<style>
/*==================================================================================================
 * 测试录入窗卡片统一主题（2026-12）：共评/引用/数据提取卡全部对齐环评样本卡视觉。
 * 非 scoped 原因：子组件体（shared/ref 等）内部元素不带本壳 data-v，scoped 选不到；
 * 靠弹窗根类 .perf-test-entry 收口，不污染弹窗之外。
 * 视觉与 perf_test_eval_body.vue 的 .gt-card/.gt-card--extract/.gt-ext-* 同源，
 * 环评体类名被 e2e 锚定保留独立声明，调整时两边必须同步。
 *==================================================================================================*/
.perf-test-entry .pte-card {
  border: 1px solid var(--el-color-success-light-6);
  border-radius: 10px;
  padding: 10px 14px 12px;
  background-color: #fff;
}
/*数据提取型卡：蓝色左边条（对齐环评 .gt-card--extract）*/
.perf-test-entry .pte-card--extract {
  border: 1px solid var(--el-color-primary-light-5);
  border-left: 3px solid var(--el-color-primary);
}
.perf-test-entry .pte-card-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 10px;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--el-color-success-light-7);
}
/*卡头实心小标签：绿=人工录入，蓝=系统采集（对齐环评 .gt-card-tag）*/
.perf-test-entry .pte-card-tag {
  flex: none;
  font-size: 12px;
  font-weight: 700;
  color: #fff;
  background: var(--el-color-success);
  border-radius: 6px;
  padding: 2px 10px;
}
.perf-test-entry .pte-card-tag--sys {
  background: var(--el-color-primary);
}
/*卡身：统一左缩进（对齐环评 .gt-card-body）*/
.perf-test-entry .pte-card-body {
  padding: 10px 0 0 20px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
/*提取工具条（对齐环评 .gt-ext-toolbar）*/
.perf-test-entry .pte-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  margin: 8px 0;
  background: var(--el-fill-color-light);
  border-radius: 8px;
}
/*指标子卡（对齐环评 .gt-ext-card）*/
.perf-test-entry .pte-sub-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 8px;
}
.perf-test-entry .pte-sub-card:last-child {
  margin-bottom: 0;
}
.perf-test-entry .pte-sub-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.perf-test-entry .pte-sub-card-name {
  font-weight: 600;
}
/*值槽行（对齐环评 .gt-ext-slot*）*/
.perf-test-entry .pte-slot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.perf-test-entry .pte-slot-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--el-text-color-regular);
}
.perf-test-entry .pte-slot-key {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}
.perf-test-entry .pte-slot-count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.perf-test-entry .pte-slot-entry {
  min-width: 220px;
  text-align: right;
}
</style>
