<template>
  <el-dialog v-model="visible" title="AI 执行结果" width="640px" append-to-body
    :close-on-click-modal="false">
    <template v-if="data">
      <!--状态头-->
      <div class="as-head">
        <el-tag :type="data.success ? 'success' : 'danger'" size="small">
          {{ data.success ? '成功' : '失败' }}
        </el-tag>
        <el-tag effect="plain" size="small">
          {{ data.aiMode === 'CHAT' ? '简单问答' : '智能应用' }}{{ data.appId ? '·' + data.appId : '' }}
        </el-tag>
        <el-tag v-if="data.llmClientId" effect="plain" size="small">{{ data.llmClientId }}</el-tag>
        <span class="as-head-meta">
          {{ dic.formatTime14(ctime) }}<template v-if="data.costMs != null"> · 耗时 {{ data.costMs }}ms</template>
        </span>
      </div>

      <!--失败原因-->
      <el-alert v-if="data.errorReason" :title="data.errorReason" type="error"
        :closable="false" show-icon class="as-alert" />

      <!--输入：APP 槽位实际值-->
      <template v-if="data.aiMode === 'APP'">
        <div class="as-title">输入（槽位实际值）</div>
        <el-descriptions v-if="slotEntries.length" :column="1" border size="small">
          <el-descriptions-item v-for="[slot, val] in slotEntries" :key="slot"
            :label="slot === 'MSG_FROM_USER' ? '用户消息' : '背景信息'">
            <span class="as-value">{{ val }}</span>
          </el-descriptions-item>
        </el-descriptions>
        <el-empty v-else description="未配置输入映射（槽位为空）" :image-size="60" />
      </template>

      <!--输入：CHAT 渲染后提示词-->
      <template v-if="data.aiMode === 'CHAT'">
        <div class="as-title">系统提示词（实际）</div>
        <pre class="as-pre">{{ data.renderedSysPrompt || '（无）' }}</pre>
        <div class="as-title">用户提示词（实际）</div>
        <pre class="as-pre">{{ data.renderedUserPrompt }}</pre>
      </template>

      <!--提取结果-->
      <div class="as-title">
        提取结果
        <span v-if="data.recoveredLevel != null && data.recoveredLevel > 1" class="as-level">
          （容错级别 {{ data.recoveredLevel }} 修复）
        </span>
      </div>
      <el-descriptions v-if="extractEntries.length" :column="1" border size="small">
        <el-descriptions-item v-for="[key, val] in extractEntries" :key="key" :label="key">
          <span class="as-value">{{ formatVal(val) }}</span>
        </el-descriptions-item>
      </el-descriptions>
      <el-empty v-else description="无提取输出" :image-size="60" />

      <!--AI 原始返回-->
      <div class="as-title">AI 原始返回</div>
      <pre class="as-pre as-raw">{{ data.rawText || '（空）' }}</pre>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
/**
 * AI 节点执行快照弹窗（公共组件）：展示一次 AI 执行的现场——
 * 输入（APP 槽位/CHAT 渲染后提示词）、提取结果、原始返回、失败原因。
 * 调用方懒拉快照端点后把解析对象传入。
 */
import { computed, ref } from 'vue';
import dic from '../utils/dictinarys';

export interface AiSnapshotData {
  aiMode: string;
  appId?: string;
  slotInputs?: Record<string, string>;
  llmClientId?: string;
  renderedSysPrompt?: string;
  renderedUserPrompt?: string;
  success: boolean;
  rawText?: string;
  costMs?: number;
  recoveredLevel?: number;
  extracted?: Record<string, unknown>;
  errorReason?: string;
}

const visible = ref(false);
const data = ref<AiSnapshotData | null>(null);
const ctime = ref('');

const slotEntries = computed<[string, string][]>(() =>
  Object.entries(data.value?.slotInputs || {}));
const extractEntries = computed<[string, unknown][]>(() =>
  Object.entries(data.value?.extracted || {}));

const formatVal = (v: unknown): string => {
  if (typeof v === 'object' && v !== null) {
    try { return JSON.stringify(v); } catch { return String(v); }
  }
  return String(v);
};

const openWin = (isOpen: boolean, ctx?: { ctime: string; snapshot: AiSnapshotData }) => {
  if (!isOpen || !ctx) {
    visible.value = false;
    return;
  }
  data.value = ctx.snapshot;
  ctime.value = ctx.ctime;
  visible.value = true;
};

defineExpose({ openWin });
</script>

<style scoped>
.as-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.as-head-meta {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.as-alert {
  margin-bottom: 12px;
}
.as-title {
  font-size: 13px;
  font-weight: 600;
  margin: 14px 0 8px;
}
.as-level {
  font-weight: 400;
  font-size: 12px;
  color: var(--el-color-warning);
}
.as-value {
  white-space: pre-wrap;
  word-break: break-word;
}
.as-pre {
  margin: 0;
  padding: 10px;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 240px;
  overflow-y: auto;
  font-family: ui-monospace, Consolas, monospace;
}
.as-raw {
  max-height: 200px;
}
</style>
