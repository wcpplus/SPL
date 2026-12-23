<template>
  <div class="map-wrap">
    <!--筛选与视图工具位于页面顶部；本组件只负责画布和节点详情-->
    <div ref="chartRef" class="map-chart" v-loading="loadingFlag"></div>
    <!--视图工具由页面提供命令，浮动条固定在画布右上角，不随 graph 平移缩放 -->
    <div class="map-floating-tools">
      <slot name="floating-tools" />
    </div>
    <!--选中真实节点后的就近操作条：跟随节点位置，详情仍由底部面板承担 -->
    <div v-if="(selectedNode || (selectedVroot && hasPerm('perfTarget.add'))) && actionbarVisible"
      ref="actionbarRef" class="node-actionbar"
      :style="actionbarStyle" @mousedown.stop @click.stop>
      <template v-if="selectedVroot">
        <el-tooltip content="添加一级目标" placement="bottom" :show-after="300">
          <el-button icon="DocumentAdd" type="primary" plain circle size="small" aria-label="添加一级目标"
            @click="emit('node-action', { action: 'add-root', node: {} as PerfTargetRelationRow })" />
        </el-tooltip>
      </template>
      <template v-else-if="selectedNode">
      <el-tooltip v-if="graphMode === 'focus'" content="退出聚焦，返回全图" placement="bottom" :show-after="300">
        <el-button icon="Back" type="primary" plain circle size="small" aria-label="退出聚焦，返回全图"
          @click="exitFocus" />
      </el-tooltip>
      <el-tooltip v-if="graphMode === 'global' || selectedNode.ID !== focusTargetId" content="聚焦此目标"
        placement="bottom" :show-after="300">
        <el-button icon="Aim" type="primary" plain circle size="small" aria-label="聚焦此目标"
          @click="enterFocus(selectedNode.ID)" />
      </el-tooltip>
      <el-tooltip v-if="selectedHasChildren" :content="selectedIsCollapsed ? '展开下级' : '收起下级'"
        placement="bottom" :show-after="300">
        <el-button :icon="selectedIsCollapsed ? 'Plus' : 'Minus'" type="primary" plain circle size="small"
          :aria-label="selectedIsCollapsed ? '展开下级' : '收起下级'" @click="toggleSelectedCollapsed" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTarget.add')" content="添加子目标" placement="bottom" :show-after="300">
        <el-button icon="DocumentAdd" type="primary" plain circle size="small" aria-label="添加子目标"
          @click="emitAction('add')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTarget.edit')" content="编辑目标" placement="bottom" :show-after="300">
        <el-button icon="Edit" type="success" plain circle size="small" aria-label="编辑目标"
          @click="emitAction('edit')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTarget.move')" content="移动目标" placement="bottom" :show-after="300">
        <el-button icon="Rank" type="primary" plain circle size="small" aria-label="移动目标"
          @click="emitAction('move')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTalign.query')" content="维护目标对齐" placement="bottom" :show-after="300">
        <el-button icon="Connection" type="warning" plain circle size="small" aria-label="维护目标对齐"
          @click="emitAction('align')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfIndicator.query')"
        :content="`查看绑定指标（${selectedNode.INDICATORCOUNT || 0} 个）`" placement="bottom" :show-after="300">
        <el-button icon="DataAnalysis" type="primary" plain circle size="small" aria-label="查看绑定指标"
          @click="emitAction('indicators')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTarget.info')" content="查看变更历史" placement="bottom" :show-after="300">
        <el-button icon="Clock" type="primary" plain circle size="small" aria-label="查看变更历史"
          @click="emitAction('audit')" />
      </el-tooltip>
      <el-tooltip v-if="hasPerm('perfTarget.del')" content="删除目标" placement="bottom" :show-after="300">
        <el-button icon="Delete" type="danger" plain circle size="small" aria-label="删除目标"
          @click="emitAction('delete')" />
      </el-tooltip>
      </template>
    </div>
    <transition name="info-panel">
      <div v-if="selectedNode || selectedVroot" class="node-info-panel">
        <template v-if="selectedVroot">
          <div class="nip-header">
            <span class="nip-title">目标</span>
            <el-icon class="nip-close" @click="clearSelection">
              <Close />
            </el-icon>
          </div>
          <div class="nip-content is-empty">全部一级目标的总根；可通过节点旁的文档新增图标添加一级目标。</div>
        </template>
        <template v-else-if="selectedNode">
          <div class="nip-header">
            <span class="nip-title">{{ selectedNode.NAME }}</span>
            <el-icon class="nip-close" @click="clearSelection">
              <Close />
            </el-icon>
          </div>
          <div class="nip-meta">
            <el-tag size="small" effect="plain" class="nip-level-tag"
              :style="{ color: dic.levelColor(selectedNode.TGTLEVEL),
                backgroundColor: dic.levelColor(selectedNode.TGTLEVEL) + '14' }">
              {{ TGTLEVEL_MAP[selectedNode.TGTLEVEL] || '—' }}
            </el-tag>
            <el-tag size="small" effect="plain"
              :class="selectedNode.STATE === '1' ? 'nip-state-on' : 'nip-state-off'">
              {{ selectedNode.STATE === '1' ? '启用' : '禁用' }}
            </el-tag>
            <el-tag v-if="graphMode === 'focus' && selectedNode.ID === focusTargetId" size="small" effect="plain">
              当前焦点
            </el-tag>
            <span v-if="selectedNode.BINDNAME" class="nip-bind">{{ selectedNode.BINDNAME }}</span>
          </div>
          <div v-if="selectedTags.length > 0" class="nip-tags">
            <el-tag v-for="t in selectedTags" :key="t.TAGKEY" size="small" effect="plain" class="nip-tag" :style="{
              color: dic.tagColor(t.COLOR), backgroundColor: dic.tagColor(t.COLOR) + '14'
            }">
              {{ t.NAME }}
            </el-tag>
          </div>
          <div class="nip-content" :class="{ 'is-empty': !selectedNode.CONTENT }"
            v-html="selectedNode.CONTENT || '（暂无描述）'"></div>
        </template>
      </div>
    </transition>
  </div>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//目标关系图：保留既有 graph 自算布局，新增搜索定位、局部聚焦、折叠与公开视角命令
import { computed, nextTick, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue';
import * as echarts from 'echarts/core';
import { GraphChart } from 'echarts/charts';
import { GraphicComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import type { DataResult } from '@/types/commons/DataResult';
import dic, { TGTLEVEL_MAP } from '../utils/dictinarys';
import type { PerfTtagRow } from '../utils/perfttag';
import {
  applyCollapsedScope,
  buildTargetGraphIndexes,
  collectFocusScope,
  collectGlobalScope,
  getNoUpscaleBounds,
  getReadableFitZoom,
  layoutVisibleTargets,
  type PerfTargetAlignRow,
  type PerfTargetRelationRow,
} from '../utils/perftargetGraphModel';

//GraphicComponent 必须注册：左上角图例由 graphic 元素绘制
echarts.use([GraphChart, TooltipComponent, GraphicComponent, CanvasRenderer]);

const COLORS = {
  tree: '#b9c2d4',
  align: '#e6a23c',
  coop: '#2ba876',
};
const COL_W = 340;
const ROW_H = 92;
const PAD_X = 40;
const PAD_Y = 40;

interface ViewState {
  center: number[];
  zoom: number;
}

const props = defineProps({
  tagOptions: { type: Array<PerfTtagRow>, default: () => [] },
  filterTags: { type: Array as () => string[], default: () => [] },
  filterLevel: { type: String, default: '' },
  showAlign: { type: Boolean, default: true },
});

type GraphNodeAction = 'add' | 'add-root' | 'edit' | 'move' | 'align' | 'indicators' | 'audit' | 'delete';
const emit = defineEmits<{
  (e: 'node-action', payload: { action: GraphNodeAction; node: PerfTargetRelationRow }): void;
  (e: 'relation-loaded', rows: PerfTargetRelationRow[]): void;
  (e: 'focus-change', payload: { active: boolean; targetName: string }): void;
}>();

const { hasPerm } = usePermission();
const chartRef = ref();
const loadingFlag = ref(false);
let chart: echarts.ECharts | null = null;
let componentActive = true;

const nodes = ref<PerfTargetRelationRow[]>([]);
const aligns = ref<PerfTargetAlignRow[]>([]);
const indexes = computed(() => buildTargetGraphIndexes(nodes.value, aligns.value));

const graphMode = ref<'global' | 'focus'>('global');
const focusTargetId = ref('');
const globalCollapsedIds = ref<Set<string>>(new Set());
const focusCollapsedIds = ref<Set<string>>(new Set());
let savedGlobalView: ViewState | null = null;
let savedGlobalSelectedId: string | null = null;

const selectedId = ref<string | null>(null);
const selectedVroot = ref(false);
let selectedIndex = -1;
const nodeIndexToId = new Map<number, string>();
const nodeIdToIndex = new Map<string, number>();
const actionbarRef = ref<HTMLElement>();
const actionbarVisible = ref(false);
const actionbarStyle = ref({ left: '0px', top: '0px' });
let actionbarScheduled = false;
const renderedIds = ref<Set<string>>(new Set());
const hiddenCounts = ref<Map<string, number>>(new Map());
let currentPositions: Record<string, { x: number; y: number }> = {};
let currentRootIds: string[] = [];
let currentContentPoints: Array<{ x: number; y: number }> = [];
let hasNoUpscaleBounds = false;

const currentScopeIds = computed<Set<string>>(() => {
  if (graphMode.value === 'focus') {
    return collectFocusScope(indexes.value, focusTargetId.value).scopeIds;
  }
  return collectGlobalScope(nodes.value, indexes.value, props.filterTags, props.filterLevel);
});
const activeCollapsedIds = computed(() =>
  graphMode.value === 'focus' ? focusCollapsedIds.value : globalCollapsedIds.value);

const selectedNode = computed<PerfTargetRelationRow | null>(() => {
  const id = selectedId.value;
  if (!id || !renderedIds.value.has(id)) return null;
  return nodes.value.find((row) => row.ID === id) || null;
});
const selectedHasChildren = computed(() => {
  const id = selectedId.value;
  if (!id) return false;
  return (indexes.value.childrenByParent.get(id) || [])
    .some((row) => currentScopeIds.value.has(row.ID));
});
const selectedIsCollapsed = computed(() =>
  !!selectedId.value && activeCollapsedIds.value.has(selectedId.value));
const selectedTags = computed<PerfTtagRow[]>(() => {
  const keys = (selectedNode.value?.TAGS || '').split(',').filter(Boolean);
  return props.tagOptions.filter((tag) => keys.includes(tag.TAGKEY));
});

const emitAction = (action: GraphNodeAction) => {
  if (selectedNode.value) emit('node-action', { action, node: selectedNode.value });
};
const emitFocusState = () => {
  emit('focus-change', {
    active: graphMode.value === 'focus',
    targetName: graphMode.value === 'focus'
      ? indexes.value.byId.get(focusTargetId.value)?.NAME || ''
      : '',
  });
};

/**ECharts graph 的 View 坐标系：只用公开读取能力配合 graphRoam 动作完成定位和缩放 */
const getCoordSys = () => {
  const model = (chart as unknown as {
    getModel?: () => {
      getSeries?: () => Array<{ coordinateSystem?: unknown }>;
    }
  })?.getModel?.();
  return model?.getSeries?.()[0]?.coordinateSystem as {
    containPoint?: (point: unknown) => boolean;
    getCenter?: () => number[];
    getDefaultCenter?: () => number[];
    getZoom?: () => number;
    /**View 继承 Transformable，scaleX 是自动取景与 roam 合成后的真实总比例 */
    scaleX?: number;
    dataToPoint?: (point: number[]) => number[];
  } | undefined;
};
const captureView = (): ViewState | null => {
  const cs = getCoordSys();
  return cs?.getCenter && cs.getZoom
    ? { center: cs.getCenter(), zoom: cs.getZoom() }
    : null;
};

const updateActionbarPosition = () => {
  const id = selectedVroot.value ? '__vroot__' : selectedId.value;
  const point = id ? currentPositions[id] : undefined;
  const cs = getCoordSys();
  const chartElement = chartRef.value as HTMLElement | undefined;
  if (!componentActive || !chart || (!selectedNode.value && !selectedVroot.value)
    || !point || !cs?.dataToPoint || !chartElement) {
    actionbarVisible.value = false;
    return;
  }
  const pixel = cs.dataToPoint([point.x, point.y]);
  const width = chart.getWidth();
  const height = chart.getHeight();
  //节点中心完全离开视口时隐藏，避免边缘按钮条冒充节点位置
  if (pixel[0] < -16 || pixel[1] < -16 || pixel[0] > width + 16 || pixel[1] > height + 16) {
    actionbarVisible.value = false;
    return;
  }

  const baseX = chartElement.offsetLeft;
  const baseY = chartElement.offsetTop;
  const barWidth = actionbarRef.value?.offsetWidth || 320;
  const barHeight = actionbarRef.value?.offsetHeight || 38;
  const minLeft = baseX + 8;
  const maxLeft = Math.max(minLeft, baseX + width - barWidth - 8);
  //从节点标签的左侧下方开始，尽量靠近卡片而不是只对准圆点
  const left = Math.max(minLeft, Math.min(baseX + pixel[0] + 20, maxLeft));
  let top = baseY + pixel[1] + 30;
  if (top + barHeight > baseY + height - 8) {
    top = baseY + pixel[1] - barHeight - 30;
  }
  const minTop = baseY + 8;
  const maxTop = Math.max(minTop, baseY + height - barHeight - 8);
  top = Math.max(minTop, Math.min(top, maxTop));
  actionbarStyle.value = { left: `${left}px`, top: `${top}px` };
  actionbarVisible.value = true;
};

function scheduleActionbarPosition() {
  if ((!selectedId.value || !selectedNode.value) && !selectedVroot.value) {
    actionbarVisible.value = false;
    return;
  }
  if (actionbarScheduled) return;
  actionbarScheduled = true;
  nextTick(() => requestAnimationFrame(() => {
    actionbarScheduled = false;
    updateActionbarPosition();
  }));
}

const applySelectionState = (id: string | null, index = -1) => {
  selectedIndex = index;
  selectedVroot.value = id === '__vroot__';
  selectedId.value = id && id !== '__vroot__' ? id : null;
  actionbarVisible.value = false;
  scheduleActionbarPosition();
};

const clearSelection = () => {
  if (selectedIndex >= 0 && chart) {
    chart.dispatchAction({ type: 'unselect', seriesIndex: 0, dataType: 'node', dataIndexInside: selectedIndex });
  }
  applySelectionState(null);
};

const panDataPointToCenter = (point: number[]) => {
  const cs = getCoordSys();
  if (!chart || !cs?.dataToPoint) return;
  const pixel = cs.dataToPoint(point);
  chart.dispatchAction({
    type: 'graphRoam',
    seriesIndex: 0,
    dx: chart.getWidth() / 2 - pixel[0],
    dy: chart.getHeight() / 2 - pixel[1],
  });
};

const zoomTo = (targetZoom: number) => {
  const cs = getCoordSys();
  if (!chart || !cs?.getZoom) return;
  const oldZoom = cs.getZoom();
  if (oldZoom <= 0 || Math.abs(oldZoom - targetZoom) < 0.001) return;
  chart.dispatchAction({
    type: 'graphRoam',
    seriesIndex: 0,
    zoom: targetZoom / oldZoom,
    originX: chart.getWidth() / 2,
    originY: chart.getHeight() / 2,
  });
};

const centerNode = (id: string) => {
  const point = currentPositions[id];
  if (!point) return;
  const currentZoom = getCoordSys()?.getZoom?.() || 1;
  if (currentZoom < 1) zoomTo(1);
  panDataPointToCenter([point.x, point.y]);
};

/**自动适应以保证可读为先：装不下时不再无限压缩，围绕当前语义锚点取景 */
const applyReadableFit = (anchorId?: string | null) => {
  const cs = getCoordSys();
  if (!cs?.scaleX || !cs.getZoom) return;
  const targetZoom = getReadableFitZoom(cs.scaleX, cs.getZoom());
  if (targetZoom === null) return;
  zoomTo(targetZoom);
  const fallbackId = graphMode.value === 'focus'
    ? focusTargetId.value
    : currentRootIds[0] || indexes.value.byId.keys().next().value as string | undefined;
  const id = anchorId && currentPositions[anchorId] ? anchorId : fallbackId;
  if (id && currentPositions[id]) centerNode(id);
};

const selectNodeById = (id: string, center = false) => {
  if (!chart || !renderedIds.value.has(id)) return;
  const index = nodeIdToIndex.get(id);
  if (index === undefined) return;
  chart.dispatchAction({ type: 'select', seriesIndex: 0, dataType: 'node', dataIndexInside: index });
  //程序化 select 的事件时序不作为业务状态唯一依赖，主动同步一次保证详情面板稳定出现
  applySelectionState(id, index);
  if (center) nextTick(() => centerNode(id));
};

const truncate = (text: string, max = 16) => (text.length > max ? text.substring(0, max) + '…' : text);

/**
 * 重绘。overrideView 有值（含 null）时优先使用：null=自动取景，ViewState=恢复指定视角。
 * 否则 preserveView=true 保持当前视角，false 按可见节点重新取景。
 */
const render = (preserveView = true, overrideView?: ViewState | null) => {
  if (!chart) return;
  const savedView = overrideView !== undefined
    ? overrideView
    : preserveView ? captureView() : null;
  const scopeIds = currentScopeIds.value;
  const visible = applyCollapsedScope(scopeIds, indexes.value, activeCollapsedIds.value);
  const kept = visible.visibleIds;
  renderedIds.value = new Set(kept);
  hiddenCounts.value = visible.hiddenCounts;

  //结构性重绘会重建坐标系，原生选中随数据重建；调用方需要保留时通过 selectNodeById 恢复
  const selectedBefore = selectedId.value;
  applySelectionState(null);
  const { positions, rootIds } = layoutVisibleTargets(nodes.value, kept, {
    colWidth: COL_W,
    rowHeight: ROW_H,
    padX: PAD_X,
    padY: PAD_Y,
  });
  currentPositions = positions;
  currentRootIds = rootIds;
  const idMap = indexes.value.byId;

  const graphNodes: Record<string, unknown>[] = nodes.value.filter((row) => kept.has(row.ID)).map((row) => {
    const color = dic.levelColor(row.TGTLEVEL);
    const point = positions[row.ID];
    const metaParts: string[] = [];
    if ((row.INDICATORCOUNT || 0) > 0) metaParts.push(`${row.INDICATORCOUNT} 个指标`);
    const hidden = hiddenCounts.value.get(row.ID) || 0;
    if (hidden > 0) metaParts.push(`收起 ${hidden} 个下级`);
    return {
      id: row.ID,
      //内部 name 必须唯一，重名目标由唯一 ID 隔离；真实名称仅由 label 展示
      name: row.ID,
      x: point?.x,
      y: point?.y,
      data: row,
      symbol: 'circle',
      symbolSize: 14,
      itemStyle: { color, borderColor: color, borderWidth: 2 },
      label: {
        show: true,
        position: 'right',
        distance: 6,
        formatter: metaParts.length > 0
          ? `{t|${truncate(row.NAME, 14)}}\n{c|${metaParts.join(' · ')}}`
          : `{t|${truncate(row.NAME, 14)}}`,
        rich: {
          t: {
            fontSize: 13,
            lineHeight: 19,
            color: row.STATE === '1' ? '#2b3344' : '#909399',
          },
          c: { fontSize: 11, lineHeight: 15, color: '#909399' },
        },
        backgroundColor: row.STATE === '1' ? '#fff' : '#f5f6f8',
        borderWidth: 0,
        borderRadius: 8,
        padding: [7, 12],
        shadowColor: 'rgba(60,80,130,0.16)',
        shadowBlur: 10,
        shadowOffsetY: 3,
      },
      select: {
        itemStyle: { borderColor: '#2b6cf6', borderWidth: 3, shadowBlur: 18, shadowColor: color + '99' },
        label: { borderColor: '#2b6cf6', borderWidth: 1.5 },
      },
      emphasis: {
        scale: 1.1,
        itemStyle: { shadowBlur: 14, shadowColor: color + '55' },
        label: { shadowBlur: 16, shadowColor: 'rgba(60,80,130,0.28)' },
      },
    };
  });

  const links: Record<string, unknown>[] = [];
  for (const row of nodes.value) {
    if (!kept.has(row.ID)) continue;
    const parent = idMap.get(row.PARENTID);
    if (parent && kept.has(parent.ID)) {
      links.push({
        source: parent.ID,
        target: row.ID,
        symbol: ['none', 'none'],
        lineStyle: { color: COLORS.tree, width: 1.6, curveness: 0, opacity: 0.85 },
        _kind: 'tree',
      });
    }
  }

  nodeIndexToId.clear();
  nodeIdToIndex.clear();
  if (graphMode.value === 'global') {
    //虚拟总根只属于全图；聚焦中的独立对齐节点不能被它伪装成顶级目标
    const rootYs = rootIds.map((id) => positions[id]?.y ?? 0);
    const vrootY = rootYs.length ? (Math.min(...rootYs) + Math.max(...rootYs)) / 2 : PAD_Y;
    currentPositions['__vroot__'] = { x: PAD_X, y: vrootY };
    graphNodes.unshift({
      id: '__vroot__',
      name: '__vroot__',
      x: PAD_X,
      y: vrootY,
      select: { itemStyle: { borderColor: '#2b6cf6', borderWidth: 3 } },
      symbol: 'circle',
      symbolSize: 16,
      itemStyle: { color: '#909399' },
      label: {
        show: true,
        position: 'right',
        distance: 6,
        formatter: '目标',
        fontSize: 14,
        fontWeight: 600,
        color: '#fff',
        backgroundColor: '#606266',
        borderWidth: 0,
        borderRadius: 18,
        padding: [8, 18],
        shadowColor: 'rgba(80,90,110,0.3)',
        shadowBlur: 12,
        shadowOffsetY: 3,
      },
      emphasis: { scale: 1.05 },
    });
    for (const rootId of rootIds) {
      links.push({
        source: '__vroot__',
        target: rootId,
        symbol: ['none', 'none'],
        lineStyle: { color: COLORS.tree, width: 1.6, curveness: 0, opacity: 0.85 },
        _kind: 'tree',
      });
    }
  }

  //少量节点不参与“放大铺满”：用不可见、不可交互的边界锚点维持正常尺寸和紧凑居中。
  //锚点不进入 renderedIds/currentPositions，不参与搜索、选中、连线或业务操作。
  const contentPoints = graphNodes.map((node) => ({ x: Number(node.x), y: Number(node.y) }));
  currentContentPoints = contentPoints;
  const bounds = getNoUpscaleBounds(
    contentPoints,
    chart.getWidth(),
    chart.getHeight(),
  );
  hasNoUpscaleBounds = !!bounds;
  if (bounds) {
    bounds.forEach((point, index) => {
      graphNodes.push({
        id: `__bounds_${index}__`,
        name: `__bounds_${index}__`,
        x: point.x,
        y: point.y,
        symbol: 'circle',
        symbolSize: 0,
        itemStyle: { opacity: 0 },
        label: { show: false },
        emphasis: { disabled: true },
        silent: true,
      });
    });
  }

  graphNodes.forEach((node, index) => {
    const id = node.id as string;
    nodeIndexToId.set(index, id);
    nodeIdToIndex.set(id, index);
  });

  if (props.showAlign) {
    const coopPairs = new Set<string>();
    for (const align of aligns.value) {
      if (!kept.has(align.SRCID) || !kept.has(align.DSTID)) continue;
      if (align.ALIGNTYPE === '1') {
        links.push({
          source: align.SRCID,
          target: align.DSTID,
          symbol: ['none', 'arrow'],
          symbolSize: 10,
          lineStyle: { color: COLORS.align, type: 'dashed', width: 2, curveness: 0.05 },
          _kind: 'align',
        });
      } else {
        const pairKey = align.SRCID < align.DSTID
          ? align.SRCID + '|' + align.DSTID
          : align.DSTID + '|' + align.SRCID;
        if (coopPairs.has(pairKey)) continue;
        coopPairs.add(pairKey);
        links.push({
          source: align.SRCID,
          target: align.DSTID,
          symbol: ['arrow', 'arrow'],
          symbolSize: 9,
          lineStyle: { color: COLORS.coop, width: 2, curveness: 0.16 },
          _kind: 'coop',
        });
      }
    }
  }

  const edgeLegend = [
    { text: '树形分解', color: COLORS.tree, dashed: false },
    { text: '纵向承接', color: COLORS.align, dashed: true },
    { text: '横向协同', color: COLORS.coop, dashed: false },
  ];
  const levelLegend = [
    { text: '企业', badge: '企', level: '1' },
    { text: '部门', badge: '部', level: '2' },
    { text: '岗位', badge: '岗', level: '3' },
    { text: '个人', badge: '人', level: '4' },
  ];
  const levelTop = 16 + edgeLegend.length * 26 + 12;
  const graphicItems: Record<string, unknown>[] = edgeLegend.map((legend, index) => ({
    type: 'group',
    left: 20,
    top: 16 + index * 26,
    children: [
      {
        type: 'line',
        shape: { x1: 0, y1: 8, x2: 26, y2: 8 },
        style: { stroke: legend.color, lineWidth: 2.2, lineDash: legend.dashed ? [5, 4] : undefined },
      },
      { type: 'text', left: 34, top: 0, style: { text: legend.text, font: '13px Microsoft YaHei', fill: '#5a6579' } },
    ],
  }));
  levelLegend.forEach((legend, index) => {
    graphicItems.push(
      {
        type: 'circle',
        left: 20,
        top: levelTop + index * 26,
        shape: { cx: 13, cy: 8, r: 6 },
        style: { fill: dic.levelColor(legend.level) },
      },
      {
        type: 'text',
        left: 54,
        top: levelTop + index * 26,
        style: { text: legend.text, font: '13px Microsoft YaHei', fill: '#5a6579' },
      },
    );
  });

  chart.setOption({
    graphic: graphicItems,
    tooltip: {
      backgroundColor: 'rgba(40,48,66,.92)',
      borderWidth: 0,
      textStyle: { color: '#fff' },
      formatter: (params: { dataType: string; data: { _kind?: string } }) => {
        if (params.dataType === 'edge') {
          const kindMap = { tree: '树形分解', align: '纵向承接', coop: '横向协同' } as Record<string, string>;
          return kindMap[params.data._kind || 'tree'] || '';
        }
        return '';
      },
    },
    series: [{
      type: 'graph',
      layout: 'none',
      roam: true,
      scaleLimit: { min: 0.2, max: 4 },
      zoomOnMouseWheel: true,
      panOnMouseMove: true,
      panOnScroll: false,
      draggable: false,
      selectedMode: 'single',
      ...(savedView ? { center: savedView.center, zoom: savedView.zoom } : {}),
      data: graphNodes,
      links,
      emphasis: { disabled: false },
    }],
  }, { replaceMerge: ['series'] });
  nextTick(() => {
    if (!componentActive) return;
    chart?.resize();
    patchContainPoint();
    if (!savedView) applyReadableFit(selectedBefore);
    scheduleActionbarPosition();
  });
};

/**无限平移补丁：每次 setOption/resize 后必须重打 */
const patchContainPoint = () => {
  const model = (chart as unknown as {
    getModel?: () => {
      getSeries?: () => Array<{ coordinateSystem?: { containPoint?: (point: unknown) => boolean } }>;
    }
  })?.getModel?.();
  model?.getSeries?.().forEach((series) => {
    const cs = series.coordinateSystem;
    if (cs && typeof cs.containPoint === 'function') cs.containPoint = () => true;
  });
};

const restoreSelectionAfterRender = (id: string | null, center = false) => {
  if (id && renderedIds.value.has(id)) nextTick(() => selectNodeById(id, center));
};

const enterFocus = (id: string) => {
  if (!indexes.value.byId.has(id)) return;
  if (graphMode.value === 'global') {
    savedGlobalView = captureView();
    savedGlobalSelectedId = selectedId.value;
  }
  graphMode.value = 'focus';
  focusTargetId.value = id;
  focusCollapsedIds.value = new Set();
  render(false, null);
  emitFocusState();
  restoreSelectionAfterRender(id);
};

const exitFocus = () => {
  if (graphMode.value === 'global') return;
  const selectedBefore = savedGlobalSelectedId;
  graphMode.value = 'global';
  focusTargetId.value = '';
  focusCollapsedIds.value = new Set();
  render(false, savedGlobalView);
  savedGlobalView = null;
  savedGlobalSelectedId = null;
  emitFocusState();
  restoreSelectionAfterRender(selectedBefore);
};

const locateTarget = (id: string): 'ok' | 'missing' | 'filtered' | 'outside-focus' => {
  const row = indexes.value.byId.get(id);
  if (!row) return 'missing';
  if (graphMode.value === 'focus' && !currentScopeIds.value.has(id)) {
    notice.byError('该目标不在当前聚焦范围，请点击搜索结果中的“聚焦”');
    return 'outside-focus';
  }
  //按实际范围而不是目标自身是否命中判断：不命中筛选的祖先可能已作为上下文展示
  if (graphMode.value === 'global' && !currentScopeIds.value.has(id)) return 'filtered';

  const collapsed = new Set(activeCollapsedIds.value);
  const visited = new Set<string>([id]);
  let current = indexes.value.byId.get(row.PARENTID);
  while (current && !visited.has(current.ID)) {
    collapsed.delete(current.ID);
    visited.add(current.ID);
    current = indexes.value.byId.get(current.PARENTID);
  }
  const changed = collapsed.size !== activeCollapsedIds.value.size;
  if (graphMode.value === 'focus') focusCollapsedIds.value = collapsed;
  else globalCollapsedIds.value = collapsed;
  if (changed) render(true);
  restoreSelectionAfterRender(id, true);
  return 'ok';
};

const toggleSelectedCollapsed = () => {
  const id = selectedId.value;
  if (!id || !selectedHasChildren.value) return;
  const collapsed = new Set(activeCollapsedIds.value);
  if (collapsed.has(id)) collapsed.delete(id);
  else collapsed.add(id);
  if (graphMode.value === 'focus') focusCollapsedIds.value = collapsed;
  else globalCollapsedIds.value = collapsed;
  render(true);
  restoreSelectionAfterRender(id);
};

const expandAll = () => {
  const selectedBefore = selectedId.value;
  if (graphMode.value === 'focus') focusCollapsedIds.value = new Set();
  else globalCollapsedIds.value = new Set();
  render(false, null);
  restoreSelectionAfterRender(selectedBefore);
};

const collapseAll = () => {
  if (graphMode.value !== 'global') return;
  const selectedBefore = selectedId.value;
  const collapsed = new Set<string>();
  for (const id of currentScopeIds.value) {
    if ((indexes.value.childrenByParent.get(id) || [])
      .some((row) => currentScopeIds.value.has(row.ID))) collapsed.add(id);
  }
  globalCollapsedIds.value = collapsed;
  render(false, null);
  restoreSelectionAfterRender(selectedBefore);
};

const fitView = () => {
  const anchorId = selectedId.value || (graphMode.value === 'focus' ? focusTargetId.value : currentRootIds[0]);
  zoomTo(1);
  const defaultCenter = getCoordSys()?.getDefaultCenter?.();
  if (defaultCenter) panDataPointToCenter(defaultCenter);
  applyReadableFit(anchorId);
};
const zoomBy = (factor: number) => {
  const currentZoom = getCoordSys()?.getZoom?.() || 1;
  zoomTo(Math.min(4, Math.max(0.2, currentZoom * factor)));
};
const resizeView = () => {
  if (!componentActive || !chart) return;
  chart.resize();
  //防放大边界与视口尺寸相关：最大化/退出/窗口变化后必须按新尺寸重建锚点。
  //render 内只做 chart.resize，不回调本函数，因此不会形成 resize/render 递归。
  const needsNoUpscaleBounds = !!getNoUpscaleBounds(
    currentContentPoints,
    chart.getWidth(),
    chart.getHeight(),
  );
  if (hasNoUpscaleBounds || needsNoUpscaleBounds) {
    const selectedBefore = selectedId.value;
    render(true);
    restoreSelectionAfterRender(selectedBefore);
    return;
  }
  patchContainPoint();
  scheduleActionbarPosition();
};

/**页签以地图视图重新激活时，重置本次浏览会话但保留已加载业务数据 */
const resetSession = () => {
  graphMode.value = 'global';
  focusTargetId.value = '';
  globalCollapsedIds.value = new Set();
  focusCollapsedIds.value = new Set();
  savedGlobalView = null;
  savedGlobalSelectedId = null;
  applySelectionState(null);
  render(false, null);
  emitFocusState();
};

const loadData = () => {
  const selectedBefore = selectedId.value;
  loadingFlag.value = true;
  farm2Request.search('api/perftarget/relation', {})
    .then((result: DataResult) => {
      const payload = (result as unknown as {
        nodes?: PerfTargetRelationRow[];
        aligns?: PerfTargetAlignRow[];
      }) || {};
      nodes.value = payload.nodes || [];
      aligns.value = payload.aligns || [];
      const aliveIds = new Set(nodes.value.map((row) => row.ID));
      globalCollapsedIds.value = new Set([...globalCollapsedIds.value].filter((id) => aliveIds.has(id)));
      focusCollapsedIds.value = new Set([...focusCollapsedIds.value].filter((id) => aliveIds.has(id)));
      const focusAlive = graphMode.value === 'focus' && aliveIds.has(focusTargetId.value);
      if (graphMode.value === 'focus' && !focusAlive) {
        graphMode.value = 'global';
        focusTargetId.value = '';
        savedGlobalView = null;
        savedGlobalSelectedId = null;
        render(false, null);
      } else {
        render(true);
      }
      emit('relation-loaded', nodes.value);
      emitFocusState();
      restoreSelectionAfterRender(selectedBefore);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

watch(() => [props.filterTags, props.filterLevel], () => {
  if (graphMode.value === 'global') render(false);
});
watch(() => props.showAlign, () => render(true));

//页面工具条只调用这些明确命令，不直接改图内状态
const focusTarget = (id: string) => enterFocus(id);
const resetOverview = () => fitView();
const zoomIn = () => zoomBy(1.25);
const zoomOut = () => zoomBy(0.8);
defineExpose({
  reload: loadData,
  locateTarget,
  focusTarget,
  exitFocus,
  fitView,
  resetOverview,
  zoomIn,
  zoomOut,
  expandAll,
  collapseAll,
  resizeView,
  resetSession,
});

onActivated(() => {
  componentActive = true;
  nextTick(() => requestAnimationFrame(() => resizeView()));
});
onDeactivated(() => {
  componentActive = false;
});

onMounted(() => {
  nextTick(() => requestAnimationFrame(() => {
    chart = echarts.init(chartRef.value);
    chart.on('selectchanged', (params) => {
      const payload = params as { selected?: Array<{ dataType?: string; dataIndex?: number[] }> };
      const nodeBatch = (payload.selected || [])
        .find((batch) => batch.dataType === 'node' && (batch.dataIndex?.length || 0) > 0);
      if (nodeBatch) {
        const index = nodeBatch.dataIndex![0];
        applySelectionState(nodeIndexToId.get(index) || null, index);
      } else {
        applySelectionState(null);
      }
    });
    //每次平移/缩放动作后重算就近操作条位置；按钮条本身不随图表缩放大小
    chart.on('graphRoam', () => scheduleActionbarPosition());
    //点空白取消选中；平移超过 5px 不算点击
    const zr = chart.getZr();
    let downX = 0;
    let downY = 0;
    zr.on('mousedown', (event: { offsetX: number; offsetY: number }) => {
      downX = event.offsetX;
      downY = event.offsetY;
    });
    zr.on('click', (event: { target?: unknown; offsetX: number; offsetY: number }) => {
      if (event.target) return;
      if (Math.abs(event.offsetX - downX) + Math.abs(event.offsetY - downY) > 5) return;
      clearSelection();
    });
    window.addEventListener('resize', resizeView);
    loadData();
    patchContainPoint();
  }));
});

onBeforeUnmount(() => {
  componentActive = false;
  window.removeEventListener('resize', resizeView);
  chart?.dispose();
  chart = null;
});
</script>
<style scoped>
.map-wrap {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  border-radius: 1em;
}

.map-chart {
  flex: 1;
  min-height: 460px;
  background-color: var(--el-bg-color);
  margin: 0 20px 20px;
  border-radius: 1em;
  background-image: radial-gradient(var(--el-border-color-lighter) 1px, transparent 1px);
  background-size: 20px 20px;
}

.map-floating-tools {
  position: absolute;
  top: 16px;
  right: 32px;
  z-index: 4;
  display: flex;
  flex-wrap: nowrap;
  gap: 4px;
  max-width: calc(100% - 64px);
  padding: 6px;
  overflow-x: auto;
  background: rgba(255, 255, 255, 0.96);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 9px;
  box-shadow: 0 4px 16px rgba(40, 56, 90, 0.12);
}

.map-floating-tools :deep(.el-button) {
  flex: none;
  margin-left: 0;
}

.node-actionbar {
  position: absolute;
  z-index: 7;
  display: flex;
  flex-wrap: nowrap;
  gap: 3px;
  max-width: calc(100% - 16px);
  padding: 4px;
  overflow-x: auto;
  background: rgba(255, 255, 255, 0.98);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 9px;
  box-shadow: 0 4px 14px rgba(40, 56, 90, 0.16);
  white-space: nowrap;
}

.node-actionbar :deep(.el-button) {
  flex: none;
  margin-left: 0;
}

.node-info-panel {
  position: absolute;
  left: 50%;
  bottom: 32px;
  transform: translateX(-50%);
  width: min(530px, calc(100% - 64px));
  max-height: 56vh;
  display: flex;
  flex-direction: column;
  padding: 12px 16px;
  background-color: rgba(255, 255, 255, 0.97);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  box-shadow: 0 6px 24px rgba(40, 56, 90, 0.18);
  z-index: 5;
}

.nip-header {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.nip-title {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: #2b3344;
  line-height: 1.5;
  word-break: break-word;
}

.nip-close {
  flex: none;
  margin-top: 2px;
  color: var(--el-text-color-secondary);
  cursor: pointer;
}

.nip-close:hover {
  color: var(--el-text-color-primary);
}

.nip-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
  font-size: 12px;
}

.nip-bind {
  color: var(--el-text-color-secondary);
}

.nip-meta .el-tag,
.nip-tags .el-tag {
  border-color: transparent;
}

.nip-state-on {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}

.nip-state-off {
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
}

.nip-tags {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.nip-tag {
  margin: 0;
}

.nip-content {
  flex: 1 1 auto;
  min-height: 48px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--el-border-color-lighter);
  font-size: 13px;
  line-height: 1.7;
  color: #444c5c;
  overflow-y: auto;
  word-break: break-word;
}

.nip-content.is-empty {
  color: var(--el-text-color-placeholder);
}

.nip-content :deep(p) {
  margin: 4px 0;
}

.nip-content :deep(h1) {
  font-size: 15px;
  margin: 8px 0 4px;
}

.nip-content :deep(ul),
.nip-content :deep(ol) {
  margin: 4px 0;
  padding-left: 20px;
}

.nip-content :deep(blockquote) {
  margin: 4px 0;
  padding-left: 10px;
  border-left: 3px solid var(--el-border-color);
  color: var(--el-text-color-secondary);
}

.info-panel-enter-active,
.info-panel-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.info-panel-enter-from,
.info-panel-leave-to {
  opacity: 0;
  transform: translateX(-50%) translateY(8px);
}
</style>
