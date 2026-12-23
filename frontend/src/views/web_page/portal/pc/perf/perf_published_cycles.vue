<template>
  <Portal_card icon="Trophy" title="考核结果">
    <template #head>
      考核结果
      <span class="card-sub">已发布周期 · 点击查看报表</span>
    </template>

    <div class="result-grid" v-if="cycles.length">
      <div v-for="c in cycles" :key="c.cycleId" class="result-card"
        :class="{ clickable: canAnalysis }" @click="openReport(c)">
        <div class="rc-head">
          <!--方案名为主标题（周期名跨方案易重名）；方案被删回退周期名，胶囊不再重复-->
          <span class="rc-name">{{ c.projectName || c.cycleName }}</span>
          <el-icon v-if="canAnalysis" class="rc-arrow"><ArrowRight /></el-icon>
        </div>
        <div v-if="c.projectName" class="rc-project">{{ c.cycleName }}</div>
        <!-- 人数/考核期间/发布日合并一行，压缩卡片高度 -->
        <div class="rc-info">
          <span class="rc-people"><el-icon class="hi"><User /></el-icon>{{ c.memberCount }}人</span>
          <span class="rc-sep">·</span>
          <span class="rc-date">{{ fmtDate(c.beginDate) }}~{{ fmtDate(c.endDate) }}</span>
          <span class="rc-sep">·</span>
          <span class="rc-pub">发布 {{ fmtPublish(c.publishTime) }}</span>
        </div>
      </div>
    </div>
    <div v-else class="empty-mini">暂无已发布周期</div>

    <!-- 分析报表窗（懒加载独立 chunk，首屏零增量；按 id 自取详情，无路由耦合） -->
    <Perfcycle_analysis_win ref="analysisRef" />
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, defineAsyncComponent, ref } from 'vue';
import { ArrowRight, User } from '@element-plus/icons-vue';
import Portal_card from '../../components/portal_card.vue';
import { usePermission } from '@/hook/usePermission';
import { usePortalStore } from '@/store/usePortalStore';
import type { PublishedCycle } from '../../types/portal';

defineOptions({ name: 'PerfPublishedCycles' });

//2300+ 行分析窗走异步块，Vite 独立切包，门户首屏体积零增加
const Perfcycle_analysis_win = defineAsyncComponent(
  () => import('@/views/back_console/perf/perfcycle/components/analysis/perfcycle_analysis_win.vue'),
);
type AnalysisWin = InstanceType<typeof Perfcycle_analysis_win>;

const portalStore = usePortalStore();
const { hasPerm } = usePermission();
//与后台分析接口同门控：周期查询＋查看报表双点码；无点码卡片不可点、不显示箭头
const canAnalysis = computed(
  () => hasPerm('perfCycle.query') && hasPerm('perfAnalysis.view'),
);
const cycles = computed<PublishedCycle[]>(() => portalStore.perfSummary?.publishedCycles ?? []);
const analysisRef = ref<AnalysisWin>();

/** yyyyMMdd → MM-dd（卡片空间有限，只显月日） */
const fmtDate = (s: string | null): string => {
  if (!s || s.length < 8) return '—';
  return `${s.slice(4, 6)}-${s.slice(6, 8)}`;
};
/** yyyyMMddHHmmss → yyyy-MM-dd 发布日期 */
const fmtPublish = (s: string | null): string => {
  if (!s || s.length < 8) return '—';
  return `${s.slice(0, 4)}-${s.slice(4, 6)}-${s.slice(6, 8)}`;
};
const openReport = (c: PublishedCycle) => {
  if (canAnalysis.value) analysisRef.value?.openWin(c.cycleId);
};
</script>
<style scoped>
/* 根卡片由父级 chart-row 的 align-items:stretch 拉到与玫瑰图等高（grid item 自动拉伸，
   不设 height:100% 避免 auto 行高参照循环）；内部 flex 列让两列网格占满剩余高度 */
:deep(.card) {
  display: flex;
  flex-direction: column;
}
.result-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
  align-content: start;
}
.result-card {
  border: 1px solid #e7edf7;
  border-radius: 12px;
  padding: 12px 14px;
  background: linear-gradient(180deg, #fbfdff 0%, #f6f9fe 100%);
  display: flex;
  flex-direction: column;
  gap: 7px;
  min-width: 0;
}
.result-card.clickable {
  cursor: pointer;
  transition: transform 0.16s, box-shadow 0.16s, border-color 0.16s;
}
.result-card.clickable:hover {
  transform: translateY(-2px);
  border-color: var(--brand-300);
  box-shadow: 0 12px 24px -14px rgba(52, 89, 188, 0.45);
}
.rc-head { display: flex; align-items: center; gap: 6px; }
.rc-name {
  font-size: 13.5px;
  font-weight: 700;
  color: #25396f;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  flex: 1;
  min-width: 0;
}
.rc-arrow { width: 14px; height: 14px; color: var(--brand-500); flex: none; }
.rc-project {
  font-size: 12px;
  color: var(--brand-600);
  background: var(--brand-100);
  align-self: flex-start;
  padding: 1px 8px;
  border-radius: 999px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
/* 三信息合并一行：紧凑、可省略，整体不换行 */
.rc-info {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  color: #909399;
  min-width: 0;
  white-space: nowrap;
}
.rc-people { display: inline-flex; align-items: center; gap: 2px; flex: none; }
.rc-people .hi { width: 12px; height: 12px; }
.rc-sep { flex: none; color: #c6cfdf; }
.rc-date { min-width: 0; overflow: hidden; text-overflow: ellipsis; }
.rc-pub { flex: none; margin-left: auto; }
.card-sub { font-size: 11px; font-weight: 500; color: #909399; margin-left: 8px; }
</style>
