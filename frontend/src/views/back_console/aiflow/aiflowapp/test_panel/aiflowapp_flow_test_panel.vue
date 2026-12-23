<template>
  <el-container class="test-panel">
    <el-main class="test-main">
      <!--输入区（压缩布局：控制按钮与提示合并为一行，给运行历史留空间）-->
      <div class="test-input-area">
        <el-input v-model="debugForm.userMsg" :autosize="{ minRows: 2, maxRows: 6 }" type="textarea"
          placeholder="用户消息" :disabled="debugForm.waitMsg" />
        <div class="quote-input-row">
          <el-input v-model="debugForm.quoteMsg" :autosize="{ minRows: 1, maxRows: 2 }" type="textarea"
            placeholder="内容引用（可选）" :disabled="debugForm.waitMsg" />
          <el-tooltip placement="top" :show-after="200" popper-class="quote-tip-popper">
            <template #content>
              <div style="max-width: 320px;">
                随问题一起提交的背景资料文本，注入流程变量 BG_INFO_FROM_USER。<br />
                流程节点在提示词中引用 &#123;&#123;&#123;BG_INFO_FROM_USER&#125;&#125;&#125;、
                或检索节点把它选为检索关键字时生效；流程未使用该变量时填了无效。
              </div>
            </template>
            <el-icon class="quote-tip-icon">
              <QuestionFilled />
            </el-icon>
          </el-tooltip>
        </div>
        <div class="test-ctrl-bar">
          <span class="test-tip">测试流程前请先保存流程图<br/>仅修改节点属性不需要保存</span>
          <div class="test-ctrl-buttons">
            <el-button size="small" type="danger" plain @click="clearHistory" :disabled="runs.length === 0">清空历史
            </el-button>
            <el-button size="small" type="success" v-if="!debugForm.waitMsg" @click="runTestFlow"
              icon="VideoPlay">运行流程</el-button>
            <el-button size="small" type="danger" v-if="debugForm.waitMsg" @click="stopTalk"
              icon="VideoPlay">停止流程</el-button>
          </div>
        </div>
      </div>
      <!--运行历史流（新的在前）-->
      <div class="test-runs">
        <flow_test_run_card v-for="run in runs" :key="run.id" :run="run" />
        <div class="test-empty" v-if="runs.length === 0">
          <ol>
            <li>录入用户消息</li>
            <li>点击"运行流程"</li>
            <li>此处展示回复和每个节点的执行轨迹</li>
          </ol>
        </div>
      </div>
    </el-main>
  </el-container>
</template>
<script lang="ts" setup>
import { computed, onUnmounted, reactive } from 'vue';
import flow_test_run_card from './flow_test_run_card.vue';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import Farm2SseClient from '@/service/remoteRequests/Farm2SseClient';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import useAiStreamRenderer, { type AiStreamRenderer } from '@/hook/useAiStreamRenderer';
import { getRuns, type NodeTrace, type TestRun } from './flow_test_history';

const props = defineProps<{
  appKey: string;//智能应用key
}>();

//画布高亮事件转发（父窗口监听后调用流程编辑器）
const emit = defineEmits<{
  (e: 'node-event', nodeId: string, state: string): void;
}>();

const debugForm = reactive({
  userMsg: '你是谁',
  quoteMsg: '',
  waitMsg: false,
});

//当前应用的运行历史（模块级存储，关窗不丢失）
const runs = computed(() => getRuns(props.appKey));

let sseClient: Farm2SseClient | null = null;
let currentRun: TestRun | null = null;
// 当前流的渲染管线（useAiStreamRenderer 实例，openStream 时创建；flow_end 时补最终渲染）
let activeRenderer: AiStreamRenderer | null = null;

/**
 * 节点轨迹事件载荷（后端traceNodeEvent）
 */
type NodeEvent = {
  type: 'node_start' | 'node_end' | 'flow_end';
  seq?: number;
  nodeId?: string;
  title?: string;
  nodeType?: string;
  status?: 'RUNNING' | 'SUCCESS' | 'ERROR';
  costMs?: number;
  summary?: string;
  inputParams?: Record<string, unknown>;
  nodeCount?: number;
  totalCostMs?: number;
};

/**
 * 运行流程测试
 */
const runTestFlow = () => {
  if (!debugForm.userMsg.trim()) {
    notice.byError('请录入用户消息');
    return;
  }
  Farm2Request.submit('api/aiAppRunner/creattalk', RequestTypeEnum.post, null,
    {
      aiFlowAppKey: props.appKey,
      userMsg: debugForm.userMsg,
      //固定传Info：开启后端执行轨迹通道（logLevel非None即开启）。
      //节点详情的完整日志（含Debug级）不受此值影响，后端始终全量归集。
      logLevel: 'Info',
      //追问支持：携带本面板最近 5 轮运行 id（按时间序），后端据此加载历史问答对；
      //失败/无回答的运行由后端自动跳过（空问答对不入史）
      historyIds: [...getRuns(props.appKey)].slice(0, 5).reverse().map(r => r.id),
      materials: [
        {
          model: 'TEXT',
          text: debugForm.quoteMsg,
        }
      ]
    }
  ).then((response: DataResponse) => {
    debugForm.waitMsg = true;
    //登记本次运行到历史（新的在前）。
    //必须用reactive创建：SSE回调持有的是本对象的引用，普通对象直接修改不会触发
    //响应式更新（UI会定格在初始状态）；reactive代理上的修改才能驱动界面刷新。
    const now = new Date();
    const run = reactive({
      id: (response.data as { id: string }).id,
      time: now.toTimeString().substring(0, 8),
      userMsg: debugForm.userMsg,
      quoteMsg: debugForm.quoteMsg,
      status: 'running',
      replyText: '',
      replyHtml: '',
      nodes: [],
      totalCostMs: 0,
      traceLoaded: false,
    }) as TestRun;
    currentRun = run;
    getRuns(props.appKey).unshift(run);
    emit('node-event', '', 'clear');//清除画布上一轮的节点高亮
    openStream(run);
  }).catch((msg: string) => {
    notice.byError(msg);//报错
    debugForm.waitMsg = false;
  });
}

/**
 * 建立SSE连接（fetch流式，可携带JWT）：message事件=回复文本（管线与原测试侧栏一致），node事件=节点执行轨迹
 */
const openStream = (run: TestRun) => {
  const handleStreamEnd = () => {
    //未收到flow_end而连接结束：流程异常中断
    if (run.status === 'running') {
      run.status = 'error';
    }
    debugForm.waitMsg = false;
  };

  // 流式渲染管线（复用 composable，含转义还原/marked/消毒/rAF 节流），渲染结果实时同步到本运行记录
  const renderer = useAiStreamRenderer({
    onRender: (t, h) => {
      run.replyText = t;
      run.replyHtml = h;
    },
  });
  activeRenderer = renderer;

  sseClient = Farm2SseClient.connect(Farm2Request.getFullPath('api/aiAppRunner/stream') + "?id=" + run.id, {
    onMessage: (data: string, eventName: string) => {
      //节点执行轨迹（命名事件）
      if (eventName === 'node') {
        handleNodeEvent(JSON.parse(data) as NodeEvent, run);
        return;
      }
      //回复文本（与原实现一致）
      //过滤调试日志帧（skc_line_info/warn/error/debug）：回复区保持与正常AI对话一致，
      //日志在节点卡片的"执行日志"中查看；系统消息（skc_line_think）保留
      if (data.includes('skc_line_info') || data.includes('skc_line_warn')
        || data.includes('skc_line_error') || data.includes('skc_line_debug')) {
        return;
      }
      renderer.append(data);
    },
    onEnded: () => {
      renderer.flush();
      handleStreamEnd();
    },
    onError: () => {
      renderer.flush();
      handleStreamEnd();
    },
  });
}

/**
 * 处理节点轨迹事件：node_start新建节点卡片，node_end按seq回填，flow_end收尾
 */
const handleNodeEvent = (data: NodeEvent, run: TestRun) => {
  if (data.type === 'node_start') {
    const node: NodeTrace = {
      seq: data.seq!,
      nodeId: data.nodeId!,
      title: data.title!,
      nodeType: data.nodeType!,
      status: 'RUNNING',
      costMs: 0,
    };
    run.nodes.push(node);
    emit('node-event', node.nodeId, 'running');
    return;
  }
  if (data.type === 'node_end') {
    const node = run.nodes.find((n) => n.seq === data.seq);
    if (node) {
      node.status = data.status!;
      node.costMs = data.costMs || 0;
      node.summary = data.summary;
      node.inputParams = data.inputParams;
      emit('node-event', node.nodeId, data.status === 'ERROR' ? 'error' : 'success');
    }
    return;
  }
  if (data.type === 'flow_end') {
    run.status = 'success';
    run.totalCostMs = data.totalCostMs || 0;
    // 主动关流不会走 onEnded：先补一次最终渲染，避免归档内容落后最后一帧
    activeRenderer?.flush();
    if (sseClient) {
      sseClient.close();
    }
    debugForm.waitMsg = false;
    return;
  }
}

/**
 * 停止流程：先通知后端取消，再关SSE；未完成节点标记"已停止"
 */
const stopTalk = () => {
  debugForm.waitMsg = false;
  // 停止时补齐最终渲染（部分生成的内容完整保留在运行记录中）
  activeRenderer?.flush();
  if (currentRun) {
    Farm2Request.submit('api/aiAppRunner/stop', RequestTypeEnum.post, null, { id: currentRun.id }).catch(() => {
      // 忽略停止接口失败（run可能已结束）
    });
    currentRun.status = 'stopped';
    for (const node of currentRun.nodes) {
      if (node.status === 'RUNNING') {
        node.status = 'STOPPED';
        emit('node-event', node.nodeId, 'stopped');
      }
    }
  }
  if (sseClient) {
    sseClient.close();
  }
};

const clearHistory = () => {
  getRuns(props.appKey).length = 0;
};

onUnmounted(() => {
  //窗口关闭/隐藏（el-dialog为v-if销毁式）时，若有进行中的运行则停止，避免后端空跑消耗token
  if (debugForm.waitMsg) {
    stopTalk();
  }
  if (sseClient) {
    sseClient.close();
  }
});
</script>
<style scoped>
/* 侧栏整体限高（el-dialog默认上边距15vh、下边距50px，扣除头部和留白），
   输入区固定、运行历史区内部滚动，避免撑高整个对话框 */
.test-panel {
  height: calc(85vh - 140px);
}

.test-main {
  padding: 12px;
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.test-runs {
  flex: 1;
  overflow-y: auto;
}

.test-input-area {
  flex-shrink: 0;
  background-color: #ffffff;
  border-radius: 10px;
  padding: 8px 10px;
  margin-bottom: 10px;
}

.quote-input-row {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 6px;
}

.quote-tip-icon {
  margin-top: 6px;
  color: #c0c4cc;
  cursor: pointer;
  flex-shrink: 0;
}

.quote-tip-icon:hover {
  color: #409eff;
}

.test-ctrl-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}

.test-ctrl-buttons {
  flex-shrink: 0;
  display: flex;
  align-items: center;
}

.test-tip {
  font-size: 12px;
  text-align: left;
  color: chocolate;
}

.test-empty {
  color: #999999;
  font-size: 13px;
  padding: 10px;
}
</style>
