<template>
  <!--公共得分树（2026-11-22 质量增强收敛）：试算测试抽屉、校准预览/结果依据、R2 本人结果依据共用。
      拼树/账本逻辑全在同目录 perfScoreTree.ts；本组件只负责渲染+留痕弹窗接线。
      数据来自引擎输出（groupTotals/unitScores/itemScores/ticketScores/traces/vetoFlags），
      方案结构经 ScoreTreeStructure 归一化。点分数打开算分留痕弹窗。-->
  <div class="pdt">
    <div class="pdt-sec">
      <div class="pdt-sec-title pdt-sec-title--bar">
        <span>得分树（组分·单元分，可展开/折叠）</span>
        <span class="pdt-tree-toggle">
          <el-button link size="small" @click="toggleAll(true)">全展开</el-button>
          <el-button link size="small" @click="toggleAll(false)">全折叠</el-button>
        </span>
      </div>
      <el-tree ref="treeRef" :data="drillTree" node-key="key" :expand-on-click-node="true"
        class="pdt-tree">
        <template #default="{ data }">
          <div class="pdt-tree-node" :class="{ 'is-unit': data.kind !== 'group' }">
            <span v-if="data.kind === 'unit'" class="pdt-tree-unit">单元</span>
            <span v-else-if="data.kind === 'sample'" class="pdt-tree-unit">样本</span>
            <span v-else-if="data.kind === 'item'" class="pdt-tree-unit">指标</span>
            <span v-else class="pdt-tree-type" :title="data.typeFull">{{ data.typeNote }}</span>
            <div class="pdt-tree-main">
              <span class="pdt-tree-name" :title="data.label">{{ data.label }}</span>
              <span v-if="data.kind === 'unit' && !data.pending && data.voterCount != null"
                class="pdt-tree-count">{{ data.voterCount }} 个样本</span>
              <span v-if="data.aggrNote" class="pdt-tree-count">{{ data.aggrNote }}</span>
              <span v-if="data.weightNote" class="pdt-tree-weight">{{ data.weightNote }}</span>
            </div>
            <!--.stop 阻断冒泡到树节点：点分只开留痕弹窗，不触发展开/收缩-->
            <template v-if="data.kind === 'group'">
              <span v-if="data.pending === 'NO_SCORABLE'" class="pdt-line-benign pdt-line-link"
                @click.stop="openTrace(data)">
                {{ PENDING_NAME[data.pending] }}<i class="pdt-detail-i">详情</i></span>
              <span v-else class="pdt-line-val pdt-line-link" @click.stop="openTrace(data)">
                <b :class="{ 'is-null': data.score == null }">
                  {{ data.score != null ? data.score : '未出分' }}</b>
              </span>
            </template>
            <span v-else-if="data.pending" class="pdt-line-sub pdt-line-link" @click.stop="openTrace(data)">
              未出分（{{ pendingText(data.pending) }}）</span>
            <span v-else class="pdt-line-val pdt-line-link" @click.stop="openTrace(data)">
              <b :class="{ 'is-null': data.score == null }">{{ data.score != null ? data.score : '—' }}</b>
            </span>
          </div>
        </template>
      </el-tree>
    </div>

    <!--定稿过程账本：否决/加减分按作用组聚合，原分→①②③→定稿分全链可推-->
    <div v-if="ledgerSections.length || reviewFlags.length || pendingFlags.length"
      class="pdt-sec pdt-sec-warn">
      <div v-for="(lg, li) in ledgerSections" :key="'lg' + li" class="pdt-ledger">
        <div class="pdt-ledger-head">
          <span class="pdt-ledger-title">定稿过程 · 作用「{{ lg.groupName }}」</span>
          <span class="pdt-ledger-total">原 {{ lg.raw }} → <b>{{ lg.score }}</b></span>
        </div>
        <div v-for="(s, si) in lg.steps" :key="si" class="pdt-warn-line pdt-veto-line">
          <span class="pdt-step-no">{{ circled(si + 1) }}</span>
          <span class="pdt-step-act" :class="s.actClass">{{ s.actText }}</span>
          <span class="pdt-step-desc">
            {{ s.flag.triggerDesc }}
            <span v-if="s.clipped" class="pdt-step-cap"
              :title="`规则配置 ${signed(s.flag.actionValueRaw ?? 0)} 分，本组${(s.flag.actionValueRaw ?? 0) >= 0 ? '加分' : '扣分'}上限生效，实际计入 ${signed(s.flag.actionValue ?? 0)} 分`">
              （规则 {{ signed(s.flag.actionValueRaw ?? 0) }}，受封顶实际 {{ signed(s.flag.actionValue ?? 0) }}）
            </span>
          </span>
        </div>
      </div>
      <div v-for="(f, fi) in reviewFlags" :key="'rv' + fi" class="pdt-warn-line pdt-veto-line">
        <span class="pdt-step-no">审</span>
        <span>{{ f.triggerDesc }}</span>
        <span class="pdt-step-desc">（转人工审议，不自动执行）</span>
      </div>
      <div v-for="(f, fi) in pendingFlags" :key="'pd' + fi" class="pdt-warn-line pdt-veto-line">
        <span class="pdt-step-no">!</span>
        <span>{{ f.triggerDesc }}</span>
        <span class="pdt-step-desc">（组未出分，规则本次未执行）</span>
      </div>
    </div>

    <Perf_score_trace_win ref="traceWinRef" />
  </div>
</template>

<script setup lang="ts">
/**
 * 公共得分树。试算测试抽屉（多目标人 v-for 多实例）与校准工作台（单目标人）同构：
 * 树形状=分数卷积路径（聚合组挂子组、评价组挂单元、单元挂样本、样本挂指标项；共评组指标直挂组节点）。
 * 留痕依赖后端按目标人开启 traceEnabled；未开启时点分数走弹窗空态文案。
 */
import { computed, ref } from 'vue';
import Perf_score_trace_win from '../perfproject/designer/perf_score_trace_win.vue';
import {
  PENDING_NAME, pendingText, buildDrillTree, buildVetoLedger, circled, setTreeExpand,
  signed, vetoPendingFlags, vetoReviewFlags,
  type DrillNode, type ScoreTreeOutput, type ScoreTreeStructure, type TreeRef,
} from './perfScoreTree';

const props = defineProps<{
  output: ScoreTreeOutput;
  structure: ScoreTreeStructure;
}>();

const drillTree = computed<DrillNode[]>(() => buildDrillTree(props.output, props.structure));
const ledgerSections = computed(() => buildVetoLedger(props.output, props.structure));
const reviewFlags = computed(() => vetoReviewFlags(props.output));
const pendingFlags = computed(() => vetoPendingFlags(props.output));

/*--------------------------------- 一键展开/折叠 ---------------------------------*/
const treeRef = ref<TreeRef | null>(null);
function toggleAll(expanded: boolean) {
  setTreeExpand(treeRef.value, drillTree.value, expanded);
}

/*--------------------------------- 算分留痕弹窗 ---------------------------------*/
const traceWinRef = ref<InstanceType<typeof Perf_score_trace_win>>();
function openTrace(data: DrillNode) {
  const tracePendingText = pendingText(data.pending);
  traceWinRef.value?.openWin({ title: data.label, trace: data.trace ?? null, pendingText: tracePendingText });
}
</script>

<style scoped>
.pdt { display: flex; flex-direction: column; gap: 8px; }
.pdt-sec-title { font-size: 12px; font-weight: 600; color: var(--el-text-color-secondary); margin-bottom: 2px; }
.pdt-sec-title--bar { display: flex; align-items: center; justify-content: space-between; }
.pdt-tree-toggle { display: inline-flex; gap: 2px; font-weight: 400; }
.pdt-tree-toggle .el-button { padding: 0 4px; height: auto; }
/*紧凑行高+透明底，行内容=单元签/名称/聚合注/分值右对齐列*/
.pdt-tree { background: transparent; --el-tree-node-content-height: 26px; }
.pdt-tree :deep(.el-tree-node__content) { height: 26px; background: transparent; }
.pdt-tree :deep(.el-tree-node__content:hover) { background: var(--el-fill-color-lighter); }
.pdt-tree-node { flex: 1; display: flex; align-items: center; gap: 6px; min-width: 0; font-size: 13px; }
.pdt-tree-node.is-unit { font-size: 12px; }
.pdt-tree-unit, .pdt-tree-type {
  flex: none;
  font-size: 11px;
  line-height: 16px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-radius: 4px;
  padding: 0 4px;
}
.pdt-tree-type { color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.pdt-tree-main { flex: 1; min-width: 0; display: flex; align-items: center; gap: 6px; }
.pdt-tree-name {
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-regular);
}
.pdt-tree-count { flex: none; font-size: 11px; color: var(--el-text-color-placeholder); }
.pdt-tree-weight {
  flex: none;
  font-size: 11px;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 4px;
  padding: 0 5px;
}
.pdt-tree-node .pdt-line-val { flex: none; margin-left: auto; }
.pdt-tree-node .pdt-line-val b.is-null { font-size: 12px; font-weight: 400; color: var(--el-color-warning); }
.pdt-line-link { cursor: pointer; }
.pdt-line-link:hover b { color: var(--el-color-primary); }
.pdt-line-benign.pdt-line-link:hover { color: var(--el-color-primary); }
.pdt-detail-i { font-style: normal; margin-left: 4px; font-size: 11px; color: var(--el-color-primary); }
.pdt-line-val b { font-size: 14px; }
.pdt-line-sub { flex: none; margin-left: auto; font-size: 12px; color: var(--el-text-color-secondary); }
.pdt-line-benign { flex: none; margin-left: auto; font-size: 12px; color: var(--el-text-color-placeholder); }
/*定稿账本*/
.pdt-sec-warn .pdt-warn-line { font-size: 12px; color: var(--el-color-warning); line-height: 1.8; }
.pdt-veto-line { color: var(--el-text-color-regular); }
.pdt-ledger {
  margin: 4px 0 6px;
  padding: 6px 8px 4px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
}
.pdt-ledger-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.pdt-ledger-total b { color: var(--el-text-color-primary); font-size: 13px; }
.pdt-ledger .pdt-veto-line { display: flex; align-items: baseline; gap: 6px; line-height: 1.7; }
.pdt-step-no {
  flex: none;
  min-width: 16px;
  font-size: 11px;
  color: var(--el-text-color-secondary);
  text-align: center;
}
.pdt-step-act { flex: none; min-width: 44px; font-weight: 600; font-variant-numeric: tabular-nums; }
.pdt-step-act.is-veto { color: var(--el-color-danger); }
.pdt-step-act.is-setto { color: var(--el-color-warning); }
.pdt-step-act.is-plus { color: var(--el-color-success); }
.pdt-step-act.is-minus { color: var(--el-color-warning); }
.pdt-step-desc { color: var(--el-text-color-regular); }
.pdt-step-cap { color: var(--el-color-warning); }
</style>
