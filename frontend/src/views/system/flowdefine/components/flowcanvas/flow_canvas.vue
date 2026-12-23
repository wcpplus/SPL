<template>
  <div class="flow-canvas-root">
    <el-container class="flow-canvas-container">
      <!--左侧竖向面板（决策补充#1：左侧垂直操作菜单栏+其余全部画布）：
          上=Slim标题行(流程名+关闭)，中=节点块，下=版本提示+保存/发布（原顶部工具栏并入，释放画布高度）-->
      <el-aside width="120px" class="palette-aside">
        <div class="palette-head">
          <div class="palette-flowname" :title="props.flowName">
            <div style="text-align: center;">流程设计</div>
            <div style="text-align: center;font-size: 12px;font-weight:200;color: #909399;margin-top: 4px;">{{ props.flowName }}</div>
          </div>
          <el-icon class="palette-close" title="关闭" @click="emit('close')">
            <Close />
          </el-icon>
        </div>
        <!--中间节点列表区：高度不足时仅此区出滚动条，头部与底部操作区固定-->
        <div class="palette-scroll">
          <div v-for="item in props.nodeTypes" :key="item.type" class="flow_component" :class="'skc_' + item.className"
            draggable="true" @dragstart="(event) => onDragStart(event, item)">
            <div class="skc_title">
              <el-icon :size="16" style="vertical-align: middle;">
                <component :is="item.icon" />
              </el-icon>{{ item.title }}
            </div>
          </div>
          <div class="palette-tip">拖入画布</div>
          <div class="palette-usage">左键点击配置<br />右键快捷菜单</div>
        </div>
        <div class="palette-actions">
          <div class="palette-version">当前发布版本：{{ publishedVersion ? 'v' + publishedVersion : '无' }}</div>
          <el-button type="primary"  :loading="saving" class="palette-btn" @click="saveDraft">保存草稿
          </el-button>
          <el-button type="success"  :loading="publishing" class="palette-btn" @click="publish">发布
          </el-button>
        </div>
      </el-aside>
      <el-main class="canvas-main">
        <div ref="workareaRef" class="canvas-workarea">
          <div ref="flowContainerRef" @dragover.prevent="onDragOver" @drop="onDrop"
            class="flow-background-grid canvas-box">
            <svg
              style="position: absolute; top: 0; left: 0; width: 100%; height: 100%; pointer-events: none; z-index: 0;">
              <defs>
                <marker id="flowarrowhead" markerWidth="10" markerHeight="7" refX="9" refY="3.5" orient="auto">
                  <polygon points="0 0, 10 3.5, 0 7" fill="#435ebe" />
                </marker>
              </defs>
            </svg>
            <VueFlow v-model:nodes="nodes" v-model:edges="edges" fit-view-once :default-edge-options="{
              type: 'smoothstep',
              animated: true,
              style: { stroke: '#435ebe', strokeWidth: 2 },
              markerEnd: 'url(#flowarrowhead)'
            }" @connect="onConnect" @edge-click="onEdgeClick" @node-click="onNodeClick"
              @node-context-menu="onNodeContextMenu" @edge-context-menu="onEdgeContextMenu">
              <template #node-default="nodeProps">
                <div
                  :class="[nodeProps.data.className, nodeProps.data.runState ? 'node-run-' + nodeProps.data.runState : '']">
                  <Flow_node :node="nodeProps"></Flow_node>
                  <Handle type="source" :position="Position.Bottom" :id="`${nodeProps.id}-top-source`"
                    class="custom-handle-source" />
                  <Handle type="target" :position="Position.Top" :id="`${nodeProps.id}-top-target`"
                    class="custom-handle-target" />
                  <Handle type="source" :position="Position.Right" :id="`${nodeProps.id}-bottom-source`"
                    class="custom-handle-source" />
                  <Handle type="target" :position="Position.Left" :id="`${nodeProps.id}-bottom-target`"
                    class="custom-handle-target" />
                </div>
              </template>
              <MiniMap :node-stroke-width="2" :width="100" :height="100"
                style="background: #999999; border: 1px dashed var(--el-skc-theme-color); border-radius: 4px;padding: 3px; padding-bottom: 0px;" />
            </VueFlow>
          </div>

          <!--右缘轨道（absolute，不占画布布局）：试运行 + 执行人测试两个把手纵向堆叠、整组居中-->
          <div class="canvas-right-rail">
            <Flow_assignee_test_panel />
            <Flow_test_panel :defineid="props.defineid" :flow-name="props.flowName"
              :build-draft="buildDraft" :livenodes="liveNodesProvider"
              :workarea-el="workareaRef"
              @node-states="applyRunStates" />
          </div>

          <Flownode_param_win ref="paramWinRef" :defineid="props.defineid" :livenodes="liveNodesProvider">
          </Flownode_param_win>
          <Flowedge_condition_win ref="edgeWinRef" :defineid="props.defineid" :livenodes="liveNodesProvider"
            @del-edge="removeEdgeById">
          </Flowedge_condition_win>
        </div>
      </el-main>
    </el-container>
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//流程设计器画布（改自 aiflow/flow/aiflow_flow.vue）：
//节点面板=GET api/flownode/types（父组件传入启用项）；图结构存 FLOWJSON（vue-flow 序列化），
//节点业务参数存 node.data.paras（保存时拆出落 flow_node.PARAS）。
//M4.1 只启用 START/USER_FORM/END；运行状态着色字段保留供监控页。
import { nextTick, onMounted, provide, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Handle, Position, useVueFlow, VueFlow } from '@vue-flow/core';
import type { Node, Edge, Connection, EdgeMouseEvent, NodeMouseEvent } from '@vue-flow/core';
import '@vue-flow/core/dist/style.css';
import '@vue-flow/core/dist/theme-default.css';
import { MiniMap } from '@vue-flow/minimap';
import Flow_node from './flow_node.vue';
import Flownode_param_win from './flownode_param_win.vue';
import Flowedge_condition_win from './flowedge_condition_win.vue';
import Flow_test_panel from './flow_test_panel.vue';
import Flow_assignee_test_panel from './flow_assignee_test_panel.vue';
import { defaultParas } from './utils/flowTypes';
import type { FlowNodeTypeMeta, FlowNodeParamRow, FlowNodeParas, FlowLiveNode } from './utils/flowTypes';
import farmContextMenuUtils from '@/hook/farmContextMenuUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import { edgeBaseStyle, stateToRunState, PATH_EDGE_STYLE } from '@/hook/farmFlowGraphStyleUtils';

interface DraftDto {
  id: string; version: number; flowjson: string | null; note: string;
  nodes: FlowNodeParamRow[];
}

const props = defineProps({
  /**流程定义 ID（草稿/发布/版本接口 + 透传参数/条件弹窗取变量树） */
  defineid: { type: String, required: true },
  /**流程名（面板标题行显示） */
  flowName: { type: String, required: true },
  /**启用的节点类型清单（父组件从 /flownode/types 过滤） */
  nodeTypes: { type: Array<FlowNodeTypeMeta>, required: true },
});
const emit = defineEmits(['close']);

const paramWinRef = ref();
const edgeWinRef = ref();
const { project, addNodes: vueFlowAddNodes, setNodes, setEdges, fitView } = useVueFlow();
const nodes = ref<Node[]>([]);
const edges = ref<Edge[]>([]);
const flowContainerRef = ref<HTMLElement | null>(null);
/**画布工作区（试运行卡片拖动的定位容器与边界）*/
const workareaRef = ref<HTMLElement | null>(null);

let nodeSeq = 0;
/**图内节点 ID：N+时间编码+序号（大写安全，内联表单 KEY=FLOW_<流程KEY>_<节点ID> 须为大写标识符） */
const genNodeId = () => 'N' + Date.now().toString(36).toUpperCase() + (++nodeSeq);

const draggedNode = reactive({
  item: {} as FlowNodeTypeMeta,
});

//---------------- 拖拽 ----------------
const clearDraggingStyle = () => { document.body.style.userSelect = ''; };

const onDragStart = (event: DragEvent, item: FlowNodeTypeMeta) => {
  if (event.dataTransfer) {
    event.dataTransfer.setData('application/vueflow', item.className);
    event.dataTransfer.effectAllowed = 'move';
  }
  draggedNode.item = item;
  document.body.style.userSelect = 'none';
  const handleDragEnd = () => {
    clearDraggingStyle();
    window.removeEventListener('dragend', handleDragEnd);
  };
  window.addEventListener('dragend', handleDragEnd);
};

const onDragOver = (event: DragEvent) => {
  event.preventDefault();
  if (draggedNode.item.className && event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move';
  }
};

const onDrop = (event: DragEvent) => {
  event.preventDefault();
  clearDraggingStyle();
  if (!flowContainerRef.value || !draggedNode.item.type) return;
  const item = draggedNode.item;
  //START 恰 1 个（发布校验口径；拖入时直接拦截更友好）
  if (item.type === 'START' && nodes.value.some(n => n.data?.nodetype === 'START')) {
    notice.byError('流程只允许一个启动节点');
    return;
  }
  const bounds = flowContainerRef.value.getBoundingClientRect();
  const position = project({
    x: event.clientX - bounds.left - 80,
    y: event.clientY - bounds.top - 80,
  });
  const sameTypeCount = nodes.value.filter(n => n.data?.nodetype === item.type).length;
  const newNode: Node = {
    id: genNodeId(),
    type: 'default',
    position,
    data: {
      title: item.type === 'START' || item.type === 'END'
        ? item.title
        : item.title + (sameTypeCount > 0 ? String(sameTypeCount + 1) : ''),
      className: item.className,
      icon: item.icon,
      nodetype: item.type,
      paras: defaultParas(item.type),
    },
  };
  vueFlowAddNodes(newNode);
  draggedNode.item = {} as FlowNodeTypeMeta;
};

//---------------- 连线/右键 ----------------
const onConnect = (connection: Connection) => {
  if (!connection.source || !connection.target) return;
  const edgeId = `e${connection.source}-${connection.target}-${connection.sourceHandle ?? 'default'}-${connection.targetHandle ?? 'default'}`;
  if (edges.value.some((e) => e.id === edgeId)) return;
  edges.value.push({
    id: edgeId,
    source: connection.source,
    target: connection.target,
    sourceHandle: connection.sourceHandle,
    targetHandle: connection.targetHandle,
    label: '',
    labelShowBg: false,//背景走 CSS 描边光晕（内置背景块测量时序有缺陷）
    type: 'smoothstep',
    animated: true,
    style: { stroke: '#435ebe', strokeWidth: 2 },
    markerEnd: 'url(#flowarrowhead)',
    data: {},
  });
};

/**变量树画布实时模式：把当前内存图（节点ID/类型/标题/PARAS）供给 POST loadAllVars，
 * 保证变量树与画布即时一致（节点参数弹窗确定即可见，不依赖保存草稿） */
const liveNodesProvider = (): FlowLiveNode[] =>
  nodes.value.map(n => ({
    nodeid: n.id,
    nodetype: (n.data?.nodetype as string) || '',
    title: (n.data?.title as string) || '',
    paras: JSON.stringify(n.data?.paras || {}),
  }));

const removeEdgeById = (edgeId: string) => {
  edges.value = edges.value.filter(e => e.id !== edgeId);
};

const onEdgeContextMenu = (event: EdgeMouseEvent) => {
  event.event.preventDefault();
  if (event.event instanceof MouseEvent) {
    farmContextMenuUtils.showContextMenu([{
      title: '删除连线',
      handle: () => removeEdgeById(event.edge.id),
    }], event.event as MouseEvent);
  }
};

const onNodeContextMenu = (event: NodeMouseEvent) => {
  //START 禁止删除（恰 1 个）；END/人工节点可删
  if (event.node.data?.nodetype === 'START') {
    return;
  }
  event.event.preventDefault();
  if (event.event instanceof MouseEvent) {
    farmContextMenuUtils.showContextMenu([{
      title: '删除节点',
      handle: () => {
        const nodeId = event.node.id;
        nodes.value = nodes.value.filter(n => n.id !== nodeId);
        edges.value = edges.value.filter(e => e.source !== nodeId && e.target !== nodeId);
      },
    }], event.event as MouseEvent);
  }
};

//---------------- 点击打开配置 ----------------
const onEdgeClick = (edgeMouseEvent: EdgeMouseEvent) => {
  edgeWinRef.value.openWin(true, edgeMouseEvent.edge);
};

const onNodeClick = (nodeMouseEvent: NodeMouseEvent) => {
  //START/USER_FORM/END 均打开参数弹窗（END 配置办结结论与结果模板；节点对象直接传入，弹窗内回写 data）
  paramWinRef.value.openWin(true, nodeMouseEvent.node);
};

//---------------- 数据加载与保存/发布（面板底部操作区；挂载即自加载，父窗口无需驱动） ----------------
const saving = ref(false);
const publishing = ref(false);
const publishedVersion = ref<number | null>(null);

/**发布版本号提示（版本列表取发布态行即可，无则空；版本行为实体 JSON 小写字段） */
const loadPublishedVersion = () => {
  farm2Request.submit('api/flowdesign/versions?defineid=' + props.defineid, RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const versions = (response.data as { state: string; version: number }[]) || [];
      const published = versions.find(v => v.state === '1');
      publishedVersion.value = published ? published.version : null;
    }).catch(() => { });
};

const loadGraph = () => {
  farm2Request.submit('api/flowdesign/draft?defineid=' + props.defineid, RequestTypeEnum.get, null, undefined)
    .then((response) => {
      const draft = response.data as DraftDto;
      loadDraft(draft?.flowjson || null, draft?.nodes || []);
    }).catch((msg: string) => notice.byError(msg));
  loadPublishedVersion();
};

onMounted(() => { loadGraph(); loadNodeMeta(); });

//--------------------------------------------------------------------------------
//节点副标题元数据（画布级一次性加载，provide 给 flow_node 解析 ID→中文名）
interface AiAppMeta { keyid: string; name: string }
interface LlmClientMeta { id: string; title: string }
interface BizActionMeta { actionKey: string; title: string }
interface EventCascadeObject { key: string; title: string; actions: { key: string; title: string }[] }
interface EventCascadeGroup { group: string; objects: EventCascadeObject[] }

const nodeMeta = reactive({
  aiApps: [] as AiAppMeta[],
  llmClients: [] as LlmClientMeta[],
  bizActions: [] as BizActionMeta[],
  eventObjects: [] as EventCascadeObject[],
});
provide('flowNodeMeta', nodeMeta);

/**加载四份小元数据（均为现有接口；失败各自静默，副标题退回显示 ID）*/
const loadNodeMeta = () => {
  farm2Request.submit('api/aiAppRunner/allApp', RequestTypeEnum.post, null, {})
    .then((r) => { nodeMeta.aiApps = (r.data as AiAppMeta[]) || []; }).catch(() => { });
  farm2Request.submit('api/llmclient/ableClients', RequestTypeEnum.post, null,
    { key: 'FUNCKEY', value: 'TALK' })
    .then((r) => { nodeMeta.llmClients = ((r.data as LlmClientMeta[]) || []); }).catch(() => { });
  farm2Request.submit('api/flownode/bizactions', RequestTypeEnum.get, null)
    .then((r) => { nodeMeta.bizActions = (r.data as BizActionMeta[]) || []; }).catch(() => { });
  farm2Request.submit('api/eventlog/cascade', RequestTypeEnum.post, null, {})
    .then((r) => {
      const list = (r.data as EventCascadeGroup[]) || [];
      nodeMeta.eventObjects = list.flatMap(g => g.objects || []);
    }).catch(() => { });
};

//核心保存/发布：返回 Promise，成功更新脏基线，失败 reject（供工具栏与"保存/发布后关闭"共用）
const doSave = (): Promise<void> => {
  saving.value = true;
  return farm2Request.submit('api/flowdesign/draft?defineid=' + props.defineid,
    RequestTypeEnum.put, null, buildDraft())
    .then(() => { markSaved(); })
    .finally(() => { saving.value = false; });
};

const doPublish = (): Promise<void> => {
  publishing.value = true;
  return farm2Request.submit('api/flowdesign/publish?defineid=' + props.defineid,
    RequestTypeEnum.post, null, buildDraft())
    .then((response) => {
      const result = response.data as { version: number; warnings?: string[] };
      publishedVersion.value = result.version;
      markSaved();
      //非阻断警告（如 ROLE 规则候选人数超阈值）：逐条长驻提示
      (result.warnings || []).forEach(w => ElMessage({
        type: 'warning', message: w, duration: 8000, showClose: true,
      }));
    })
    .finally(() => { publishing.value = false; });
};

/**工具栏保存草稿（成功提示；失败报错） */
const saveDraft = () => {
  doSave().then(() => notice.bySuccess('草稿已保存'))
    .catch((msg: string) => notice.byError(msg));
};

/**工具栏发布：先确认（发布按钮自身的确认），再保存并发布 */
const publish = async () => {
  try {
    await ElMessageBox.confirm(
      '将保存草稿并发布为新版本（引用的内联表单草稿会级联发布，旧版本冻结为历史）。确认？',
      '发布确认', { type: 'warning', confirmButtonText: '保存并发布' });
  } catch { return; }
  doPublish().then(() => notice.bySuccess('已发布 v' + publishedVersion.value))
    .catch((msg: string) => notice.byError(msg));
};

//---------------- 草稿读写（父窗口调用） ----------------
/**新建草稿的初始图：START + END 上下摆放 */
const initDefaultGraph = () => {
  nodes.value = [
    {
      id: genNodeId(), type: 'default', position: { x: 300, y: 80 },
      data: { title: '启动', className: 'start-node', icon: 'VideoPlay', nodetype: 'START', paras: {} },
    },
    {
      id: genNodeId(), type: 'default', position: { x: 300, y: 420 },
      data: { title: '结束', className: 'end-node', icon: 'CircleCheck', nodetype: 'END', paras: {} },
    },
  ];
  edges.value = [];
};

/**载入草稿：flowjson 还原图 + 节点参数按 nodeid 合并进 data.paras */
const loadDraft = async (flowjson: string | null, nodeParams: FlowNodeParamRow[] | null) => {
  if (!flowjson) {
    initDefaultGraph();
    await nextTick();
    savedSignature = graphSignature();
    //maxZoom=1：小图禁止放大超过原始尺寸（否则两个节点被拉满画布显得巨大），大图才缩小适配
    setTimeout(() => fitView({ padding: 0.2, maxZoom: 1 }), 100);
    return;
  }
  try {
    const flowData = JSON.parse(flowjson);
    const parasMap: { [nodeid: string]: FlowNodeParas } = {};
    for (const row of nodeParams || []) {
      try {
        parasMap[row.nodeid] = row.paras ? JSON.parse(row.paras) : {};
      } catch {
        parasMap[row.nodeid] = {};
      }
    }
    if (flowData.nodes && Array.isArray(flowData.nodes)) {
      const loadedNodes = flowData.nodes.map((node: Node) => ({
        id: node.id,
        //vue-flow 渲染固定走 #node-default slot；业务类型以 data.nodetype 为准
        //（FLOWJSON 存储口径 type=业务类型，加载时回退兼容旧草稿的 'default'）
        type: 'default',
        position: node.position,
        data: {
          ...node.data,
          nodetype: node.data?.nodetype
            || (node.type && node.type !== 'default' ? node.type : ''),
          paras: parasMap[node.id] || {},
        },
      }));
      setNodes(loadedNodes);
      nodes.value = loadedNodes;
    }
    if (flowData.edges && Array.isArray(flowData.edges)) {
      const loadedEdges = flowData.edges.map((edge: Edge) => {
        const edgeData = (edge.data as Record<string, unknown> | undefined) || {};
        const hasCondition = !!edgeData.condition;
        //系统语义边的默认名（旧数据 data.name 为空时兜底；新保存已直接写进 name）
        const systemName = edgeData.result === 'error' ? '【失败】'
          : edgeData.result === 'noassignee' ? '【无人】' : '';
        return {
          id: edge.id,
          source: edge.source,
          target: edge.target,
          sourceHandle: edge.sourceHandle,
          targetHandle: edge.targetHandle,
          type: edge.type || 'smoothstep',
          //标签：连线名称（edge.data.name）优先，缺省按系统语义/有无条件回退
          label: (edgeData.name as string) || systemName || (hasCondition ? '【条件】' : ''),
          //关掉内置背景块：其尺寸在 label 变化的 DOM 更新前测量，文字变长就盖不住；
          //背景改由 CSS paint-order 描边光晕实现（见样式 .vue-flow__edge-text），始终精确贴合文字
          labelShowBg: false,
          style: edgeBaseStyle(edgeData),
          markerEnd: 'url(#flowarrowhead)',
          //线形区分并行（v0.10.0）：并行边=连续实线（animated=false 不带流动虚线）；
          //非并行边=animated 流动虚线
          animated: edgeData.parallel === true || edgeData.parallel === 'true'
            ? false : (edge.animated ?? true),
          data: edge.data || {},
        };
      });
      setEdges(loadedEdges);
      edges.value = loadedEdges;
    }
    removeInvalidEdges();
    await nextTick();
    savedSignature = graphSignature();
    setTimeout(() => fitView({ padding: 0.2, maxZoom: 1 }), 100);
  } catch (error) {
    console.error('解析流程图JSON失败:', error);
    notice.byError('流程图数据格式错误，无法加载');
    initDefaultGraph();
  }
};

/**构造草稿提交体：FLOWJSON（图，剔除 paras/runState）+ 节点参数列表 */
const buildDraft = (): { flowjson: string; nodes: FlowNodeParamRow[] } => {
  const flowData = {
    nodes: nodes.value.map(node => ({
      id: node.id,
      //存储口径：type=业务类型（发布校验/运行时按它识别 START/END 等；
      //vue-flow 渲染用的 'default' 只存在于内存，不落 FLOWJSON）
      type: (node.data?.nodetype as string) || 'default',
      position: node.position,
      data: (() => {
        const data = { ...node.data };
        delete data.runState;
        delete data.paras;//参数走 flow_node 分表，不重复存图（单一事实源）
        return data;
      })(),
    })),
    edges: edges.value.map(edge => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      sourceHandle: edge.sourceHandle,
      targetHandle: edge.targetHandle,
      type: edge.type,
      label: edge.label,
      style: edge.style,
      markerEnd: edge.markerEnd,
      data: edge.data,
    })),
    meta: { savedAt: new Date().toISOString(), version: '1.0.0' },
  };
  const paramRows: FlowNodeParamRow[] = nodes.value.map(node => ({
    nodeid: node.id,
    nodetype: (node.data?.nodetype as string) || '',
    paras: JSON.stringify(node.data?.paras || {}),
  }));
  return { flowjson: JSON.stringify(flowData), nodes: paramRows };
};

const removeInvalidEdges = () => {
  const validNodeIds = nodes.value.map(node => node.id);
  edges.value = edges.value.filter(edge =>
    validNodeIds.includes(edge.source) && validNodeIds.includes(edge.target)
  );
};

//---------------- 试运行节点状态回显（子面板抛出；按 nodeid 映射给节点着色 + 路径连线描绿） ----------------
/**
 * 试运行/监控用节点运行状态回显：done→success（绿框+✓徽标）/ active→running（橙框呼吸动画）
 * / error→error（红框+✕徽标）/ 其余（pending、空）清零不变色。
 * 另按 trail 相邻节点对把经过路径的连线描绿加粗，未经过的还原默认配色。
 * runState 与连线描色均为纯瞬态：buildDraft 与 graphSignature 均已剔除，不污染草稿与脏检查。
 */
const applyRunStates = (
  states: { id: string; state: string }[],
  trail: { id: string; state: string }[] = [],
  pathEdges: string[] = [],
) => {
  const stateMap = new Map(states.map(s => [s.id, s.state]));
  for (const node of nodes.value) {
    const runState = stateToRunState(stateMap.get(node.id));
    (node.data as Record<string, unknown>).runState = runState || undefined;
  }
  //经过路径连线：优先按"实际过边 id"精确高亮（同对多条件线只亮命中的一条）；
  //旧实例无 pathEdges 时，回退 trail 相邻节点对推断
  const useEdgeIds = pathEdges.length > 0;
  const pathPairs = new Set<string>();
  if (!useEdgeIds) {
    for (let i = 0; i + 1 < trail.length; i++) {
      pathPairs.add(trail[i].id + '>' + trail[i + 1].id);
    }
  }
  for (const edge of edges.value) {
    const onPath = useEdgeIds
      ? pathEdges.includes(edge.id)
      : pathPairs.has(edge.source + '>' + edge.target);
    //保留边原基础配色（失败黄/无人青/条件红/普通蓝），仅经过路径叠加绿色高亮，不覆盖语义颜色
    edge.style = onPath
      ? PATH_EDGE_STYLE
      : edgeBaseStyle((edge.data as Record<string, unknown> | undefined));
  }
};

//---------------- 脏检查（签名含标题/参数/条件，剔除 runState 瞬态） ----------------
const graphSignature = () => JSON.stringify({
  n: nodes.value.map(n => ({
    id: n.id,
    x: Math.round(n.position.x),
    y: Math.round(n.position.y),
    t: (n.data?.nodetype as string) ?? '',
    title: (n.data?.title as string) ?? '',
    p: n.data?.paras ?? {},
  })),
  e: edges.value.map(e => ({
    id: e.id,
    s: e.source,
    t: e.target,
    c: ((e.data as Record<string, unknown> | undefined)?.condition as string) ?? '',
  })),
});
let savedSignature = '';
const isGraphDirty = () => graphSignature() !== savedSignature;
const markSaved = () => { savedSignature = graphSignature(); };

defineExpose({ isGraphDirty, doSave, doPublish });
</script>

<style scoped>
/*连线标签背景：paint-order 光晕（描边画在文字下层），精确贴合文字且不受测量时序影响 */
.flow-canvas-root :deep(.vue-flow__edge-text) {
  paint-order: stroke;
  stroke: #ffffff;
  stroke-width: 4px;
  stroke-linejoin: round;
}

.flow-canvas-root,
.flow-canvas-container {
  height: 100%;
  min-height: 0;
}

.palette-aside {
  overflow: hidden;
  display: flex;
  flex-direction: column;
  margin-right: 15px;
}

.palette-head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  padding-bottom: 8px;
  margin-bottom: 10px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.palette-flowname {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.palette-close {
  cursor: pointer;
  color: var(--el-text-color-secondary);
  flex-shrink: 0;
}

.palette-close:hover {
  color: var(--el-color-primary);
}

/*中间节点列表区：占满剩余高度，超高仅此区滚动（头部/底部操作区固定）；
  右侧预留滚动条通道（padding），节点卡不伸到滚动条底下；细滚动条省横向空间*/
.palette-scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding-right: 8px;
  scrollbar-width: thin;
}

.palette-scroll::-webkit-scrollbar {
  width: 5px;
}

.palette-scroll::-webkit-scrollbar-thumb {
  background: #c0c4cc;
  border-radius: 3px;
}

.palette-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 10px;
  text-align: center;
}

.palette-usage {
  font-size: 12px;
  line-height: 1.8;
  color: var(--el-text-color-placeholder);
  text-align: center;
  margin-top: 4px;
}

.palette-actions {
  flex-shrink: 0;
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid var(--el-border-color-lighter);
}

.palette-version {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  text-align: center;
  margin-bottom: 8px;
}

.palette-btn {
  width: 100%;
  margin-left: 0 !important;
  margin-top: 8px;
}

.canvas-main {
  padding: 0;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

/*画布工作区（右缘轨道的定位基准）*/
.canvas-workarea {
  position: relative;
  flex: 1 1 auto;
  display: flex;
  min-height: 0;
}

/*右缘轨道：钉右缘、纵向堆叠、整组垂直居中；把手/卡片均右对齐贴边*/
.canvas-right-rail {
  position: absolute;
  right: 0;
  top: 50%;
  transform: translateY(-50%);
  z-index: 20;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
}

.canvas-box {
  flex: 1;
  min-width: 0;
  min-height: 0;
  border-radius: 8px;
  position: relative;
  overflow: hidden;
}

.flow_component {
  cursor: pointer;
  margin-bottom: 14px;
  border-radius: 4px;
  color: #ffffff;
  padding: 12px 8px;
  vertical-align: middle;
  border: 2px solid var(--el-skc-theme-color);
  font-size: 12px;
  text-align: center;
}

.flow_component:hover {
  opacity: 0.85;
}

/*业务流转节点卡片：边框同其他节点（继承主题色），仅浅灰底+灰字弱化*/
.skc_var-tool {
  background-color: #f4f4f5;
  color: #606266;
}

.skc_primary {
  background-color: var(--el-color-primary);
}

.skc_success {
  background-color: var(--el-color-success);
}

.skc_info {
  background-color: var(--el-color-info);
}

/*事件触发节点卡片：warning 琥珀色（触发/通知语义）*/
.skc_event-trigger {
  background-color: var(--el-color-warning);
}

.skc_warning {
  background-color: #7C6DBA;
}

/*定时等待节点卡片：青色 teal（等待语义；避开 START 翠绿）*/
.skc_timer {
  background-color: #13a4b4;
}

/*面板启动块：翠绿（开始=通行）；结束块见 .skc_end-node（className=start-node/end-node）*/
.skc_start-node {
  background-color: var(--el-color-success);
}

.skc_end-node {
  background-color: var(--el-color-danger);
}

.flow-background-grid {
  background-color: #f0f2f5;
  background-image:
    linear-gradient(#e0e0e0 1px, transparent 1px),
    linear-gradient(90deg, #e0e0e0 1px, transparent 1px);
  background-size: 20px 20px;
  z-index: 0;
}

:deep(.start-node) {
  border-radius: 38px;
  background-color: var(--el-color-success);
  color: #fff;
  font-size: 14px;
  position: relative;
  z-index: 2;
  width: 150px;
}

:deep(.end-node) {
  border-radius: 38px;
  background-color: var(--el-color-danger);
  color: #fff;
  font-size: 14px;
  position: relative;
  z-index: 2;
  width: 150px;
}

:deep(.primary) {
  border-radius: 8px;
  background-color: var(--el-color-primary);
  color: #fff;
  position: relative;
  z-index: 2;
}

.custom-handle-source {
  width: 12px;
  height: 12px;
  background: var(--el-skc-theme-h-color);
  border: 2px solid #fff;
  border-radius: 50%;
}

.custom-handle-target {
  width: 12px;
  height: 12px;
  background: var(--el-skc-theme-color);
  border: 2px solid #fff;
  border-radius: 50%;
  opacity: 0.5;
}

:deep(.vue-flow__edge-path) {
  marker-end: url(#flowarrowhead) !important;
}

:deep(.vue-flow__node-default) {
  border: 0px;
  background-color: transparent;
  width: auto;
}

:deep(.vue-flow__node-default.selected) {
  border: 0px;
  background-color: #ffffff;
  box-shadow: none;
  opacity: 0.9;
}

:deep(marker#flowarrowhead polygon) {
  fill: #435ebe !important;
}

/* 节点运行状态高亮（试运行面板回显驱动；监控页复用同一字段）：
   粗边框 + 外扩光环 + 辉光三层叠加，深浅画布上都醒目；右上角状态徽标；
   进行中节点呼吸动画持续吸引视线 */
.node-run-success,
.node-run-running,
.node-run-processing,
.node-run-error {
  position: relative;
  border-radius: 12px;
}

/*自动节点后台执行中：蓝色虚线呼吸（区别于人工待办橙色），无角标*/
.node-run-processing {
  border: 3px dashed #409eff;
  animation: node-run-processing-pulse 1.4s ease-in-out infinite;
}

@keyframes node-run-processing-pulse {

  0%,
  100% {
    box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.35), 0 0 8px rgba(64, 158, 255, 0.5);
  }

  50% {
    box-shadow: 0 0 0 8px rgba(64, 158, 255, 0.15), 0 0 18px rgba(64, 158, 255, 0.8);
  }
}

.node-run-success {
  border: 3px solid #67c23a;
  box-shadow: 0 0 0 4px rgba(103, 194, 58, 0.25), 0 4px 14px rgba(103, 194, 58, 0.45);
}

.node-run-success::after {
  content: '✓';
  position: absolute;
  top: -10px;
  right: -10px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #67c23a;
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  line-height: 20px;
  text-align: center;
  border: 2px solid #fff;
  z-index: 3;
}

.node-run-running {
  border: 3px solid #e6a23c;
  animation: node-run-pulse 1.6s ease-in-out infinite;
}

.node-run-running::after {
  content: '';
  position: absolute;
  top: -10px;
  right: -10px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #e6a23c;
  border: 2px solid #fff;
  z-index: 3;
}

.node-run-error {
  border: 3px solid #f56c6c;
  box-shadow: 0 0 0 4px rgba(245, 108, 108, 0.25), 0 4px 14px rgba(245, 108, 108, 0.45);
}

.node-run-error::after {
  content: '✕';
  position: absolute;
  top: -10px;
  right: -10px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #f56c6c;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  line-height: 20px;
  text-align: center;
  border: 2px solid #fff;
  z-index: 3;
}

@keyframes node-run-pulse {

  0%,
  100% {
    box-shadow: 0 0 0 3px rgba(230, 162, 60, 0.4), 0 0 10px rgba(230, 162, 60, 0.55);
  }

  50% {
    box-shadow: 0 0 0 8px rgba(230, 162, 60, 0.18), 0 0 20px rgba(230, 162, 60, 0.85);
  }
}
</style>
