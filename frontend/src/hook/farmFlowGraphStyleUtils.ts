import type { Edge } from '@vue-flow/core';

/**
 * 流程图样式纯工具：设计器（flow_canvas）与只读监控画布（flow_progress_canvas）共用，
 * 保证边配色与节点运行状态映射单一事实源。vue-flow 类型见 @vue-flow/core。
 */

/**
 * 并行（v0.10.0）只靠<b>线形</b>区分、不靠颜色：
 * 并行边=连续实线（无 dasharray，不使用 animated 流动虚线）；
 * 非并行边=虚线。颜色只承载其他语义（失败/无人/条件/普通）。
 */
export const DASHED_LINE: Edge['style'] = { strokeDasharray: '6 4' };

/** 给边样式叠加虚线线形（非并行边；只读监控画布用；并行边不叠加=连续实线） */
export const withLineShape = (
  style: Edge['style'],
  parallel: boolean | undefined,
): Edge['style'] => (parallel ? style : { ...style, ...DASHED_LINE });

/** 边按其 data 推导基础配色（系统语义优先；颜色不区分并行——并行只看线形）：
 *  result=error 失败边黄、noassignee 无人边灰青；否则条件边红、普通边蓝 */
export const edgeBaseStyle = (
  data: Record<string, unknown> | undefined,
): Edge['style'] => {
  const result = data?.result;
  const hasCondition = !!data?.condition;
  if (result === 'error') {
    return { stroke: '#e6a700', strokeWidth: 3 };
  }
  if (result === 'noassignee') {
    return { stroke: '#0e9aa7', strokeWidth: 3 };
  }
  return hasCondition
    ? { stroke: '#bc2c2e', strokeWidth: 3 }
    : { stroke: '#435ebe', strokeWidth: 2 };
};

/** 节点状态卡种类（监控视角：未执行也有样式） */
export type NodeCardKind = 'success' | 'running' | 'processing' | 'waiting' | 'error' | 'pending';

/** 后端节点状态 → 卡片种类：
 *  done→success（已执行）/ active→running（当前待办，橙）/ running→processing（自动执行中，蓝）
 *  / waiting→waiting（定时等待，青）/ error→error / 其余→pending（未执行） */
export const stateToCardKind = (state: string | undefined): NodeCardKind =>
  state === 'done' ? 'success'
    : state === 'active' ? 'running'
      : state === 'running' ? 'processing'
        : state === 'waiting' ? 'waiting'
          : state === 'error' ? 'error' : 'pending';

/** 节点运行状态 → 着色 runState（设计器试运行用：只高亮走到的节点，未走到不着色）：
 *  done→success（绿）/ active→running（橙）/ running→processing（蓝呼吸）
 *  / waiting→running（定时等待，复用活动态呼吸）/ error→error / pending 不着色 */
export const stateToRunState = (
  state: string | undefined,
): '' | 'success' | 'running' | 'processing' | 'error' => {
  if (state === 'waiting') {
    return 'running';
  }
  const kind = stateToCardKind(state);
  if (kind === 'pending' || kind === 'waiting') {
    return '';
  }
  return kind;
};

/** 经过路径连线描绿加粗（设计器试运行 + 只读画布"实际走过"统一高亮） */
export const PATH_EDGE_STYLE: Edge['style'] = { stroke: '#67c23a', strokeWidth: 3 };

/** 只读监控：未走过的边灰化（弱化未走分支，把焦点让给绿色实际路径） */
export const IDLE_EDGE_STYLE: Edge['style'] = { stroke: '#c0c4cc', strokeWidth: 2 };

/** 只读监控边标签配色：走过=绿、未走=灰（labelStyle 作用于连线文字） */
export const TRAVEL_EDGE_LABEL_STYLE: Edge['labelStyle'] = { fill: '#67c23a' };
export const IDLE_EDGE_LABEL_STYLE: Edge['labelStyle'] = { fill: '#a8abb2' };
