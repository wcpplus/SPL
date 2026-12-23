<template>
  <div class="node-card" :class="'node-' + displayStatus.toLowerCase()">
    <div class="node-head" @click="isOpen = !isOpen">
      <el-icon v-if="displayStatus === 'RUNNING'" class="is-loading node-icon running">
        <Loading />
      </el-icon>
      <el-icon v-else-if="displayStatus === 'SUCCESS'" class="node-icon success">
        <CircleCheckFilled />
      </el-icon>
      <el-icon v-else-if="displayStatus === 'ERROR'" class="node-icon error">
        <CircleCloseFilled />
      </el-icon>
      <el-icon v-else class="node-icon stopped">
        <VideoPause />
      </el-icon>
      <span class="node-title">{{ node.seq }}. {{ node.title }}</span>
      <span class="node-cost" v-if="displayStatus !== 'RUNNING'">{{ formatCost(node.costMs) }}</span>
      <el-icon class="node-fold">
        <ArrowDown v-if="!isOpen" />
        <ArrowUp v-else />
      </el-icon>
    </div>
    <div class="node-summary" v-if="node.summary && displayStatus !== 'RUNNING'">{{ node.summary }}</div>
    <div class="node-detail" v-if="isOpen">
      <div class="node-type">类型: {{ node.nodeType }}</div>
      <template v-if="node.modelInput">
        <div class="detail-label">模型输入:</div>
        <pre class="detail-json">{{ node.modelInput }}</pre>
      </template>
      <template v-if="node.modelOutput">
        <div class="detail-label">模型输出:</div>
        <pre class="detail-json">{{ node.modelOutput }}</pre>
      </template>
      <template v-if="node.recallDocs && node.recallDocs.length > 0">
        <div class="detail-label">召回切片（{{ node.recallDocs.length }}条）:</div>
        <div class="recall-list">
          <div class="recall-item" v-for="(doc, idx) in node.recallDocs" :key="idx">
            <div class="recall-head">
              <span class="recall-seq">#{{ idx + 1 }}</span>
              <span class="recall-model" v-if="doc.model">{{ doc.model }}</span>
              <span class="recall-title">{{ doc.title || '(无标题)' }}</span>
            </div>
            <div class="recall-tags" v-if="doc.typeTitles || doc.tagTitles">
              <span v-if="doc.typeTitles">分类: {{ doc.typeTitles }}</span>
              <span v-if="doc.tagTitles">标签: {{ doc.tagTitles }}</span>
            </div>
            <pre class="detail-json">{{ doc.text }}</pre>
          </div>
        </div>
      </template>
      <template v-if="hasParams">
        <div class="detail-label">输入参数:</div>
        <pre class="detail-json">{{ formatJson(node.inputParams) }}</pre>
      </template>
      <template v-if="node.logs && node.logs.length > 0">
        <div class="detail-label">执行日志:</div>
        <div class="detail-logs">
          <div v-for="(log, idx) in node.logs" :key="idx" v-html="farmHtmlUtils.sanitizeHtml(log)"></div>
        </div>
      </template>
      <div class="detail-empty"
        v-if="!node.modelInput && !hasParams && (!node.recallDocs || node.recallDocs.length === 0) && (!node.logs || node.logs.length === 0)">
        {{ emptyDetailText }}
      </div>
    </div>
  </div>
</template>
<script lang="ts" setup>
import { computed, ref } from 'vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import type { NodeTrace } from './flow_test_history';

const props = defineProps<{
  node: NodeTrace;
  runStatus?: string;//run级状态（stopped时覆盖RUNNING节点的展示）
}>();

const isOpen = ref(false);

//run已停止时，仍处于RUNNING的节点展示为"已停止"
const displayStatus = computed(() => {
  if (props.runStatus === 'stopped' && props.node.status === 'RUNNING') {
    return 'STOPPED';
  }
  return props.node.status;
});

const hasParams = computed(() => {
  return props.node.inputParams && Object.keys(props.node.inputParams).length > 0;
});

//无详情时的提示语：运行已结束 vs 仍在运行
const emptyDetailText = computed(() => {
  if (props.runStatus && props.runStatus !== 'running') {
    return '该节点无详细日志（运行记录可能已过期）';
  }
  return '运行中暂无详情，结束后可查看';
});

const formatCost = (costMs: number) => {
  if (costMs >= 1000) {
    return (costMs / 1000).toFixed(1) + 's';
  }
  return costMs + 'ms';
};

const formatJson = (obj: unknown) => {
  try {
    return JSON.stringify(obj, null, 2);
  } catch {
    return String(obj);
  }
};
</script>
<style scoped>
.node-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 8px 10px;
  margin-bottom: 8px;
  background-color: #ffffff;
  font-size: 12px;
}

.node-card.node-running {
  border-color: #e6a23c;
}

.node-card.node-error {
  border-color: #f56c6c;
}

.node-head {
  display: flex;
  align-items: center;
  cursor: pointer;
  user-select: none;
}

.node-icon {
  margin-right: 6px;
  font-size: 15px;
}

.node-icon.running {
  color: #e6a23c;
}

.node-icon.success {
  color: #67c23a;
}

.node-icon.error {
  color: #f56c6c;
}

.node-icon.stopped {
  color: #909399;
}

.node-title {
  flex: 1;
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.node-cost {
  color: #909399;
  margin-left: 8px;
}

.node-fold {
  color: #c0c4cc;
  margin-left: 4px;
}

.node-summary {
  color: chocolate;
  margin-top: 4px;
  padding-left: 21px;
}

.node-detail {
  margin-top: 8px;
  border-top: 1px dashed #e4e7ed;
  padding-top: 8px;
}

.node-type {
  color: #909399;
  margin-bottom: 4px;
}

.detail-label {
  font-weight: 600;
  color: #606266;
  margin: 6px 0 4px 0;
}

/* 内容框不限高、不产生内部滚动条：节点详情是用户主动展开查看的调试内容，
   滚动统一交给外层运行历史容器，避免嵌套滚动条打断阅读 */
.detail-json {
  background-color: #f5f7fa;
  border-radius: 4px;
  padding: 6px 8px;
  margin: 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 11px;
}

.detail-logs {
  background-color: #f5f7fa;
  border-radius: 4px;
  padding: 6px 8px;
  word-break: break-all;
}

.detail-empty {
  color: #c0c4cc;
  text-align: center;
  padding: 6px 0;
}

/* 召回切片明细 */
.recall-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.recall-item {
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 6px 8px;
  background-color: #fafafa;
}

.recall-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 4px;
}

.recall-seq {
  color: #909399;
  flex-shrink: 0;
}

.recall-model {
  background-color: #ecf5ff;
  color: #409eff;
  border-radius: 3px;
  padding: 0 4px;
  font-size: 11px;
  flex-shrink: 0;
}

.recall-title {
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recall-tags {
  color: #909399;
  font-size: 11px;
  margin-bottom: 4px;
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

/* 执行日志级别样式（迁移自原测试侧栏的预留样式） */
.detail-logs :deep(.skc_line_think) {
  color: yellowgreen;
}

.detail-logs :deep(.skc_line_warn) {
  color: red;
}

.detail-logs :deep(.skc_line_error) {
  color: tomato;
}

.detail-logs :deep(.skc_line_info) {
  color: darkblue;
}

.detail-logs :deep(.skc_line_debug) {
  color: cadetblue;
}
</style>
