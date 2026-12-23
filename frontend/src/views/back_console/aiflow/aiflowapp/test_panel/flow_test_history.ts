import { reactive } from 'vue';

/**
 * 节点执行轨迹（与后端 AiAppNodeRun 对应）
 */
export type NodeTrace = {
  seq: number;//执行序号（时间线key，同一节点循环执行时会重复nodeId）
  nodeId: string;//节点ID（与流程图节点id一致）
  title: string;
  nodeType: string;
  status: 'RUNNING' | 'SUCCESS' | 'ERROR' | 'STOPPED';
  costMs: number;
  summary?: string;
  inputParams?: Record<string, unknown>;
  modelInput?: string;//实际给到模型的输入（LLM类节点）
  modelOutput?: string;//模型的实际输出（LLM类节点）
  recallDocs?: Record<string, unknown>[];//召回切片明细（检索类节点，字段同后端SkcChunkIndexDoc的Map形态）
  logs?: string[];
};

/**
 * 一次测试运行记录
 */
export type TestRun = {
  id: string;//运行id（creattalk返回）
  time: string;//发起时间（HH:MM:SS）
  userMsg: string;
  quoteMsg: string;
  status: 'running' | 'success' | 'error' | 'stopped';
  replyText: string;//回复原文（流式拼接）
  replyHtml: string;//回复渲染html
  nodes: NodeTrace[];//节点时间线
  totalCostMs: number;
  traceLoaded: boolean;//是否已懒加载节点详情日志
};

/**
 * 会话内运行历史（模块级存储）。
 * 流程配置窗口的 el-dialog 是 v-if 销毁式的，历史若放组件内会随关窗丢失，
 * 因此存模块级 reactive：会话内可追溯、刷新页面即失效（不落库）。
 * key = 应用appKey，value = 运行记录（新的在前）
 */
export const testRunHistory = reactive(new Map<string, TestRun[]>());

/**
 * 获得指定应用的运行历史（不存在则初始化）
 */
export function getRuns(appKey: string): TestRun[] {
  if (!testRunHistory.has(appKey)) {
    testRunHistory.set(appKey, []);
  }
  return testRunHistory.get(appKey)!;
}

/**
 * 标记运行记录已加载过轨迹详情（修改的是模块级存储中的对象）
 */
export function markTraceLoaded(run: TestRun): void {
  run.traceLoaded = true;
}
