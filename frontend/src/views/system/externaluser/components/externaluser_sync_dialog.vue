<template>
  <el-dialog v-model="visible" title="手动同步外部系统" width="780" @close="onClose">
    <!-- v0.4.2 F: 顶部 4 个统计卡片 -->
    <el-row :gutter="12" class="stat-row">
      <el-col :span="6"><div class="stat-card">
        <div class="stat-label">总部门数</div>
        <div class="stat-value">{{ stats.totalOrgs }}</div>
      </div></el-col>
      <el-col :span="6"><div class="stat-card">
        <div class="stat-label">外部账号</div>
        <div class="stat-value">{{ stats.totalOuters }}</div>
      </div></el-col>
      <el-col :span="4"><div class="stat-card">
        <div class="stat-label">企微来源</div>
        <div class="stat-value wecom">{{ stats.wecomCount }}</div>
      </div></el-col>
      <el-col :span="4"><div class="stat-card">
        <div class="stat-label">未绑账密</div>
        <div class="stat-value unbound">{{ stats.unboundCount }}</div>
      </div></el-col>
      <!-- v0.4.3：已失效（企微侧已删除/禁用/未激活，同步时自动标记） -->
      <el-col :span="4"><div class="stat-card">
        <div class="stat-label">已失效</div>
        <div class="stat-value invalid">{{ stats.invalidCount }}</div>
      </div></el-col>
    </el-row>

    <el-divider />

    <el-form :model="form" label-width="100px">
      <el-form-item label="渠道">
        <el-select v-model="form.source" placeholder="请选择渠道" style="width: 100%;">
          <el-option label="企业微信" value="WECOM" />
        </el-select>
      </el-form-item>
    </el-form>

    <div class="action-row">
      <el-button type="primary" :loading="loadingOrgs" @click="syncOrgsClick" :disabled="!form.source">
        <el-icon><Refresh /></el-icon>同步部门
      </el-button>
      <el-button type="success" :loading="loadingUsers" @click="syncUsersClick" :disabled="!form.source">
        <el-icon><Refresh /></el-icon>同步人员
      </el-button>
    </div>

    <!-- v0.4.2 F: 本次同步结果（从 process_wait successHandle(msg) 拿最终摘要） -->
    <div v-if="lastSyncResult" class="result-box">
      <el-alert
        :title="lastSyncResult"
        :type="lastSyncHasError ? 'warning' : 'success'"
        :closable="false" show-icon />
    </div>

    <el-alert
      v-if="lastError"
      :title="lastError"
      type="error"
      :closable="false" show-icon
      style="margin-top: 16px;" />
  </el-dialog>

  <!-- v0.4.1: 复用 process_wait 通用进度弹窗（接 SSE） -->
  <ProcessWait ref="processWaitRef" :success-handle="onProcessComplete" />
</template>

<script setup lang="ts">
import { ref, reactive } from 'vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import ProcessWait from '@/components/utils/process_wait.vue';
import { Refresh } from '@element-plus/icons-vue';

/**
 * 企微同步接口 data 字段类型（对应后端 org.farm2.external.service.SyncResult）
 * 异步协议：同步方法立即返回 status=STARTED + processKey，前端轮询 SSE 拿后续进度
 */
interface SyncResult {
  status?: 'STARTED' | 'RUNNING' | 'SUCCESS' | 'FAIL' | 'PARTIAL' | string;
  processKey?: string;
  total?: number;
  inserted?: number;
  updated?: number;
  skipped?: number;
  /** v0.4.3：本次同步后置为"已失效"的条数 */
  invalidated?: number;
  errors?: string[];
  startTime?: number;
  endTime?: number;
  durationMs?: number;
}

/** v0.4.2 F: 统计卡片（顶部 5 个，v0.4.3 加"已失效"） */
interface SyncStats {
  totalOrgs: number;
  totalOuters: number;
  wecomCount: number;
  unboundCount: number;
  /** v0.4.3：已失效（STATE='9'，企微侧已删除/禁用/未激活） */
  invalidCount: number;
}

const emit = defineEmits<{
  (e: 'sync-success'): void
}>();

const visible = ref(false);
const form = reactive({ source: 'WECOM' });
const loadingOrgs = ref(false);
const loadingUsers = ref(false);
const processWaitRef = ref<InstanceType<typeof ProcessWait> | null>(null);
const lastError = ref('');
/** v0.4.2 F: 本次同步结果（从 process_wait 拿最终摘要 msg 显示） */
const lastSyncResult = ref('');
const lastSyncHasError = ref(false);
const stats = reactive<SyncStats>({ totalOrgs: 0, totalOuters: 0, wecomCount: 0, unboundCount: 0, invalidCount: 0 });

const open = () => {
  form.source = 'WECOM';
  lastError.value = '';
  lastSyncResult.value = '';
  visible.value = true;
  loadStats();
};

/** v0.4.2 F: 进入弹窗时拉统计 + 同步完成后刷新 */
const loadStats = () => {
  // 总部门数（走 localorg 全量 + 前端 .length）
  // v0.4.2 F+ 临时：必须带 ≥1 个规则占位符 —— MyBatis @SelectProvider 空 rules
  // 走错路径只返 1 行（后端 DataQuery 框架 BUG，待 v0.4.3 修）
  // 用 STATE LIKE '%' 占位符：匹配所有行 + 走 prepareStatement 路径
  Farm2Request.search('api/localorg/query', {
    rules: [{ key: 'STATE', value: '%', compara: 'LIKE' }],
    sorts: [],
    page: 1,
    pageSize: 10000
  })
    .then((res: DataResult) => {
      const all = (res.data || []) as unknown[];
      stats.totalOrgs = all.length;
    })
    .catch(() => { /* ignore */ });
  // 外部账号统计（按 SOURCE= WECOM 过滤 + LOGINNAME 为空 = 未绑账密）
  // 同样需要占位符以走 MyBatis prepareStatement 路径
  Farm2Request.search('api/externaluser/query', {
    rules: [{ key: 'STATE', value: '%', compara: 'LIKE' }],
    sorts: [],
    page: 1,
    pageSize: 10000
  })
    .then((res: DataResult) => {
      const all = (res.data || []) as { SOURCE?: string; LOGINNAME?: string; STATE?: string }[];
      stats.totalOuters = all.length;
      stats.wecomCount = all.filter(o => o.SOURCE === 'WECOM').length;
      // v0.4.3：未绑账密只统计"正常"记录（已失效的不是待办事项）
      stats.unboundCount = all.filter(o => o.SOURCE === 'WECOM' && o.STATE !== '9' && !o.LOGINNAME).length;
      stats.invalidCount = all.filter(o => o.SOURCE === 'WECOM' && o.STATE === '9').length;
    })
    .catch(() => { /* ignore */ });
};

/** 识别后端返的 status=STARTED，弹 process_wait 进度弹窗 */
const handleAsyncResponse = (res: DataResponse, typeLabel: string) => {
  const data = res.data as SyncResult | undefined;
  if (data?.status === 'STARTED' && data?.processKey) {
    processWaitRef.value?.openWin(data.processKey, 'SYNC_WECOM');
  } else {
    lastError.value = `${typeLabel}未启动: ${JSON.stringify(res)}`;
  }
};

const syncOrgsClick = () => {
  lastError.value = '';
  Farm2Request.submit('api/wecom/sync/orgs', RequestTypeEnum.post, loadingOrgs, { source: form.source })
    .then((res: DataResponse) => { handleAsyncResponse(res, '同步部门'); })
    .catch((e: Error) => { notice.byError(e.message); });
};

const syncUsersClick = () => {
  lastError.value = '';
  Farm2Request.submit('api/wecom/sync/users', RequestTypeEnum.post, loadingUsers, { source: form.source })
    .then((res: DataResponse) => { handleAsyncResponse(res, '同步人员'); })
    .catch((e: Error) => { notice.byError(e.message); });
};

/** SSE 进度到 100% 时 process_wait 自动调（v0.4.2 F: 接 msg 参数） */
const onProcessComplete = (msg?: string) => {
  if (msg) {
    lastSyncResult.value = msg;
    lastSyncHasError.value = msg.includes('失败') && !msg.includes('失败 0');
  }
  loadStats();  // 同步后刷新统计卡片
  emit('sync-success');
};

const onClose = () => { visible.value = false; };

defineExpose({ open });
</script>

<style scoped>
.stat-row { margin-top: 4px; }
.stat-card {
  background: #f5f7fa;
  border-radius: 6px;
  padding: 12px;
  text-align: center;
}
.stat-label { color: #909399; font-size: 12px; }
.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
  margin-top: 4px;
}
.stat-value.wecom { color: #409eff; }
.stat-value.unbound { color: #f56c6c; }
/* v0.4.3：已失效用橙色（与"未绑账密"的红色区分：失效是状态告知，不是待办） */
.stat-value.invalid { color: #e6a23c; }
.action-row { margin-top: 10px; }
.result-box { margin-top: 16px; }
</style>
