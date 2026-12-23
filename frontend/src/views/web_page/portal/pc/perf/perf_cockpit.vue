<template>
  <div class="sp-fade">
    <template v-if="portalStore.perfSummary">
      <!-- 后台嵌入态：page-head 由宿主（图标坞+刷新条）替代 -->
      <div v-if="!embedded" class="page-head">
        <div>
          <h1>绩效驾驶舱</h1>
          <div class="sub">全局运转 · 阶段分布 · 流程堵点，管理者一屏掌握</div>
        </div>
        <div class="ph-right">
          <span class="date-pill"><el-icon class="hi"><Calendar /></el-icon>{{ today }}</span>
          <Portal_refresh_button :loading="refreshing" :busy="isBusy" @refresh="onRefresh" />
        </div>
      </div>

      <!-- 横带一：七块管理 KPI（数字滚动＋渐变图标，纯展示不可点击；下钻筛选走图表） -->
      <Perf_kpi_row />

      <!-- 横带二：阶段玫瑰图（在途周期状态）＋ 最近出结果的周期（已发布，点击弹报表） -->
      <div class="grid-2 chart-row">
        <Perf_stage_rose :stages="portalStore.perfSummary.stages" @drill="onStageDrill" />
        <Perf_published_cycles />
      </div>

      <!-- 横带三：周期平铺（行内操作，随图表/KPI 筛选）＋ 专业入口。
           不用 grid-stretch：其 height:100% 在 auto 行高 grid 内会令容器高度塌陷、与下一横带重叠 -->
      <div class="grid-2 bottom-row">
        <Perf_cycle_list_card ref="cycleCardRef" :filter="filterStage"
          @clear-filter="filterStage = null" @changed="onCycleChanged" />
        <Perf_entry_tiles />
      </div>

      <!-- 横带四：5:2 —— 左周期趋势双轴图（参与面积＋均分折线），右考核表状态环 -->
      <div class="trend-row">
        <Perf_cycle_trend :points="portalStore.perfSummary.cycleTrend" />
        <Perf_sheet_state_donut :states="portalStore.perfSummary.sheetStates" />
      </div>
    </template>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { Calendar } from '@element-plus/icons-vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { todayText } from '../../utils/format';
import Portal_refresh_button from '../../components/portal_refresh_button.vue';
import Perf_kpi_row from './perf_kpi_row.vue';
import Perf_stage_rose from './charts/perf_stage_rose.vue';
import Perf_published_cycles from './perf_published_cycles.vue';
import Perf_cycle_trend from './charts/perf_cycle_trend.vue';
import Perf_sheet_state_donut from './charts/perf_sheet_state_donut.vue';
import Perf_cycle_list_card from './perf_cycle_list_card.vue';
import Perf_entry_tiles from './perf_entry_tiles.vue';
import { usePortalTodoBadge } from '../usePortalTodoBadge';
import type { PerfStage } from '../../types/portal';

defineOptions({ name: 'PerfCockpit' });
/** 后台嵌入：隐藏 page-head，刷新/忙判定经 expose 交宿主刷新条 */
defineProps<{ embedded?: boolean }>();

const portalStore = usePortalStore();
const taskRunStore = useTaskRunStore();
const today = todayText();
const refreshing = ref(false);
const cycleCardRef = ref();
/** 顶栏待办角标单例：本视图手动/定时刷新时同步重查，onMounted 兜底 start 覆盖嵌入态 */
const { reload: reloadTodoBadge, start: startTodoBadge } = usePortalTodoBadge();
/** 图表/KPI 下钻筛选档：null=六档全量 */
const filterStage = ref<PerfStage | null>(null);

/** 图表下钻：整档对象直接设筛选（再点同档则取消，回到全量） */
const onStageDrill = (stage: PerfStage) => {
  filterStage.value = filterStage.value?.stage === stage.stage ? null : stage;
};

onMounted(() => {
  portalStore.loadPerf();
  //嵌入态（无顶栏）兜底启动角标单例；正常态顶栏已启动，start 幂等
  startTodoBadge();
});

/** 周期抽屉内办理后：阶段可能变化，重取 summary（KPI/图表同源刷新） */
const onCycleChanged = () => portalStore.loadPerf(true);

/** 手动/定时刷新（无遮罩，反馈只有图标旋转，至少转满 MIN_VISIBLE 毫秒） */
const MIN_VISIBLE = 600;
const onRefresh = async () => {
  if (refreshing.value) return;
  refreshing.value = true;
  const started = Date.now();
  try {
    await portalStore.loadPerf(true);
    cycleCardRef.value?.reload();
    //顶栏待办角标同步重查（自治单例，非 perfSummary 一部分）
    reloadTodoBadge();
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    const wait = MIN_VISIBLE - (Date.now() - started);
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    refreshing.value = false;
  }
};
//后台办理窗打开时跳过定时刷新
const isBusy = () => taskRunStore.isOpen;

defineExpose({ onRefresh, isBusy });
</script>
<style scoped>
/* 第二横带玫瑰图与考核结果卡等高：grid 原生 stretch，不设 height:100% 避免 auto 行高循环 */
.grid-2.chart-row {
  margin-bottom: 20px;
  align-items: stretch;
}
/* 周期卡内容更密，给更宽比例；磁贴固定较窄。
   等高用 grid 原生 align-items:stretch（子卡自动拉到行高），刻意不设 height:100%——
   后者在 auto 行高 grid 内会形成高度参照循环，重蹈此前容器塌陷、与下一横带重叠的问题。
   选择器带 .grid-2 提特异性，压过全局 .spl-portal .grid-2 的 align-items:start */
.grid-2.bottom-row {
  grid-template-columns: minmax(0, 1.7fr) minmax(0, 1fr);
  margin-bottom: 20px;
  align-items: stretch;
}
/* 第四横带 5:2：趋势双轴图占主，状态环为辅；自带 margin-top 不依赖上一横带间距 */
.trend-row { display: grid; grid-template-columns: minmax(0, 5fr) minmax(0, 2fr); gap: 20px;
  align-items: stretch; margin-top: 20px; }
@media (max-width: 1100px) {
  .trend-row { grid-template-columns: 1fr; }
}
</style>
