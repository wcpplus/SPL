<template>
  <div class="pa-dist__workspace" :class="{ 'is-refreshing': loading && (distribution?.rows.length ?? 0) > 0 }">
    <section class="pa-dist__card pa-dist__main">
      <div class="pa-dist__card-head">
        <div class="pa-dist__title-group">
          <i class="pa-dist__title-mark" />
          <div>
            <div class="pa-dist__card-title">分组计算 × 等次分布</div>
            <div class="pa-dist__card-subtitle">严格跟随本周期冻结的分组计算配置；格子展示段内人数与定档占比</div>
          </div>
        </div>
        <div v-if="!distribution?.noGrade" class="pa-dist__legend" aria-label="占比颜色由低到高">
          <span>占比低</span><i class="heat-1" /><i class="heat-2" /><i class="heat-3" /><i class="heat-4" /><span>占比高</span>
        </div>
      </div>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon>
        <template #default><el-button link type="primary" @click="emit('reload')">重试</el-button></template>
      </el-alert>
      <div v-else-if="distribution?.noGrade" class="pa-dist__empty">
        本项目不定档，等次分布不适用。正式参与人数与有总分时的平均分仍可在上方摘要查看。
      </div>
      <div v-else v-loading="loading" class="pa-dist__matrix-scroll">
        <div v-if="distribution?.rows.length" class="pa-dist__matrix" :style="matrixStyle">
          <div class="pa-dist__corner">计算分组 / 等次</div>
          <div v-for="grade in distribution.grades" :key="grade.key" class="pa-dist__col-head">
            <b>{{ grade.key }}</b><span>{{ grade.name }}</span>
          </div>
          <div class="pa-dist__total-head">合计</div>
          <template v-for="row in distribution.rows" :key="row.segmentKey">
            <div class="pa-dist__org">
              <span class="pa-dist__org-name" :title="rowLabel(row)">{{ rowLabel(row) }}</span>
              <span class="pa-dist__org-total">定档 {{ row.gradedCount }} / 分组参评 {{ row.participantCount }} 人</span>
            </div>
            <button v-for="cell in row.cells" :key="cell.gradeKey" type="button"
              class="pa-dist__cell" :class="[heatClass(cell.percentage, cell.count), { selected: selectedKey === `${row.segmentKey}|${cell.gradeKey}` }]"
              :disabled="cell.count === 0" :title="cellTitle(row, cell)"
              @click="openCell(row, cell)">
              <span class="pa-dist__cell-value">{{ cell.count }}</span>
              <span class="pa-dist__cell-pct">{{ fmtAnalysisPercent(cell.percentage) }}</span>
              <i class="pa-dist__cell-track"><i :style="{ width: trackWidth(cell.percentage) }" /></i>
            </button>
            <div class="pa-dist__total"><b>{{ row.gradedCount }}</b><small>段内定档</small></div>
          </template>
        </div>
        <div v-else-if="!loading" class="pa-dist__empty">暂无符合当前分组范围的结果</div>
      </div>
      <div v-if="distribution && !distribution.noGrade" class="pa-dist__card-foot">
        <span class="pa-dist__fact">当前定档 <b>{{ distribution?.totals?.gradedCount ?? 0 }} 人</b></span>
        <span class="pa-dist__fact">当前段内未定档 <b>{{ distribution?.totals?.ungradedCount ?? 0 }} 人</b></span>
        <span class="pa-dist__fact">全场未进入分组 <b>{{ distribution?.ungroupedCount ?? 0 }} 人</b></span>
        <span class="pa-dist__fact">全场特殊处理 <b>{{ distribution?.specialCount ?? 0 }} 人</b></span>
        <span class="pa-dist__fact">占比分母 <b>段内定档人数</b></span>
      </div>
    </section>

    <aside class="pa-dist__side">
      <section class="pa-dist__card pa-dist__side-card">
        <div class="pa-dist__side-head">
          <div class="pa-dist__side-title"><el-icon><Aim /></el-icon>结构观察</div>
          <span class="pa-dist__side-count">{{ observations.length }} 项</span>
        </div>
        <div v-if="observations.length" class="pa-dist__insights">
          <button v-for="(item, index) in observations" :key="item.key" type="button" class="pa-dist__insight"
            :class="{ warm: item.warm }" @click="openObservation(item)">
            <span class="pa-dist__insight-top">
              <span class="pa-dist__insight-name"><span class="pa-dist__rank">0{{ index + 1 }}</span>{{ item.title }}</span>
              <span class="pa-dist__insight-value">{{ item.count }}<small> 人</small></span>
            </span>
            <span class="pa-dist__insight-detail"><span>{{ item.detail }}</span><span>查看 →</span></span>
            <span class="pa-dist__mini-track"><span :style="{ width: trackWidth(item.percentage) }" /></span>
          </button>
        </div>
        <div v-else class="pa-dist__side-empty">当前范围暂无可观察数据</div>
      </section>
      <section class="pa-dist__card pa-dist__side-card">
        <div class="pa-dist__side-head"><div class="pa-dist__side-title"><el-icon><Location /></el-icon>当前范围</div></div>
        <div class="pa-dist__context-rows">
          <div><span>分组范围</span><b :title="selectedSegmentLabel">{{ selectedSegmentLabel }}</b></div>
          <div><span>进入定档</span><b>{{ distribution?.totals?.gradedCount ?? 0 }} 人</b></div>
          <div><span>分组参评</span><b>{{ distribution?.totals?.participantCount ?? 0 }} 人</b></div>
        </div>
        <div class="pa-dist__scope-note">分组来自周期冻结配置与实际结果段键，不按当前机构或岗位重新分组</div>
      </section>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Aim, Location } from '@element-plus/icons-vue';
import {
  fmtAnalysisPercent,
  type AnalysisCell, type AnalysisDistribution, type AnalysisDistributionRow, type DistributionPersonQuery,
} from '../../utils/perfcycleAnalysis';

type PersonQuery = DistributionPersonQuery;
interface Observation {
  key: string;
  title: string;
  count: number;
  detail: string;
  percentage: number | null;
  segmentKey: string;
  gradeKeys: string[];
  warm?: boolean;
}
const props = withDefaults(defineProps<{
  distribution: AnalysisDistribution | null;
  loading?: boolean;
  error?: string;
  selectedSegmentLabel?: string
}>(), { loading: false, error: '', selectedSegmentLabel: '全部计算分组' });
const emit = defineEmits<{
  reload: [];
  people: [payload: { title: string; subtitle: string; query: PersonQuery }];
}>();
const selectedKey = ref('');
watch(() => props.distribution, () => { selectedKey.value = ''; });

const matrixStyle = computed(() => {
  const count = props.distribution?.grades.length ?? 0;
  return {
    gridTemplateColumns: `140px repeat(${count}, minmax(96px, 1fr)) 76px`,
    minWidth: `${140 + count * 96 + 76 + (count + 1) * 7}px`,
  };
});
const observations = computed<Observation[]>(() => {
  const data = props.distribution;
  if (!data || data.noGrade || !data.rows.length || !data.grades.length) return [];
  const list: Observation[] = [];
  const topGrades = data.grades.slice(0, Math.min(2, data.grades.length));
  const top = data.rows.map((row) => observationFor(row, topGrades.map((g) => g.key), '头部'))
    .filter((item) => item.count > 0)
    .sort((a, b) => b.count - a.count || Number(b.percentage ?? 0) - Number(a.percentage ?? 0))[0];
  if (top) list.push(top);
  if (data.grades.length > 1) {
    const tailGrades = data.grades.slice(-Math.min(2, data.grades.length));
    const tail = data.rows.map((row) => observationFor(row, tailGrades.map((g) => g.key), '尾部', true))
      .filter((item) => item.count > 0 && item.percentage != null)
      .sort((a, b) => Number(b.percentage) - Number(a.percentage) || b.count - a.count)[0];
    if (tail) list.push(tail);
  }
  const maxRow = [...data.rows].sort((a, b) => b.gradedCount - a.gradedCount)[0];
  if (maxRow?.gradedCount) {
    list.push({
      key: `graded|${maxRow.segmentKey}`, title: `${rowLabel(maxRow)} · 定档人数最多`, count: maxRow.gradedCount,
      detail: `当前分组进入定档 ${maxRow.gradedCount} 人`, percentage: 100,
      segmentKey: maxRow.segmentKey, gradeKeys: data.grades.map((grade) => grade.key),
    });
  }
  return list.slice(0, 3);
});
function rowLabel(row: AnalysisDistributionRow) {
  return row.segmentName || row.segmentKey;
}
function observationFor(row: AnalysisDistributionRow, gradeKeys: string[], position: string, warm = false): Observation {
  const names = gradeKeys.join(' + ');
  const count = row.cells.filter((cell) => gradeKeys.includes(cell.gradeKey)).reduce((sum, cell) => sum + cell.count, 0);
  const percentage = row.gradedCount > 0 ? count / row.gradedCount * 100 : null;
  return {
    key: `${position}|${row.segmentKey}|${names}`,
    title: position === '头部' ? `${rowLabel(row)} · ${names} 人数最多` : `${rowLabel(row)} · ${names} 占比最高`,
    count, detail: `${fmtAnalysisPercent(percentage)} · ${names} 合计`, percentage, segmentKey: row.segmentKey, gradeKeys, warm,
  };
}
function heatClass(percentage: number | null, count: number) {
  if (count === 0) return 'heat-0';
  const value = Number(percentage ?? 0);
  if (value < 10) return 'heat-1';
  if (value < 20) return 'heat-2';
  if (value < 35) return 'heat-3';
  return 'heat-4';
}
function trackWidth(value: number | null) { return `${Math.max(0, Math.min(100, Number(value ?? 0)))}%`; }
function cellTitle(row: AnalysisDistributionRow, cell: AnalysisCell) {
  return `${rowLabel(row)} · ${cell.gradeKey}：${cell.count} 人；段内定档 ${cell.denominator} 人；占比 ${fmtAnalysisPercent(cell.percentage)}`;
}
function openCell(row: AnalysisDistributionRow, cell: AnalysisCell) {
  if (!cell.count) return;
  selectedKey.value = `${row.segmentKey}|${cell.gradeKey}`;
  const grade = props.distribution?.grades.find((item) => item.key === cell.gradeKey);
  emit('people', {
    title: `${rowLabel(row)} · ${cell.gradeKey} ${grade?.name ?? ''} 等次人员`,
    subtitle: `共 ${cell.count} 人 · 段内占比 ${fmtAnalysisPercent(cell.percentage)} · 冻结分组计算段`,
    query: { drillType: 'DISTRIBUTION', segmentKey: row.segmentKey, gradeKeys: [cell.gradeKey] },
  });
}
function openObservation(item: Observation) {
  emit('people', {
    title: item.title,
    subtitle: `${item.count} 人 · ${item.detail} · 冻结分组计算段`,
    query: { drillType: 'DISTRIBUTION', segmentKey: item.segmentKey, gradeKeys: item.gradeKeys },
  });
}
</script>

<style scoped>
.pa-dist__workspace { display: grid; grid-template-columns: minmax(0, 1fr) 274px; gap: 12px; transition: opacity .15s; }
.pa-dist__workspace.is-refreshing { opacity: .65; }
.pa-dist__card { background: var(--el-bg-color); border: 1px solid var(--el-border-color); border-radius: 10px; box-shadow: 0 1px 2px rgba(37,57,111,.015); }
.pa-dist__main { padding: 16px 17px 13px; min-width: 0; }
.pa-dist__card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; margin-bottom: 13px; }
.pa-dist__title-group { display: flex; align-items: flex-start; gap: 9px; }
.pa-dist__title-mark { width: 3px; height: 17px; border-radius: 2px; background: var(--el-color-primary); margin-top: 2px; }
.pa-dist__card-title { font-size: 15px; line-height: 1.3; color: #35415a; font-weight: 600; }
.pa-dist__card-subtitle { font-size: 11px; color: var(--el-text-color-secondary); margin-top: 5px; }
.pa-dist__legend { display: flex; align-items: center; gap: 4px; color: var(--el-text-color-secondary); font-size: 10px; padding-top: 3px; white-space: nowrap; }
.pa-dist__legend i { display: block; width: 19px; height: 8px; border-radius: 2px; }
.pa-dist__matrix-scroll { overflow: auto; min-height: 180px; }
.pa-dist__matrix { display: grid; gap: 7px; }
.pa-dist__corner,.pa-dist__col-head,.pa-dist__total-head { min-height: 35px; display: flex; align-items: center; color: var(--el-text-color-secondary); font-size: 11px; }
.pa-dist__col-head { justify-content: center; gap: 5px; color: #606d84; }
.pa-dist__col-head b { font-size: 12px; color: #3e4d68; }
.pa-dist__total-head { justify-content: center; }
.pa-dist__org { display: flex; flex-direction: column; justify-content: center; padding-left: 5px; min-width: 0; }
.pa-dist__org-name { font-size: 12px; color: #505d74; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-dist__org-total { font-size: 10px; color: var(--el-text-color-secondary); margin-top: 3px; }
.pa-dist__cell { height: 55px; border: 1px solid transparent; border-radius: 6px; padding: 6px 9px; position: relative; text-align: left; cursor: pointer; transition: .15s; }
.pa-dist__cell:not(:disabled):hover,.pa-dist__cell:focus-visible { border-color: #9bb7df; box-shadow: 0 2px 6px rgba(67,121,198,.08); outline: none; }
.pa-dist__cell.selected { border-color: var(--el-color-primary); box-shadow: 0 0 0 2px rgba(67,121,198,.08); }
.pa-dist__cell-value { font-size: 18px; line-height: 1; font-weight: 600; }
.pa-dist__cell-pct { float: right; font-size: 10px; margin-top: 3px; opacity: .82; }
.pa-dist__cell-track { position: absolute; left: 9px; right: 9px; bottom: 7px; height: 2px; border-radius: 2px; background: rgba(255,255,255,.35); }
.pa-dist__cell-track > i { display: block; height: 100%; background: currentColor; opacity: .36; border-radius: inherit; }
.heat-0 { background: #f5f6f8; color: #b0b5bf; cursor: default; }
.heat-1 { background: #eef3fa; color: #687b99; }
.heat-2 { background: #dfe8f5; color: #4d6487; }
.heat-3 { background: #c3d3eb; color: #334f7b; }
.heat-4 { background: #9eb8dc; color: #203e6b; }
.pa-dist__total { display: flex; flex-direction: column; align-items: center; justify-content: center; background: #fafbfc; border-radius: 6px; color: #59677f; }
.pa-dist__total b { font-size: 15px; font-weight: 600; }
.pa-dist__total small { font-size: 9px; color: var(--el-text-color-secondary); margin-top: 2px; }
.pa-dist__card-foot { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; border-top: 1px solid var(--el-border-color-lighter); margin-top: 13px; padding-top: 10px; }
.pa-dist__fact { height: 25px; display: inline-flex; align-items: center; gap: 5px; padding: 0 8px; border-radius: 4px; background: #f7f8fa; color: var(--el-text-color-secondary); font-size: 10px; }
.pa-dist__fact b { color: #626d80; font-weight: 550; }
.pa-dist__side { display: grid; grid-template-rows: minmax(0,1.4fr) minmax(0,.8fr); gap: 12px; }
.pa-dist__side-card { padding: 15px 15px 12px; min-width: 0; }
.pa-dist__side-head { display: flex; align-items: center; justify-content: space-between; padding-bottom: 11px; border-bottom: 1px solid var(--el-border-color-lighter); }
.pa-dist__side-title { font-size: 14px; color: #3e4b63; font-weight: 600; display: flex; align-items: center; gap: 6px; }
.pa-dist__side-title .el-icon { color: #8294b2; }
.pa-dist__side-count { font-size: 10px; color: var(--el-text-color-secondary); }
.pa-dist__insights { padding-top: 3px; }
.pa-dist__insight { display: block; width: 100%; border: 1px solid transparent; border-radius: 7px; padding: 12px 9px 10px; margin: 3px -4px 0; position: relative; background: transparent; text-align: left; cursor: pointer; }
.pa-dist__insight:hover,.pa-dist__insight:focus-visible { background: #f5f8fd; border-color: #e0e9f6; outline: none; }
.pa-dist__insight-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.pa-dist__insight-name { font-size: 11px; color: #69748a; display: flex; align-items: center; gap: 7px; min-width: 0; }
.pa-dist__rank { color: #9aa8bd; font-size: 10px; }
.pa-dist__insight-value { font-size: 20px; line-height: 1.2; color: #344869; font-weight: 600; white-space: nowrap; }
.pa-dist__insight-value small { font-size: 10px; font-weight: 400; color: var(--el-text-color-secondary); }
.pa-dist__insight-detail { font-size: 10px; color: var(--el-text-color-secondary); margin-top: 4px; display: flex; justify-content: space-between; gap: 5px; }
.pa-dist__mini-track { display: block; height: 3px; background: #edf0f5; border-radius: 3px; margin-top: 8px; overflow: hidden; }
.pa-dist__mini-track > span { display: block; height: 100%; border-radius: inherit; background: #9eb7dc; }
.pa-dist__insight.warm .pa-dist__mini-track > span { background: #e2b77e; }
.pa-dist__insight.warm .pa-dist__insight-value { color: #aa7c40; }
.pa-dist__context-rows { padding-top: 6px; }
.pa-dist__context-rows > div { min-height: 36px; display: flex; align-items: center; justify-content: space-between; gap: 8px; border-bottom: 1px solid #f0f2f5; font-size: 11px; }
.pa-dist__context-rows span { color: var(--el-text-color-secondary); }
.pa-dist__context-rows b { font-weight: 500; color: #566278; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-dist__scope-note { color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; margin-top: 10px; }
.pa-dist__empty,.pa-dist__side-empty { padding: 70px 20px; text-align: center; color: var(--el-text-color-secondary); font-size: 12px; }
.pa-dist__side-empty { padding: 35px 8px; }
@container (max-width: 900px) {
  .pa-dist__workspace { grid-template-columns: 1fr; }
  .pa-dist__side { grid-template-columns: 1fr 1fr; grid-template-rows: auto; }
}
@container (max-width: 600px) {
  .pa-dist__side { grid-template-columns: 1fr; }
  .pa-dist__legend { display: none; }
}
</style>
