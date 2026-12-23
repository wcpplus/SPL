/**目标地图关系行（/relation 大写键；与树表格实体小写返回区分） */
export interface PerfTargetRelationRow {
  ID: string;
  PARENTID: string;
  NAME: string;
  TGTLEVEL: string;
  TAGS: string | null;
  STATE: string;
  BINDNAME?: string;
  CONTENT?: string | null;
  INDICATORCOUNT?: number;
}

export interface PerfTargetAlignRow {
  ID?: string;
  SRCID: string;
  DSTID: string;
  ALIGNTYPE: '1' | '2';
}

export interface TargetGraphIndexes {
  byId: Map<string, PerfTargetRelationRow>;
  childrenByParent: Map<string, PerfTargetRelationRow[]>;
  /**任一纵向/横向关系都视为直接对齐；横向双向存储在 Set 中自然去重 */
  directAlignById: Map<string, Set<string>>;
}

export interface FocusScope {
  /**聚焦总范围：主树＋直接对齐目标 */
  scopeIds: Set<string>;
  /**当前目标、完整祖先链和全部下级 */
  primaryIds: Set<string>;
  /**直接对齐目标（不含已在主树中的节点） */
  alignedIds: Set<string>;
}

export interface VisibleGraphScope {
  visibleIds: Set<string>;
  /**每个被折叠节点在当前模式范围内隐藏的全部后代数量 */
  hiddenCounts: Map<string, number>;
}

export interface GraphLayoutResult {
  positions: Record<string, { x: number; y: number }>;
  /**父节点不在可见集合中的布局根；是否连接虚拟总根由渲染层按全图/聚焦决定 */
  rootIds: string[];
}

export interface GraphPoint {
  x: number;
  y: number;
}

/**
 * 可读适应所需的整体缩放动作：总比例已不低于下限时返回 null；需要放大时受现有缩放上限约束。
 * totalScale 包含 ECharts 自动取景的原始比例与当前 roam 比例。
 */
export const getReadableFitZoom = (
  totalScale: number,
  currentZoom: number,
  minReadableScale = 0.65,
  maxZoom = 4,
): number | null => {
  if (!Number.isFinite(totalScale) || !Number.isFinite(currentZoom)
    || totalScale <= 0 || currentZoom <= 0 || totalScale >= minReadableScale) return null;
  return Math.min(maxZoom, currentZoom * minReadableScale / totalScale);
};

/**
 * 少量节点禁止自动取景放大：ECharts 会把短横线拉满画布，故返回两个不可见边界锚点，
 * 让坐标系按视口原尺寸取景。内容任一方向需要缩小才能容纳时不加锚点，沿用正常自适应。
 */
export const getNoUpscaleBounds = (
  points: GraphPoint[],
  viewportWidth: number,
  viewportHeight: number,
): [GraphPoint, GraphPoint] | null => {
  const valid = points.filter((point) => Number.isFinite(point.x) && Number.isFinite(point.y));
  if (valid.length === 0 || viewportWidth <= 0 || viewportHeight <= 0) return null;
  const xs = valid.map((point) => point.x);
  const ys = valid.map((point) => point.y);
  const minX = Math.min(...xs);
  const maxX = Math.max(...xs);
  const minY = Math.min(...ys);
  const maxY = Math.max(...ys);
  //为右侧标签卡片和上下阴影预留空间，不能只按圆点坐标计算
  const contentWidth = Math.max(maxX - minX + 360, 1);
  const contentHeight = Math.max(maxY - minY + 160, 1);
  const availableWidth = Math.max(viewportWidth - 80, 200);
  const availableHeight = Math.max(viewportHeight - 80, 200);
  const fitScale = Math.min(availableWidth / contentWidth, availableHeight / contentHeight);
  if (fitScale <= 1) return null;

  const centerX = (minX + maxX) / 2;
  const centerY = (minY + maxY) / 2;
  return [
    { x: centerX - availableWidth / 2, y: centerY - availableHeight / 2 },
    { x: centerX + availableWidth / 2, y: centerY + availableHeight / 2 },
  ];
};

export const buildTargetGraphIndexes = (
  rows: PerfTargetRelationRow[],
  aligns: PerfTargetAlignRow[],
): TargetGraphIndexes => {
  const byId = new Map(rows.map((row) => [row.ID, row]));
  const childrenByParent = new Map<string, PerfTargetRelationRow[]>();
  const directAlignById = new Map<string, Set<string>>();

  for (const row of rows) {
    const parentId = row.PARENTID || 'NONE';
    const children = childrenByParent.get(parentId) || [];
    children.push(row);
    childrenByParent.set(parentId, children);
  }

  const addDirect = (id: string, peerId: string) => {
    if (!byId.has(id) || !byId.has(peerId) || id === peerId) return;
    const peers = directAlignById.get(id) || new Set<string>();
    peers.add(peerId);
    directAlignById.set(id, peers);
  };
  for (const align of aligns) {
    //对齐查询是双向的：无论从哪一端聚焦，都应看到直接对端
    addDirect(align.SRCID, align.DSTID);
    addDirect(align.DSTID, align.SRCID);
  }
  return { byId, childrenByParent, directAlignById };
};

export const matchesTargetFilters = (
  row: PerfTargetRelationRow,
  filterTags: string[],
  filterLevel: string,
): boolean => {
  if (filterLevel && row.TGTLEVEL !== filterLevel) return false;
  if (filterTags.length > 0) {
    const keys = (row.TAGS || '').split(',').filter(Boolean);
    if (!filterTags.some((key) => keys.includes(key))) return false;
  }
  return true;
};

/**全图筛选：命中节点＋祖先链；无筛选时保留全集 */
export const collectGlobalScope = (
  rows: PerfTargetRelationRow[],
  indexes: TargetGraphIndexes,
  filterTags: string[],
  filterLevel: string,
): Set<string> => {
  if (!filterLevel && filterTags.length === 0) return new Set(rows.map((row) => row.ID));
  const kept = new Set<string>();
  for (const row of rows) {
    if (!matchesTargetFilters(row, filterTags, filterLevel)) continue;
    let current: PerfTargetRelationRow | undefined = row;
    const visited = new Set<string>();
    while (current && !kept.has(current.ID) && !visited.has(current.ID)) {
      kept.add(current.ID);
      visited.add(current.ID);
      current = indexes.byId.get(current.PARENTID);
    }
  }
  return kept;
};

const collectDescendants = (
  rootId: string,
  indexes: TargetGraphIndexes,
  boundaryIds: Set<string>,
  target: Set<string>,
) => {
  const stack = [...(indexes.childrenByParent.get(rootId) || [])].reverse();
  const visited = new Set<string>([rootId]);
  while (stack.length > 0) {
    const row = stack.pop()!;
    if (visited.has(row.ID) || !boundaryIds.has(row.ID)) continue;
    visited.add(row.ID);
    target.add(row.ID);
    const children = indexes.childrenByParent.get(row.ID) || [];
    for (let i = children.length - 1; i >= 0; i--) stack.push(children[i]);
  }
};

/**聚焦范围：当前目标＋完整祖先链＋全部下级＋直接对齐目标；不沿对齐目标继续扩散 */
export const collectFocusScope = (
  indexes: TargetGraphIndexes,
  focusTargetId: string,
): FocusScope => {
  const primaryIds = new Set<string>();
  const alignedIds = new Set<string>();
  if (!indexes.byId.has(focusTargetId)) return { scopeIds: new Set(), primaryIds, alignedIds };

  let current = indexes.byId.get(focusTargetId);
  while (current && !primaryIds.has(current.ID)) {
    primaryIds.add(current.ID);
    current = indexes.byId.get(current.PARENTID);
  }
  //祖先链已作为循环边界，子孙收集从当前目标开始，不把兄弟分支带进来
  collectDescendants(focusTargetId, indexes, new Set(indexes.byId.keys()), primaryIds);
  for (const peerId of indexes.directAlignById.get(focusTargetId) || []) {
    if (!primaryIds.has(peerId)) alignedIds.add(peerId);
  }
  return {
    scopeIds: new Set([...primaryIds, ...alignedIds]),
    primaryIds,
    alignedIds,
  };
};

/**折叠只删除后代，不删除被折叠节点自身；嵌套折叠时数量仍按当前范围的全部后代计算 */
export const applyCollapsedScope = (
  scopeIds: Set<string>,
  indexes: TargetGraphIndexes,
  collapsedIds: Set<string>,
): VisibleGraphScope => {
  const visibleIds = new Set(scopeIds);
  const hiddenCounts = new Map<string, number>();
  for (const collapsedId of collapsedIds) {
    if (!scopeIds.has(collapsedId)) continue;
    const descendants = new Set<string>();
    collectDescendants(collapsedId, indexes, scopeIds, descendants);
    hiddenCounts.set(collapsedId, descendants.size);
    for (const id of descendants) visibleIds.delete(id);
  }
  return { visibleIds, hiddenCounts };
};

/**
 * 自算分层布局：横向=可见树深度；纵向=可见叶子顺序，父节点取可见直接子节点中心。
 * 被折叠节点因后代已移出 visibleIds，自然按叶子参与布局。
 */
export const layoutVisibleTargets = (
  rows: PerfTargetRelationRow[],
  visibleIds: Set<string>,
  sizes: { colWidth: number; rowHeight: number; padX: number; padY: number },
): GraphLayoutResult => {
  const visibleRows = rows.filter((row) => visibleIds.has(row.ID));
  const visibleById = new Map(visibleRows.map((row) => [row.ID, row]));
  const childrenMap = new Map<string, PerfTargetRelationRow[]>();
  const roots: PerfTargetRelationRow[] = [];

  for (const row of visibleRows) {
    const parent = visibleById.get(row.PARENTID);
    if (parent) {
      const children = childrenMap.get(parent.ID) || [];
      children.push(row);
      childrenMap.set(parent.ID, children);
    } else {
      roots.push(row);
    }
  }

  let leafSerial = 0;
  const ySlot = new Map<string, number>();
  const assigned = new Set<string>();
  const assignLeaves = (row: PerfTargetRelationRow, trail: Set<string>) => {
    if (assigned.has(row.ID)) return;
    if (trail.has(row.ID)) {
      //异常循环引用兜底成独立叶槽，避免整张图卡死；正常目标树不会进入
      ySlot.set(row.ID, leafSerial++);
      assigned.add(row.ID);
      return;
    }
    trail.add(row.ID);
    assigned.add(row.ID);
    const children = childrenMap.get(row.ID) || [];
    if (children.length === 0) {
      ySlot.set(row.ID, leafSerial++);
    } else {
      for (const child of children) assignLeaves(child, trail);
    }
    trail.delete(row.ID);
  };
  roots.forEach((root, index) => {
    if (index > 0) leafSerial++;
    assignLeaves(root, new Set());
  });
  //异常成环的数据可能没有布局根；逐个兜底，不能让这些节点拿到 undefined 坐标
  for (const row of visibleRows) {
    if (!assigned.has(row.ID)) {
      leafSerial++;
      assignLeaves(row, new Set());
      if (!roots.some((root) => root.ID === row.ID)) roots.push(row);
    }
  }

  const centerY = (row: PerfTargetRelationRow, trail = new Set<string>()): number => {
    const cached = ySlot.get(row.ID);
    if (cached !== undefined) return cached;
    if (trail.has(row.ID)) {
      const fallback = leafSerial++;
      ySlot.set(row.ID, fallback);
      return fallback;
    }
    trail.add(row.ID);
    const children = childrenMap.get(row.ID) || [];
    const y = children.length === 0
      ? leafSerial++
      : children.reduce((sum, child) => sum + centerY(child, trail), 0) / children.length;
    trail.delete(row.ID);
    ySlot.set(row.ID, y);
    return y;
  };

  const depthOf = (row: PerfTargetRelationRow): number => {
    let depth = 1;
    let current = visibleById.get(row.PARENTID);
    const visited = new Set<string>([row.ID]);
    while (current && !visited.has(current.ID)) {
      depth++;
      visited.add(current.ID);
      current = visibleById.get(current.PARENTID);
    }
    return depth;
  };

  const positions: Record<string, { x: number; y: number }> = {};
  for (const row of visibleRows) {
    positions[row.ID] = {
      x: sizes.padX + depthOf(row) * sizes.colWidth,
      y: sizes.padY + centerY(row) * sizes.rowHeight,
    };
  }
  return { positions, rootIds: roots.map((root) => root.ID) };
};
