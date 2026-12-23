<template>
  <!--只读流程画布：还原发布快照 FLOWJSON，节点按执行状态着柔和卡色
      （done 绿/active 蓝呼吸/error 红/pending 灰），走过的边描绿、未走的边灰化。
      禁拖拽/连线/选择，仅保留平移缩放查看；数据全由详情接口 props 注入。-->
  <div class="fpc-root">
    <svg class="fpc-defs">
      <defs>
        <marker id="fpcarrowgreen" markerWidth="10" markerHeight="7" refX="9" refY="3.5" orient="auto">
          <polygon points="0 0, 10 3.5, 0 7" fill="#67c23a" />
        </marker>
        <marker id="fpcarrowgray" markerWidth="10" markerHeight="7" refX="9" refY="3.5" orient="auto">
          <polygon points="0 0, 10 3.5, 0 7" fill="#c0c4cc" />
        </marker>
      </defs>
    </svg>
    <!--不写 fit-view-once（非有效 prop）：适配视图由 hydrate 内手动 fitView 兜底-->
    <VueFlow v-model:nodes="nodes" v-model:edges="edges"
      :nodes-draggable="false" :nodes-connectable="false" :nodes-selectable="false"
      :edges-selectable="false" :focusable="false"
      :default-edge-options="{ type: 'smoothstep' }">
      <template #node-default="nodeProps">
        <!--处理人临时层：仅人工节点启用，悬停浮现（tooltip 传送 body，不受画布缩放影响）-->
        <el-tooltip placement="top" :show-after="120"
          :disabled="nodeProps.data.nodetype !== 'USER_FORM'">
          <template #content>
            <div class="fpc-assignee">
              <template v-if="nodeProps.data.assignees && nodeProps.data.assignees.length">
                处理人：{{ (nodeProps.data.assignees as string[]).join('、') }}
              </template>
              <template v-else-if="nodeProps.data.anchorPositionVar">
                {{ nodeProps.data.anchorPositionVar }}（岗位无在任执行人）
              </template>
              <template v-else>无执行人</template>
            </div>
          </template>
          <div :class="[
            'fpc-card',
            'fpc-card--' + (nodeProps.data.cardKind || 'pending'),
            nodeProps.data.className,
          ]">
            <div class="fpc-title">
              <el-icon v-if="nodeProps.data.icon" :size="16" class="fpc-title__icon">
                <component :is="nodeProps.data.icon" />
              </el-icon>
              {{ nodeProps.data.title }}
            </div>
            <!--join 等待汇合标签-->
            <div v-if="nodeProps.data.pendingBranches" class="fpc-waitjoin">
              等待汇合·余 {{ nodeProps.data.pendingBranches }}
            </div>
            <Handle type="source" :position="Position.Bottom" :id="`${nodeProps.id}-top-source`"
              class="fpc-handle" />
            <Handle type="target" :position="Position.Top" :id="`${nodeProps.id}-top-target`"
              class="fpc-handle" />
            <Handle type="source" :position="Position.Right" :id="`${nodeProps.id}-bottom-source`"
              class="fpc-handle" />
            <Handle type="target" :position="Position.Left" :id="`${nodeProps.id}-bottom-target`"
              class="fpc-handle" />
          </div>
        </el-tooltip>
      </template>
      <MiniMap v-if="miniMap" :node-stroke-width="2" :width="100" :height="100"
        style="background: #f5f7fa; border: 1px dashed var(--el-border-color); border-radius: 4px; padding: 3px; padding-bottom: 0;" />
    </VueFlow>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue';
import { Handle, Position, VueFlow, useVueFlow } from '@vue-flow/core';
import type { Node, Edge } from '@vue-flow/core';
import '@vue-flow/core/dist/style.css';
import '@vue-flow/core/dist/theme-default.css';
import { MiniMap } from '@vue-flow/minimap';
import {
  stateToCardKind, PATH_EDGE_STYLE, IDLE_EDGE_STYLE,
  TRAVEL_EDGE_LABEL_STYLE, IDLE_EDGE_LABEL_STYLE,
  withLineShape,
} from '@/hook/farmFlowGraphStyleUtils';

/** 节点状态对（后端 buildNodeState；处理人 assignees 仅人工节点有） */
type NodeStatePair = {
  id: string;
  state: string;
  /**人工节点：解析出的处理人姓名（登录名已翻译，空数组=无执行人） */
  assignees?: string[];
  /**人工节点：基准岗位变量 key（岗位无在任执行人时回显） */
  anchorPositionVar?: string;
  /**join 节点：未到达支路数（等待汇合） */
  pendingBranches?: number;
};

const props = defineProps({
  /**发布版本 FLOWJSON 原文（节点坐标/标题/className + 边拓扑） */
  flowjson: { type: String as () => string | null, default: null },
  /**全量节点状态（画布着色） */
  nodes: { type: Array as () => NodeStatePair[], default: () => [] },
  /**实际过边 id（走过=绿，未在其中=灰） */
  pathEdges: { type: Array as () => string[], default: () => [] },
  /**右下角缩略图（小空间场景如发起介绍页可关闭） */
  miniMap: { type: Boolean, default: true },
  /**预览模式：不按执行态着色（全灰 pending），按节点设计色渲染（发起介绍页等"流程长什么样"场景） */
  preview: { type: Boolean, default: false },
});

const nodes = ref<Node[]>([]);
const edges = ref<Edge[]>([]);
const { fitView } = useVueFlow();

/** 从 FLOWJSON 还原图，合并节点状态卡色，边按是否走过分绿/灰（首帧即正确） */
const hydrate = () => {
  if (!props.flowjson) {
    nodes.value = [];
    edges.value = [];
    return;
  }
  try {
    const flow = JSON.parse(props.flowjson);
    const stateMap = new Map(props.nodes.map(n => [n.id, n]));
    nodes.value = (flow.nodes || []).map((n: Node) => {
      const st = stateMap.get(n.id);
      return {
        id: n.id,
        type: 'default',
        position: n.position,
        data: {
          ...(n.data || {}),
          //预览模式：卡色按节点设计色（className 调色板），不看执行态
          cardKind: props.preview ? 'pv' : stateToCardKind(st?.state),
          //处理人来自 props.nodes（后端人工节点带出），合并进节点数据供悬停临时层使用
          assignees: st?.assignees,
          anchorPositionVar: st?.anchorPositionVar,
          pendingBranches: st?.pendingBranches,
        },
      };
    });
    edges.value = (flow.edges || []).map((e: Edge) => {
      const data = (e.data as Record<string, unknown> | undefined) || {};
      const traveled = props.pathEdges.includes(e.id);
      const hasCondition = !!data.condition;
      const parallel = data.parallel === true || data.parallel === 'true';
      const systemName = data.result === 'error' ? '【失败】'
        : data.result === 'noassignee' ? '【无人】' : '';
      return {
        id: e.id,
        source: e.source,
        target: e.target,
        sourceHandle: e.sourceHandle,
        targetHandle: e.targetHandle,
        type: e.type || 'smoothstep',
        label: (data.name as string) || systemName || (hasCondition ? '【条件】' : ''),
        labelShowBg: false,
        //走过=绿、未走=灰（焦点在实际路径）；线形：并行=连续实线、非并行=虚线
        style: withLineShape(traveled ? PATH_EDGE_STYLE : IDLE_EDGE_STYLE, parallel),
        labelStyle: traveled ? TRAVEL_EDGE_LABEL_STYLE : IDLE_EDGE_LABEL_STYLE,
        //传纯 marker id：vue-flow 内部会包成 url('#id')。若传完整 url(#id) 会被二次
        //包裹成 url('#url(#id)') 导致引用失效（箭头不渲染）
        markerEnd: traveled ? 'fpcarrowgreen' : 'fpcarrowgray',
        //只读图静态不流动：唯一动效是当前节点呼吸，避免分散注意
        animated: false,
        data,
      };
    });
    //maxZoom=1：小图不放大超原始尺寸，大图缩小适配（同设计器口径）
    setTimeout(() => fitView({ padding: 0.2, maxZoom: 1 }), 120);
  } catch (error) {
    console.error('解析流程图JSON失败:', error);
    nodes.value = [];
    edges.value = [];
  }
};

//详情异步到达：任一 props 变化即重新还原/着色（immediate 覆盖首帧已有值）
watch(() => [props.flowjson, props.nodes, props.pathEdges], hydrate, { immediate: true });
</script>

<style scoped>
.fpc-root {
  position: relative;
  height: 460px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background-color: #fdfdfe;
  background-image:
    linear-gradient(#f2f4f6 1px, transparent 1px),
    linear-gradient(90deg, #f2f4f6 1px, transparent 1px);
  background-size: 20px 20px;
  overflow: hidden;
}
/*覆盖画布但不挡事件：箭头 marker 定义在此。不能用 0 尺寸 svg——其内 marker 被边引用时
  在 Chrome 下可能不渲染（箭头消失）；结构照设计器：正常尺寸 svg + pointer-events:none*/
.fpc-defs {
  position: absolute;
  top: 0;
  left: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}
/*连线文字白边：白 stroke 描在彩色 fill 下层（paint-order:stroke），
  文字即便与边同色也清晰；同设计器 .vue-flow__edge-text 口径*/
.fpc-root :deep(.vue-flow__edge-text) {
  paint-order: stroke;
  stroke: #ffffff;
  stroke-width: 4px;
  stroke-linejoin: round;
}

/*节点状态卡：统一 2px 状态边框 + 浅底 + 圆角；形状（起止胶囊）由 className 规则覆盖圆角*/
.fpc-card {
  position: relative;
  box-sizing: border-box;
  border: 2px solid transparent;
  border-radius: 10px;
}
.fpc-title {
  padding: 14px 12px;
  min-width: 120px;
  max-width: 200px;
  font-size: 15px;
  text-align: center;
}
.fpc-title__icon {
  vertical-align: middle;
  margin-right: 4px;
}
/*join 等待汇合标签：小绿底胶囊*/
.fpc-waitjoin {
  margin: -4px 0 8px;
  font-size: 11px;
  color: #529b2e;
}

/*已执行=绿*/
.fpc-card--success {
  background-color: #f0f9eb;
  border-color: #67c23a;
  color: #529b2e;
}
/*当前待办=蓝（柔和呼吸）*/
.fpc-card--running {
  background-color: #ecf5ff;
  border-color: #409eff;
  color: #337ecc;
  animation: fpc-pulse 1.8s ease-in-out infinite;
}
/*自动节点执行中=白底灰框（业务流转/业务动作/AI/事件触发后台静默推进；
  不做呼吸动效，蓝色呼吸只留给人工待办。曾缺此规则导致节点裸文字浮在网格上）*/
.fpc-card--processing {
  background-color: #ffffff;
  border-color: #c0c4cc;
  color: #606266;
}
/*定时等待=青（静默等待，不呼吸；与待办蓝区分）*/
.fpc-card--waiting {
  background-color: #e6f7f9;
  border-color: #13a4b4;
  color: #0e7f8c;
}
/*异常=红*/
.fpc-card--error {
  background-color: #fef0f0;
  border-color: #f56c6c;
  color: #c45656;
}
/*未执行=灰*/
.fpc-card--pending {
  background-color: #f4f4f5;
  border-color: #c0c4cc;
  color: #909399;
}

/*预览模式（pv）：按节点设计色渲染（设计器 skc_* 调色板的柔和版，与本组件浅底卡片语言一致；
  无角标无呼吸——不表达执行态，只表达"流程长什么样"）*/
.fpc-card--pv.start-node,
.fpc-card--pv.success {
  background-color: #f0f9eb;
  border-color: #67c23a;
  color: #529b2e;
}
.fpc-card--pv.end-node {
  background-color: #fef0f0;
  border-color: #f56c6c;
  color: #c45656;
}
.fpc-card--pv.primary {
  background-color: #ecf5ff;
  border-color: #409eff;
  color: #337ecc;
}
.fpc-card--pv.info,
.fpc-card--pv.var-tool {
  background-color: #f4f4f5;
  border-color: #c0c4cc;
  color: #606266;
}
.fpc-card--pv.event-trigger {
  background-color: #fdf6ec;
  border-color: #e6a23c;
  color: #b88230;
}
.fpc-card--pv.warning {
  background-color: #f3f0fa;
  border-color: #7c6dba;
  color: #5d4e9e;
}
.fpc-card--pv.timer {
  background-color: #e6f7f9;
  border-color: #13a4b4;
  color: #0e7f8c;
}

/*角标：已执行✓ / 异常✕ / 当前小蓝点；未执行无角标*/
.fpc-card--success::after,
.fpc-card--error::after {
  position: absolute;
  top: -9px;
  right: -9px;
  width: 19px;
  height: 19px;
  border-radius: 50%;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  line-height: 19px;
  text-align: center;
  border: 2px solid #fff;
  z-index: 3;
}
.fpc-card--success::after {
  content: '✓';
  background: #67c23a;
}
.fpc-card--error::after {
  content: '✕';
  background: #f56c6c;
}
.fpc-card--running::after {
  content: '';
  position: absolute;
  top: -7px;
  right: -7px;
  width: 11px;
  height: 11px;
  border-radius: 50%;
  background: #409eff;
  border: 2px solid #fff;
  z-index: 3;
}
@keyframes fpc-pulse {
  0%, 100% {
    box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.28);
  }
  50% {
    box-shadow: 0 0 0 7px rgba(64, 158, 255, 0.14);
  }
}

/*连接点只读：透明且不响应事件。绝不能 display:none——vue-flow 靠其 getBoundingClientRect
  测量边锚点，display:none 时 rect 全 0 会把连线端点算到可视区外（边"消失"）*/
.fpc-handle {
  opacity: 0;
  pointer-events: none;
}

/*去掉节点外层选中/悬停/聚焦效果（纯只读图，状态只由内层 fpc-card 表达；
  box-shadow 重置在外层 wrapper，不影响内层卡片当前节点的蓝色呼吸）*/
.fpc-root :deep(.vue-flow__node-default),
.fpc-root :deep(.vue-flow__node-default:hover),
.fpc-root :deep(.vue-flow__node-default.selected),
.fpc-root :deep(.vue-flow__node-default:focus),
.fpc-root :deep(.vue-flow__node-default:focus-visible),
.fpc-root :deep(.vue-flow__handle:focus),
.fpc-root :deep(.vue-flow__handle:focus-visible) {
  border: 0;
  outline: none;
  box-shadow: none;
}
/*处理人临时层：长名单限宽换行*/
.fpc-assignee {
  max-width: 260px;
  line-height: 1.6;
}

/*节点形状（颜色完全交给 fpc-card--*，这里不再上类型底色）：start/end 胶囊，普通节点圆角卡*/
:deep(.start-node),
:deep(.end-node) {
  border-radius: 38px;
  font-size: 14px;
  width: 150px;
}
:deep(.primary) {
  border-radius: 10px;
}
:deep(.vue-flow__node-default) {
  border: 0;
  background-color: transparent;
  width: auto;
}
</style>
