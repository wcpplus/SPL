<template>
  <!--浮动容器：不占画布布局，定位到画布右侧垂直居中-->
  <div class="ftp">
    <!--收起：右边缘小把手（竖条+图标），点击展开-->
    <button v-if="collapsed" type="button" class="ftp-handle"
      title="试运行" @click="collapsed = false">
      <el-icon class="ftp-handle__icon"><VideoPlay /></el-icon>
      <span class="ftp-handle__text">试运行</span>
    </button>

    <!--展开：浮动卡片。首次拖动起 Teleport 到画布工作区（脱离轨道的 transform），
        absolute 定位按工作区坐标，四边不出工作区、不撑出滚动条-->
    <Teleport v-else :to="props.workareaEl || undefined" :disabled="!floating">
    <div ref="cardRef" class="ftp-card"
      :class="{ 'ftp-card--dragging': drag.active, 'ftp-card--floating': floating }"
      :style="floating
        ? { left: pos.left + 'px', top: pos.top + 'px' } : {}">
      <div class="ftp-head" @mousedown="onHeadDown">
        <div class="ftp-head__title">
          <el-icon><VideoPlay /></el-icon>
          <span>试运行</span>
        </div>
        <el-icon class="ftp-head__toggle" title="收起"
          @click="collapsed = true; stopPolling()"><Close /></el-icon>
      </div>

    <div class="ftp-body">
      <!--操作区：未开始→开始；运行中→办理/结束；完成→重新开始-->
      <div class="ftp-actions">
        <template v-if="!status">
          <el-button type="primary" size="small" icon="VideoPlay" class="ftp-btn"
            :loading="starting" @click="start">开始试运行</el-button>
          <div class="ftp-tip">基于当前画布图立即测试，无需发布；人工节点由你代位办理</div>
        </template>

        <template v-else>
          <!--当前待办（v0.10.0 多支路/v0.11.0 会签：每条一个按钮，各传各的任务 id）-->
          <el-button v-for="(task, idx) in status.currentTasks" :key="task.id"
            type="success" size="small" icon="EditPen"
            class="ftp-btn" @click="openTaskDialog(task.id)">
            办理{{ taskButtonLabel(task, idx) }}
          </el-button>

          <!--暂停在业务动作节点（多支路各一）→弹决策窗（模拟成功回写/失败/直接通过）-->
          <el-button v-for="action in status.awaitingActions" :key="action.nodeId"
            type="warning" size="small" :icon="Setting"
            class="ftp-btn" @click="openActionDecision(action)">
            指示业务动作（{{ action.nodeTitle }}）
          </el-button>

          <!--实例已结束（完成/异常）-->
          <el-button v-if="['2', '5'].includes(status.instanceState)" type="primary"
            size="small" icon="RefreshRight" class="ftp-btn" :loading="starting"
            @click="start">重新试运行</el-button>

          <el-button type="danger" size="small" plain icon="Delete" class="ftp-btn"
            :loading="cleaning" @click="cleanup">结束并清理</el-button>

          <!--自动节点后台执行中（无待办/待决动作）：呼吸提示，等待轮询到达下一人工节点/终态-->
          <div v-if="status.processing && !status.currentTasks.length
              && !status.awaitingActions.length"
            :class="['ftp-processing', { 'ftp-processing--retry': status.jobFailReason }]"
            role="status">
            <template v-if="status.jobFailReason">
              <el-icon class="ftp-processing__warnicon"><WarningFilled /></el-icon>
              <span>自动处理遇到错误，等待重试：{{ status.jobFailReason }}；持续失败将终止</span>
            </template>
            <template v-else>
              <el-icon class="is-loading"><Loading /></el-icon>
              <span>自动节点执行中…</span>
            </template>
          </div>

          <!--挂起在定时等待节点（可多个）：无待办、无活动作业，等扫描器到点自动推进-->
          <div v-for="timer in status.awaitingTimers" :key="timer.nodeId"
            class="ftp-timer-wait" role="status">
            <el-icon><Timer /></el-icon>
            <span>「{{ timer.nodeTitle }}」定时等待中，将于
              {{ dic.formatTime14(timer.triggerTime) }} 自动继续…</span>
          </div>

          <!--异常态：直显引擎留痕的失败原因（如选路失败/无候选人）-->
          <div v-if="status.instanceState === '5'" class="ftp-error" role="alert">
            <el-icon><CircleCloseFilled /></el-icon>
            <span>{{ status.errorMessage || '流程推进异常' }}</span>
          </div>

          <div class="ftp-tip" v-if="status.currentTasks.length">
            当前待办已派给你，点「办理」代位执行
          </div>
          <div class="ftp-tip" v-else-if="status.awaitingActions.length">
            业务动作已暂停，点「指示业务动作」选择成功回写、失败或直接通过
          </div>
          <div class="ftp-tip" v-else-if="status.awaitingTimers.length">
            流程挂起等待定时触发，无需操作；可用短延时（如 1 分钟）验证
          </div>
          <div class="ftp-tip" v-else-if="status.instanceState === '2'">
            流程已走完全部节点
          </div>
        </template>
      </div>

      <!--流转记录（唯一轨迹视图，默认收起展开懒加载；沿用经过路径的轻量行式样式，
          画布着色仍由 status.trail 驱动；AI 节点行内直达执行快照弹窗）-->
      <template v-if="lastInstanceId">
        <div class="ftp-ctx__bar" @click="toggleRecords">
          <span class="ftp-progress-title ftp-ctx__title">流转记录</span>
          <span class="ftp-ctx__ops">
            <el-icon v-if="recordsOpen" title="刷新" @click.stop="loadRecords">
              <RefreshRight />
            </el-icon>
            <el-icon>
              <ArrowUp v-if="recordsOpen" />
              <ArrowDown v-else />
            </el-icon>
          </span>
        </div>
        <div v-if="recordsOpen" v-loading="recordsLoading" class="ftp-ctx__body">
          <div v-for="(r, i) in records" :key="i" class="ftp-rec">
            <span class="ftp-rec__icon" :class="'ftp-rec__icon--' + recTone(r.action)">
              <el-icon><component :is="recIcon(r.action)" /></el-icon>
            </span>
            <span class="ftp-rec__label">
              {{ dic.recordActionName(r.action) }}
              <span class="ftp-rec__flow" v-if="r.fromNodeName || r.toNodeName">
                {{ r.fromNodeName }}<template v-if="r.fromNodeName && r.toNodeName"> → </template>{{ r.toNodeName }}
              </span>
              <!--AI 节点执行行：直达执行快照（原始返回/提取结果/修复级别/失败原因）-->
              <a v-if="r.aiSnapshotId" class="ftp-rec__ai"
                @click="openAiSnapshot(r.aiSnapshotId)">AI 结果</a>
            </span>
            <span class="ftp-rec__meta">{{ shortTime(r.ctime) }} {{ r.operatorName }}</span>
            <div v-if="r.comment" class="ftp-rec__comment">{{ r.comment }}</div>
          </div>
          <div v-if="!recordsLoading && !records.length" class="ftp-tip">暂无流转记录</div>
        </div>
      </template>

      <!--变量视图（分组与「选择变量」窗口一致：系统变量 + 各节点；会签内部数据另置末组）-->
      <template v-if="lastInstanceId">
        <div class="ftp-ctx__bar" @click="toggleVars">
          <span class="ftp-progress-title ftp-ctx__title">变量视图</span>
          <span class="ftp-ctx__ops">
            <el-icon v-if="varsOpen" title="刷新" @click.stop="loadVars">
              <RefreshRight />
            </el-icon>
            <el-icon>
              <ArrowUp v-if="varsOpen" />
              <ArrowDown v-else />
            </el-icon>
          </span>
        </div>
        <div v-if="varsOpen" v-loading="varsLoading" class="ftp-ctx__body">
          <template v-for="g in varsGrouped" :key="g.key">
            <div class="ftp-ctx__group">{{ g.label }}<span class="ftp-ctx__count">{{ g.rows.length }}</span></div>
            <div v-for="v in g.rows" :key="v.vkey" class="ftp-ctx__row">
              <div class="ftp-ctx__titleline">
                <span class="ftp-ctx__vname">{{ v.name || v.vkey }}</span>
                <el-tooltip v-if="v.name && v.name !== v.vkey" placement="top" trigger="click">
                  <template #content>{{ v.vkey }}</template>
                  <span class="ftp-ctx__key">{{ lastKeySeg(v.vkey) }}</span>
                </el-tooltip>
              </div>
              <span class="ftp-ctx__val">
                <template v-if="isDetailVar(v)">
                  <a class="ftp-ctx__link" @click="toggleVarExpand(v.vkey)">
                    共 {{ detailRowCount(v) }} 行（点击{{ expanded[v.vkey] ? '收起' : '展开' }}）
                  </a>
                  <pre v-if="expanded[v.vkey]" class="ftp-ctx__json">{{ prettyJson(v.vvalue) }}</pre>
                </template>
                <span v-else-if="!v.vvalue" class="ftp-ctx__empty">（空）</span>
                <template v-else>{{ v.vvalue }}</template>
              </span>
            </div>
          </template>
          <div v-if="!varsLoading && !vars.length" class="ftp-tip">
            暂无上下文变量
          </div>
        </div>
      </template>
    </div>
    </div><!--/.ftp-card-->
    </Teleport>

    <!--启动表单：复用发起弹窗的试运行模式（prepare 返回的表单树）-->
    <Flow_start_dialog ref="startFormDialogRef" @test-cancel="onStartFormCancel" />

    <!--办理：复用现有办理弹窗（与真实办理完全一致；组件自管开关，常驻一个实例反复 openWin）-->
    <Flow_task_dialog ref="taskDialogRef" @saved="onTaskSaved" />

    <!--业务动作决策：模拟成功回写/失败/直接通过-->
    <Test_action_decision ref="actionDecisionRef" @decided="onActionDecided" />

    <!--AI 执行快照（流转记录 AI 行内懒拉弹窗；端点=我发起归属）-->
    <Ai_snapshot_dialog ref="aiSnapshotRef" />
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, type Component } from 'vue';
import {
  ArrowDown, ArrowUp, CircleCheckFilled, CircleCloseFilled, Close,
  EditPen, Loading, Plus, Position, Promotion, RefreshRight, Setting, Timer, VideoPlay,
  WarningFilled,
} from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import Flow_task_dialog from '@/views/flowcenter/flowtask/components/flow_task_dialog.vue';
import Flow_start_dialog from '@/views/flowcenter/flowstart/components/flow_start_dialog.vue';
import Ai_snapshot_dialog from '@/views/flowcenter/components/ai_snapshot_dialog.vue';
import type { AiSnapshotData } from '@/views/flowcenter/components/ai_snapshot_dialog.vue';
import dic from '@/views/flowcenter/utils/dictinarys';
import Test_action_decision from './test_action_decision.vue';
import type {
  AwaitingAction, FlowContextVariable, FlowFormTree, TestStatus,
} from '@/views/flowcenter/types';

const props = defineProps<{
  defineid: string;
  /**流程名（启动表单弹窗标题用） */
  flowName: string;
  /**构造当前画布草稿（flowjson+nodes）：开始试运行时提交，保证测的是眼前的图 */
  buildDraft: () => { flowjson: string; nodes: unknown[] };
  /**画布实时节点（nodeid/nodetype/title/paras；变量树分组蓝本，与其他弹窗同源） */
  livenodes: () => unknown[];
  /**画布工作区元素（卡片拖动的定位容器与边界；卡片不超出此区域）*/
  workareaEl?: HTMLElement | null;
}>();
/**节点状态+经过路径+实际过边回显到画布（父级 flow_canvas 监听着色/描线）；空数组=清除 */
const emit = defineEmits<{
  (e: 'node-states', nodes: { id: string; state: string }[],
   trail: { id: string; state: string }[], pathEdges: string[]): void;
}>();

//默认收起，只在右侧保留竖向拉手；点击拉手展开
const collapsed = ref(true);

//---------------- 卡片拖动（标题栏 mousedown；首次拖动 Teleport 到 body，视口坐标） ----------------
const cardRef = ref<HTMLElement>();
/**是否已脱离轨道挂到 body（首次 mousedown 即置位，位置按当前 rect 无缝切换）*/
const floating = ref(false);
/**fixed 视口位置*/
const pos = reactive({ left: 0, top: 0 });
const drag = reactive({ active: false });
let startMX = 0, startMY = 0, startLeft = 0, startTop = 0;

/**点标题栏开始拖（右上角 X 除外）*/
const onHeadDown = (e: MouseEvent) => {
  if ((e.target as HTMLElement).closest('.ftp-head__toggle')) return;
  const el = cardRef.value;
  const container = props.workareaEl;
  if (!el || !container) return;
  const rect = el.getBoundingClientRect();
  const containerRect = container.getBoundingClientRect();
  if (!floating.value) {
    //按当前工作区内位置初始化，Teleport 切换无跳变
    pos.left = rect.left - containerRect.left;
    pos.top = rect.top - containerRect.top;
    floating.value = true;
  }
  drag.active = true;
  startMX = e.clientX;
  startMY = e.clientY;
  startLeft = pos.left;
  startTop = pos.top;
  window.addEventListener('mousemove', onHeadMove);
  window.addEventListener('mouseup', onHeadUp);
};
/**移动：工作区坐标，四边完全不超出画布工作区*/
const onHeadMove = (e: MouseEvent) => {
  const el = cardRef.value;
  const container = props.workareaEl;
  if (!el || !container) { return; }
  const w = el.offsetWidth;
  const h = el.offsetHeight;
  const wantLeft = startLeft + e.clientX - startMX;
  const wantTop = startTop + e.clientY - startMY;
  pos.left = Math.min(Math.max(wantLeft, 0), container.clientWidth - w);
  pos.top = Math.min(Math.max(wantTop, 0), container.clientHeight - h);
};
/**松绑：清理窗口监听*/
const onHeadUp = () => {
  drag.active = false;
  window.removeEventListener('mousemove', onHeadMove);
  window.removeEventListener('mouseup', onHeadUp);
};
const starting = ref(false);
const cleaning = ref(false);
const status = ref<TestStatus | null>(null);
//启动表单弹窗（试运行模式）
const startFormDialogRef = ref<InstanceType<typeof Flow_start_dialog>>();

/**开始 / 重新试运行：① prepare 建快照、取启动表单 → ② 弹启动表单窗 */
const start = () => {
  starting.value = true;
  farm2Request.submit(
    'api/flowstart/test/prepare?defineid=' + props.defineid,
    RequestTypeEnum.post, null, props.buildDraft())
    .then((response) => {
      const data = response.data as { snapshotId: string; form: FlowFormTree };
      pendingSnapshotId.value = data.snapshotId;
      //弹启动表单（复用发起弹窗的试运行模式）；提交后真正建实例
      startFormDialogRef.value?.openTestWin(
        { flowkey: '', name: props.flowName },
        data.form, submitStartForm);
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { starting.value = false; });
};

/**启动表单提交：调 test/start 建 DEBUG 实例并推进；成功后刷新状态（待办不自动弹窗，手动点「办理」） */
const submitStartForm = (formData: Record<string, unknown>) => {
  return farm2Request.submit('api/flowstart/test/start', RequestTypeEnum.post, null, {
    snapshotId: pendingSnapshotId.value,
    formData,
  }).then((response) => {
    lastInstanceId.value = (response.data as { id: string }).id;
    pendingSnapshotId.value = '';
    return loadStatus();
  }).then(() => {
    //变量视图默认展开：实例建成立即载入一次
    if (varsOpen.value) {
      loadVars();
    }
    //自动链异步：处理中 / 定时等待中开始轮询；若立即到待办/办结则不轮询
    //（定时挂起时 processing=false 又无待办，不补这口会首次拉完状态永不刷新）
    if (status.value?.processing || status.value?.awaitingTimers.length) {
      startPolling();
    }
    evaluatePolling();
  });
};

/**启动表单被取消（未提交）：丢弃准备阶段的测试快照 */
const onStartFormCancel = () => {
  if (pendingSnapshotId.value) {
    farm2Request.submit('api/flowstart/test/discard', RequestTypeEnum.post, null,
      { snapshotId: pendingSnapshotId.value }).catch(() => { });
    pendingSnapshotId.value = '';
  }
};

/**
 * 拉取试运行状态（画布着色回显 + 面板轨迹刷新；不自动弹办理窗）
 */
const loadStatus = () => {
  return farm2Request.submit(
    'api/flowstart/test/status?instanceId=' + (lastInstanceId.value || ''),
    RequestTypeEnum.get, null)
    .then(response => {
      status.value = response.data as TestStatus;
      //画布回显：节点状态着色 + 经过路径描线（nodes 无序但按 id 映射，无碍）
      emit('node-states', status.value?.nodes || [], status.value?.trail || [],
        status.value?.pathEdges || []);
    })
    .catch(() => { status.value = null; });
};

//---------------- 轮询（自动节点异步：处理中每秒拉状态，定时等待中降频 15s；到达人工/办结/失败停止） ----------------
let pollTimer: ReturnType<typeof setTimeout> | null = null;

/**当前轮询间隔：仅定时等待中（无活动作业、等扫描器到点）降频——DELAY 配几天时 1s 空转无意义 */
const pollInterval = () => (status.value?.awaitingTimers.length ? 15000 : 1000);

const scheduleNextPoll = () => {
  //先清旧计时器：调用方可能先 startPolling 再到本方法，防重复轮询
  if (pollTimer) {
    clearTimeout(pollTimer);
  }
  pollTimer = setTimeout(() => {
    pollTimer = null;
    loadStatus().then(evaluatePolling);
  }, pollInterval());
};

const startPolling = () => {
  if (pollTimer) {
    return;
  }
  scheduleNextPoll();
};

const stopPolling = () => {
  if (pollTimer) {
    clearTimeout(pollTimer);
    pollTimer = null;
  }
};

/**按当前状态决定继续轮询还是停止；停止时刷新展开的记录与变量 */
const evaluatePolling = () => {
  const s = status.value;
  if (!s) {
    stopPolling();
    return;
  }
  //活跃作业未跑完：绝不 settle——currentTasks 里此时可能只有【兄弟支路】的待办，
  //早停会漏掉本支路 worker 即将派单的任务（联调：第二级派单看似一步滞后、跨支路交替解锁）
  if (s.processing || s.awaitingTimers.length) {
    scheduleNextPoll();
    return;
  }
  //!processing：到待办/待决动作/终态/作业失败才是真 settled
  const settled = !!s.currentTasks.length || !!s.awaitingActions.length
    || ['2', '5'].includes(s.instanceState) || s.jobState === '3';
  if (settled) {
    stopPolling();
    if (recordsOpen.value) {
      loadRecords();
    }
    if (varsOpen.value) {
      loadVars();
    }
    return;
  }
  scheduleNextPoll();
};

/**人工动作（办理/决策）后的统一收尾：刷新状态，处理中则轮询 */
const afterHumanAction = () =>
  loadStatus().then(() => {
    if (status.value?.processing || status.value?.awaitingTimers.length) {
      startPolling();
    }
    evaluatePolling();
    if (varsOpen.value) {
      loadVars();
    }
    if (recordsOpen.value) {
      loadRecords();
    }
  });

/**准备阶段快照 id（尚未建实例）；实例 id*/
const pendingSnapshotId = ref('');
const lastInstanceId = ref('');

/**结束并清理：物理删除该试运行实例与测试快照 */
const cleanup = () => {
  stopPolling();
  cleaning.value = true;
  farm2Request.submit('api/flowstart/test/cleanup', RequestTypeEnum.post, null,
    { instanceId: lastInstanceId.value })
    .then(() => {
      status.value = null;
      lastInstanceId.value = '';
      floating.value = false;//回到轨道内原位
      vars.value = [];
      records.value = [];
      Object.keys(expanded).forEach(k => delete expanded[k]);
      emit('node-states', [], [], []);//清除画布着色与路径描线
      notice.bySuccess('试运行数据已清理');
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { cleaning.value = false; });
};

//---------------- 办理（复用办理弹窗） ----------------
const taskDialogRef = ref();
const openTaskDialog = (taskId: string) => {
  //弹窗组件常驻且自管开关：直接 openWin（可反复打开，修复“关闭后再点无反应”）
  taskDialogRef.value?.openWin(taskId);
};

/**办理按钮文案：会签同节点多票→第k/n票；不同节点→节点名；唯一→无后缀*/
const taskButtonLabel = (
  task: { nodeid: string }, idx: number): string => {
  const all = status.value?.currentTasks || [];
  if (all.length <= 1) return '';
  const sameNode = all.filter(t => t.nodeid === task.nodeid).length;
  if (sameNode > 1) {
    const k = all.slice(0, idx + 1).filter(t => t.nodeid === task.nodeid).length;
    return `（第 ${k}/${sameNode} 票）`;
  }
  const title = nodeTitle(task.nodeid);
  return title ? `（${title}）` : `（${task.nodeid}）`;
};

/**节点 id→标题（status.nodes 取；找不到退空）*/
const nodeTitle = (nodeid: string): string =>
  status.value?.nodes?.find(n => n.id === nodeid)?.title || '';

/**办理/转交完成：刷新状态（可能已推进到下一待办或办结；不自动弹下一窗）；
 * 上下文/流转记录开着则一并刷新 */
const onTaskSaved = () => afterHumanAction();

//---------------- 业务动作决策 ----------------
const actionDecisionRef = ref();
const openActionDecision = (awaiting: AwaitingAction) => {
  if (awaiting && lastInstanceId.value) {
    actionDecisionRef.value?.openWin(lastInstanceId.value, awaiting, awaiting.hasErrorEdge);
  }
};
/**决策提交并恢复推进：刷新状态（自动链处理中则轮询，可能到下一待办/又暂停/办结） */
const onActionDecided = () => afterHumanAction();

//---------------- 流转记录（内嵌面板；AI 行直达执行快照） ----------------
interface TimelineRow {
  action: string;
  ctime: string;
  comment: string | null;
  operatorName: string;
  fromNodeName: string | null;
  toNodeName: string | null;
  aiSnapshotId?: string;
}
const recordsOpen = ref(false);
const recordsLoading = ref(false);
const records = ref<TimelineRow[]>([]);

const toggleRecords = () => {
  recordsOpen.value = !recordsOpen.value;
  if (recordsOpen.value) {
    loadRecords();
  }
};

/**留痕动作图标（沿用原经过路径的图标风格：状态图标 + 语义色） */
const REC_ICONS: Record<string, { icon: Component; tone: string }> = {
  START: { icon: VideoPlay, tone: 'primary' },
  SUBMIT: { icon: EditPen, tone: 'success' },
  TRANSFER: { icon: Position, tone: 'warning' },
  APPEND: { icon: Plus, tone: 'warning' },
  AUTO: { icon: Promotion, tone: 'auto' },
  TIMER: { icon: Timer, tone: 'timer' },
  COMPLETE: { icon: CircleCheckFilled, tone: 'success' },
  ERROR: { icon: CircleCloseFilled, tone: 'danger' },
  CANCEL: { icon: CircleCloseFilled, tone: 'danger' },
};
const recIcon = (action: string): Component => (REC_ICONS[action] || REC_ICONS.AUTO).icon;
const recTone = (action: string): string => (REC_ICONS[action] || REC_ICONS.AUTO).tone;

/**时间短显示 HH:mm:ss（同日试运行，秒级看推进顺序足够） */
const shortTime = (ctime: string): string =>
  ctime && ctime.length >= 14
    ? ctime.substring(6, 8) + ':' + ctime.substring(8, 10) + ':' + ctime.substring(10, 12)
    : (ctime || '');

/**拉流转记录（我发起的详情接口，timeline 含 AI 快照关联 id） */
const loadRecords = () => {
  if (!lastInstanceId.value) return;
  recordsLoading.value = true;
  farm2Request.submit('api/flowmine/instance?id=' + lastInstanceId.value,
    RequestTypeEnum.get, null)
    .then(response => {
      records.value = ((response.data as { timeline?: TimelineRow[] }).timeline) || [];
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { recordsLoading.value = false; });
};

/**AI 快照弹窗（懒拉我发起归属端点） */
const aiSnapshotRef = ref<InstanceType<typeof Ai_snapshot_dialog>>();
const openAiSnapshot = (snapshotId: string) => {
  farm2Request.submit('api/flowmine/aisnapshot?id=' + snapshotId,
    RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as { ctime: string; snapshot: AiSnapshotData };
      aiSnapshotRef.value?.openWin(true, { ctime: data.ctime, snapshot: data.snapshot });
    })
    .catch((msg: string) => notice.byError(msg));
};

//---------------- 变量视图（默认展开；分组与变量树选择窗口一致） ----------------
const varsOpen = ref(true);
const varsLoading = ref(false);
const vars = ref<FlowContextVariable[]>([]);
/**明细变量（JSON 文本）的展开状态 */
const expanded = reactive<Record<string, boolean>>({});

/**变量树分组（分组蓝本；POST 画布实时模式，与「选择变量」窗口同源） */
interface VarGroupLite {
  key: string;
  label: string;
  children?: { key: string; label: string }[];
}
const varGroups = ref<VarGroupLite[]>([]);
const loadVarGroups = () =>
  farm2Request.submit('api/flownode/loadAllVars', RequestTypeEnum.post, null,
    { defineid: props.defineid, nodes: props.livenodes() })
    .then(response => { varGroups.value = (response.data as VarGroupLite[]) || []; })
    .catch(() => { });

/**会签批次聚合键的固定中文名（countersign.<node>.<mikey>.<leaf>） */
const CS_LEAF_TITLES: Record<string, string> = {
  total: '会签总人数',
  approveCount: '同意人数',
  rejectCount: '否决人数',
  votesJson: '投票快照',
};

/**
 * 会签内部键的中文名：
 * countersign.<nodeId>.<mikey>.<total/approveCount/rejectCount/votesJson> 取固定名；
 * countersign.<nodeId>.<taskId>.f.<原变量key> 取原字段中文名（每人填写值）。
 */
const csInternalName = (vkey: string, labelByKey: Map<string, string>): string => {
  const segs = vkey.split('.');
  if (segs[3] === 'f') {
    const fieldKey = segs.slice(4).join('.');
    return labelByKey.get(fieldKey) || fieldKey;
  }
  return CS_LEAF_TITLES[segs[3] || ''] || segs[3] || '';
};

/**key 取最后一段显示（完整 key 点击查看） */
const lastKeySeg = (vkey: string): string => {
  const segs = vkey.split('.');
  return segs[segs.length - 1];
};

/**带中文名的展示行 */
interface DisplayVar extends FlowContextVariable { name: string }
interface DisplayGroup { key: string; label: string; rows: DisplayVar[] }

/**
 * 变量按变量树分组归位：树内变量（sys/各节点）按 key 归组；
 * 会签内部数据 countersign.<nodeId>.* 直接归入所属节点组（node:<nodeId>）。
 */
const varsGrouped = computed<DisplayGroup[]>(() => {
  const keyToGroup = new Map<string, string>();
  const labelByKey = new Map<string, string>();
  for (const g of varGroups.value) {
    for (const c of g.children || []) {
      keyToGroup.set(c.key, g.key);
      labelByKey.set(c.key, c.label);
    }
  }
  const groups: DisplayGroup[] = varGroups.value.map(g =>
    ({ key: g.key, label: g.label, rows: [] }));
  const byKey = new Map(groups.map(g => [g.key, g]));
  const leftoversOther: DisplayVar[] = [];
  for (const v of vars.value) {
    let groupKey: string | undefined;
    let name: string;
    if (v.vkey.startsWith('countersign.')) {
      //第二段=所属节点 ID；名称按键形态解析
      groupKey = 'node:' + v.vkey.split('.')[1];
      name = csInternalName(v.vkey, labelByKey);
    } else {
      groupKey = keyToGroup.get(v.vkey);
      name = v.vname || labelByKey.get(v.vkey) || '';
    }
    const dv: DisplayVar = { ...v, name };
    const bucket = byKey.get(groupKey || '');
    if (bucket) {
      bucket.rows.push(dv);
    } else {
      leftoversOther.push(dv);//防御：理论上不会出现
    }
  }
  const result = groups.filter(g => g.rows.length);
  if (leftoversOther.length) {
    result.push({ key: '__other', label: '其他内部变量', rows: leftoversOther });
  }
  return result;
});

const toggleVars = () => {
  varsOpen.value = !varsOpen.value;
  if (varsOpen.value && !vars.value.length) {
    loadVars();
  }
};

const loadVars = () => {
  if (!lastInstanceId.value) return;
  varsLoading.value = true;
  farm2Request.submit(
    'api/flowstart/test/variables?instanceId=' + lastInstanceId.value,
    RequestTypeEnum.get, null)
    .then(response => {
      vars.value = (response.data as FlowContextVariable[]) || [];
      return loadVarGroups();//分组蓝本随值一并刷新
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { varsLoading.value = false; });
};

/**明细变量判定：S 型且值为 JSON 数组文本（明细行以 JSON 存 STRING） */
const isDetailVar = (v: FlowContextVariable): boolean =>
  v.vtype === 'S' && !!v.vvalue && v.vvalue.trim().startsWith('[');

const detailRowCount = (v: FlowContextVariable): number => {
  try { return JSON.parse(v.vvalue).length; } catch { return 0; }
};

const toggleVarExpand = (key: string) => { expanded[key] = !expanded[key]; };

const prettyJson = (raw: string): string => {
  try { return JSON.stringify(JSON.parse(raw), null, 2); } catch { return raw; }
};

onBeforeUnmount(() => {
  stopPolling();
  //卸载时若拖动未正常结束，防止窗口监听残留
  window.removeEventListener('mousemove', onHeadMove);
  window.removeEventListener('mouseup', onHeadUp);
});
</script>

<style scoped>
/*根容器：定位由画布右缘轨道（.canvas-right-rail）负责；这里只承载把手/卡片*/
.ftp {
  position: static;
}

/*收起：右边缘小把手（竖向小条）*/
.ftp-handle {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px 6px;
  border: 1px solid var(--el-border-color-light);
  border-right: none;
  border-radius: 8px 0 0 8px;
  background-color: var(--el-bg-color);
  box-shadow: -2px 2px 8px color-mix(in srgb, var(--el-text-color-primary) 8%, transparent);
  cursor: pointer;
  transition: background-color 0.15s ease;
}
.ftp-handle:hover {
  background-color: var(--el-color-primary-light-9);
}
.ftp-handle__icon {
  font-size: 16px;
  color: var(--el-color-primary);
}
.ftp-handle__text {
  writing-mode: vertical-rl;
  font-size: 12px;
  letter-spacing: 2px;
  color: var(--el-text-color-primary);
}

/*展开：浮动卡片（限高防长内容撑出屏幕；flex 列让 body 的滚动真正生效）*/
.ftp-card {
  display: flex;
  flex-direction: column;
  width: 320px;
  margin-right: 12px;
  max-height: calc(100vh - 110px);
  /*首次拖动后 Teleport 到 body：fixed 视口定位（脱离轨道 transform 容器）*/
  background-color: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  box-shadow: 0 6px 24px color-mix(in srgb, var(--el-text-color-primary) 12%, transparent);
  overflow: hidden;
}

/*头部（拖动把手：move 光标；拖中 grabbing 且禁止选中文本）*/
.ftp-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  background-color: var(--el-skc-theme-color);
  color: #ffffff;
  cursor: move;
}
.ftp-card--dragging {
  user-select: none;
}
.ftp-card--dragging .ftp-head {
  cursor: grabbing;
}
/*挂到画布工作区的浮动态：absolute 相对工作区定位，不出设计器范围*/
.ftp-card--floating {
  position: absolute;
  margin: 0;
  max-height: 100%;
  z-index: 20;
}
.ftp-head__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
}
.ftp-head__toggle {
  cursor: pointer;
  font-size: 14px;
}
.ftp-head__toggle:hover {
  color: #ffffff;
}

/*主体*/
.ftp-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
}
.ftp-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.ftp-btn {
  margin-left: 0;
}
/*异常原因提示条*/
.ftp-error {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  padding: 6px 8px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-color-danger);
  background-color: var(--el-color-danger-light-9);
  word-break: break-all;
}
.ftp-tip {
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}
/*自动节点处理中*/
.ftp-processing {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border-radius: 4px;
  font-size: 12px;
  color: var(--el-color-primary);
  background-color: var(--el-color-primary-light-9);
}
.ftp-processing .el-icon.is-loading {
  animation: ftp-spin 1s linear infinite;
}
/*有失败原因：整块转黄色警告（醒目，不再是灰色小字）*/
.ftp-processing--retry {
  align-items: flex-start;
  color: #b88230;
  background-color: #fdf6ec;
}
.ftp-processing__warnicon {
  margin-top: 1px;
  color: #e6a23c;
}
@keyframes ftp-spin {
  to {
    transform: rotate(360deg);
  }
}

/*区块头标题（流转记录/变量视图共用）：13px 主文字色，与下方 11px 组名拉开层级*/
.ftp-progress-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

/*流程上下文*/
.ftp-ctx__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 14px;
  padding: 7px 10px;
  border-radius: 6px;
  background-color: var(--el-fill-color);
  cursor: pointer;
  user-select: none;
}
.ftp-ctx__bar:hover {
  background-color: var(--el-fill-color-light);
}
.ftp-ctx__bar:hover .ftp-ctx__title {
  color: var(--el-color-primary);
}
.ftp-ctx__title {
  margin: 0;
}
.ftp-ctx__ops {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--el-text-color-secondary);
}
.ftp-ctx__ops .el-icon {
  cursor: pointer;
  font-size: 14px;
}
.ftp-ctx__ops .el-icon:hover {
  color: var(--el-color-primary);
}
.ftp-ctx__body {
  /*上下文可能非常长：独立滚动，操作按钮/经过路径保持可见*/
  max-height: 300px;
  overflow-y: auto;
  margin-top: 4px;
  padding-right: 4px;
}
.ftp-ctx__group {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 10px 0 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}
/*组内变量数量徽标*/
.ftp-ctx__count {
  min-width: 16px;
  padding: 0 5px;
  border-radius: 8px;
  background-color: var(--el-fill-color);
  font-size: 10px;
  font-weight: 500;
  line-height: 16px;
  text-align: center;
}
.ftp-ctx__row {
  /*轻卡片条目：变量名与值分行，key 独占一行完整显示，值缩进放下行（key 长度不可控，横向两列必截断）*/
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 6px;
  padding: 6px 8px;
  border-radius: 6px;
  background-color: var(--el-fill-color-light);
  font-size: 12px;
  transition: background-color 0.15s;
}
.ftp-ctx__row:hover {
  background-color: var(--el-fill-color);
}
/*标题行：中文名在前、key 紧随同一行（弱色等宽）*/
.ftp-ctx__titleline {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding-left: 9px;
}
.ftp-ctx__vname {
  font-size: 12.5px;
  color: var(--el-text-color-primary);
  line-height: 1.5;
}
.ftp-ctx__key {
  color: var(--el-text-color-secondary);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  line-height: 1.5;
  word-break: break-all;
  cursor: pointer;
}
.ftp-ctx__key:hover {
  color: var(--el-color-primary);
}
.ftp-ctx__val {
  padding-left: 9px;
  font-size: 12.5px;
  color: var(--el-text-color-primary);
  line-height: 1.5;
  word-break: break-all;
}
.ftp-ctx__empty {
  color: var(--el-text-color-placeholder);
}
.ftp-ctx__link {
  color: var(--el-color-primary);
  cursor: pointer;
}

/*流转记录条目（沿用原经过路径的轻量行式：状态图标+主文字+右侧时间/操作人）*/
.ftp-rec {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 5px 0;
  flex-wrap: wrap;
}
.ftp-rec__icon {
  display: inline-flex;
  font-size: 15px;
  align-self: center;
}
.ftp-rec__icon--primary { color: var(--el-color-primary); }
.ftp-rec__icon--success { color: var(--el-color-success); }
.ftp-rec__icon--warning { color: var(--el-color-warning); }
.ftp-rec__icon--danger { color: var(--el-color-danger); }
.ftp-rec__icon--auto { color: var(--el-color-primary-light-3); }
.ftp-rec__icon--timer { color: #13a4b4; }

/*定时等待提示：青色字+浅青底（等待是静默态，不做呼吸动画）*/
.ftp-timer-wait {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border-radius: 4px;
  font-size: 12px;
  color: #0e7f8c;
  background-color: #e6f7f9;
}
.ftp-rec__label {
  flex: 0 1 auto;
  min-width: 0;
  font-size: 13px;
  word-break: break-all;
}
.ftp-rec__flow {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.ftp-rec__ai {
  color: var(--el-color-primary);
  cursor: pointer;
  font-size: 12px;
  white-space: nowrap;
}
.ftp-rec__ai:hover {
  text-decoration: underline;
}
.ftp-rec__meta {
  margin-left: auto;
  flex-shrink: 0;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  white-space: nowrap;
}
.ftp-rec__comment {
  flex-basis: 100%;
  margin: 0 0 0 23px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
  word-break: break-all;
}
.ftp-ctx__json {
  margin: 4px 0 0;
  padding: 6px 8px;
  max-height: 180px;
  overflow: auto;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  background-color: var(--el-bg-color);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
