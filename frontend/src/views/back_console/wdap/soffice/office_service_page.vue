<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main v-loading="loadingFlag" class="office-page-main">
      <!-- 顶部工具条 -->
      <div class="page-toolbar">
        <div class="page-title">
          <span class="title-text">文件转换服务</span>
          <el-tag :type="summary.runnerActive ? 'success' : 'info'" effect="light" size="small">
            队列：{{ summary.runnerActive ? '运行中' : '空闲' }}
          </el-tag>
        </div>
        <div class="toolbar-actions">
          <el-switch v-model="autoRefresh" :active-text="`自动刷新 ${refreshCountdown}s`" inactive-text="自动刷新" inline-prompt
            style="margin-right: 16px;" @change="onAutoRefreshChange" />
          <el-button icon="Refresh" @click="manualRefresh" :loading="loadingFlag">刷新</el-button>
          <el-button type="primary" icon="CaretRight" @click="startQueue" :loading="startingQueue">
            启动转换队列
          </el-button>
          <el-button @click="goTaskList">任务列表</el-button>
        </div>
      </div>
<!-- 中间件状态（置于底部，运维重点关注） -->
      <div class="section">
        <el-row :gutter="16">
          <!-- 命令模式 -->
          <el-col :xs="24" :md="24" class="equal-col">
            <el-card shadow="never" class="full-card service-card" :class="cmdModeState.cls">
              <div class="svc-strip">
                <el-icon class="svc-strip-icon">
                  <component :is="cmdModeState.icon" />
                </el-icon>
                <span class="svc-strip-title">命令模式</span>
                <span class="svc-strip-sub">{{ cmdModeState.subtitle }}，无常驻服务</span>
                <span class="svc-strip-state">{{ cmdModeState.label }}</span>
                <span class="svc-strip-path code-text" :title="office.libreOfficePath">{{
                  office.libreOfficePath || '—' }}</span>
              </div>
            </el-card>
          </el-col>
        </el-row>
      </div>
      <!-- 任务统计 -->
      <div class="section">
        <div class="section-header">
          <span class="section-title">转换任务统计</span>
          <el-radio-group v-model="countScope" size="small">
            <el-radio-button value="24h">最近 24 小时</el-radio-button>
            <el-radio-button value="all">全部</el-radio-button>
          </el-radio-group>
        </div>
        <el-row :gutter="16">
          <el-col :xs="12" :sm="8" :md="4" v-for="item in stateCards" :key="item.key">
            <el-card shadow="hover" class="stat-card" :class="item.cardClass">
              <div class="stat-label">
                <el-icon>
                  <component :is="item.icon" />
                </el-icon>
                <span>{{ item.label }}</span>
              </div>
              <div class="stat-value">{{ item.value }}</div>
            </el-card>
          </el-col>
        </el-row>
      </div>

      <!-- 当前任务 + 最近完成 -->
      <el-row :gutter="16" class="section">
        <el-col :xs="24" :md="12" class="equal-col">
          <el-card shadow="hover" class="full-card">
            <template #header>
              <div class="card-header">
                <span class="card-title">当前正在转换</span>
                <div v-if="summary.currentTaskId">
                  <el-tag :type="currentPstateTagType" size="small">{{ currentPstateTitle }}</el-tag>
                  <el-tag type="warning" size="small" style="margin-left:6px">顺序处理</el-tag>
                </div>
                <el-tag v-else type="info" size="small">空闲</el-tag>
              </div>
            </template>
            <div v-if="summary.currentTaskId" class="current-task-detail">
              <!-- V2.14：当前节点 + 已用时长 + 节点超时 三件一组提到顶部 banner 区 -->
              <div class="node-highlight" v-if="summary.currentNodeName">
                <div class="node-headline">
                  <span class="headline-label">当前节点</span>
                  <span class="headline-name" :title="summary.currentNodeId || ''">{{ summary.currentNodeName }}</span>
                </div>
                <div class="node-meta">
                  <span class="meta-item">
                    <span class="meta-label">已用时长</span>
                    <span class="meta-value">{{ formatElapsedTime(summary.currentNodeEtime, now) }}</span>
                  </span>
                  <span class="meta-divider">·</span>
                  <span class="meta-item">
                    <span class="meta-label">节点超时</span>
                    <span class="meta-value code-text">{{ summary.currentNodeTimeout ? summary.currentNodeTimeout + 's'
                      : '—'
                    }}</span>
                  </span>
                </div>
              </div>

              <!-- 进度区：参考前台 file_view_win.vue 的 el-progress 风格 -->
              <div class="progress-block">
                <el-progress :percentage="progressDisplay.percent" :stroke-width="12"
                  :status="summary.currentTaskPstate === '9' ? 'exception' : (summary.currentTaskPstate === '2' ? 'success' : undefined)"
                  striped striped-flow :duration="10" />
                <div class="progress-msg">{{ progressDisplay.msg }}</div>
              </div>

              <!-- 文件 + 任务合并为一个 group，子标题分区，省 1 个 group 的 padding/title/gap -->
              <div class="group">
                <div class="sub-title">文件</div>
                <div class="info-row">
                  <span class="info-label">文件名称</span>
                  <span class="info-value strong">{{ summary.currentFileTitle || summary.currentFileFilename || '—'
                  }}</span>
                </div>
                <div class="info-row">
                  <span class="info-label">文件大小</span>
                  <span class="info-value">{{ fileSizeText }}</span>
                  <span class="info-label info-label-gap">源格式</span>
                  <span class="info-value">{{ summary.currentFileExname || '—' }}</span>
                </div>
                <div class="sub-title">任务</div>
                <div class="info-row">
                  <span class="info-label">创建时间</span>
                  <span class="info-value">{{ formatTime(summary.currentTaskCtime) }}</span>
                  <span class="info-label info-label-gap">开始时间</span>
                  <span class="info-value">{{ formatTime(summary.currentTaskEtime) }}</span>
                </div>
              </div>

              <!-- 输出文件（尚未产出时不显示整组） -->
              <div class="group" v-if="summary.currentExtendFile">
                <div class="sub-title">输出文件</div>
                <div class="info-row">
                  <span class="info-label">输出 ID</span>
                  <span class="info-value code-text small">{{ summary.currentExtendFile.id }}</span>
                  <span class="info-label info-label-gap">输出模型</span>
                  <span class="info-value">{{ summary.currentExtendFile.filemodel }}</span>
                </div>
                <div class="info-row">
                  <span class="info-label">输出状态</span>
                  <span class="info-value">{{ summary.currentExtendFile.state }}</span>
                  <span class="info-label info-label-gap">创建时间</span>
                  <span class="info-value">{{ formatTime(summary.currentExtendFile.ctime) }}</span>
                </div>
              </div>

              <!-- 备注 -->
              <div class="info-row" v-if="summary.currentTaskNote">
                <span class="info-label">备注</span>
                <span class="info-value">{{ summary.currentTaskNote }}</span>
              </div>

              <!-- 执行日志：V2.14 改为紧凑 link 按钮，折叠时不占视觉空间；只在有日志时显示 -->
              <div v-if="reversedLog.length" class="log-trigger-row">
                <el-button link type="primary" size="small" @click="logExpanded = !logExpanded">
                  <el-icon style="vertical-align: -2px; margin-right: 2px">
                    <Document />
                  </el-icon>
                  {{ logExpanded ? '收起执行日志' : `查看执行日志 (${reversedLog.length})` }}
                </el-button>
              </div>
              <div v-if="logExpanded" class="log-list">
                <div v-for="(item, idx) in reversedLog" :key="idx" class="log-entry">
                  <span :class="['log-level', `log-${(item.level || 'INFO').toLowerCase()}`]">{{ item.level || 'INFO'
                  }}</span>
                  <span class="log-time">{{ item.time }}</span>
                  <span class="log-msg">{{ item.message }}</span>
                </div>
              </div>
            </div>
            <el-empty v-else description="当前没有正在转换的任务" :image-size="80" />
          </el-card>
        </el-col>

        <el-col :xs="24" :md="12" class="equal-col">
          <el-card shadow="hover" class="full-card">
            <template #header>
              <div class="card-header">
                <span class="card-title">最近结果</span>
                <el-button link type="primary" @click="goTaskList">查看全部</el-button>
              </div>
            </template>
            <el-table :data="summary.recentCompleted || []" size="small" :show-header="true" stripe>
              <el-table-column label="状态" width="80">
                <template #default="scope">
                  <el-tag :type="pstateTagType(scope.row.PSTATE)" size="small">
                    {{ pstateTitle(scope.row.PSTATE) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="TITLE" label="文件名称" min-width="180" show-overflow-tooltip />
              <el-table-column prop="ETIME" label="完成时间" width="160">
                <template #default="scope">{{ formatTime(scope.row.ETIME) }}</template>
              </el-table-column>
              <el-table-column label="" width="80" fixed="right">
                <template #default="scope">

                  <el-button link type="primary" size="small" :disabled="!scope.row.FILEID || scope.row.PSTATE !== '2'"
                    @click="previewClick(scope.row)">
                    <el-icon style="font-size: 16px">
                      <View />
                    </el-icon>
                  </el-button>
                  <el-button link type="primary" size="small" :loading="convertingTaskIds.has(scope.row.ID)"
                    :disabled="summary.runnerActive && scope.row.ID === summary.currentTaskId"
                    @click="reConvertClick(scope.row)">
                    <el-icon style="font-size: 16px">
                      <Refresh />
                    </el-icon>
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-card>
        </el-col>
      </el-row>
    </el-main>
  </el-container>

  <!-- 预览侧栏：复用知识详情页同款 file_view_win 抽屉；FILEID 关联 resourcefile.id，knowid 留空走放通分支 -->
  <file_view_win ref="fileViewRef"></file_view_win>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { Clock, Loading, CircleCheck, Warning, CircleClose, Monitor, VideoPause, Document, Refresh, View } from '@element-plus/icons-vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import farmFileUnitTools from '@/hook/farmFileUnitTools';
import file_view_win from '@/views/web_page/know/components/file_view_win.vue';

interface OfficeInfo {
  libreOfficePath: string;
  libreOfficeAble: boolean;
}

interface RecentTask {
  ID: string;
  FILEID: string;
  PSTATE: string;
  ETIME: string;
  CTIME: string;
  TITLE: string;
}

/** 转换进度（与后端 Farm2ProcessState 对齐；任务结束缓存清理后整对象为 null）。 */
interface ProcessState {
  percent: number;
  msg: string;
}

/** 当前任务执行日志条目（与后端 WdapTaskLogEntryDto 对齐）。 */
interface TaskLogEntry {
  level: 'INFO' | 'WARN' | 'ERROR' | string;
  time: string;
  message: string;
}

/** 当前任务的输出文件摘要（与后端 WdapExtendFileSummaryDto 对齐）。 */
interface ExtendFileSummary {
  id: string;
  filemodel: string;
  state: string;
  ctime: string;
  resourcekey: string;
}

interface TaskSummary {
  office: OfficeInfo;
  stateCount: Record<string, number>;
  stateCount24h: Record<string, number>;
  runnerActive: boolean;
  currentTaskId: string | null;
  currentFileId: string | null;
  currentFileTitle: string | null;
  currentTaskEtime: string | null;
  recentCompleted: RecentTask[];
  // ----- 当前任务执行细节（与后端 OfficeTaskSummaryDto 扩展字段一一对应） -----
  currentTaskPstate: string | null;
  currentTaskCtime: string | null;
  currentTaskNote: string | null;
  currentTaskServerid: string | null;
  /** 当前节点 ID（runner 空闲时为 null）。 */
  currentNodeId: string | null;
  /** 当前节点实际生效的超时（秒），节点 TIMEOUT > 0 用节点值，否则用系统默认。 */
  currentNodeTimeout: number | null;
  /** 当前节点开始时间（yyyyMMddHHmmss），V2.14 起"已用时长"按此字段算。 */
  currentNodeEtime: string | null;
  /** 当前节点对应的转换器名（WdapConvertor.title）。 */
  currentNodeName: string | null;
  currentTaskLogjson: TaskLogEntry[] | null;
  currentFileSize: number | null;
  currentFileExname: string | null;
  currentFileFilename: string | null;
  currentProgress: ProcessState | null;
  currentExtendFile: ExtendFileSummary | null;
}

const emptySummary = (): TaskSummary => ({
  office: {
    libreOfficePath: '', libreOfficeAble: false,
  },
  stateCount: {},
  stateCount24h: {},
  runnerActive: false,
  currentTaskId: null,
  currentFileId: null,
  currentFileTitle: null,
  currentTaskEtime: null,
  recentCompleted: [],
  // 扩展字段——默认全部为空，后端没返回时也不会读到 undefined
  currentTaskPstate: null,
  currentTaskCtime: null,
  currentTaskNote: null,
  currentTaskServerid: null,
  currentNodeId: null,
  currentNodeTimeout: null,
  currentNodeEtime: null,
  currentNodeName: null,
  currentTaskLogjson: null,
  currentFileSize: null,
  currentFileExname: null,
  currentFileFilename: null,
  currentProgress: null,
  currentExtendFile: null,
});

const router = useRouter();
const loadingFlag = ref(false);
const startingQueue = ref(false);
const autoRefresh = ref(true);
/** 预览抽屉引用，复用知识详情页同款 file_view_win；预览时 knowid 留空走放通分支 */
const fileViewRef = ref<InstanceType<typeof file_view_win> | null>(null);
/** 正在"重新转换"的任务 ID 集合——用于表格行内 loading 状态。 */
const convertingTaskIds = ref<Set<string>>(new Set());
const refreshCountdown = ref(5);
const countScope = ref<'24h' | 'all'>('24h');
const summary = reactive<TaskSummary>(emptySummary());
const office = computed(() => summary.office);

let refreshTimer: number | null = null;
/** 1 秒 tick 驱动 ref now，模板方法里读 now.value 触发 Vue 重渲染。 */
const now = ref(Date.now());
/**
 * 已用时长：模板方法（不是 computed），把 now 作为入参传进去。
 * 这样模板直接依赖 summary.currentTaskEtime + now 两个 ref，每次 now 变就重渲染、每次方法被调一次。
 * 比 computed 更直白——不会因为响应式批处理导致"看到几秒前的快照"。
 *
 * <p>时区坑：etime 是后端 {@code FarmTimeTool.getTimeDate14()} 的产物，
 * SimpleDateFormat 默认用 JVM 本地时区（生产为东八区 UTC+8），不是 UTC。
 * 前端用 {@code new Date(nowMs)} 拼 yyyyMMddHHmmss 也是本地时区，两者直接整数差即可对齐。
 */
const formatElapsedTime = (etime: string | null | undefined, nowMs: number): string => {
  if (!etime || etime.length !== 14) return '—';
  // 把 etime 解析成 Date 对象再算毫秒差——**关键**：
  // 之前用 parseInt(yyyyMMddHHmmss) 当大整数相减，在"秒"跨分钟时
  // 会算错（165400 - 165319 = 81，但实际是 41 秒）。V2.13 实测定位。
  // 这里走 new Date(year, month, ...) 本地时区构造，和后端 JVM 默认时区对齐。
  const etimeYear = parseInt(etime.substring(0, 4), 10);
  const etimeMonth = parseInt(etime.substring(4, 6), 10) - 1; // JS month 是 0-11
  const etimeDay = parseInt(etime.substring(6, 8), 10);
  const etimeHour = parseInt(etime.substring(8, 10), 10);
  const etimeMinute = parseInt(etime.substring(10, 12), 10);
  const etimeSecond = parseInt(etime.substring(12, 14), 10);
  const etimeMs = new Date(etimeYear, etimeMonth, etimeDay, etimeHour, etimeMinute, etimeSecond).getTime();
  const diffSec = Math.max(0, Math.floor((nowMs - etimeMs) / 1000));
  if (diffSec < 60) return `${diffSec}s`;
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m ${diffSec % 60}s`;
  return `${Math.floor(diffSec / 3600)}h ${Math.floor((diffSec % 3600) / 60)}m ${diffSec % 60}s`;
};

const loadSummary = () => {
  farm2Request.submit('api/soffice/task-summary', RequestTypeEnum.post, null)
    .then((response: DataResponse) => {
      Object.assign(summary, emptySummary(), response.data as TaskSummary);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
};

const startQueue = () => {
  startingQueue.value = true;
  farm2Request.submit('api/wdaptask/start-queue', RequestTypeEnum.post, null)
    .then(() => {
      notice.bySuccess('已触发队列扫描');
      loadSummary();
    })
    .catch((msg: string) => notice.byError(msg))
    .finally(() => { startingQueue.value = false; });
};

const goTaskList = () => {
  router.push({ name: 'wdaptask_page' }).catch(() => {
    router.push('/back_console');
  });
};

const onAutoRefreshChange = (val: boolean | string | number) => {
  setupAutoRefresh(val === true || val === 'true' || val === 1);
};

const setupAutoRefresh = (on: boolean) => {
  if (refreshTimer !== null) {
    window.clearInterval(refreshTimer);
    refreshTimer = null;
  }
  if (on) {
    refreshCountdown.value = 5;
    refreshTimer = window.setInterval(() => {
      if (--refreshCountdown.value <= 0) {
        loadSummary();
        refreshCountdown.value = 5;
      }
    }, 1000);
  } else {
    refreshCountdown.value = 5;
  }
};

const manualRefresh = () => {
  loadSummary();
  refreshCountdown.value = 5;
};

/**
 * 预览源文件：复用 file_view_win 抽屉，fileid 来自最近结果行的 FILEID（关联 resourcefile.id）。
 * knowid 留空——服务状态页是后台运维场景，不走知识 FILE_VIEW 权限。
 */
const previewClick = (row: { FILEID: string }) => {
  if (row.FILEID && fileViewRef.value) {
    fileViewRef.value.openWin(row.FILEID, '');
  }
}

/**
 * 重新转换任务：复用 wdaptask_page"立即转换"的现成 API（/api/wdaptask/run，
 * 内部走 initStateToWait 把 PSTATE 重置为 0，runner 重新捡起来跑）。
 * 与转换任务页"立即转换"语义完全一致（用户确认过）。
 */
const reConvertClick = (row: { ID: string; TITLE?: string }) => {
  ElMessageBox.confirm(
    `确认重新转换「${row.TITLE || row.ID}」？`,
    '重新转换',
    { type: 'warning' }
  ).then(() => {
    convertingTaskIds.value.add(row.ID);
    farm2Request.submit(
      'api/wdaptask/run',
      RequestTypeEnum.post,
      null,
      { ids: [row.ID] }
    ).then(() => {
      notice.bySuccess('已加入转换队列');
      // 1 秒后刷新（给后端一点时间把任务从 done 改回 waiting，让"最近结果"列表能体现"被重新转换了"）
      setTimeout(loadSummary, 1000);
    }).catch((msg: string) => {
      notice.byError(msg);
    }).finally(() => {
      convertingTaskIds.value.delete(row.ID);
      // 触发响应式更新（Set 没有 .value 的依赖追踪）
      convertingTaskIds.value = new Set(convertingTaskIds.value);
    });
  }).catch(() => { /* 用户取消，无操作 */ });
};

// yyyyMMddHHmmss -> yyyy-MM-dd HH:mm:ss；非预期值原样返回
const formatTime = (raw: string | null | undefined): string => {
  if (!raw || raw.length !== 14) return raw || '—';
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)} ${raw.slice(8, 10)}:${raw.slice(10, 12)}:${raw.slice(12, 14)}`;
};

const currentCounts = computed<Record<string, number>>(() =>
  countScope.value === '24h' ? summary.stateCount24h : summary.stateCount);

/**
 * 三种状态：可用（绿）、停用/未配置（灰）、异常（红）。
 * 用户反馈"已停用"不要用红色——只是没在用，不算故障，灰更合理；
 * 红色保留给真正异常（如命令模式可执行文件完全不存在）。
 */
const cmdModeState = computed(() => {
  if (office.value.libreOfficeAble) {
    return { cls: 'svc-ok', icon: Monitor, label: '服务可用', subtitle: '本地命令行执行' };
  }
  if (!office.value.libreOfficePath) {
    return { cls: 'svc-disabled', icon: VideoPause, label: '未配置', subtitle: '本地命令行执行' };
  }
  return { cls: 'svc-err', icon: CircleClose, label: '可执行文件不存在', subtitle: '本地命令行执行' };
});

const stateCards = computed(() => {
  const c = currentCounts.value;
  return [
    { key: '0', label: '等待转换', value: c['0'] ?? 0, icon: Clock, cardClass: (c['0'] ?? 0) > 0 ? 'stat-warn' : '' },
    { key: '1', label: '转换中', value: c['1'] ?? 0, icon: Loading, cardClass: (c['1'] ?? 0) > 0 ? 'stat-running' : '' },
    { key: '2', label: '已完成', value: c['2'] ?? 0, icon: CircleCheck, cardClass: 'stat-ok' },
    { key: '3', label: '无需转换', value: c['3'] ?? 0, icon: Warning, cardClass: '' },
    { key: '9', label: '失败', value: c['9'] ?? 0, icon: CircleClose, cardClass: (c['9'] ?? 0) > 0 ? 'stat-err' : '' },
  ];
});

// ===== 当前任务执行细节：状态 / 时长 / 进度 / 日志 =====

/** PSTATE → el-tag 颜色，状态码与后端 WdapTaskStateEnum 对齐：0等待/1转换中/2成功/3无需转换/9失败 */
const pstateTagType = (pstate: string): 'success' | 'primary' | 'info' | 'danger' | 'warning' => {
  switch (pstate) {
    case '1': return 'primary';
    case '2': return 'success';
    case '3': return 'info';
    case '9': return 'danger';
    default: return 'warning';
  }
};

/** PSTATE → 状态文字。 */
const pstateTitle = (pstate: string): string => {
  switch (pstate) {
    case '0': return '等待';
    case '1': return '转换中';
    case '2': return '成功';
    case '3': return '无需转换';
    case '9': return '失败';
    default: return '未知';
  }
};

/** 当前任务 PSTATE 对应的 el-tag 类型，复用上面工具函数。 */
const currentPstateTagType = computed(() => {
  const s = summary.currentTaskPstate;
  return s ? pstateTagType(s) : 'info';
});

/** 当前任务状态文字。 */
const currentPstateTitle = computed(() => {
  const s = summary.currentTaskPstate;
  return s ? pstateTitle(s) : '空闲';
});

/** 源文件大小（人类可读，参考前台 file_view_win.vue 用 farmFileUnitTools）。 */
const fileSizeText = computed(() => {
  const size = summary.currentFileSize;
  if (size == null) return '—';
  return farmFileUnitTools.getFileSizeTitle(size);
});

// 注：currentTaskElapsed 已改为 ref + setInterval 强制赋值（见 recomputeElapsed），
// 不用 computed 是因为之前 computed 形式始终 0s，怀疑响应式追踪没真正触发。

/** 日志折叠开关。 */
const logExpanded = ref(false);

/** 倒序日志（最新在前）。空数组兜底——后端解析失败/无日志时不会爆。 */
const reversedLog = computed<TaskLogEntry[]>(() => {
  const list = summary.currentTaskLogjson;
  if (!list || list.length === 0) return [];
  return [...list].reverse();
});

/** 进度条显示：进度数字 + 阶段描述（用于非 pstate=1 时的兜底显示）。 */
const progressDisplay = computed(() => {
  const p = summary.currentProgress;
  if (p) return { percent: p.percent, msg: p.msg || '' };
  return { percent: 0, msg: '等待进度上报…' };
});

/** 每秒 tick 驱动 now ref，computed 自动重算已用时长。 */
let nowTimer: number | null = null;
const startNowTick = () => {
  if (nowTimer !== null) return;
  nowTimer = window.setInterval(() => {
    now.value = Date.now();
  }, 1000);
};
const stopNowTick = () => {
  if (nowTimer !== null) {
    window.clearInterval(nowTimer);
    nowTimer = null;
  }
};

onMounted(() => {
  loadSummary();
  setupAutoRefresh(autoRefresh.value);
  // 已用时长由 now ref + computed 驱动，独立于自动刷新开关——关掉自动刷新时仍要继续递增。
  startNowTick();
});

onBeforeUnmount(() => {
  setupAutoRefresh(false);
  stopNowTick();
});
</script>

<style scoped>
/* 项目全局 base.css 把 .el-main 的 padding 置为 0，这里显式加回来。
   同时用 box-sizing 保证 padding 不会撑出横向滚动条（配合 el-row 负 gutter）。 */
.office-page-main {
  padding: 20px;
  box-sizing: border-box;
  overflow-x: hidden;
}

.page-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.page-title {
  display: flex;
  align-items: center;
  gap: 12px;
}

.title-text {
  font-size: 20px;
  font-weight: 600;
  color: #303133;
}

.toolbar-actions {
  display: flex;
  align-items: center;
}

.section {
  margin-bottom: 16px;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.section-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.card-title {
  font-weight: 600;
  color: #303133;
}

/* 让并排卡片等高：el-col 默认 align-items:stretch，
   但 el-card 不会自动拉满，这里让 col 变 flex 容器、card 宽 100%。 */
.equal-col {
  display: flex;
}

.full-card {
  width: 100%;
}

.info-row {
  display: flex;
  margin-bottom: 8px;
  line-height: 1.6;
  font-size: 13px;
}

.info-label {
  width: 84px;
  color: #909399;
  flex-shrink: 0;
}

.info-value {
  color: #303133;
  /* 允许任意位置断行，避免启动脚本等长串撑出横向滚动条 */
  word-break: break-all;
  overflow-wrap: anywhere;
  min-width: 0;
}

.info-value.strong {
  font-weight: 600;
}

.code-text {
  font-family: 'JetBrains Mono', Consolas, Monaco, monospace;
  background: #f5f7fa;
  padding: 1px 6px;
  border-radius: 3px;
}

.code-text.small {
  font-size: 12px;
}

/* 统计 KPI */
.stat-card {
  margin-bottom: 12px;
  transition: border-color 0.2s;
}

.stat-label {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #909399;
  font-size: 13px;
}

.stat-value {
  font-size: 28px;
  font-weight: 600;
  color: #303133;
  margin-top: 6px;
  line-height: 1.2;
}

.stat-card.stat-ok .stat-value {
  color: #67c23a;
}

.stat-card.stat-warn {
  border-color: #e6a23c;
}

.stat-card.stat-warn .stat-value {
  color: #e6a23c;
}

.stat-card.stat-running {
  border-color: #409eff;
}

.stat-card.stat-running .stat-value {
  color: #409eff;
}

.stat-card.stat-err {
  border-color: #f56c6c;
}

.stat-card.stat-err .stat-value {
  color: #f56c6c;
}

.current-task .info-value {
  font-size: 13px;
}

/* ===== 中间件服务卡片（压缩为单行状态条） ===== */
.service-card {
  border-width: 1px;
}

.service-card :deep(.el-card__body) {
  padding: 10px 16px;
}

/* 单行状态条：图标 + 名称 + 说明 + 状态 + 可执行目录 */
.svc-strip {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.svc-strip-icon {
  font-size: 18px;
}

.svc-strip-title {
  font-size: 14px;
  font-weight: 600;
}

.svc-strip-sub {
  font-size: 12px;
  color: #909399;
}

.svc-strip-state {
  font-size: 14px;
  font-weight: 700;
}

.svc-strip-path {
  margin-left: auto;
  font-size: 12px;
  color: #606266;
  max-width: 55%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.svc-ok .svc-strip-icon,
.svc-ok .svc-strip-state {
  color: #67c23a;
}

.svc-ok.service-card {
  border-color: #67c23a;
}

/* 未配置/已停用：中性灰，不报警 */
.svc-disabled .svc-strip-icon,
.svc-disabled .svc-strip-state {
  color: #909399;
}

.svc-disabled.service-card {
  border-color: #d3d4d6;
}

/* 真正异常才用红（如可执行文件完全不存在） */
.svc-err .svc-strip-icon,
.svc-err .svc-strip-state {
  color: #f56c6c;
}

.svc-err.service-card {
  border-color: #f56c6c;
}

/* ===== 当前任务执行细节（紧凑布局） ===== */
.current-task-detail {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.progress-block {
  background: #f5f7fa;
  padding: 6px 10px;
  border-radius: 4px;
  margin-bottom: 0;
}

.progress-msg {
  font-size: 11px;
  color: #606266;
  margin-top: 2px;
  line-height: 1.4;
}

.group {
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 6px 10px;
  background: #fafbfc;
}

.group-title {
  font-size: 11px;
  font-weight: 600;
  color: #909399;
  letter-spacing: 0.5px;
  margin-bottom: 4px;
}

/* 子标题：合并 group 内的分组（如"文件/任务/输出文件"），不画边框，仅文字分隔 */
.sub-title {
  font-size: 11px;
  font-weight: 600;
  color: #909399;
  letter-spacing: 0.5px;
  margin: 4px 0 2px;
}

.sub-title:first-child {
  margin-top: 0;
}

/* group 内 info-row 紧凑：行高/字号/间距全部收紧 */
.group .info-row {
  margin-bottom: 2px;
  line-height: 1.45;
  font-size: 12px;
}

.group .info-row:last-child {
  margin-bottom: 0;
}

/* 同 row 内两个 label-value 对之间的间距（替代原 inline style="margin-left:24px"） */
.info-label-gap {
  margin-left: 16px;
}

/* 执行日志：标题行可点击折叠，鼠标手势给出 */
.log-title {
  display: flex;
  justify-content: space-between;
  align-items: center;
  cursor: pointer;
  user-select: none;
  margin-bottom: 0;
}

.log-title:hover {
  color: #409eff;
}

.log-toggle {
  font-size: 11px;
  color: #409eff;
  font-weight: normal;
}

/* V2.14：当前节点高亮 banner——蓝底渐变 + 左侧色块，运维一眼能锁定"现在跑哪一步" */
.node-highlight {
  padding: 10px 12px;
  margin-bottom: 10px;
  background: linear-gradient(135deg, #ecf5ff 0%, #f0f9ff 100%);
  border-left: 3px solid #409eff;
  border-radius: 4px;
}

.node-headline {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 6px;
}

.node-headline .headline-label {
  font-size: 12px;
  color: #909399;
  font-weight: 500;
  white-space: nowrap;
}

.node-headline .headline-name {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 当前节点 banner 下的次级元信息行：已用时长 + 节点超时 */
.node-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  flex-wrap: wrap;
}

.node-meta .meta-item {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
}

.node-meta .meta-label {
  color: #909399;
}

.node-meta .meta-value {
  color: #303133;
  font-weight: 500;
}

.node-meta .meta-divider {
  color: #c0c4cc;
  font-size: 12px;
}

/* V2.14：紧凑日志触发器（折叠时只占一行小 link） */
.log-trigger-row {
  margin-top: 6px;
  text-align: left;
}

.log-list {
  margin-top: 8px;
  max-height: 240px;
  overflow-y: auto;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 3px;
  padding: 6px 8px;
}

.log-empty {
  text-align: center;
  color: #c0c4cc;
  font-size: 12px;
  padding: 12px 0;
}

.log-entry {
  display: flex;
  gap: 8px;
  font-size: 12px;
  line-height: 1.7;
  padding: 2px 0;
  border-bottom: 1px dashed #f0f1f2;
}

.log-entry:last-child {
  border-bottom: none;
}

.log-level {
  flex-shrink: 0;
  font-weight: 600;
  font-size: 11px;
  padding: 0 6px;
  border-radius: 2px;
  line-height: 18px;
  height: 18px;
  display: inline-block;
}

.log-info {
  color: #909399;
  background: #f4f4f5;
}

.log-warn {
  color: #e6a23c;
  background: #fdf6ec;
}

.log-error {
  color: #f56c6c;
  background: #fef0f0;
}

.log-time {
  flex-shrink: 0;
  color: #909399;
  font-family: 'JetBrains Mono', Consolas, Monaco, monospace;
  font-size: 11px;
  line-height: 18px;
}

.log-msg {
  color: #303133;
  word-break: break-all;
  overflow-wrap: anywhere;
  min-width: 0;
  flex: 1;
}
</style>
