<template>
  <div class="mkpi-row">
    <!-- 主指标宽卡（占 2 格，深蓝渐变纯展示）：左=进行中周期，竖分隔线，右=考核覆盖（人次+覆盖率徽章+白色进度条）；悬停右侧看覆盖/在职明细 -->
    <div class="mkpi mkpi-lead mkpi-lead-wide">
      <div class="lead-side">
        <span class="mkpi-ico"><el-icon class="hi"><DataLine /></el-icon></span>
        <div class="mkpi-body">
          <span class="mkpi-name">进行中周期</span>
          <span class="mkpi-num tnum">{{ activeCycle }}<small>个</small></span>
        </div>
      </div>
      <span class="lead-divider" />
      <div class="lead-side" :title="`覆盖 ${s.coveredUserCount} / 在职 ${s.activeEmployeeCount} 人`">
        <div class="mkpi-body">
          <div class="mkpi-topline">
            <span class="mkpi-name">考核覆盖</span>
            <span class="mkpi-pill">覆盖率 {{ coverageRate }}%</span>
          </div>
          <span class="mkpi-num tnum">{{ covered }}<small>人次</small></span>
          <span class="lead-bar"><i :style="{ width: coverageRate + '%' }" /></span>
        </div>
      </div>
    </div>

    <div class="mkpi">
      <span class="mkpi-ico ico-soft"><el-icon class="hi"><CircleCheck /></el-icon></span>
      <div class="mkpi-body">
        <span class="mkpi-name">目标确认率</span>
        <span class="mkpi-num tnum">{{ confirmRate }}<small>%</small></span>
      </div>
      <!-- 进度条强化率的视觉表达 -->
      <span class="mkpi-bar"><i :style="{ width: confirmRate + '%' }" /></span>
    </div>

    <div class="mkpi">
      <span class="mkpi-ico ico-soft"><el-icon class="hi"><EditPen /></el-icon></span>
      <div class="mkpi-body">
        <span class="mkpi-name">评价完成率</span>
        <span class="mkpi-num tnum">{{ etaskRate }}<small>%</small></span>
      </div>
      <span class="mkpi-bar"><i :style="{ width: etaskRate + '%' }" /></span>
    </div>

    <!-- 面谈任务：已发布周期未办结点评面谈（含点评人空缺缺口），全局口径纯展示，悬停看口径 -->
    <div class="mkpi" title="已发布周期中未完成的点评面谈（含点评人空缺）">
      <span class="mkpi-ico ico-soft"><el-icon class="hi"><ChatDotRound /></el-icon></span>
      <div class="mkpi-body">
        <span class="mkpi-name">面谈任务</span>
        <span class="mkpi-num tnum">{{ pendingInterview }}<small>条</small></span>
      </div>
    </div>

    <!-- 公示中周期：纯展示不可点击 -->
    <div class="mkpi">
      <span class="mkpi-ico ico-soft"><el-icon class="hi"><Bell /></el-icon></span>
      <div class="mkpi-body">
        <span class="mkpi-name">公示中周期</span>
        <span class="mkpi-num tnum">{{ publicity }}<small>个</small></span>
      </div>
    </div>

    <!-- 申诉数量：数字区拆分"待受理/待处理"，悬浮显示明细；有数时红色强调 -->
    <div class="mkpi" :class="{ 'mkpi-alert': pendingAppeal > 0 }">
      <span class="mkpi-ico ico-soft"><el-icon class="hi"><Warning /></el-icon></span>
      <div class="mkpi-body">
        <span class="mkpi-name">申诉数量</span>
        <el-tooltip :content="`${appealReceive} 待受理，${appealHandle} 待处理`" placement="top">
          <span class="mkpi-num tnum">{{ appealReceive }}/{{ appealHandle }}</span>
        </el-tooltip>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import { Bell, ChatDotRound, CircleCheck, DataLine, EditPen, Warning } from '@element-plus/icons-vue';
import { usePortalStore } from '@/store/usePortalStore';
import { useCountUp } from './useCountUp';

defineOptions({ name: 'PerfKpiRow' });

const portalStore = usePortalStore();
//座舱 v-if 保证 summary 就绪才渲染，非空断言安全
const s = computed(() => portalStore.perfSummary!);

const activeCycle = useCountUp(() => s.value.activeCycleCount);
const covered = useCountUp(() => s.value.coveredSheetCount);
const coverageRate = useCountUp(() => s.value.coverageRate);
const confirmRate = useCountUp(() => s.value.confirmRate);
const etaskRate = useCountUp(() => s.value.etaskCompletionRate);
const publicity = useCountUp(() => s.value.publicityCycleCount);
//待办点评面谈（仅已发布非归档周期可能有数，含点评人空缺），单位条
const pendingInterview = useCountUp(() => s.value.pendingInterviewCount);
//申诉两档分别计数，数字区以"待受理/待处理"展示，悬浮见明细；红色强调仍按合计>0
const appealReceive = useCountUp(() => s.value.pendingReceiveCount);
const appealHandle = useCountUp(() => s.value.pendingHandleCount);
const pendingAppeal = computed(() => s.value.pendingAppealCount);
</script>
<style scoped>
/* 独立 mkpi 类名，不覆盖全局 .kpi/.kpi-lead，根治样式特异性导致的白字白底空白卡 */
.mkpi-row {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 14px;
  margin-bottom: 20px;
}
.mkpi {
  position: relative;
  background: #fff;
  border: 1px solid rgba(214, 226, 242, 0.75);
  border-radius: 14px;
  padding: 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  box-shadow: 0 4px 18px -12px rgba(31, 58, 104, 0.25);
  overflow: hidden;
}
.mkpi-body { display: flex; flex-direction: column; gap: 4px; min-width: 0; flex: 1; }
.mkpi-name { font-size: 12.5px; color: #909399; white-space: nowrap; }
.mkpi-num { font-size: 24px; line-height: 28px; font-weight: 800; color: #25396f; letter-spacing: -0.01em; }
/* 宽主卡右侧顶行：卡名左、覆盖率徽章右，两端对齐 */
.mkpi-topline { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-width: 0; }
.mkpi-pill {
  flex: none; font-size: 11.5px; line-height: 16px; font-weight: 700; white-space: nowrap;
  color: #fff; background: rgba(255, 255, 255, 0.2); border-radius: 999px; padding: 2px 8px;
}
.mkpi-num small { font-size: 12px; font-weight: 600; color: #909399; margin-left: 3px; }
.mkpi-ico { width: 42px; height: 42px; border-radius: 12px; flex: none; display: grid; place-items: center; }
.mkpi-ico .hi { width: 21px; height: 21px; }
/* 统一门户品牌蓝（同 HR 舱 t-brand 语言） */
.ico-soft { background: var(--brand-100); color: var(--brand-600); }

/* 主指标品牌蓝渐变实底（纯展示，无手型/悬停位移） */
.mkpi-lead {
  border: 0;
  background: linear-gradient(135deg, var(--brand-500) 0%, var(--brand-600) 100%);
  box-shadow: 0 12px 26px -12px rgba(52, 89, 188, 0.55);
}
.mkpi-lead .mkpi-ico { background: rgba(255, 255, 255, 0.18); color: #fff; }
.mkpi-lead .mkpi-name { color: rgba(255, 255, 255, 0.82); }
.mkpi-lead .mkpi-num { color: #fff; font-size: 26px; }
.mkpi-lead .mkpi-num small { color: rgba(255, 255, 255, 0.75); }

/* 宽主卡：占两个栅格，左右两个指标各占一半，中间半透明白线分隔 */
.mkpi-lead-wide { grid-column: span 2; }
.lead-side { display: flex; align-items: center; gap: 12px; min-width: 0; flex: 1; }
.lead-divider { flex: none; align-self: stretch; width: 1px; background: rgba(255, 255, 255, 0.22); }
/* 右侧覆盖率进度条：深蓝字底上的白色半透明轨道，随宽度 0.9s 动画，与白卡进度条节奏一致 */
.lead-bar { margin-top: 6px; height: 4px; border-radius: 999px; background: rgba(255, 255, 255, 0.22); overflow: hidden; }
.lead-bar i { display: block; height: 100%; border-radius: 999px;
  background: linear-gradient(90deg, rgba(255, 255, 255, 0.75), #fff);
  transition: width 0.9s cubic-bezier(0.22, 1, 0.36, 1); }

/* 率值卡底部进度条 */
.mkpi-bar { position: absolute; left: 16px; right: 16px; bottom: 8px; height: 4px;
  border-radius: 999px; background: #f0f2f8; overflow: hidden; }
.mkpi-bar i { display: block; height: 100%; border-radius: 999px;
  background: linear-gradient(90deg, var(--brand-400), var(--brand-600)); transition: width 0.9s cubic-bezier(0.22, 1, 0.36, 1); }

/* 申诉待办红色强调 */
.mkpi-alert .ico-soft { background: var(--el-color-danger-light-9); color: var(--el-color-danger); }
.mkpi-alert .mkpi-num { color: var(--el-color-danger); }

@media (max-width: 1440px) {
  .mkpi-row { grid-template-columns: repeat(4, 1fr); }
}
@media (max-width: 1024px) {
  .mkpi-row { grid-template-columns: repeat(3, 1fr); }
}
</style>
