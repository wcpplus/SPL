<template>
  <el-drawer v-model="visible" :title="isAdmin ? '实例详情 · 管理' : '实例详情'" :size="drawerSize" append-to-body
    class="fi-instance-drawer">
    <div v-loading="loadingFlag" class="fi-drawer-body">
      <!--管理操作栏（仅管理形态；按权限显隐；停止仅运行中、删除仅非运行中）-->
      <div v-if="isAdmin" class="fi-ops">
        <el-button v-if="detail.instance?.state === '1' && hasPerm('flowInstance.stop')" type="warning" plain
          icon="CircleClose" size="small" @click="onStop">停止实例</el-button>
        <el-button v-if="detail.instance && detail.instance.state !== '1' && hasPerm('flowInstance.del')" type="danger"
          plain icon="Delete" size="small" @click="onDelete">删除实例</el-button>
        <span class="fi-ops__hint" v-if="detail.instance?.state === '1' && hasPerm('flowInstance.del')">
          运行中实例须先停止再删除
        </span>
      </div>

      <!--办结结果（仅完成态；中性展示，不预设红绿）-->
      <div v-if="detail.instance?.state === '2'" class="fi-result">
        <el-icon class="fi-result__icon">
          <Finished />
        </el-icon>
        <div class="fi-result__text">
          <div class="fi-result__name">流程结果</div>
          <div class="fi-result__detail">{{ detail.instance.resulttext || '已到达结束节点' }}</div>
        </div>
        <div class="fi-result__time">{{ dic.formatTime14(detail.instance.endtime || '') }}</div>
      </div>

      <!--当前任务高亮卡（全形态；运行中且有待办时；执行人姓名+等待时长，快捷操作仅管理形态）-->
      <div v-if="detail.instance?.state === '1' && todoTasks.length" class="fi-current">
        <div class="fi-current__head">
          <el-icon class="fi-current__icon">
            <Loading />
          </el-icon>
          <span class="fi-current__title">当前任务：{{ currentNodeTitle }}</span>
          <span class="fi-current__wait">等待 {{ waitText }}</span>
        </div>
        <div class="fi-current__assignees">
          <span class="fi-current__label">执行人：</span>
          <!--纯文本展示（el-tag 盒高与文本行高体系不同，对齐反复踩坑；用户拍板去标签）-->
          <span class="fi-current__names">{{ assigneeNamesText }}</span>
          <!--大候选人集（如 ROLE 大角色）：截断显示，悬停看全部-->
          <el-tooltip v-if="todoTasks.length > 5" placement="top">
            <template #content>
              <div style="max-width: 280px; max-height: 200px; overflow: auto;">
                {{todoTasks.map(t => t.assigneeName || t.assigneekey).join('、')}}
              </div>
            </template>
            <span class="fi-current__more">+{{ todoTasks.length - 5 }}</span>
          </el-tooltip>
          <!--快捷操作仅管理形态（非管理形态下选岗/代位弹窗未挂载，靠权限门控会让管理员看到死按钮）-->
          <span v-if="isAdmin" class="fi-current__ops">
            <el-button v-if="hasPerm('flowInstance.append')" link type="primary" size="small"
              @click="openAppend(todoTasks[0])">追加指派</el-button>
            <el-button v-if="hasPerm('flowInstance.proxy')" link type="warning" size="small"
              @click="openProxy(todoTasks[0])">代位办理</el-button>
          </span>
        </div>
      </div>

      <!--基础信息-->
      <el-descriptions :column="descColumn" border size="small" class="fi-desc">
        <el-descriptions-item label="实例标题" :span="2">{{ detail.instance?.title }}</el-descriptions-item>
        <!--实例 ID 独占一行（32 位 UUID 较长；等宽字体便于核对，排查/报障时报号用）-->
        <el-descriptions-item label="实例ID" :span="2">
          <span class="fi-mono">{{ detail.instance?.id }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="流程标识">{{ detail.instance?.flowkey }}</el-descriptions-item>
        <el-descriptions-item label="流程名称">{{ detail.flowName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="dic.instanceStateType(detail.instance?.state || '')" size="small">
            {{ dic.instanceStateName(detail.instance?.state || '') }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="发起人">
          {{ detail.starterName || detail.instance?.starterkey }}
          <span class="fi-muted">（{{ detail.instance?.starterkey }}）</span>
        </el-descriptions-item>
        <el-descriptions-item label="发起时间">
          {{ dic.formatTime14(detail.instance?.ctime || '') }}
        </el-descriptions-item>
        <el-descriptions-item label="办结时间" :span="2">
          {{ detail.instance?.endtime ? dic.formatTime14(detail.instance.endtime) : '—' }}
        </el-descriptions-item>
      </el-descriptions>

      <!--流程附件（全形态；从变量行解析的实例全部附件，文件名+预览）-->
      <div v-if="detail.attachments && detail.attachments.length" class="fi-files">
        <div class="fi-files__title">流程附件</div>
        <span v-for="file in detail.attachments" :key="file.id" class="fi-files__item">
          <a :href="downloadUrl(file.id)" target="_blank" :title="file.title || file.filename">
            {{ file.title || file.filename }}
          </a>
          <el-button link type="primary" icon="View" title="预览"
            @click="previewFile(file.id)" />
        </span>
      </div>

      <el-tabs v-model="activeTab" class="fi-tabs">
        <!--流程进度（节点状态轨迹：完成/当前/未走/异常）-->
        <el-tab-pane label="流程进度" name="progress">
          <div class="fi-progress-switch">
            <el-radio-group v-model="progressView" size="small">
              <el-radio-button value="canvas">流程图</el-radio-button>
              <el-radio-button value="trail">文字轨迹</el-radio-button>
            </el-radio-group>
          </div>

          <!--流程图着色视图（done 绿/active 橙/error 红/未到灰 + 实际过边描绿）-->
          <Flow_progress_canvas v-if="progressView === 'canvas' && detail.flowjson" :flowjson="detail.flowjson"
            :nodes="detail.nodes || []" :path-edges="detail.pathEdges || []" />
          <el-empty v-if="progressView === 'canvas' && !detail.flowjson" description="暂无进度数据" :image-size="80" />

          <!--文字轨迹-->
          <ul class="fi-progress" v-if="progressView === 'trail' && detail.trail && detail.trail.length">
            <li v-for="node in detail.trail" :key="node.id" class="fi-node">
              <span class="fi-node__icon" :class="'fi-node__icon--' + node.state">
                <el-icon v-if="node.state === 'done'">
                  <CircleCheckFilled />
                </el-icon>
                <el-icon v-else-if="node.state === 'active'">
                  <Loading />
                </el-icon>
                <el-icon v-else-if="node.state === 'error'">
                  <CircleCloseFilled />
                </el-icon>
                <el-icon v-else>
                  <Clock />
                </el-icon>
              </span>
              <span class="fi-node__label" :class="{ 'fi-node__label--pending': node.state === 'pending' }">
                {{ node.title }}
              </span>
              <span v-if="node.assignees && node.assignees.length" class="fi-node__assignee">
                <!--大候选人集（如 ROLE 大角色）：截断显示，悬停看全部-->
                <template v-if="node.assignees.length <= 5">{{ node.assignees.join('、') }}</template>
                <el-tooltip v-else placement="top">
                  <template #content>
                    <div style="max-width: 280px; max-height: 200px; overflow: auto;">
                      {{ node.assignees.join('、') }}
                    </div>
                  </template>
                  {{ node.assignees.slice(0, 2).join('、') }} 等 {{ node.assignees.length }} 人
                </el-tooltip>
              </span>
              <!--join 等待汇合：余 k 条支路未到达-->
              <el-tag v-if="node.pendingBranches" size="small" type="success" effect="plain"
                class="fi-node__waitjoin">等待汇合·余 {{ node.pendingBranches }}</el-tag>
              <!--会签节点：本批 done/total-->
              <el-tag v-if="node.countersign?.total" size="small" type="warning"
                effect="plain" class="fi-node__waitjoin">
                会签 {{ node.countersign.done }}/{{ node.countersign.total }}
              </el-tag>
              <span class="fi-node__type">{{ nodeTypeLabel(node.type) }}</span>
            </li>
          </ul>
          <el-empty v-if="progressView === 'trail' && !(detail.trail && detail.trail.length)" description="暂无进度数据"
            :image-size="80" />
        </el-tab-pane>

        <!--流转记录-->
        <el-tab-pane label="流转记录" name="timeline">
          <el-timeline v-if="detail.timeline && detail.timeline.length > 0">
            <el-timeline-item v-for="(item, index) in detail.timeline" :key="index"
              :timestamp="dic.formatTime14(item.ctime)" placement="top" :color="dic.recordActionColor(item.action)">
              <div class="fi-tl-action">
                <el-tag size="small" effect="plain">{{ dic.recordActionName(item.action) }}</el-tag>
                <span class="fi-tl-operator">操作人：{{ item.operatorName }}</span>
              </div>
              <div class="fi-tl-nodes" v-if="item.fromNodeName || item.toNodeName">
                <span v-if="item.fromNodeName">{{ item.fromNodeName }}</span>
                <el-icon v-if="item.fromNodeName && item.toNodeName">
                  <ArrowRightBold />
                </el-icon>
                <span v-if="item.toNodeName">{{ item.toNodeName }}</span>
              </div>
              <div class="fi-tl-comment" v-if="item.comment">备注：{{ item.comment }}</div>
              <!--AI 节点执行行：懒拉执行快照（三种入口都可用，归属/权限在端点把守）-->
              <el-button v-if="item.aiSnapshotId" link type="primary" class="fi-tl-ai-btn"
                @click="openAiSnapshot(item.aiSnapshotId)">查看 AI 结果</el-button>
            </el-timeline-item>
          </el-timeline>
          <el-empty v-else description="暂无流转记录" :image-size="80" />
        </el-tab-pane>

        <!--任务（仅管理形态；待办行内：追加指派/代位办理）-->
        <el-tab-pane v-if="isAdmin" label="任务" name="tasks" lazy>
          <el-table :data="tasks" size="small" v-loading="tasksLoading">
            <el-table-column prop="nodeName" label="节点" min-width="110" show-overflow-tooltip />
            <el-table-column label="执行人" min-width="110">
              <template #default="scope">
                {{ scope.row.assigneeName || scope.row.assigneekey }}
                <span v-if="scope.row.assigneeName" class="fi-muted">（{{ scope.row.assigneekey }}）</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="scope">
                <el-tag size="small" :type="taskStateType(scope.row.state)">
                  {{ taskStateName(scope.row.state) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="创建时间" width="140">
              <template #default="scope">{{ dic.formatTime14(scope.row.ctime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="220" fixed="right">
              <template #default="scope">
                <template v-if="scope.row.state === '1'">
                  <el-button v-if="hasPerm('flowInstance.append')" link type="primary" size="small"
                    @click="openAppend(scope.row)">追加指派</el-button>
                  <el-button v-if="hasPerm('flowInstance.proxy')" link type="warning" size="small"
                    @click="openProxy(scope.row)">代位办理</el-button>
                </template>
                <!--已完成任务：办理快照（点开懒拉；历史任务/转交点开显示空态）-->
                <el-button v-else link type="primary" size="small" @click="openSnapshot(scope.row)">快照</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!--上下文变量（仅管理形态；敏感数据用户侧不开放；懒加载）-->
        <el-tab-pane v-if="isAdmin" label="上下文变量" name="vars" lazy>
          <div v-loading="varsLoading" class="fi-vars">
            <template v-if="bizVars.length">
              <div class="fi-vars__group">流程变量<span class="fi-vars__count">{{ bizVars.length }}</span></div>
              <div v-for="v in bizVars" :key="v.vkey" class="fi-vars__row">
                <div class="fi-vars__head">
                  <span class="fi-vars__key">{{ v.vname || v.vkey }}</span>
                  <span class="fi-vars__subkey">{{ v.vkey }}</span>
                </div>
                <div class="fi-vars__val" :title="v.vvalue">{{ v.vvalue || '（空）' }}</div>
              </div>
            </template>
            <template v-if="sysVars.length">
              <div class="fi-vars__group">系统变量<span class="fi-vars__count">{{ sysVars.length }}</span></div>
              <div v-for="v in sysVars" :key="v.vkey" class="fi-vars__row">
                <div class="fi-vars__head">
                  <span class="fi-vars__key">{{ v.vname || v.vkey }}</span>
                  <span class="fi-vars__subkey">{{ v.vkey }}</span>
                </div>
                <div class="fi-vars__val" :title="v.vvalue">{{ v.vvalue || '（空）' }}</div>
              </div>
            </template>
            <el-empty v-if="!varsLoading && !bizVars.length && !sysVars.length" description="暂无上下文变量"
              :image-size="80" />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!--追加指派·选人（多选；仅管理形态渲染）-->
    <Localuser_choose v-if="isAdmin" ref="userChooseRef" :chooseHandle="onAppendChosen" />
    <!--代位办理（apiBase 指向实例管理端点，无归属校验；自管开关常驻复用；仅管理形态渲染）-->
    <Flow_task_dialog v-if="isAdmin" ref="proxyDialogRef" api-base="api/flowinstance" @saved="onProxied" />
    <!--任务办理快照（仅管理形态·任务 tab；公共组件）-->
    <Task_snapshot_dialog v-if="isAdmin" ref="snapshotRef" />
    <Ai_snapshot_dialog ref="aiSnapshotRef" />
    <!--流程附件预览抽屉（通用模式：knowId 传空放通）-->
    <File_view_win ref="fileViewRef" />
  </el-drawer>
</template>

<script setup lang="ts">
/**
 * 流程实例详情抽屉（三页合一公共组件）：
 * mode=mine  我发起的（GET /api/flowmine/instance，归属=发起人）
 * mode=done  我已办的（GET /api/flowmine/done/detail，归属=办理人）
 * mode=admin 实例管理（GET /api/flowinstance/detail，无归属校验；
 *            独有：任务/上下文变量 tab、停止/删除、追加指派/代位办理）
 * 当前任务高亮卡三形态共用（数据随详情装配 currentTasks 返回；快捷操作仅管理形态渲染）。
 * 上下文变量含敏感业务数据，仅 admin 形态渲染（后端接口另有 flowInstance.query 权限把守）。
 */
import { computed, reactive, ref, watch } from 'vue';
import {
  ArrowRightBold, CircleCheckFilled, CircleCloseFilled, Clock, Finished, Loading,
} from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { usePermission } from '@/hook/usePermission';
import { useDeviceStore } from '@/store/useDeviceStore';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import Flow_task_dialog from '@/views/flowcenter/flowtask/components/flow_task_dialog.vue';
import Task_snapshot_dialog from './task_snapshot_dialog.vue';
import Ai_snapshot_dialog, { type AiSnapshotData } from './ai_snapshot_dialog.vue';
import Flow_progress_canvas from './flow_progress_canvas.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import dic from '../utils/dictinarys';
import type { FlowContextVariable } from '@/views/flowcenter/types';

type DetailMode = 'mine' | 'done' | 'admin';
const props = defineProps<{ mode: DetailMode }>();
const emit = defineEmits<{ (e: 'changed'): void }>();
const { hasPerm } = usePermission();

const isAdmin = computed(() => props.mode === 'admin');

// 移动专项：窄屏抽屉 100% 全屏（百分比宽度在手机上只剩一百多像素不可用）+ descriptions 单列
const deviceStore = useDeviceStore();
const drawerSize = computed(() =>
  deviceStore.isMobile ? '100%' : (isAdmin.value ? '50%' : '45%'));
const descColumn = computed(() => (deviceStore.isMobile ? 1 : 2));

interface TimelineItem {
  action: string;
  ctime: string;
  comment: string | null;
  operatorName: string;
  fromNodeName: string | null;
  toNodeName: string | null;
  /**AI 节点执行行：关联的快照 ID（懒拉「查看 AI 结果」） */
  aiSnapshotId?: string;
}
interface InstanceRow {
  id: string;
  title: string;
  flowkey: string;
  state: string;
  starterkey: string;
  currentnodeid?: string | null;
  ctime: string;
  endtime: string | null;
  resulttext?: string | null;
}
/**流程进度节点（后端 buildNodeState 口径） */
interface TrailNode {
  id: string;
  title: string;
  type: string;
  state: 'done' | 'active' | 'error' | 'pending';
  assignees?: string[];
  /**join 节点：尚未到达的支路数（>0=等待汇合中） */
  pendingBranches?: number;
  /**会签节点：本批进度 {mikey,total,done}*/
  countersign?: { mikey?: string; total?: number; done?: number };
}
interface InstanceDetail {
  instance: InstanceRow | null;
  timeline: TimelineItem[];
  starterName?: string;
  /**流程名称（定义中文名；版本/定义缺失时后端退 flowkey） */
  flowName?: string;
  trail?: TrailNode[];
  /**画布着色：版本图原文 + 全量节点状态 + 实际过边 */
  flowjson?: string | null;
  /**节点状态（后端返回 key=nodes） */
  nodes?: { id: string; state: string }[];
  pathEdges?: string[];
  /**实例附件清单（后端从变量行解析；id+标题+文件名） */
  attachments?: { id: string; title?: string; filename?: string; exname?: string }[];
  /**当前待办任务（详情装配自带，三形态通用；当前任务高亮卡数据源） */
  currentTasks?: CurrentTaskRow[];
}
/**当前待办任务行（轻量：仅卡片展示 + 快捷操作锚点所需字段） */
interface CurrentTaskRow {
  id: string;
  nodeid: string;
  nodeName?: string;
  assigneekey: string;
  assigneeName?: string;
  ctime: string;
}
interface TaskRow {
  id: string;
  nodeid: string;
  nodeName?: string;
  assigneekey: string;
  assigneeName?: string;
  state: string;
  ctime: string;
  donetime?: string | null;
}

const visible = ref(false);
const loadingFlag = ref(false);
const detail = reactive<InstanceDetail>({ instance: null, timeline: [] });
const activeTab = ref('progress');
/**「流程进度」tab 内视图：流程图着色 / 文字轨迹 */
const progressView = ref<'canvas' | 'trail'>('canvas');

const instanceId = ref('');
const tasks = ref<TaskRow[]>([]);
const tasksLoading = ref(false);
const vars = ref<FlowContextVariable[]>([]);
const varsLoading = ref(false);
/**变量 Tab 已加载标记（懒加载：首次激活才拉；停止实例后强制刷新） */
const varsLoaded = ref(false);

/**系统变量（sys.*）与业务流程变量分组展示 */
const sysVars = computed(() => vars.value.filter(v => v.vkey.startsWith('sys.')));
const bizVars = computed(() => vars.value.filter(v => !v.vkey.startsWith('sys.')));

/**当前待办任务（当前任务高亮卡 + 快捷操作锚点；详情装配自带，三形态通用） */
const todoTasks = computed(() => detail.currentTasks || []);
/**执行人姓名文本（前 5 人顿号连接；超出部分由 +N 悬停展示） */
const assigneeNamesText = computed(() =>
  todoTasks.value.slice(0, 5).map(t => t.assigneeName || t.assigneekey).join('、'));
/**当前节点标题（取待办任务自身的节点名，多支路多节点并列去重展示。
不用 trail active/currentnodeid 猜——多支路下 active 节点可能在已完成支路的下游，
与真实待办任务错位，曾出现"卡片显示业务流转、实际待办在人工表单2"） */
const currentNodeTitle = computed(() => {
  const names = [...new Set(todoTasks.value.map(t => t.nodeName || t.nodeid))];
  return names.join('、') || '—';
});
/**等待时长（最早待办创建至今；14 位时间 → 友好时长） */
const waitText = computed(() => {
  if (!todoTasks.value.length) return '';
  const earliest = todoTasks.value
    .map(t => t.ctime).filter(Boolean).sort()[0];
  if (!earliest || earliest.length !== 14) return '';
  const start = new Date(
    +earliest.slice(0, 4), +earliest.slice(4, 6) - 1, +earliest.slice(6, 8),
    +earliest.slice(8, 10), +earliest.slice(10, 12), +earliest.slice(12, 14));
  const mins = Math.max(0, Math.floor((Date.now() - start.getTime()) / 60000));
  if (mins < 60) return `${mins} 分钟`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours} 小时`;
  return `${Math.floor(hours / 24)} 天 ${hours % 24} 小时`;
});

const nodeTypeLabel = (type: string): string => ({
  START: '开始', USER_FORM: '人工', BIZ_ACTION: '业务动作', END: '结束',
} as Record<string, string>)[type] || type;

const taskStateName = (state: string): string =>
  ({ '1': '待办', '2': '已完成', '9': '作废' } as Record<string, string>)[state] || state;
const taskStateType = (state: string): 'warning' | 'info' | 'danger' =>
  state === '1' ? 'warning' : state === '9' ? 'danger' : 'info';

/**详情接口按形态分派（三种入口的归属校验各不相同，装配结构一致） */
const detailUrl = (id: string): string => {
  if (props.mode === 'mine') {
    return 'api/flowmine/instance?id=' + encodeURIComponent(id);
  }
  if (props.mode === 'done') {
    return 'api/flowmine/done/detail?instanceid=' + encodeURIComponent(id);
  }
  return 'api/flowinstance/detail?id=' + encodeURIComponent(id);
};

const openWin = (isOpen: boolean, id?: string) => {
  if (!isOpen) {
    visible.value = false;
    return;
  }
  visible.value = true;
  instanceId.value = id || '';
  activeTab.value = 'progress';
  progressView.value = 'canvas';
  varsLoaded.value = false;//变量 Tab 懒加载：首次激活才拉取
  loadDetail();
  if (isAdmin.value) {
    loadTasks();
  }
};

/**变量 Tab 懒加载：首次切到该 Tab 才请求（大多数浏览不打开它，省一拍） */
watch(activeTab, (tab) => {
  if (tab === 'vars' && !varsLoaded.value) {
    loadVars();
  }
});

const loadDetail = () => {
  loadingFlag.value = true;
  farm2Request.submit(detailUrl(instanceId.value), RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as InstanceDetail;
      detail.instance = data.instance;
      detail.timeline = data.timeline || [];
      detail.starterName = data.starterName;
      detail.flowName = data.flowName;
      detail.trail = data.trail || [];
      detail.flowjson = data.flowjson;
      detail.nodes = data.nodes || [];
      detail.pathEdges = data.pathEdges || [];
      detail.attachments = data.attachments || [];
      detail.currentTasks = data.currentTasks || [];
    })
    .catch((msg: string) => { notice.byError(msg); visible.value = false; })
    .finally(() => { loadingFlag.value = false; });
};

const loadTasks = () => {
  tasksLoading.value = true;
  farm2Request.submit('api/flowinstance/tasks?id=' + encodeURIComponent(instanceId.value),
    RequestTypeEnum.get, null)
    .then(response => { tasks.value = (response.data as TaskRow[]) || []; })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { tasksLoading.value = false; });
};

const loadVars = () => {
  varsLoading.value = true;
  farm2Request.submit('api/flowinstance/variables?id=' + encodeURIComponent(instanceId.value),
    RequestTypeEnum.get, null)
    .then(response => {
      vars.value = (response.data as FlowContextVariable[]) || [];
      varsLoaded.value = true;
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { varsLoading.value = false; });
};

defineExpose({ openWin });

//---------------- 流程附件 ----------------

const downloadUrl = (id: string) => farm2Request.getFullPath('api/files/download/' + id);
/**附件预览：file_view_win 通用模式（knowId 传空放通，转换中自带 SSE 进度） */
const fileViewRef = ref<InstanceType<typeof File_view_win>>();
const previewFile = (id: string) => fileViewRef.value?.openWin(id, '', true);

//---------------- 停止/删除（仅管理形态） ----------------

const onStop = () => {
  ElMessageBox.confirm(
    `确定停止实例「${detail.instance?.title}」吗？实例将置为已取消（终态），当前待办全部作废，不可恢复。`,
    '停止实例', { type: 'warning', confirmButtonText: '停止', cancelButtonText: '取消' })
    .then(() => {
      farm2Request.submit('api/flowinstance/stop', RequestTypeEnum.post, null,
        { id: instanceId.value })
        .then(() => {
          notice.bySuccess('实例已停止');
          loadDetail();
          loadTasks();
          if (varsLoaded.value) loadVars();//打开过变量 Tab 才同步刷新（防陈旧；未打开不预载）
          emit('changed');
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};

const onDelete = () => {
  ElMessageBox.confirm(
    `确定删除实例「${detail.instance?.title}」吗？实例及其任务、留痕、上下文变量将被物理删除，不可恢复。`,
    '删除实例', { type: 'error', confirmButtonText: '物理删除', cancelButtonText: '取消' })
    .then(() => {
      farm2Request.submit('api/flowinstance/del', RequestTypeEnum.post, null,
        { id: instanceId.value })
        .then(() => {
          notice.bySuccess('实例已删除');
          visible.value = false;
          emit('changed');
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};

//---------------- 追加指派/代位办理（仅管理形态） ----------------

const userChooseRef = ref();
/**追加指派锚定的源任务（取其节点） */
let appendTaskid = '';

const openAppend = (row: { id: string }) => {
  appendTaskid = row.id;
  userChooseRef.value?.openWin(true);
};

const onAppendChosen = (loginnames: string[]) => {
  if (!loginnames || loginnames.length === 0) return;
  farm2Request.submit('api/flowinstance/append', RequestTypeEnum.post, null,
    { taskid: appendTaskid, userkeys: loginnames })
    .then(() => {
      notice.bySuccess('已追加指派');
      loadDetail();//卡片数据源在详情装配里，须同步刷新
      loadTasks();
      emit('changed');
    })
    .catch((msg: string) => notice.byError(msg));
};

const proxyDialogRef = ref();
const openProxy = (row: { id: string }) => {
  proxyDialogRef.value?.openWin(row.id);
};

/**任务快照查看（管理端·任务 tab；大字段不随行走，点开懒拉管理端端点） */
const snapshotRef = ref();
const openSnapshot = (row: TaskRow) => {
  farm2Request.submit('api/flowinstance/tasksnapshot?taskid=' + encodeURIComponent(row.id),
    RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as { snapshot: string };
      snapshotRef.value.openWin(true, {
        title: detail.instance?.title || '',
        nodeName: row.nodeName || row.nodeid,
        donetime: row.donetime || '',
        snapshot: data.snapshot,
      });
    })
    .catch((msg: string) => notice.byError(msg));
};

/**AI 快照懒拉：端点按形态分派（admin=flowinstance，mine/done=flowmine；归属/权限在端点把守） */
const aiSnapshotRef = ref<InstanceType<typeof Ai_snapshot_dialog>>();
const openAiSnapshot = (snapshotId: string) => {
  const endpoint = props.mode === 'admin'
    ? 'api/flowinstance/aisnapshot'
    : 'api/flowmine/aisnapshot';
  farm2Request.submit(endpoint + '?id=' + encodeURIComponent(snapshotId),
    RequestTypeEnum.get, null)
    .then(response => {
      const data = response.data as { ctime: string; snapshot: AiSnapshotData };
      aiSnapshotRef.value?.openWin(true, {
        ctime: data.ctime, snapshot: data.snapshot,
      });
    })
    .catch((msg: string) => notice.byError(msg));
};

const onProxied = () => {
  loadDetail();
  loadTasks();
  loadVars();
  emit('changed');
};
</script>

<!--抽屉 append-to-body teleport 渲染，scoped 选不中 .el-drawer__*：非 scoped + 唯一类名限定（项目既有坑）-->
<style>
/*EP 抽屉默认 header margin-bottom 32px + body padding-top 20px，标题下空白过大，收敛*/
.fi-instance-drawer .el-drawer__header {
  margin-bottom: 12px;
}

.fi-instance-drawer .el-drawer__body {
  padding-top: 0;
}
</style>

<style scoped>
.fi-drawer-body {
  padding: 0 16px 16px;
}

.fi-muted {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*实例 ID 等宽（UUID 串核对）*/
.fi-mono {
  font-family: 'Courier New', Courier, monospace;
  font-size: 12px;
  word-break: break-all;
}

/*当前任务高亮卡*/
.fi-current {
  margin-bottom: 14px;
  padding: 12px 14px;
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 10px;
  background-color: var(--el-color-primary-light-9);
}

.fi-current__head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.fi-current__icon {
  color: var(--el-color-primary);
  font-size: 17px;
}

.fi-current__title {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  /*桌面端单行省略兜底（多支路长标题不撑破布局；窄屏放开换行，见媒体查询）*/
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fi-current__wait {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.fi-current__assignees {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
}

/*执行人纯文本（去标签后同一行高体系，天然对齐）；名字主色区分、+N 次要色*/
.fi-current__names {
  color: var(--el-color-primary);
  font-weight: 500;
}

.fi-current__more {
  color: var(--el-text-color-secondary);
  cursor: pointer;
}

.fi-current__ops {
  margin-left: auto;
}

/*窄屏（≤640px，项目移动专项断点）当前任务卡片适配：
标题放开换行完整显示（关键信息不省略）、等待时长落到下一行与标题左对齐、卡片内边距略收*/
@media (max-width: 640px) {
  .fi-current {
    padding: 10px 12px;
  }

  .fi-current__title {
    white-space: normal;
    /*占满图标外整行（图标 17px + 间隙 8px），等待时长自然落下一行*/
    flex-basis: calc(100% - 25px);
  }

  .fi-current__wait {
    margin-left: 25px;
  }
}

/*流程进度轨迹（与试运行面板同款节点行）*/
.fi-progress {
  list-style: none;
  margin: 0;
  padding: 0;
}

.fi-node {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 0;
}

.fi-node__icon {
  display: inline-flex;
  font-size: 16px;
}

.fi-node__icon--done {
  color: var(--el-color-success);
}

.fi-node__icon--active {
  color: var(--el-color-primary);
}

.fi-node__icon--error {
  color: var(--el-color-danger);
}

.fi-node__icon--pending {
  color: var(--el-text-color-placeholder);
}

.fi-node__label {
  flex: 0 1 auto;
  min-width: 0;
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fi-node__label--pending {
  color: var(--el-text-color-secondary);
}

.fi-node__assignee {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 11px;
  color: var(--el-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fi-node__type {
  flex-shrink: 0;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}

/*管理操作栏*/
.fi-ops {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.fi-ops__hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/*办结结果区块（中性，不区分红绿）*/
.fi-result {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  margin-bottom: 18px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  background-color: var(--el-fill-color-light);
}

.fi-result__icon {
  font-size: 26px;
  margin-top: 1px;
  color: var(--el-text-color-secondary);
}

.fi-result__text {
  flex: 1 1 auto;
  min-width: 0;
}

.fi-result__name {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.fi-result__detail {
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.5;
  color: var(--el-text-color-regular);
  word-break: break-word;
}

.fi-result__time {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}

.fi-progress-switch {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 10px;
}

.fi-tabs {
  margin-top: 16px;
}

/*流程附件区块*/
.fi-files {
  margin-top: 14px;
}
.fi-files__title {
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}
.fi-files__item {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin: 0 14px 4px 0;
  font-size: 13px;
}
.fi-files__item a {
  color: var(--el-color-primary);
}

/*流转记录*/
.fi-tl-action {
  display: flex;
  align-items: center;
  gap: 10px;
}

.fi-tl-operator {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.fi-tl-nodes {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.fi-tl-comment {
  margin-top: 6px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

/*上下文变量（与试运行面板同款轻卡片）*/
.fi-vars__group {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 10px 0 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}

.fi-vars__count {
  min-width: 16px;
  padding: 0 5px;
  border-radius: 8px;
  background-color: var(--el-fill-color);
  font-size: 10px;
  font-weight: 500;
  line-height: 16px;
  text-align: center;
}

/*两行：第一行 中文名+技术key，第二行 值*/
.fi-vars__row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 6px;
  padding: 6px 10px;
  border-radius: 6px;
  background-color: var(--el-fill-color-light);
}

/*第一行：中文名 + key 同行*/
.fi-vars__head {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

/*中文名：固定宽、加粗、省略*/
.fi-vars__key {
  flex-shrink: 0;
  color: var(--el-text-color-primary);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/*技术 key：占第一行剩余、小号等宽灰、省略*/
.fi-vars__subkey {
  flex: 1 1 auto;
  min-width: 0;
  color: var(--el-text-color-placeholder);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 10.5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/*第二行：值，整行省略，悬停 title 看全*/
.fi-vars__val {
  font-size: 12.5px;
  color: var(--el-text-color-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
