<template>
  <div class="pa-adjust__workspace" :class="{ 'is-refreshing': loading && (view?.rows.length ?? 0) > 0 }">
    <section class="pa-adjust__card pa-adjust__main">
      <div class="pa-adjust__card-head">
        <div class="pa-adjust__title-group">
          <i class="pa-adjust__title-mark" />
          <div>
            <div class="pa-adjust__card-title">{{ scopeInfo.from }} × {{ scopeInfo.to }}</div>
            <div class="pa-adjust__card-subtitle">{{ scopeInfo.description }}</div>
          </div>
        </div>
        <div v-if="!adjustment?.noGrade" class="pa-adjust__legend" aria-label="单元格颜色表示变化方向">
          <span><i class="up" />上调</span>
          <span><i class="down" />下调</span>
          <span><i class="changed" />调入/调出</span>
          <span><i class="unchanged" />未变化</span>
        </div>
      </div>

      <div class="pa-adjust__summary" aria-label="三种结果调整口径汇总">
        <article v-for="item in stageSummaries" :key="item.key" :class="{ active: item.key === scope }">
          <span>{{ item.label }}</span>
          <b>{{ !adjustment || adjustment.noGrade ? '—' : item.count }}<small>人</small></b>
          <em>{{ item.note }}</em>
        </article>
      </div>

      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon>
        <template #default><el-button link type="primary" @click="emit('reload')">重试</el-button></template>
      </el-alert>
      <div v-else-if="adjustment?.noGrade" class="pa-adjust__empty">
        本项目不定档，结果调整对比不适用。正式参与人数与有总分时的平均分仍可在上方摘要查看。
      </div>
      <div v-else v-loading="loading" class="pa-adjust__matrix-scroll">
        <div v-if="view?.rows.length" class="pa-adjust__matrix" :style="matrixStyle">
          <div class="pa-adjust__corner">{{ scopeInfo.from }} / {{ scopeInfo.to }}</div>
          <div v-for="column in view.columns" :key="endpointKey(column)" class="pa-adjust__col-head">
            <b>{{ stageGrade(scopeInfo.toTag, column) }}</b><span v-if="column.ungraded">无正常等次</span><span v-else>{{ column.key }}</span>
          </div>
          <div class="pa-adjust__total-head">起点合计</div>
          <template v-for="row in view.rows" :key="endpointKey(row.from)">
            <div class="pa-adjust__from">
              <span class="pa-adjust__from-name">{{ stageGrade(scopeInfo.fromTag, row.from) }}</span>
              <span class="pa-adjust__from-total">{{ row.from.ungraded ? '未定档' : row.from.key }} · {{ row.totalCount }} 人</span>
            </div>
            <button v-for="cell in row.cells" :key="endpointKey(cell.to)" type="button"
              class="pa-adjust__cell" :class="[changeClass(cell), {
                selected: selectedKey === `${endpointKey(row.from)}|${endpointKey(cell.to)}`,
              }]" :disabled="cell.count === 0" :title="cellTitle(row, cell)" @click="openCell(row, cell)">
              <span class="pa-adjust__cell-value">{{ cell.count }}</span>
              <span class="pa-adjust__cell-pct">{{ fmtAnalysisPercent(cell.percentage) }}</span>
              <span class="pa-adjust__cell-direction">{{ directionShort(cell.direction) }}</span>
            </button>
            <div class="pa-adjust__total"><b>{{ row.totalCount }}</b><small>人</small></div>
          </template>
        </div>
        <div v-else-if="!loading" class="pa-adjust__empty">暂无正常正式参与人的结果数据</div>
      </div>
      <div v-if="adjustment && view && !adjustment.noGrade" class="pa-adjust__card-foot">
        <span class="pa-adjust__fact">正常正式参与 <b>{{ view.participantCount }} 人</b></span>
        <span class="pa-adjust__fact">当前口径净变化 <b>{{ view.changeCount }} 人</b></span>
        <span class="pa-adjust__fact">未变化 <b>{{ view.unchangedCount }} 人</b></span>
        <span class="pa-adjust__fact">变化率 <b>{{ changeRate }}</b></span>
        <span class="pa-adjust__fact">不参与迁移的特殊处理 <b>{{ adjustment.specialCount }} 人</b></span>
      </div>
    </section>

    <aside class="pa-adjust__side">
      <section class="pa-adjust__card pa-adjust__side-card">
        <div class="pa-adjust__side-head">
          <div class="pa-adjust__side-title"><el-icon><Aim /></el-icon>变化观察</div>
          <span class="pa-adjust__side-count">{{ observations.length }} 项</span>
        </div>
        <div v-if="observations.length" class="pa-adjust__insights">
          <button v-for="(item, index) in observations" :key="item.direction" type="button" class="pa-adjust__insight"
            @click="openObservation(item)">
            <span class="pa-adjust__insight-top">
              <span class="pa-adjust__insight-name"><span class="pa-adjust__rank">0{{ index + 1 }}</span>{{ item.title }}</span>
              <span class="pa-adjust__insight-value">{{ item.count }}<small> 人</small></span>
            </span>
            <span class="pa-adjust__insight-detail"><span>{{ scopeInfo.label }}</span><span>查看 →</span></span>
            <span class="pa-adjust__mini-track"><span :style="{ width: trackWidth(item.percentage) }" /></span>
          </button>
        </div>
        <div v-else class="pa-adjust__side-empty">当前范围暂无可观察数据</div>
      </section>
      <section class="pa-adjust__card pa-adjust__side-card">
        <div class="pa-adjust__side-head"><div class="pa-adjust__side-title"><el-icon><Location /></el-icon>当前口径</div></div>
        <div class="pa-adjust__context-rows">
          <div><span>比较方式</span><b>{{ scopeInfo.label }}</b></div>
          <div><span>起点</span><b>{{ scopeInfo.from }}</b></div>
          <div><span>终点</span><b>{{ scopeInfo.to }}</b></div>
          <div><span>正常正式参与</span><b>{{ view?.participantCount ?? 0 }} 人</b></div>
        </div>
        <div class="pa-adjust__scope-note">{{ scopeInfo.note }}</div>
      </section>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Aim, Location } from '@element-plus/icons-vue';
import {
  fmtAnalysisPercent,
  type AdjustmentPersonQuery, type AnalysisAdjustment, type AnalysisAdjustmentCell,
  type AnalysisAdjustmentGrade, type AnalysisAdjustmentRow, type AnalysisAdjustmentScope,
  type AnalysisAdjustmentView, type AnalysisMoveDirection,
} from '../../utils/perfcycleAnalysis';

const props = withDefaults(defineProps<{
  adjustment: AnalysisAdjustment | null;
  view: AnalysisAdjustmentView | null;
  scope: AnalysisAdjustmentScope;
  loading?: boolean;
  error?: string;
}>(), { loading: false, error: '' });
const emit = defineEmits<{
  reload: [];
  people: [payload: { title: string; subtitle: string; query: AdjustmentPersonQuery }];
}>();
const selectedKey = ref('');
watch(() => props.view, () => { selectedKey.value = ''; });

const scopeInfo = computed(() => {
  if (props.scope === 'CALIBRATION') return {
    label: '仅校准', from: '评价收口基线', to: '最后校准', fromTag: '评价', toTag: '校准',
    description: '整个校准阶段的等次净迁移，不含后续申诉；中间反复操作不重复计数',
    note: '只回答校准阶段调整了什么。校准结束后的申诉纠偏不计入本视图。',
  };
  if (props.scope === 'APPEAL') return {
    label: '仅申诉处理', from: '最后校准', to: '实际最终结果', fromTag: '校准', toTag: '最终',
    description: '校准结束到申诉处理后的等次净迁移；仅受理或未改变结果不计变化',
    note: '只统计已办结并落入正式结果的申诉变化；没有申诉影响时保持校准值。',
  };
  return {
    label: '全程净变化', from: '评价收口基线', to: '实际最终结果', fromTag: '评价', toTag: '最终',
    description: '校准前到最终正式结果的等次净迁移，包含校准与已办结申诉',
    note: '最终回到原等次计未变化，但中间发生的校准、申诉变化仍可在另外两种口径查看；三种人数不可相加。',
  };
});
const stageSummaries = computed(() => [
  { key: 'CALIBRATION' as const, label: '校准调整', count: props.adjustment?.calibration.changeCount ?? 0, note: '不含申诉' },
  { key: 'APPEAL' as const, label: '申诉改判', count: props.adjustment?.appeal.changeCount ?? 0, note: '已办结净变化' },
  { key: 'FULL' as const, label: '全程净变化', count: props.adjustment?.full.changeCount ?? 0, note: '与最终结果对齐' },
]);
const matrixStyle = computed(() => {
  const count = props.view?.columns.length ?? 0;
  return {
    gridTemplateColumns: `128px repeat(${count}, minmax(88px, 1fr)) 72px`,
    minWidth: `${128 + count * 88 + 72 + (count + 1) * 7}px`,
  };
});
const changeRate = computed(() => {
  const view = props.view;
  return !view || view.participantCount <= 0 ? '—'
    : fmtAnalysisPercent(view.changeCount / view.participantCount * 100);
});
const observations = computed(() => {
  const view = props.view;
  if (!view || view.participantCount <= 0) return [];
  const definitions: { direction: AnalysisMoveDirection; title: string; count: number }[] = [
    { direction: 'UP', title: '等次上调', count: view.upCount },
    { direction: 'DOWN', title: '等次下调', count: view.downCount },
    { direction: 'ENTER_GRADE', title: '调入定档', count: view.enterGradeCount },
    { direction: 'EXIT_GRADE', title: '调出定档', count: view.exitGradeCount },
    { direction: 'UNCHANGED', title: '最终未变化', count: view.unchangedCount },
  ];
  return definitions.filter((item) => item.count > 0).slice(0, 3).map((item) => ({
    ...item, percentage: item.count / view.participantCount * 100,
  }));
});

function endpointKey(endpoint: AnalysisAdjustmentGrade) {
  return endpoint.ungraded ? '__UNGRADED__' : endpoint.key ?? '';
}
function stageGrade(stage: string, endpoint: AnalysisAdjustmentGrade) {
  return `${stage}-${endpoint.name}`;
}
function changeClass(cell: AnalysisAdjustmentCell) {
  if (cell.count === 0) return 'heat-0';
  if (cell.direction === 'UP') return 'is-up';
  if (cell.direction === 'DOWN') return 'is-down';
  return cell.direction === 'UNCHANGED' ? 'is-unchanged' : 'is-changed';
}
function trackWidth(value: number | null) { return `${Math.max(0, Math.min(100, Number(value ?? 0)))}%`; }
function directionShort(direction: AnalysisMoveDirection) {
  const labels: Record<AnalysisMoveDirection, string> = {
    UP: '上调', DOWN: '下调', ENTER_GRADE: '调入', EXIT_GRADE: '调出', UNCHANGED: '未变',
  };
  return labels[direction];
}
function cellTitle(row: AnalysisAdjustmentRow, cell: AnalysisAdjustmentCell) {
  return `${stageGrade(scopeInfo.value.fromTag, row.from)} → ${stageGrade(scopeInfo.value.toTag, cell.to)}：${cell.count} 人；行内占比 ${fmtAnalysisPercent(cell.percentage)}；${directionShort(cell.direction)}`;
}
function openCell(row: AnalysisAdjustmentRow, cell: AnalysisAdjustmentCell) {
  if (!cell.count) return;
  selectedKey.value = `${endpointKey(row.from)}|${endpointKey(cell.to)}`;
  emit('people', {
    title: `${stageGrade(scopeInfo.value.fromTag, row.from)} → ${stageGrade(scopeInfo.value.toTag, cell.to)} · 人员明细`,
    subtitle: `${scopeInfo.value.label} · 共 ${cell.count} 人 · ${directionShort(cell.direction)}`,
    query: {
      drillType: 'CALIBRATION', scope: props.scope,
      fromGrade: row.from.key ?? undefined, toGrade: cell.to.key ?? undefined,
      fromUngraded: row.from.ungraded || undefined, toUngraded: cell.to.ungraded || undefined,
    },
  });
}
function openObservation(item: { title: string; count: number; direction: AnalysisMoveDirection }) {
  emit('people', {
    title: `${scopeInfo.value.label} · ${item.title}`,
    subtitle: `共 ${item.count} 人 · ${scopeInfo.value.from} → ${scopeInfo.value.to}`,
    query: { drillType: 'CALIBRATION', scope: props.scope, direction: item.direction },
  });
}
</script>

<style scoped>
.pa-adjust__workspace { display: grid; grid-template-columns: minmax(0, 1fr) 274px; gap: 12px; transition: opacity .15s; }
.pa-adjust__workspace.is-refreshing { opacity: .65; }
.pa-adjust__card { background: var(--el-bg-color); border: 1px solid var(--el-border-color); border-radius: 10px; box-shadow: 0 1px 2px rgba(37,57,111,.015); }
.pa-adjust__main { padding: 16px 17px 13px; min-width: 0; }
.pa-adjust__card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; margin-bottom: 13px; }
.pa-adjust__title-group { display: flex; align-items: flex-start; gap: 9px; }
.pa-adjust__title-mark { width: 3px; height: 17px; border-radius: 2px; background: var(--el-color-primary); margin-top: 2px; }
.pa-adjust__card-title { font-size: 15px; line-height: 1.3; color: #35415a; font-weight: 600; }
.pa-adjust__card-subtitle { font-size: 11px; color: var(--el-text-color-secondary); margin-top: 5px; line-height: 1.6; }
.pa-adjust__legend { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 6px 10px; max-width: 260px; color: var(--el-text-color-secondary); font-size: 10px; padding-top: 3px; white-space: nowrap; }
.pa-adjust__legend span { display: inline-flex; align-items: center; gap: 4px; }
.pa-adjust__legend i { display: block; width: 19px; height: 8px; border-radius: 2px; }
.pa-adjust__legend i.up { background: #f47230; }
.pa-adjust__legend i.down { background: #00b894; }
.pa-adjust__legend i.unchanged { background: #eef2f7; border: 1px solid #dfe3e9; }
.pa-adjust__legend i.changed { background: #257de0; }
.pa-adjust__summary { display: grid; grid-template-columns: repeat(3,1fr); gap: 8px; margin-bottom: 13px; }
.pa-adjust__summary article { border: 1px solid var(--el-border-color-lighter); border-radius: 7px; padding: 9px 12px; display: grid; grid-template-columns: 1fr auto; align-items: center; background: #fafbfc; }
.pa-adjust__summary article.active { border-color: #b7c9e5; background: #f3f7fd; }
.pa-adjust__summary span { font-size: 11px; color: var(--el-text-color-secondary); }
.pa-adjust__summary b { grid-row: span 2; font-size: 22px; color: #354b6e; font-weight: 600; }
.pa-adjust__summary small { font-size: 10px; font-weight: 400; margin-left: 3px; color: var(--el-text-color-secondary); }
.pa-adjust__summary em { font-size: 10px; font-style: normal; color: var(--el-text-color-secondary); margin-top: 3px; }
.pa-adjust__matrix-scroll { overflow: auto; min-height: 180px; }
.pa-adjust__matrix { display: grid; gap: 7px; }
.pa-adjust__corner,.pa-adjust__col-head,.pa-adjust__total-head { min-height: 38px; display: flex; align-items: center; color: var(--el-text-color-secondary); font-size: 11px; }
.pa-adjust__col-head { flex-direction: column; justify-content: center; gap: 2px; color: #606d84; }
.pa-adjust__col-head b { font-size: 12px; color: #3e4d68; }
.pa-adjust__col-head span { font-size: 9px; }
.pa-adjust__total-head { justify-content: center; }
.pa-adjust__from { display: flex; flex-direction: column; justify-content: center; padding-left: 5px; min-width: 0; }
.pa-adjust__from-name { font-size: 12px; color: #505d74; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-adjust__from-total { font-size: 10px; color: var(--el-text-color-secondary); margin-top: 3px; }
.pa-adjust__cell { height: 57px; border: 1px solid transparent; border-radius: 6px; padding: 6px 9px; position: relative; text-align: left; cursor: pointer; transition: .15s; }
.pa-adjust__cell:not(:disabled):hover,.pa-adjust__cell:focus-visible { border-color: #9bb7df; box-shadow: 0 2px 6px rgba(67,121,198,.08); outline: none; }
.pa-adjust__cell.selected { border-color: var(--el-color-primary); box-shadow: 0 0 0 2px rgba(67,121,198,.08); }
.pa-adjust__cell.is-up { background: #fff7f0; color: #35415a; }
.pa-adjust__cell.is-down { background: #effaf5; color: #35415a; }
.pa-adjust__cell.is-changed { background: #f2f7ff; color: #35415a; }
.pa-adjust__cell.is-up::before,.pa-adjust__cell.is-down::before,.pa-adjust__cell.is-changed::before {
  content: ''; position: absolute; left: 0; top: 7px; bottom: 7px; width: 3px; border-radius: 0 2px 2px 0;
}
.pa-adjust__cell.is-up::before { background: #f47230; }
.pa-adjust__cell.is-down::before { background: #00b894; }
.pa-adjust__cell.is-changed::before { background: #257de0; }
.pa-adjust__cell.is-unchanged { background: #eef2f7; color: #64748b; }
.pa-adjust__cell-value { font-size: 18px; line-height: 1; font-weight: 600; }
.pa-adjust__cell-pct { float: right; font-size: 10px; margin-top: 3px; opacity: .82; }
.pa-adjust__cell-direction { display: block; font-size: 9px; margin-top: 5px; opacity: .82; }
.heat-0 { background: #f5f6f8; color: #b0b5bf; cursor: default; }
.pa-adjust__total { display: flex; align-items: baseline; justify-content: center; background: #fafbfc; border-radius: 6px; color: #59677f; }
.pa-adjust__total b { font-size: 15px; font-weight: 600; }
.pa-adjust__total small { font-size: 9px; margin-left: 3px; color: var(--el-text-color-secondary); }
.pa-adjust__card-foot { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; border-top: 1px solid var(--el-border-color-lighter); margin-top: 13px; padding-top: 10px; }
.pa-adjust__fact { height: 25px; display: inline-flex; align-items: center; gap: 5px; padding: 0 8px; border-radius: 4px; background: #f7f8fa; color: var(--el-text-color-secondary); font-size: 10px; }
.pa-adjust__fact b { color: #626d80; font-weight: 550; }
.pa-adjust__side { display: grid; grid-template-rows: minmax(0,1.4fr) minmax(0,.8fr); gap: 12px; }
.pa-adjust__side-card { padding: 15px 15px 12px; min-width: 0; }
.pa-adjust__side-head { display: flex; align-items: center; justify-content: space-between; padding-bottom: 11px; border-bottom: 1px solid var(--el-border-color-lighter); }
.pa-adjust__side-title { font-size: 14px; color: #3e4b63; font-weight: 600; display: flex; align-items: center; gap: 6px; }
.pa-adjust__side-title .el-icon { color: #8294b2; }
.pa-adjust__side-count { font-size: 10px; color: var(--el-text-color-secondary); }
.pa-adjust__insights { padding-top: 3px; }
.pa-adjust__insight { display: block; width: 100%; border: 1px solid transparent; border-radius: 7px; padding: 12px 9px 10px; margin: 3px -4px 0; background: transparent; text-align: left; cursor: pointer; }
.pa-adjust__insight:hover,.pa-adjust__insight:focus-visible { background: #f5f8fd; border-color: #e0e9f6; outline: none; }
.pa-adjust__insight-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.pa-adjust__insight-name { font-size: 11px; color: #69748a; display: flex; align-items: center; gap: 7px; }
.pa-adjust__rank { color: #9aa8bd; font-size: 10px; }
.pa-adjust__insight-value { font-size: 20px; line-height: 1.2; color: #344869; font-weight: 600; white-space: nowrap; }
.pa-adjust__insight-value small { font-size: 10px; font-weight: 400; color: var(--el-text-color-secondary); }
.pa-adjust__insight-detail { font-size: 10px; color: var(--el-text-color-secondary); margin-top: 4px; display: flex; justify-content: space-between; gap: 5px; }
.pa-adjust__mini-track { display: block; height: 3px; background: #edf0f5; border-radius: 3px; margin-top: 8px; overflow: hidden; }
.pa-adjust__mini-track > span { display: block; height: 100%; border-radius: inherit; background: #9eb8dc; }
.pa-adjust__context-rows { padding-top: 6px; }
.pa-adjust__context-rows > div { min-height: 34px; display: flex; align-items: center; justify-content: space-between; gap: 8px; border-bottom: 1px solid #f0f2f5; font-size: 11px; }
.pa-adjust__context-rows span { color: var(--el-text-color-secondary); }
.pa-adjust__context-rows b { font-weight: 500; color: #566278; text-align: right; }
.pa-adjust__scope-note { color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; margin-top: 10px; }
.pa-adjust__empty,.pa-adjust__side-empty { padding: 70px 20px; text-align: center; color: var(--el-text-color-secondary); font-size: 12px; }
.pa-adjust__side-empty { padding: 35px 8px; }
@container (max-width: 900px) {
  .pa-adjust__workspace { grid-template-columns: 1fr; }
  .pa-adjust__side { grid-template-columns: 1fr 1fr; grid-template-rows: auto; }
}
@container (max-width: 600px) {
  .pa-adjust__side { grid-template-columns: 1fr; }
  .pa-adjust__legend { display: none; }
  .pa-adjust__summary { grid-template-columns: 1fr; }
}
</style>
