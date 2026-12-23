import type { Node, Edge, Connection } from "@vue-flow/core";

/**
 * 生成唯一的节点 ID
 */
function generateNodeId(nodes: Node[]): string {
  const maxId = nodes.reduce((max, node) => {
    const num = parseInt(node.id, 10);
    return isNaN(num) ? max : Math.max(max, num);
  }, 0);
  return `${maxId + 1}`;
}

/**
 * 创建新节点
 */
function createNode(
  id: string,
  label: string = "新节点",
  position: { x: number; y: number } = { x: 100, y: 150 },
  className?: string,
): Node {
  return {
    id,
    type: "default",
    position,
    data: {
      label,
      ...(className && { className }),
    },
  };
}

/**
 * 添加节点到节点数组
 */
function addNode(
  nodes: Node[],
  options: {
    label?: string;
    position?: { x: number; y: number };
    className?: string;
  } = {},
): Node {
  const {
    label = "新节点",
    position = { x: 100, y: 150 },
    className,
  } = options;

  const nodeId = generateNodeId(nodes);
  const newNode = createNode(nodeId, label, position, className);
  nodes.push(newNode);
  return newNode;
}

/**
 * 删除节点
 */
function removeNode(nodes: Node[], nodeId: string): boolean {
  const index = nodes.findIndex((node) => node.id === nodeId);
  if (index !== -1) {
    nodes.splice(index, 1);
    return true;
  }
  return false;
}

/**
 * 更新节点位置
 */
function updateNodePosition(
  nodes: Node[],
  nodeId: string,
  position: { x: number; y: number },
): boolean {
  const node = nodes.find((node) => node.id === nodeId);
  if (node) {
    node.position = position;
    return true;
  }
  return false;
}

/**
 * 更新节点标签
 */
function updateNodeLabel(
  nodes: Node[],
  nodeId: string,
  label: string,
): boolean {
  const node = nodes.find((node) => node.id === nodeId);
  if (node) {
    if (!node.data) node.data = {};
    node.data.label = label;
    return true;
  }
  return false;
}

/**
 * 批量添加多个节点
 */
function addMultipleNodes(
  nodes: Node[],
  nodeConfigs: Array<{
    label?: string;
    position?: { x: number; y: number };
    className?: string;
  }>,
): Node[] {
  const newNodes: Node[] = [];
  nodeConfigs.forEach((config) => {
    const newNode = addNode(nodes, config);
    newNodes.push(newNode);
  });
  return newNodes;
}

/**
 * 创建连线对象
 */
function createEdge(connection: Connection): Edge | null {
  if (!connection.source || !connection.target) {
    return null;
  }

  const sourceHandle = connection.sourceHandle ?? "default";
  const targetHandle = connection.targetHandle ?? "default";
  const edgeId = `e${connection.source}-${connection.target}-${sourceHandle}-${targetHandle}`;

  return {
    id: edgeId,
    source: connection.source,
    target: connection.target,
    sourceHandle,
    targetHandle,
    type: "smoothstep",
    animated: true,
    style: {
      stroke: "#435ebe",
      strokeWidth: 2,
    },
    markerEnd: "url(#arrowhead)",
  };
}

/**
 * 添加连线
 */
function addEdge(edges: Edge[], connection: Connection): boolean {
  if (!connection.source || !connection.target) {
    return false;
  }

  const sourceHandle = connection.sourceHandle ?? "default";
  const targetHandle = connection.targetHandle ?? "default";
  const edgeId = `e${connection.source}-${connection.target}-${sourceHandle}-${targetHandle}`;

  // 检查是否已存在
  const exists = edges.some((e) => e.id === edgeId);
  if (exists) return false;

  const newEdge = createEdge(connection);
  if (newEdge) {
    edges.push(newEdge);
    return true;
  }
  return false;
}

/**
 * 删除连线
 */
function removeEdge(edges: Edge[], edgeId: string): boolean {
  const index = edges.findIndex((edge) => edge.id === edgeId);
  if (index !== -1) {
    edges.splice(index, 1);
    return true;
  }
  return false;
}

/**
 * 删除与节点相关的所有连线
 */
function removeEdgesByNode(edges: Edge[], nodeId: string): number {
  let count = 0;
  for (let i = edges.length - 1; i >= 0; i--) {
    if (edges[i].source === nodeId || edges[i].target === nodeId) {
      edges.splice(i, 1);
      count++;
    }
  }
  return count;
}

/**
 * 检查流程图
 * 1. 流程是否闭合 (从 Start 能否到达 End)
 * 2. 流程是否有死循环 (检测环)
 * 3. 所有节点是否都从开始到结束 (无孤立节点、无断头路)
 */
const checkFlow = (edges: Edge[], nodes: Node[]): string => {
  // 0. 基础数据准备
  if (nodes.length === 0) {
    return "流程图为空";
  }

  // 找到唯一的开始和结束节点
  const startNode = nodes.find((n) => n.data.className === "start-node");
  const endNode = nodes.find((n) => n.data.className === "end-node");

  if (!startNode) {
    return "流程缺失 [开始] 节点";
  }
  if (!endNode) {
    return "流程缺失 [结束] 节点";
  }

  // 构建邻接表 (Adjacency List): Map<SourceId, TargetId[]>
  const graph = new Map<string, string[]>();
  // 记录每个节点的入度 (In-degree)，用于检测孤立节点
  const inDegreeMap = new Map<string, number>();

  // 初始化
  nodes.forEach((node) => {
    graph.set(node.id, []);
    inDegreeMap.set(node.id, 0);
  });

  // 填充图数据
  edges.forEach((edge) => {
    const sources = graph.get(edge.source) || [];
    sources.push(edge.target);
    graph.set(edge.source, sources);

    // 增加目标节点的入度
    const currentIn = inDegreeMap.get(edge.target) || 0;
    inDegreeMap.set(edge.target, currentIn + 1);
  });

  // --- 检查点 1 & 3: 连通性与孤立节点 (BFS 遍历) ---
  const visited = new Set<string>();
  const queue: string[] = [startNode.id];
  const deadEndNodes: string[] = []; // 既不是结束节点，也没有出边的节点

  // 记录遍历路径用于环检测
  const recursionStack = new Set<string>();
  let cyclePath = "";

  // 辅助函数：检测环 (DFS)
  const detectCycle = (nodeId: string, path: string[]): boolean => {
    if (recursionStack.has(nodeId)) {
      // 发现环
      const cycleStartIndex = path.indexOf(nodeId);
      const cycleNodes = path.slice(cycleStartIndex);
      cyclePath = cycleNodes.join(" -> ") + " -> " + nodeId;
      return true;
    }

    if (visited.has(nodeId)) return false;

    visited.add(nodeId);
    recursionStack.add(nodeId);
    path.push(nodeId);

    const neighbors = graph.get(nodeId) || [];
    for (const neighbor of neighbors) {
      if (detectCycle(neighbor, path)) return true;
    }

    path.pop();
    recursionStack.delete(nodeId);
    return false;
  };

  // 1. 执行环检测 (DFS)
  // 注意：我们只从 Start 节点开始检测主流程的环。如果有独立的小环路，可能需要遍历所有未访问节点，但在工作流中通常只需关注从 Start 可达的部分。
  if (detectCycle(startNode.id, [])) {
    return `检测到死循环：${cyclePath}`;
  }

  // 2. 执行连通性检查 (BFS) - 重新清空 visited 以便统计可达性
  visited.clear();
  queue.length = 0;
  queue.push(startNode.id);

  while (queue.length > 0) {
    const currentId = queue.shift()!;
    if (visited.has(currentId)) continue;
    visited.add(currentId);

    const neighbors = graph.get(currentId) || [];

    // 检查是否是"断头路" (非结束节点，且没有输出连线)
    if (currentId !== endNode.id && neighbors.length === 0) {
      const node = nodes.find((n) => n.id === currentId);
      deadEndNodes.push(node?.data?.title || currentId);
    }

    for (const neighbor of neighbors) {
      if (!visited.has(neighbor)) {
        queue.push(neighbor);
      }
    }
  }

  // --- 结果分析 ---

  // 1. 检查是否到达了结束节点
  if (!visited.has(endNode.id)) {
    // 高亮显示阻断的节点逻辑可以在这里扩展
    return "流程不闭合：无法从 [开始] 节点到达 [结束] 节点";
  }

  // 2. 检查是否有不可达节点 (孤立节点)
  const allNodeIds = nodes.map((n) => n.id);
  const unreachableList = allNodeIds.filter((id) => !visited.has(id));

  if (unreachableList.length > 0) {
    const names = unreachableList
      .map((id) => {
        const n = nodes.find((node) => node.id === id);
        return n?.data?.title || id;
      })
      .join(", ");
    return `发现孤立节点 (无法从起点到达)：${names}`;
    // 注意：这里不 return，因为可能只是警告，流程主路是通的。如果想严格禁止，可以改为 error 并 return。
  }

  // 3. 检查断头路
  if (deadEndNodes.length > 0) {
    return `流程存在未结束路径 (非结束节点且无输出)：${deadEndNodes.join(", ")}`;
  }
  // console.log("流程校验详情:", {
  //   totalNodes: nodes.length,
  //   totalEdges: edges.length,
  //   reachableCount: visited.size,
  //   startId: startNode.id,
  //   endId: endNode.id,
  // });
  return "";
};

// ✅ 默认导出所有工具函数
export default {
  generateNodeId,
  createNode,
  addNode,
  removeNode,
  updateNodePosition,
  updateNodeLabel,
  addMultipleNodes,
  createEdge,
  addEdge,
  removeEdge,
  removeEdgesByNode,
  checkFlow,
};
