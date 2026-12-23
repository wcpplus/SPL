<template>
  <el-dialog title="事件日志" :append-to-body="true" v-model="winState.show" width="800px" top="5vh"
    class="event-log-dialog" style="background-color: var(--el-skc-theme-body-back-c);">
    <!--AI调用-执行轨迹视图（有节点轨迹时）-->
    <div v-if="traceNodes.length > 0" class="trace-container">
      <div class="trace-overview">
        <span>执行轨迹（{{ traceNodes.length }} 节点 · 总耗时 {{ totalCostText }}）</span>
        <el-tag size="small" :type="hasErrorNode ? 'danger' : 'success'" effect="light">
          {{ hasErrorNode ? '有失败节点' : '全部成功' }}
        </el-tag>
      </div>
      <div class="trace-nodes">
        <flow_test_node_card v-for="node in traceNodes" :key="node.seq" :node="node" run-status="success" />
      </div>
    </div>
    <!--文本日志视图（无轨迹时兜底：非AI事件或运行记录已过期）-->
    <div v-else class="log-container">
      <div v-for="(log, index) in logs" :key="index" class="log-item" @click="toggleExpand(log)">
        <div class="log-content" :class="{ collapsed: !log.expanded }">
          {{ log.content }}
        </div>
      </div>
      <div v-if="logs.length === 0" class="no-logs">
        暂无日志记录
      </div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import farmClientUtils from '@/hook/farmClientUtils';
import { computed, reactive, ref } from 'vue';
import flow_test_node_card from '../../back_console/aiflow/aiflowapp/test_panel/flow_test_node_card.vue';
import type { NodeTrace } from '../../back_console/aiflow/aiflowapp/test_panel/flow_test_history';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';

const winState = reactive({
  show: false,
});

// 日志项结构：{ content: string, expanded: boolean }
const logs = reactive<{ content: string; expanded: boolean }[]>([]);
// AI调用的节点执行轨迹（有则展示轨迹视图，无则展示文本日志）
const traceNodes = ref<NodeTrace[]>([]);

//总耗时文本
const totalCostText = computed(() => {
  const total = traceNodes.value.reduce((sum: number, node: NodeTrace) => sum + (node.costMs || 0), 0);
  return total >= 1000 ? (total / 1000).toFixed(1) + 's' : total + 'ms';
});

//是否有失败节点
const hasErrorNode = computed(() => {
  return traceNodes.value.some((node: NodeTrace) => node.status === 'ERROR');
});

const openWin = (isOpen: boolean, logsid: string) => {
  winState.show = isOpen;
  if (!isOpen) return;
  //重置
  logs.length = 0;
  traceNodes.value = [];

  //文本日志（兜底视图，所有事件类型都有）
  farmClientUtils.postList('api/eventlog/ramlogs', { id: logsid }, (obj: string[]) => {
    obj.forEach((content: string) => {
      logs.push({
        content,
        expanded: false, // 默认折叠
      });
    });
  });

  //AI调用的节点执行轨迹（结构化视图；非AI运行或已过期时静默失败，保留文本视图）
  Farm2Request.submit('api/aiflowapp/runTrace', RequestTypeEnum.post, null, { id: logsid })
    .then((response: DataResponse) => {
      const traces = response.data as NodeTrace[];
      if (traces && traces.length > 0) {
        traceNodes.value = traces;
      }
    })
    .catch(() => {
      //非AI运行记录或已过期（内存保留约2小时）：静默降级到文本日志视图
    });
};

const toggleExpand = (log: { expanded: boolean }) => {
  if (!log.expanded) {
    log.expanded = !log.expanded;
  }
};

defineExpose({
  openWin,
});
</script>

<style scoped>
.event-log-dialog {
  --log-bg: #ffffff;
  --log-border: #e4e7ed;
  --log-hover-bg: #fafafa;
  --log-text: #303133;
  --log-time: #909399;

  background-color: var(--el-skc-theme-primary-back-c);
}

/* 执行轨迹视图 */
.trace-container {
  max-height: 75vh;
  overflow-y: auto;
  background: var(--log-bg);
  border: 1px solid var(--log-border);
  border-radius: 8px;
  padding: 12px;
  box-sizing: border-box;
}

.trace-overview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  color: #606266;
  padding: 2px 4px 10px 4px;
  border-bottom: 1px dashed var(--log-border);
  margin-bottom: 10px;
}

.log-container {
  max-height: 600px;
  min-height: 200px;
  overflow-y: auto;
  background: var(--log-bg);
  border: 1px solid var(--log-border);
  border-radius: 8px;
  padding: 16px;
  box-sizing: border-box;
  transition: all 0.3s ease;
}

/* 滚动条样式 */
.log-container::-webkit-scrollbar,
.trace-container::-webkit-scrollbar {
  width: 8px;
}

.log-container::-webkit-scrollbar-track,
.trace-container::-webkit-scrollbar-track {
  background: #f1f1f1;
  border-radius: 4px;
}

.log-container::-webkit-scrollbar-thumb,
.trace-container::-webkit-scrollbar-thumb {
  background: #c1c1c1;
  border-radius: 4px;
}

.log-container::-webkit-scrollbar-thumb:hover,
.trace-container::-webkit-scrollbar-thumb:hover {
  background: #a8a8a8;
}

.log-item {
  background-color: #ffffff;
  padding: 12px 16px;
  margin-bottom: 8px;
  border-left: 4px solid #409eff;
  border-radius: 6px;
  font-family: 'Monaco', 'Consolas', monospace;
  font-size: 14px;
  color: var(--log-text);
  line-height: 1.5;
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.log-item:hover {
  background-color: #eeeeee;
}

.log-content {
  white-space: pre-wrap;
  word-wrap: break-word;
  overflow: hidden;
  position: relative;
}

.log-content.collapsed {
  max-height: 50px;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
  /* 控制显示行数 */
  overflow: hidden;
  text-overflow: ellipsis;
  padding-right: 20px;
  /* 确保文本不会覆盖渐变区域 */
  background-size: 100% 30px,
    /* 调整这里改变渐变高度 */
    100% 20px;
  /* 调整这里改变渐变高度 */
  background-position: bottom, bottom;
}

.no-logs {
  text-align: center;
  color: var(--log-time);
  font-style: italic;
  padding: 40px 0;
  font-size: 14px;
}

/* 响应式调整 */
@media (max-height: 700px) {
  .log-container {
    max-height: 300px;
  }
}

@media (max-height: 600px) {
  .log-container {
    max-height: 250px;
  }
}
</style>
