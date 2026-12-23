<template>
  <Portal_card icon="DataLine" title="进行中周期">
    <template #head>
      进行中周期
      <span v-if="filterLabel" class="filter-chip">
        {{ filterLabel }}
        <el-icon class="x" @click="clearFilter"><Close /></el-icon>
      </span>
    </template>

    <div v-loading="loading">
      <div v-if="rows.length" class="cycle-list">
        <div v-for="r in rows" :key="r.cycleId" class="cycle-row">
          <span class="sq-ico"><el-icon class="hi"><DataLine /></el-icon></span>
          <div class="cycle-main">
            <!--方案名为主标题（周期名跨方案易重名）；方案被删回退周期名，副行不再重复-->
            <div class="cycle-title">{{ r.projectName || r.cycleName }}</div>
            <div class="cycle-sub">
              <span v-if="r.projectName">{{ r.cycleName }}</span>
              <span>{{ fmtDate(r.beginDate) || '—' }} ~ {{ fmtDate(r.endDate) || '—' }}</span>
              <span>参与 {{ r.memberCount }} 人</span>
            </div>
          </div>
          <span class="pl-tag" :class="stageTagClass(r.cstate)">{{ cstateLabel(r.cstate) }}</span>
          <!-- 行内操作直接放出，不再开二级弹窗；按点码与周期态显隐 -->
          <span class="cycle-actions">
            <el-button v-if="canManage" text type="primary" size="small" @click="openDetail(r)">
              周期管理
            </el-button>
            <el-button v-if="canAnalysis(r.cstate)" text type="success" size="small" @click="openAnalysis(r)">
              查看报表
            </el-button>
          </span>
        </div>
        <div v-if="total > rows.length" class="more-hint">共 {{ total }} 个周期，当前显示前 {{ rows.length }} 个</div>
      </div>
      <div v-else-if="!loading" class="empty-mini">暂无进行中绩效周期</div>
    </div>

    <!-- 周期详情抽屉（懒加载独立 chunk，首屏零增量；按 id 自取详情，无路由耦合） -->
    <Perfcycle_detail_win ref="detailRef" @changed="onChanged" />
    <!-- 分析报表窗（懒加载；仅已发布 7 态且持双点码的行出现入口） -->
    <Perfcycle_analysis_win ref="analysisRef" />
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, defineAsyncComponent, ref, watch } from 'vue';
import { Close, DataLine } from '@element-plus/icons-vue';
import Portal_card from '../../components/portal_card.vue';
import portalPerfService from '../../service/portalPerfService';
import { usePermission } from '@/hook/usePermission';
import { fmtDate } from '../../utils/format';
import { CSTATE_DICT } from
  '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { PerfCycleRow, PerfStage } from '../../types/portal';

defineOptions({ name: 'PerfCycleListCard' });
/** 图表/KPI 下钻筛选：null=六档全量；阶段码=单档；变化即重查 */
const props = defineProps<{ filter: PerfStage | null }>();
/** 抽屉内办理后冒泡：座舱重取 summary（阶段环图/KPI 可能变化）；clear-filter=清除下钻筛选 */
const emit = defineEmits<{
  (e: 'changed'): void;
  (e: 'clear-filter'): void;
}>();

//2341 行重操作抽屉与分析窗均走异步块，Vite 独立切包，门户首屏体积零增加
const Perfcycle_detail_win = defineAsyncComponent(
  () => import('@/views/back_console/perf/perfcycle/components/perfcycle_detail_win.vue'),
);
const Perfcycle_analysis_win = defineAsyncComponent(
  () => import('@/views/back_console/perf/perfcycle/components/analysis/perfcycle_analysis_win.vue'),
);
type DetailWin = InstanceType<typeof Perfcycle_detail_win>;
type AnalysisWin = InstanceType<typeof Perfcycle_analysis_win>;

const { hasPerm } = usePermission();
const canManage = hasPerm('perfCycle.query');
//分析窗后端门控同 perfCycle.query＋perfAnalysis.view，前端双点码齐且周期已发布才给入口
const canAnalysis = (cstate: string) =>
  cstate === '7' && hasPerm('perfCycle.query') && hasPerm('perfAnalysis.view');

const detailRef = ref<DetailWin>();
const analysisRef = ref<AnalysisWin>();
const rows = ref<PerfCycleRow[]>([]);
const total = ref(0);
const loading = ref(false);
const PAGE_SIZE = 10;

const filterLabel = computed(() => props.filter?.stageName ?? '');
const cstateLabel = (cstate: string) => CSTATE_DICT[cstate]?.label ?? '—';
const STAGE_TAG_CLASS: Record<string, string> = {
  '2': 'pl-tag-orange',
  '3': 'pl-tag-blue',
  '4': 'pl-tag-blue',
  '5': 'pl-tag-orange',
  '6': 'pl-tag-orange',
  '7': 'pl-tag-green',
};
const stageTagClass = (cstate: string) => STAGE_TAG_CLASS[cstate] ?? 'pl-tag-gray';

const load = async () => {
  loading.value = true;
  try {
    const res = await portalPerfService.perfCycles({
      page: 1,
      pageSize: PAGE_SIZE,
      cstate: props.filter?.stage,
    });
    rows.value = res.data;
    total.value = res.totalSize;
  } catch {
    //故障隔离：卡片失败显空态，不拖垮座舱其他卡
    rows.value = [];
    total.value = 0;
  } finally {
    loading.value = false;
  }
};
const clearFilter = () => emit('clear-filter');
const openDetail = (r: PerfCycleRow) => detailRef.value?.openWin(r.cycleId);
const openAnalysis = (r: PerfCycleRow) => analysisRef.value?.openWin(r.cycleId);
const onChanged = () => {
  load();
  emit('changed');
};

watch(() => props.filter, load, { immediate: true });
defineExpose({ reload: load });
</script>
<style scoped>
.sq-ico { width: 38px; height: 38px; border-radius: 11px; display: grid; place-items: center;
  flex: none; background: var(--brand-100); color: var(--brand-600); }
.sq-ico .hi { width: 19px; height: 19px; }
.cycle-list { display: flex; flex-direction: column; }
.cycle-row { display: flex; align-items: center; gap: 12px; padding: 11px 6px;
  border-bottom: 1px solid #f2f4f9; }
.cycle-row:last-of-type { border-bottom: 0; }
.cycle-main { flex: 1; min-width: 0; }
.cycle-title { font-size: 13.5px; font-weight: 600; color: #25396f; white-space: nowrap;
  overflow: hidden; text-overflow: ellipsis; }
.cycle-sub { display: flex; gap: 12px; font-size: 12px; color: #909399; margin-top: 3px; flex-wrap: wrap; }
.cycle-actions { flex: none; display: inline-flex; gap: 2px; }
.more-hint { text-align: center; font-size: 12px; color: #b0b6c3; padding: 10px 0 2px; }
.filter-chip { display: inline-flex; align-items: center; gap: 4px; margin-left: 8px;
  font-size: 11px; font-weight: 600; color: var(--brand-600); background: var(--brand-100);
  border-radius: 999px; padding: 2px 8px; }
.filter-chip .x { width: 12px; height: 12px; cursor: pointer; border-radius: 50%; }
.filter-chip .x:hover { background: rgba(52, 89, 188, 0.18); }
/* pl-tag 语义色（与门户弹窗同尺，scoped 内自带一份避免依赖 teleport 样式） */
.pl-tag { height: 22px; padding: 0 10px; display: inline-flex; align-items: center;
  border-radius: 6px; font-size: 12px; font-weight: 600; flex: none; }
.pl-tag-blue { background: #e2ebf8; color: #3459bc; }
.pl-tag-green { background: #eaf8f1; color: #3ea571; }
.pl-tag-orange { background: #fdf6ec; color: #c0842a; }
.pl-tag-gray { background: #f2f3f5; color: #7180a0; }
</style>
