<template>
  <el-drawer v-model="innerVisible" :class="['pa-drill', {
    'pa-drill--adjustment': isAdjustment, 'pa-drill--trend': isTrend && mode === 'table',
  }]"
    direction="rtl" :size="drawerSize" :with-header="false" append-to-body destroy-on-close
    :close-on-press-escape="true" @opened="onOpened" @closed="onClosed">
    <div class="pa-drill__shell">
      <header class="pa-drill__header">
        <div class="pa-drill__heading">
          <div class="pa-drill__title">{{ title }}</div>
          <div class="pa-drill__subtitle">{{ subtitle }}</div>
        </div>
        <el-button size="small" @click="innerVisible = false">关闭</el-button>
      </header>
      <div v-if="tableReady" class="pa-drill__body">
        <template v-if="mode === 'table'">
          <div class="pa-drill__table">
            <el-table v-if="showTrendTable" :data="trend?.cycles ?? []" height="100%" stripe row-key="cycleId">
              <el-table-column label="考核周期" min-width="180" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.cycleName }} <el-tag v-if="row.current" size="small" effect="plain">当前</el-tag></template>
              </el-table-column>
              <el-table-column label="期间" min-width="175">
                <template #default="{ row }">{{ fmtDate8(row.beginDate) }} — {{ fmtDate8(row.endDate) }}</template>
              </el-table-column>
              <el-table-column prop="participantCount" label="正式参与" width="90" align="right" />
              <el-table-column label="平均分" width="90" align="right">
                <template #default="{ row }">{{ fmtAnalysisScore(row.averageScore) }}</template>
              </el-table-column>
              <el-table-column label="进入定档" width="90" align="right">
                <template #default="{ row }">{{ row.noGrade ? '—' : row.gradedCount }}</template>
              </el-table-column>
              <el-table-column prop="specialCount" label="特殊处理" width="90" align="right" />
              <el-table-column v-for="grade in trend?.comparable ? trend.structureGrades : []" :key="grade.key"
                :label="`${grade.key} · ${grade.name}`" min-width="105" align="right">
                <template #default="{ row }">
                  <span :title="trendGradeTitle(row, grade.key)">{{ trendGradeCount(row, grade.key) ?? '—' }}</span>
                </template>
              </el-table-column>
              <el-table-column v-if="trend?.comparable && hasDroppedGrades" label="其他历史等次" min-width="200" show-overflow-tooltip>
                <template #default="{ row }">{{ trendDroppedSummary(row) || '—' }}</template>
              </el-table-column>
              <el-table-column v-if="!trend?.comparable" label="本周期实际等次" min-width="230" show-overflow-tooltip>
                <template #default="{ row }">{{ trendGradesSummary(row) }}</template>
              </el-table-column>
              <template #empty><span class="el-table__empty-text">暂无数据</span></template>
            </el-table>
            <el-table v-else-if="showAdjustmentTable" :data="adjustmentView?.rows ?? []" height="100%" stripe>
              <el-table-column label="起点等次" min-width="125" fixed="left">
                <template #default="{ row }">{{ row.from.name }}<span v-if="!row.from.ungraded" class="pa-drill__muted">（{{ row.from.key }}）</span></template>
              </el-table-column>
              <el-table-column v-for="column in adjustmentView?.columns ?? []" :key="endpointKey(column)"
                :label="column.ungraded ? '未定档' : `${column.key} · ${column.name}`" min-width="110" align="right">
                <template #default="{ row }">{{ adjustmentCellCount(row, column) }}</template>
              </el-table-column>
              <el-table-column prop="totalCount" label="起点合计" width="95" align="right" />
              <template #empty><span class="el-table__empty-text">暂无数据</span></template>
            </el-table>
            <el-table v-else :data="distribution?.rows ?? []" height="100%" stripe>
              <el-table-column label="计算分组" min-width="150" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">{{ row.segmentName || row.segmentKey || '—' }}</template>
              </el-table-column>
              <el-table-column v-for="grade in distribution?.grades ?? []" :key="grade.key"
                :label="`${grade.key} · ${grade.name}`" min-width="105" align="right">
                <template #default="{ row }">{{ cellCount(row, grade.key) }}</template>
              </el-table-column>
              <el-table-column prop="gradedCount" label="进入定档" width="95" align="right" />
              <el-table-column prop="ungradedCount" label="未定档" width="85" align="right" />
              <el-table-column prop="participantCount" label="分组参评" width="90" align="right" />
              <template #empty><span class="el-table__empty-text">暂无数据</span></template>
            </el-table>
          </div>
          <div v-if="showTrendTable && trend" class="pa-drill__total">
            共 {{ trend.cycles.length }} 个已发布周期。平均分只使用非空总分，空平均分显示“—”。<br>
            {{ trend.structureMessage }}
          </div>
          <div v-else-if="showAdjustmentTable && adjustmentView" class="pa-drill__total">
            当前口径：正常正式参与 {{ adjustmentView.participantCount }} 人，
            净变化 {{ adjustmentView.changeCount }} 人，未变化 {{ adjustmentView.unchangedCount }} 人。
            特殊处理 {{ adjustment?.specialCount ?? 0 }} 人不进入迁移矩阵。<br>
            每行合计等于该行起点人数；三种口径分别计算，人数不可相加。
          </div>
          <div v-else-if="distribution?.totals" class="pa-drill__total">
            当前范围合计：分组参评 {{ distribution.totals.participantCount }} 人，
            进入定档 {{ distribution.totals.gradedCount }} 人，
            段内未定档 {{ distribution.totals.ungradedCount }} 人。<br>
            全场未进入分组 {{ distribution.ungroupedCount }} 人，特殊处理 {{ distribution.specialCount }} 人
          </div>
        </template>
        <template v-else>
          <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon class="pa-drill__error">
            <template #default><el-button link type="primary" @click="loadPeople()">重试</el-button></template>
          </el-alert>
          <div v-loading="loading" class="pa-drill__table">
            <el-table v-if="isAdjustment" v-show="!error" :data="result.records" height="100%" stripe row-key="sheetId">
              <el-table-column label="姓名" width="100" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">
                  <el-link type="primary" underline="never" @click="openResult(row.sheetId)">{{ row.name }}</el-link>
                </template>
              </el-table-column>
              <el-table-column label="机构 / 主岗" min-width="145" show-overflow-tooltip>
                <template #default="{ row }">{{ row.orgName }}<br><span class="pa-drill__muted">{{ row.postName || '—' }}</span></template>
              </el-table-column>
              <el-table-column label="基线 → 校准后 → 最终结果" min-width="510">
                <template #default="{ row }">
                  <div class="pa-drill__path">
                    <template v-for="(point, index) in resultPoints(row)" :key="index">
                      <div class="pa-drill__point">
                        <span class="pa-drill__point-stage">{{ pointStages[index] }}</span>
                        <b>{{ pointGrade(point) }}</b>
                        <small>分数 {{ fmtAnalysisScore(point.totalScore) }} · 排名 {{ pointRank(point) }}</small>
                        <small :title="point.segmentName || point.segmentKey || ''">{{ point.segmentName || point.segmentKey || '无分布段' }}</small>
                      </div>
                      <span v-if="index < 2" class="pa-drill__path-arrow">→</span>
                    </template>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="变化" width="82" align="center">
                <template #default="{ row }">{{ directionLabel(row.adjustmentDirection) }}</template>
              </el-table-column>
              <el-table-column label="影响方式" width="105">
                <template #default="{ row }">
                  <span v-for="line in impactLines(row)" :key="line" class="pa-drill__impact">{{ line }}</span>
                  <span v-if="!impactLines(row).length">—</span>
                </template>
              </el-table-column>
              <template #empty><span class="el-table__empty-text">暂无符合当前条件的人员</span></template>
            </el-table>
            <el-table v-else-if="!error" :data="result.records" height="100%" stripe row-key="sheetId">
              <el-table-column label="姓名" width="100" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">
                  <el-link type="primary" underline="never" @click="openResult(row.sheetId)">{{ row.name }}</el-link>
                </template>
              </el-table-column>
              <el-table-column prop="orgName" label="考核时点机构" min-width="150" show-overflow-tooltip />
              <el-table-column label="考核时点主岗" min-width="140" show-overflow-tooltip>
                <template #default="{ row }">{{ row.postName || '—' }}</template>
              </el-table-column>
              <el-table-column label="总分" width="85" align="right">
                <template #default="{ row }">{{ fmtAnalysisScore(row.totalScore) }}</template>
              </el-table-column>
              <el-table-column label="最终等次" min-width="105">
                <template #default="{ row }">{{ gradeLabel(row) }}</template>
              </el-table-column>
              <el-table-column label="分布段" min-width="140" show-overflow-tooltip>
                <template #default="{ row }">{{ row.segmentName || row.segmentKey || '—' }}</template>
              </el-table-column>
              <el-table-column label="段内排名 / 人数" width="135" align="center">
                <template #default="{ row }">{{ rankLabel(row) }}</template>
              </el-table-column>
              <template #empty><span class="el-table__empty-text">暂无符合当前条件的人员</span></template>
            </el-table>
          </div>
          <div v-if="!error && result.total > 0" class="pa-drill__pager">
            <el-pagination background layout="total, prev, pager, next" :total="result.total"
              :current-page="result.page" :page-size="result.pageSize" @current-change="onPage" />
          </div>
        </template>
      </div>
    </div>
    <!--人员姓名钻取：他人模式考核结果窗（147 权限，隐藏历次走势，仅本场结果与算分依据）-->
    <Perfconfirm_mine_result_win ref="resultWinRef" />
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { fmtDate8 } from '../../utils/perfcycle';
import Perfconfirm_mine_result_win from '../../../perfconfirm/components/perfconfirm_mine_result_win.vue';
import {
  fmtAnalysisScore, perfcycleAnalysisApi,
  type AnalysisAdjustment, type AnalysisAdjustmentGrade, type AnalysisAdjustmentRow,
  type AnalysisAdjustmentScope, type AnalysisDistribution, type AnalysisDistributionRow,
  type AnalysisDrillResult, type AnalysisMoveDirection, type AnalysisPerson, type AnalysisPersonQuery,
  type AnalysisResultPoint, type AnalysisTrend, type AnalysisTrendCycle,
  type CalibrationDrillQuery, type DistributionDrillQuery, type TrendDrillQuery,
} from '../../utils/perfcycleAnalysis';

const props = withDefaults(defineProps<{
  visible: boolean;
  mode: 'table' | 'people';
  title: string;
  subtitle?: string;
  cycleId: string;
  distribution?: AnalysisDistribution | null;
  adjustment?: AnalysisAdjustment | null;
  adjustmentScope?: AnalysisAdjustmentScope;
  trend?: AnalysisTrend | null;
  query?: AnalysisPersonQuery;
}>(), {
  subtitle: '', distribution: null, adjustment: null, adjustmentScope: 'FULL', trend: null,
  query: () => ({ drillType: 'DISTRIBUTION' }),
});
const emit = defineEmits<{ 'update:visible': [value: boolean]; closed: [] }>();

const innerVisible = computed({ get: () => props.visible, set: (value: boolean) => emit('update:visible', value) });
const tableReady = ref(false);
const loading = ref(false);
const error = ref('');
const requestSeq = ref(0);
const result = reactive<AnalysisDrillResult>({ records: [], total: 0, page: 1, pageSize: 20 });
const pointStages = ['基线', '校准后', '最终'];
/**他人模式考核结果窗实例（姓名链接钻取）*/
const resultWinRef = ref<InstanceType<typeof Perfconfirm_mine_result_win>>();
function openResult(sheetId: string) {
  if (!sheetId) return;
  resultWinRef.value?.openSheetWin(sheetId);
}

const isAdjustment = computed(() => props.query.drillType === 'CALIBRATION');
const isTrend = computed(() => props.query.drillType === 'TREND');
const drawerSize = computed(() => isAdjustment.value || (isTrend.value && props.mode === 'table') ? '95%' : '880px');
const adjustmentView = computed(() => {
  if (!props.adjustment) return null;
  if (props.adjustmentScope === 'CALIBRATION') return props.adjustment.calibration;
  if (props.adjustmentScope === 'APPEAL') return props.adjustment.appeal;
  return props.adjustment.full;
});
const showAdjustmentTable = computed(() => isAdjustment.value && adjustmentView.value != null);
const showTrendTable = computed(() => isTrend.value && props.trend != null);

function cellCount(row: AnalysisDistributionRow, gradeKey: string) {
  return row.cells.find((cell) => cell.gradeKey === gradeKey)?.count ?? 0;
}
function endpointKey(endpoint: AnalysisAdjustmentGrade) {
  return endpoint.ungraded ? '__UNGRADED__' : endpoint.key ?? '';
}
function adjustmentCellCount(row: AnalysisAdjustmentRow, column: AnalysisAdjustmentGrade) {
  return row.cells.find((cell) => endpointKey(cell.to) === endpointKey(column))?.count ?? 0;
}
const hasDroppedGrades = computed(() => (props.trend?.cycles ?? []).some((row) =>
  row.grades.some((grade) => !(props.trend?.structureGrades ?? []).some((base) => base.key === grade.key))));
function trendGradeCount(row: AnalysisTrendCycle, gradeKey: string) {
  // undefined=本期未设置该档（显示 —），0=设置了但无人定档，二者不许混为一谈
  return row.grades.find((grade) => grade.key === gradeKey)?.count;
}
function trendGradeTitle(row: AnalysisTrendCycle, gradeKey: string) {
  const own = row.grades.find((grade) => grade.key === gradeKey);
  if (!own) return '本期未设置该等次';
  const base = props.trend?.structureGrades.find((grade) => grade.key === gradeKey);
  return own.renamed ? `本期名称：${own.name}；最新名称：${base?.name ?? '—'}` : `${own.key} · ${own.name}`;
}
function trendDroppedSummary(row: AnalysisTrendCycle) {
  if (row.noGrade) return '';
  const legendKeys = new Set((props.trend?.structureGrades ?? []).map((grade) => grade.key));
  return row.grades
    .filter((grade) => !legendKeys.has(grade.key) && grade.count > 0)
    .map((grade) => `${grade.key}·${grade.name} ${grade.count} 人`)
    .join(' · ');
}
function trendGradesSummary(row: AnalysisTrendCycle) {
  if (row.noGrade) return '本项目不定档';
  const text = row.grades.filter((grade) => grade.count > 0)
    .map((grade) => `${grade.name} ${grade.count} 人`).join(' · ');
  return text || '暂无进入定档人员';
}
function gradeLabel(row: AnalysisPerson) {
  if (row.gradeName || row.grade) return row.gradeName || row.grade;
  return row.special ? '特殊处理' : '—';
}
function rankLabel(row: AnalysisPerson) {
  return row.rankNo == null || row.rosterSize == null ? '—' : `${row.rankNo} / ${row.rosterSize}`;
}
function resultPoints(row: AnalysisPerson): AnalysisResultPoint[] {
  const empty = (): AnalysisResultPoint => ({
    totalScore: null, grade: null, gradeName: null, rankNo: null,
    rosterSize: null, segmentKey: null, segmentName: null,
  });
  return [row.baseline ?? empty(), row.afterCalibration ?? empty(), row.finalResult ?? empty()];
}
function pointGrade(point: AnalysisResultPoint) {
  return point.gradeName || point.grade || '未定档';
}
function pointRank(point: AnalysisResultPoint) {
  return point.rankNo == null || point.rosterSize == null ? '—' : `${point.rankNo}/${point.rosterSize}`;
}
function directionLabel(direction?: AnalysisMoveDirection | null) {
  const labels: Record<AnalysisMoveDirection, string> = {
    UP: '上调', DOWN: '下调', ENTER_GRADE: '调入定档', EXIT_GRADE: '调出定档', UNCHANGED: '未变化',
  };
  return direction ? labels[direction] : '—';
}
function impactLines(row: AnalysisPerson) {
  const lines: string[] = [];
  if (row.calibrationImpactType != null) lines.push(row.calibrationImpactType === 2 ? '校准联动' : '校准主对象');
  if (row.appealImpactType != null) lines.push(row.appealImpactType === 2 ? '申诉联动' : '申诉主对象');
  return lines;
}
function isCurrent(seq: number, cycleId: string) {
  return props.visible && seq === requestSeq.value && cycleId === props.cycleId;
}
async function loadPeople(page = 1) {
  if (props.mode !== 'people' || !props.visible || !props.cycleId) return;
  const seq = ++requestSeq.value;
  const requestCycleId = props.cycleId;
  loading.value = true;
  error.value = '';
  try {
    let remote: AnalysisDrillResult;
    if (props.query.drillType === 'CALIBRATION') {
      const query: CalibrationDrillQuery = { ...props.query, page, pageSize: result.pageSize };
      remote = await perfcycleAnalysisApi.adjustmentPeople(requestCycleId, query);
    } else if (props.query.drillType === 'TREND') {
      const query: TrendDrillQuery = { ...props.query, page, pageSize: result.pageSize };
      remote = await perfcycleAnalysisApi.trendPeople(requestCycleId, query);
    } else {
      const query: DistributionDrillQuery = { ...props.query, page, pageSize: result.pageSize };
      remote = await perfcycleAnalysisApi.distributionPeople(requestCycleId, query);
    }
    if (!isCurrent(seq, requestCycleId)) return;
    Object.assign(result, remote);
  } catch (reason) {
    if (!isCurrent(seq, requestCycleId)) return;
    error.value = reason instanceof Error ? reason.message : String(reason);
    result.records = [];
    result.total = 0;
  } finally {
    if (isCurrent(seq, requestCycleId)) loading.value = false;
  }
}
function onPage(page: number) { loadPeople(page); }
function onOpened() {
  tableReady.value = true;
  if (props.mode === 'people') loadPeople();
}
function onClosed() {
  requestSeq.value++;
  tableReady.value = false;
  loading.value = false;
  error.value = '';
  result.records = [];
  result.total = 0;
  result.page = 1;
  emit('closed');
}
watch(() => props.visible, (visible) => {
  if (!visible) {
    requestSeq.value++;
    loading.value = false;
  }
});
</script>

<style>
.pa-drill .el-drawer__body { padding: 0; overflow: hidden; }
.pa-drill--adjustment { max-width: 980px; }
.pa-drill--trend { max-width: 1100px; }
.pa-drill__shell { height: 100%; min-height: 0; display: flex; flex-direction: column; background: var(--el-farms-win-bg-color); color: var(--el-text-color-regular); }
.pa-drill__header { min-height: 66px; flex: 0 0 auto; background: var(--el-bg-color); border-bottom: 1px solid var(--el-border-color-lighter); padding: 12px 16px 12px 19px; display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.pa-drill__heading { min-width: 0; }
.pa-drill__title { font-size: 16px; font-weight: 600; color: #35415a; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pa-drill__subtitle { font-size: 11px; color: var(--el-text-color-secondary); margin-top: 5px; }
.pa-drill__body { flex: 1; min-height: 0; padding: 15px 16px; display: flex; flex-direction: column; }
.pa-drill__table { flex: 1; min-height: 0; border: 1px solid var(--el-border-color-lighter); border-radius: 9px; overflow: hidden; background: var(--el-bg-color); }
.pa-drill__table .el-table { --el-table-header-bg-color: #fafbfc; --el-table-header-text-color: var(--el-text-color-secondary); }
.pa-drill__total { flex: 0 0 auto; padding: 13px 3px 0; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.8; }
.pa-drill__pager { flex: 0 0 auto; display: flex; justify-content: flex-end; padding-top: 14px; }
.pa-drill__error { flex: 0 0 auto; margin-bottom: 12px; }
.pa-drill__muted { color: var(--el-text-color-secondary); font-size: 11px; }
.pa-drill__path { display: flex; align-items: center; gap: 5px; padding: 5px 0; }
.pa-drill__point { flex: 1; min-width: 0; border: 1px solid var(--el-border-color-lighter); border-radius: 6px; background: #fafbfc; padding: 6px 7px; display: flex; flex-direction: column; gap: 2px; }
.pa-drill__point-stage { color: var(--el-text-color-secondary); font-size: 9px; }
.pa-drill__point b { color: #354b6e; font-size: 13px; font-weight: 600; }
.pa-drill__point small { color: var(--el-text-color-secondary); font-size: 9px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pa-drill__path-arrow { flex: 0 0 auto; color: #9aa8bd; }
.pa-drill__impact { display: block; font-size: 10px; line-height: 1.7; color: var(--el-text-color-secondary); }
</style>
