<template>
  <div style=" font-family: sans-serif;">
    <!-- 容器 -->
    <el-container>
      <el-aside width="200px">
        <el-container>
          <el-main>
            <div style="overflow: auto;max-height: calc(100vh - 374px);">
              <div v-for="item in props.components" :key="item.type" class="flow_component"
                :class="'skc_' + item.className" draggable="true" @dragstart="(event) => onDragStart(event, item)">
                <el-tooltip class="box-item" effect="light" :content="item.note" placement="right">
                  <div class="skc_title">
                    <div>
                      <!-- 动态渲染图标 -->
                      <el-icon :size="18" style="vertical-align: middle; ">
                        <component :is="item.iconName" />
                      </el-icon>{{ item.title }}
                    </div>
                  </div>
                </el-tooltip>
              </div>
            </div>
          </el-main>
          <el-footer>
            <div style="padding: 10px;">
              <el-button type="success" @click="saveFlow" size="large">保存流程</el-button>
              <el-button type="warning" @click="checkFlow" size="large">校验</el-button>
            </div>
          </el-footer>
        </el-container>
      </el-aside>
      <el-main>
        <div ref="flowContainerRef" @dragover.prevent="onDragOver" @dragleave="onDragLeave" @drop="onDrop"
          class="flow-background-grid"
          style="height:calc(100vh - 374px); border: 1px solid #ddd; border-radius: 8px; position: relative; background-color: #eeeeee; overflow: hidden;">
          <svg
            style="position: absolute; top: 0; left: 0; width: 100%; height: 100%; pointer-events: none; z-index: 0;">
            <defs>
              <!-- 确保 id 与 markerEnd 中的引用完全一致 -->
              <marker id="arrowhead" markerWidth="10" markerHeight="7" refX="9" refY="3.5" orient="auto">
                <polygon points="0 0, 10 3.5, 0 7" fill="#435ebe" />
              </marker>
            </defs>
          </svg>
          <VueFlow v-model:nodes="nodes" v-model:edges="edges" fit-view-once :default-edge-options="{
            type: 'smoothstep',
            animated: true,
            style: { stroke: '#435ebe', strokeWidth: 2 },
            markerEnd: 'url(#arrowhead)'
          }" @connect="onConnect" @edge-click="onEdgeClick" @node-click="onNodeClick"
            @node-context-menu="onNodeContextMenu" @edge-context-menu="onEdgeContextMenu" class="my-vue-flow">
            <template #node-default="nodeProps">
              <div
                :class="[nodeProps.data.className, nodeProps.data.runState ? 'node-run-' + nodeProps.data.runState : '']">
                <Aiflow_flow_node :node="nodeProps"></Aiflow_flow_node>
                <!-- 顶部 Handle -->
                <Handle type="source" :position="Position.Bottom" :id="`${nodeProps.id}-top-source`"
                  class="custom-handle-source" />
                <Handle type="target" :position="Position.Top" :id="`${nodeProps.id}-top-target`"
                  class="custom-handle-target" />
                <!-- 底部 Handle -->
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
        <Aiflow_flow_edge_win ref="edgeWinRef" :edges="edges" :component-base-api-url="props.componentBaseApiUrl">
        </Aiflow_flow_edge_win>
        <Aiflow_flow_node_win :component-base-api-url="props.componentBaseApiUrl" :flow-id="props.flowId" ref="nodeWinRef">
        </Aiflow_flow_node_win>
      </el-main>
    </el-container>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue';
import { Handle, Position, useVueFlow, VueFlow } from '@vue-flow/core';
import type { Node, Edge, Connection, EdgeMouseEvent, NodeMouseEvent } from '@vue-flow/core';
import '@vue-flow/core/dist/style.css';
import '@vue-flow/core/dist/theme-default.css';
import Aiflow_flow_node from './flow_components/aiflow_flow_node.vue';
import { MiniMap } from '@vue-flow/minimap';
import Aiflow_flow_edge_win from './flow_components/aiflow_flow_edge_win.vue';
import Aiflow_flow_node_win from './flow_components/aiflow_flow_node_win.vue';
import AiflowUtils from './utils/AiflowUtils';
import farmContextMenuUtils from '@/hook/farmContextMenuUtils';
import type { AiflowNodeComponent } from './type/AiflowNodeComponent';
import FarmNotice from '@/components/msg/FarmNotice';
import { ElMessage, ElMessageBox } from 'element-plus';
const edgeWinRef = ref();
const nodeWinRef = ref();
const { project, addNodes: vueFlowAddNodes, fitView } = useVueFlow();
const nodes = ref<Node[]>([
  { id: 'start', type: 'default', position: { x: 300, y: 150 }, data: { title: '开始', className: 'start-node' } },
  { id: 'end', type: 'default', position: { x: 300, y: 550 }, data: { title: '结束', className: 'end-node' } }
]);

const props = defineProps({
  saveHandle: {
    type: Function,
    required: true,
  }, jsonString: {
    type: String,
    required: true,
  }, components: {
    type: Array<AiflowNodeComponent>,
    required: true,
  },
  flowId: {//当前所在流程的 id（透传给节点弹窗，用于"从同类型组件复用"抽屉展示节点名）
    type: String,
    required: false,
    default: '',
  },
  componentBaseApiUrl: {//组件保存地址前缀
    type: String,
    required: true,
  },
});

const edges = ref<Edge[]>([
  {
    id: 'start-end',
    source: 'start',
    target: 'end',
    type: 'smoothstep',
    label: `start-end`, // 自动添加标签
    // 显式指定 markerEnd，防止默认配置未覆盖
    markerEnd: 'url(#arrowhead)',
    style: { stroke: '#435ebe', strokeWidth: 2 }
  }
]);

const draggedNode = reactive({
  item: {} as AiflowNodeComponent,
  dragging: false,
});

/**
 * 清除正在拖拽的样式
 */
const clearDraggingStyle = () => {
  document.body.style.userSelect = '';
};

// 新增：处理边的右键点击
const onEdgeContextMenu = (event: EdgeMouseEvent) => {
  event.event.preventDefault();
  if (event.event instanceof MouseEvent) {
    farmContextMenuUtils.showContextMenu([{
      title: '删除',
      handle: () => {
        // 删除边
        AiflowUtils.removeEdge(edges.value, event.edge.id);
      }
    }], event.event as MouseEvent);
  }
};

// 新增：处理边的右键点击
const onNodeContextMenu = (event: NodeMouseEvent) => {
  if (['start-node', 'end-node'].includes(event.node.data.className)) {
    return;
  }
  event.event.preventDefault();
  if (event.event instanceof MouseEvent) {
    farmContextMenuUtils.showContextMenu([{
      title: '删除',
      handle: () => {
        const nodeId = event.node.id;
        // 删除边
        AiflowUtils.removeNode(nodes.value, event.node.id);
        // 再删除所有与该节点相关的边
        edges.value = edges.value.filter(
          edge => edge.source !== nodeId && edge.target !== nodeId
        );
      }
    }], event.event as MouseEvent);
  }
};

/**
 * 处理拖拽经过事件
 */
const onDragOver = (event: DragEvent) => {
  event.preventDefault();
  if (draggedNode.item.className && event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move';
  }
};
/**
 * 处理拖拽离开事件
 */
const onDragLeave = () => {
  // 可以在这里添加视觉反馈
};




/**
 * 处理拖拽开始事件
 */
const onDragStart = (event: DragEvent, item: AiflowNodeComponent) => {
  if (event.dataTransfer) {
    event.dataTransfer.setData('application/vueflow', item.className);
    event.dataTransfer.effectAllowed = 'move';
  }
  draggedNode.item = item;
  // 设置拖拽时的鼠标样式
  document.body.style.userSelect = 'none';
  // 监听 dragend（即使 drop 没触发也会执行）
  const handleDragEnd = () => {
    clearDraggingStyle();
    window.removeEventListener('dragend', handleDragEnd);
  };
  window.addEventListener('dragend', handleDragEnd);
};
const flowContainerRef = ref<HTMLElement | null>(null);
/**
 * 处理放置事件 - 核心函数
 */
const onDrop = (event: DragEvent) => {
  event.preventDefault();
  clearDraggingStyle(); // 👈 恢复文本选择
  if (!flowContainerRef.value) return;
  const bounds = flowContainerRef.value.getBoundingClientRect();
  // 2. 计算鼠标相对于容器左上角的坐标
  // clientX/Y 是相对于浏览器窗口
  // bounds.left/top 是容器距离浏览器窗口左边/顶部的距离
  const x = event.clientX - bounds.left - 80;
  const y = event.clientY - bounds.top - 80;
  const position = project({
    x,
    y,
  });
  const newData = { ...draggedNode.item };
  // 创建新节点
  const newNode: Node = {
    id: `${Date.now()}`,
    position,
    data: newData
  };
  // 使用 useVueFlow 的 addNodes 方法添加节点（推荐方式）
  vueFlowAddNodes(newNode);
};
// eslint-disable-next-line @typescript-eslint/no-unused-vars
const addNode = (item: AiflowNodeComponent) => {
  nodes.value.push({
    id: `${nodes.value.length + 1}`,
    type: 'default',
    position: { x: 100, y: 150 },
    data: item
  });
};



const onConnect = (connection: Connection) => {
  // 1. 基础校验：确保有源节点和目标节点
  if (!connection.source || !connection.target) {
    return;
  }

  // 2. 生成唯一的 ID (防止重复连线覆盖)
  // 格式示例: e1-2-sourceHandle-targetHandle
  const edgeId = `e${connection.source}-${connection.target}-${connection.sourceHandle ?? 'default'}-${connection.targetHandle ?? 'default'}`;

  // 3. 检查是否已存在该连线 (可选，防止重复添加)
  const exists = edges.value.some((e) => e.id === edgeId);
  if (exists) {
    return;
  }

  // 4. 手动构建新的 Edge 对象
  const newEdge: Edge = {
    id: edgeId,
    source: connection.source,
    target: connection.target,
    sourceHandle: connection.sourceHandle,
    targetHandle: connection.targetHandle,
    label: ``, // 自动添加标签
    // 在这里定义你想要的样式
    type: 'smoothstep',
    animated: true,
    style: {
      stroke: '#435ebe',
      strokeWidth: 2
    },
    markerEnd: 'url(#arrowhead)', // 确保箭头 ID 正确
    data: {},
  };

  // 5. 添加到响应式数组
  edges.value.push(newEdge);
};

const onEdgeClick = (edgeMouseEvent: EdgeMouseEvent) => {
  edgeWinRef.value.openWin(true, edgeMouseEvent.edge, nodes);
};

const onNodeClick = (nodeMouseEvent: NodeMouseEvent) => {
  if (['start-node', 'end-node'].includes(nodeMouseEvent.node.data.className)) {
    return;
  }
  nodeWinRef.value.openWin(true, nodeMouseEvent.node.data);
};

/**
 * 检查流程图
 * 1.流程是否闭合
 * 2.流程是否有死循环
 * 3.所有节点是否都从开始到结束
 */
const checkFlow = () => {
  const errorMsg = AiflowUtils.checkFlow(edges.value, nodes.value);
  if (errorMsg) {
    FarmNotice.alertByError(errorMsg);
  } else {
    FarmNotice.alertByInfo("校验成功");
  }
}
/**
 * 删除没有其中一端节点的边
 */
const removeInvalidEdges = () => {
  // 获取所有有效的节点ID
  const validNodeIds = nodes.value.map(node => node.id);

  // 过滤出有效的边，即其source和target都在有效节点ID列表中的边
  edges.value = edges.value.filter(edge =>
    validNodeIds.includes(edge.source) && validNodeIds.includes(edge.target)
  );
};
/**
 * 设置节点运行状态（流程测试时画布高亮）。
 * @param nodeId 节点id（与后端执行轨迹的nodeId同源）
 * @param runState 'running'|'success'|'error'|'stopped'|null（null清除）
 */
const setNodeRunState = (nodeId: string, runState: string | null) => {
  const node = nodes.value.find((n) => n.id === nodeId);
  if (!node) {
    return;
  }
  const data = { ...node.data };
  if (runState) {
    data.runState = runState;
  } else {
    delete data.runState;
  }
  node.data = data;
};

/**
 * 清除全部节点的运行状态（新一轮测试开始时调用）
 */
const clearNodeRunStates = () => {
  for (const node of nodes.value) {
    if (node.data?.runState) {
      const data = { ...node.data };
      delete data.runState;
      node.data = data;
    }
  }
};

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// 未保存修改检测（脏检查）：父窗口关闭前调用 isGraphDirty 提示用户。
// 签名只纳入随流程定义保存的结构性字段（节点id/位置/类型、边id/连接关系/条件），
// 剔除 runState（测试高亮）等瞬态数据，避免测试运行造成误报。
const graphSignature = () => JSON.stringify({
  n: nodes.value.map(n => ({
    id: n.id,
    x: Math.round(n.position.x),
    y: Math.round(n.position.y),
    t: (n.data?.type as string) ?? '',
    c: (n.data?.className as string) ?? '',
  })),
  e: edges.value.map(e => ({
    id: e.id,
    s: e.source,
    t: e.target,
    c: ((e.data as Record<string, unknown> | undefined)?.condition as string) ?? '',
  })),
});
let savedSignature = '';

/** 流程图是否有未保存的修改（父窗口 before-close 时调用） */
const isGraphDirty = () => graphSignature() !== savedSignature;

/** 保存成功后由父窗口调用，将当前图状态标记为"已保存"基线 */
const markSaved = () => {
  savedSignature = graphSignature();
};

defineExpose({ setNodeRunState, clearNodeRunStates, isGraphDirty, markSaved });

const saveFlow = async () => {
  // 1. 先进行流程校验
  // 假设 AiflowUtils.checkFlow 返回错误消息字符串，无错误返回 null/undefined/空字符串
  const errorMsg = AiflowUtils.checkFlow(edges.value, nodes.value);

  if (errorMsg) {
    FarmNotice.alertByError(errorMsg);
    return; // 终止执行
  }

  try {
    // 2. 弹出确认框
    await ElMessageBox.confirm(
      '确定要保存当前流程图吗？<br/>这将覆盖之前的版本。',
      '保存确认',
      {
        confirmButtonText: '确定保存',
        cancelButtonText: '再检查一下',
        type: 'info',
        dangerouslyUseHTMLString: true,
      }
    );
    // 3. 数据序列化 (关键步骤)
    // VueFlow 的 nodes/edges 是响应式代理对象，直接 JSON.stringify 可能会包含多余属性或报错
    // 我们需要提取纯净的数据
    const flowData = {
      nodes: nodes.value.map(node => ({
        id: node.id,
        type: node.type,
        position: node.position,
        //剔除测试运行高亮状态（runState不随流程定义保存）
        data: (() => { const data = { ...node.data }; delete data.runState; return data; })(),
        // 如果有其他需要保存的顶层属性，可以在这里添加
        // style: node.style,
        // className: node.className,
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
        data: edge.data, // <-- 这一行是关键！
      })),
      meta: {
        savedAt: new Date().toISOString(),
        version: '1.0.0'
      }
    };
    const flowJson = JSON.stringify(flowData, null, 2); // 格式化 JSON 方便阅读
    // 4. 调用父组件传入的回调函数
    if (typeof props.saveHandle === 'function') {
      await props.saveHandle(flowJson);
    } else {
      ElMessage.error('未找到保存回调函数');
    }
  } catch (error) {
    // 用户点击了"取消"或关闭了弹窗，ElMessageBox 会抛出异常
    if (error === 'cancel' || (error as { action: string }).action === 'cancel') {
      ElMessage.info('已取消保存');
    } else {
      console.error('保存过程发生未知错误:', error);
      ElMessage.error('保存过程中发生错误');
    }
  }
}
onMounted(async () => {
  if (props.jsonString) {
    try {
      const flowData = JSON.parse(props.jsonString);

      // 获取 useVueFlow 实例以使用 setNodes/setEdges API
      // 注意：必须在 setup 或 onMounted 中调用 useVueFlow 才能获取当前实例
      const { setNodes, setEdges } = useVueFlow();

      // 1. 处理节点数据
      if (flowData.nodes && Array.isArray(flowData.nodes)) {
        const loadedNodes = flowData.nodes.map((node: Node) => ({
          id: node.id,
          type: node.type || 'default',
          position: node.position,
          data: node.data,
          style: node.style,
          zIndex: node.zIndex
        }));
        // 【关键】使用 setNodes 直接替换内部状态，确保完全同步
        setNodes(loadedNodes);
        // 同步更新本地 ref 供模板和其他逻辑使用
        nodes.value = loadedNodes;
      }

      // 2. 处理连线数据
      if (flowData.edges && Array.isArray(flowData.edges)) {
        const loadedEdges = flowData.edges.map((edge: Edge) => ({
          id: edge.id,
          source: edge.source,
          target: edge.target,
          sourceHandle: edge.sourceHandle,
          targetHandle: edge.targetHandle,
          type: edge.type || 'smoothstep',
          label: edge.label,
          style: { stroke: edge.label ? '#bc2c2e' : '#435ebe', strokeWidth: edge.label ? 3 : 2 },
          markerEnd: edge.markerEnd || 'url(#arrowhead)',
          animated: edge.animated ?? true,
          data: edge.data || {}, // <-- 这一行必须加上！
        }));
        // 【关键】使用 setEdges 直接替换内部状态，修复无法删除连线的问题
        setEdges(loadedEdges);
        // 同步更新本地 ref
        edges.value = loadedEdges;
      }
      // 清理无效的边
      removeInvalidEdges();
      await nextTick();
      // 加载完成：以当前图状态作为"已保存"基线（须在 removeInvalidEdges 之后捕获）
      savedSignature = graphSignature();
      setTimeout(() => {
        fitView({
          padding: 0.2, // 增加一点边距，体验更好
          duration: 500 // 如果有动画过渡，可以设置时长 (取决于版本支持)
        });
      }, 100);
      ElMessage.success('流程图加载成功');
    } catch (error) {
      console.error('解析流程图JSON失败:', error);
      FarmNotice.alertByError('流程图数据格式错误，无法加载');
    }
  }
});
</script>

<style scoped>
/* 流程测试-节点运行状态高亮（执行轨迹联动） */
.node-run-running {
  border: 2px solid #e6a23c;
  border-radius: 8px;
  animation: nodeRunBreath 1.2s ease-in-out infinite;
}

.node-run-success {
  border: 2px solid #67c23a;
  border-radius: 8px;
}

.node-run-error {
  border: 2px solid #f56c6c;
  border-radius: 8px;
}

.node-run-stopped {
  border: 2px dashed #909399;
  border-radius: 8px;
}

@keyframes nodeRunBreath {
  0%,
  100% {
    box-shadow: 0 0 0 0 rgba(230, 162, 60, 0.5);
  }

  50% {
    box-shadow: 0 0 8px 3px rgba(230, 162, 60, 0.5);
  }
}

/* 定义网格背景 */
.flow-background-grid {
  background-color: #f0f2f5;
  /* 底色 */
  /* 使用线性渐变绘制网格线 */
  background-image:
    linear-gradient(#e0e0e0 1px, transparent 1px),
    linear-gradient(90deg, #e0e0e0 1px, transparent 1px);
  /* 控制网格大小 (20px x 20px) */
  background-size: 20px 20px;
  /* 确保背景位于最底层，且不被子元素遮挡 */
  z-index: 0;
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

/* Dify 等外部平台调用节点：用低饱和度精致紫区分内部 LLM（success 绿）与开始节点（warning 橙），且不刺眼 */
.skc_warning {
  background-color: #7C6DBA;
}

/* Agent 智能体节点：墨绿色，区分内部 LLM（success 亮绿）与 Dify 外部平台（紫） */
.skc_agent {
  background-color: #1F7A5C;
}

.flow_component {
  cursor: pointer;
  margin-bottom: 20px;
  margin-right: 20px;
  border-radius: 4px;
  color: #ffffff;
  padding: 16px 10px;
  vertical-align: middle;
  border: 2px solid var(--el-skc-theme-color);
  font-size: 12px;

  .skc_title {
    font-size: 1.1em;

    .el-icon {
      font-size: 18px;
      top: -1px;
      margin-right: 4px;
    }
  }

  .skc_note {
    font-size: 0.9em;
    margin-top: 10px;
  }
}

.flow_component:hover {
  opacity: 1;
  margin-right: 14px;
  margin-left: 6px;
}


:deep(.start-node) {
  border-radius: 38px;
  background-color: var(--el-color-warning);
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

:deep(.default-node) {
  border-radius: 4px;
  background-color: var(--el-color-info);
  border: 2px solid var(--el-skc-theme-h-color);
  color: #fff;
  font-size: 14px;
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

/* 【关键修复点 2】
   强制覆盖 Vue Flow 内部可能存在的 marker-end 重置
   使用 :deep 确保样式穿透到组件内部
*/
:deep(.vue-flow__edge-path) {
  marker-end: url(#arrowhead) !important;
}

/*
 * 默认节点样式
 */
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

/* 可选：如果箭头颜色不对，也可以强制填充色，但通常 polygon fill 即可 */
:deep(marker#arrowhead polygon) {
  fill: #435ebe !important;
}
</style>
