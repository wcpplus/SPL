<template>
  <div class="run-card">
    <!--用户消息-->
    <div class="run-user">
      <span class="run-time">{{ run.time }}</span>
      <div class="user-bubble">{{ run.userMsg }}</div>
    </div>
    <!--AI回复-->
    <div class="reply-bubble" v-if="run.replyHtml" v-html="run.replyHtml"></div>
    <div class="reply-loading" v-else-if="run.status === 'running'">
      <el-icon class="is-loading"><Loading /></el-icon> 等待回复...
    </div>
    <!--执行轨迹-->
    <div class="trace-area" v-if="run.nodes.length > 0">
      <div class="trace-head" @click="toggleTrace">
        <el-icon class="trace-fold">
          <ArrowRight v-if="!traceOpen" />
          <ArrowDown v-else />
        </el-icon>
        <span>执行轨迹（{{ run.nodes.length }} 节点<template v-if="run.totalCostMs > 0"> · 总耗时 {{ formatCost(run.totalCostMs) }}</template>）</span>
        <el-tag size="small" :type="statusTagType" effect="light" style="margin-left: 6px;">{{ statusTitle }}</el-tag>
      </div>
      <div class="trace-nodes" v-if="traceOpen">
        <flow_test_node_card v-for="node in run.nodes" :key="node.seq" :node="node" :run-status="run.status" />
      </div>
    </div>
  </div>
</template>
<script lang="ts" setup>
import { computed, onMounted, ref, watch } from 'vue';
import flow_test_node_card from './flow_test_node_card.vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import { markTraceLoaded, type NodeTrace, type TestRun } from './flow_test_history';

const props = defineProps<{
  run: TestRun;
}>();

const traceOpen = ref(true);

const statusTitle = computed(() => {
  const titles = { running: '运行中', success: '成功', error: '失败', stopped: '已停止' };
  return titles[props.run.status];
});

const statusTagType = computed(() => {
  const types = { running: 'warning', success: 'success', error: 'danger', stopped: 'info' } as const;
  return types[props.run.status];
});

const formatCost = (costMs: number) => {
  if (costMs >= 1000) {
    return (costMs / 1000).toFixed(1) + 's';
  }
  return costMs + 'ms';
};

/**
 * 展开/收起执行轨迹。展开时补一次详情加载（兜底）
 */
const toggleTrace = () => {
  traceOpen.value = !traceOpen.value;
  if (traceOpen.value) {
    tryLoadDetail();
  }
};

/**
 * 轨迹详情懒加载：运行结束后自动拉取节点详情
 * （prompt原文、模型输入输出等KB级数据不走SSE帧，从runTrace接口拉取合并）。
 * 注意不能依赖"首次展开"触发——轨迹区默认就是展开的。
 */
const tryLoadDetail = () => {
  if (!props.run.traceLoaded && props.run.status !== 'running') {
    loadTraceDetail();
  }
};
watch(() => props.run.status, tryLoadDetail);
onMounted(tryLoadDetail);

const loadTraceDetail = () => {
  Farm2Request.submit('api/aiflowapp/runTrace', RequestTypeEnum.post, null, { id: props.run.id })
    .then((response: DataResponse) => {
      const traces = response.data as NodeTrace[];
      //按seq合并logs（node_end事件已带inputParams，以接口数据补全）
      for (const trace of traces) {
        const node = props.run.nodes.find((n) => n.seq === trace.seq);
        if (node) {
          node.logs = trace.logs;
          node.modelInput = trace.modelInput;
          node.modelOutput = trace.modelOutput;
          node.recallDocs = trace.recallDocs;//召回切片明细（检索类节点）
          if (!node.inputParams || Object.keys(node.inputParams).length === 0) {
            node.inputParams = trace.inputParams;
          }
        }
      }
      markTraceLoaded(props.run);
    })
    .catch((msg: string) => {
      //详情加载失败不阻塞主流程（如运行记录已过期）
      notice.byError('轨迹详情加载失败:' + msg);
      markTraceLoaded(props.run);//避免重复请求
    });
};
</script>
<style scoped>
.run-card {
  border-bottom: 1px solid #ebeef5;
  padding: 12px 0;
}

.run-user {
  display: flex;
  align-items: flex-start;
  justify-content: flex-end;
  margin-bottom: 8px;
}

.run-time {
  color: #c0c4cc;
  font-size: 11px;
  margin-right: 6px;
  margin-top: 6px;
  white-space: nowrap;
}

.user-bubble {
  background-color: #ecf5ff;
  border-radius: 10px;
  padding: 6px 10px;
  font-size: 13px;
  color: #303133;
  max-width: 85%;
  word-break: break-all;
  white-space: pre-wrap;
}

.reply-bubble {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 8px 10px;
  font-size: 12px;
  margin-bottom: 8px;
  word-break: break-all;
}

.reply-bubble :deep(img) {
  max-width: 100%;
  height: auto;
}

.reply-loading {
  color: #909399;
  font-size: 12px;
  margin-bottom: 8px;
}

/* 深度思考内容样式（与正常AI对话一致） */
.reply-bubble :deep(.think) {
  border-left: 2px solid #999999;
  padding-left: 10px;
  font-size: 12px;
  color: #999999;
}

/* 系统消息样式（如"混合检索资料,返回N条"） */
.reply-bubble :deep(.skc_line_think) {
  color: yellowgreen;
  font-size: 12px;
}

.trace-area {
  background-color: #fafafa;
  border-radius: 8px;
  padding: 6px 8px;
}

.trace-head {
  display: flex;
  align-items: center;
  cursor: pointer;
  user-select: none;
  font-size: 12px;
  font-weight: 600;
  color: #606266;
}

.trace-fold {
  margin-right: 4px;
}

.trace-nodes {
  margin-top: 8px;
}
</style>
