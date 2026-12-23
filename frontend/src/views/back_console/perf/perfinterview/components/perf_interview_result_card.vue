<template>
  <div v-loading="loading" class="pir-card">
    <div class="pir-head">
      <span class="pir-title">
        <el-icon><DataAnalysis /></el-icon>
        考核结果依据
        <el-tag v-if="specialTag" size="small" type="warning" effect="plain" class="pir-tag">{{ specialTag }}</el-tag>
      </span>
      <el-button v-if="view" link type="primary" size="small" @click="emit('view-full')">
        查看完整结果<el-icon class="el-icon--right"><ArrowRight /></el-icon>
      </el-button>
    </div>
    <template v-if="view">
      <!--无成绩兜底：特殊处理/离职等不出分场景，不给点评人制造假数据-->
      <el-alert v-if="view.totalscore == null" type="info" :closable="false" show-icon
        title="该周期无考核成绩，请仅依据可获取信息撰写点评，不得编造分数与等次。" class="pir-alert" />
      <template v-else>
        <div class="pir-kpi-row">
          <div class="pir-kpi pir-kpi-lead">
            <span class="pir-kpi-name">综合总分</span>
            <span class="pir-kpi-num">{{ scoreText(view.totalscore) }}</span>
          </div>
          <div class="pir-kpi">
            <span class="pir-kpi-name">最终等次</span>
            <span class="pir-kpi-val">
              <el-tag v-if="view.gradeName" size="small" effect="dark" disable-transitions>{{ view.gradeName }}</el-tag>
              <span v-else>—</span>
            </span>
          </div>
          <div class="pir-kpi">
            <span class="pir-kpi-name">段内排名</span>
            <span class="pir-kpi-num">
              <template v-if="view.rankNo != null">{{ view.rankNo }}<small>/{{ view.rosterSize ?? '—' }}</small></template>
              <template v-else>—</template>
            </span>
          </div>
        </div>
        <!--指标组最终得分：根组与总分重复跳过、纯收集组无分跳过；只展示组级聚合，不含任何票行。
            单组方案里组级分≈综合总分（零信息增量），整区隐藏；两个及以上评价组才显示并带小标题-->
        <div v-if="groupScores.length > 1" class="pir-groups">
          <div class="pir-groups-title">指标组得分</div>
          <div v-for="g in groupScores" :key="g.grpkey" class="pir-group-row">
            <span class="pir-group-name">{{ g.name }}</span>
            <span class="pir-group-score">{{ scoreText(g.score) }}<small v-if="g.maxscore != null"> / {{ scoreText(g.maxscore) }}</small></span>
          </div>
        </div>
      </template>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { ArrowRight, DataAnalysis } from '@element-plus/icons-vue';
import type { MineResultView } from '../../perfcycle/utils/perfresult';

/**
 * P7-2 面谈窗紧凑结果依据卡：只读展示汇总层+组级最终分（票行已在后端剥离），始终展开不折叠。
 * 详细算分依据走「查看完整结果」弹窗；作为 flex 列子项固定占位，不压缩编辑区。
 */
const props = defineProps<{ view: MineResultView | null; loading: boolean }>();
const emit = defineEmits<{ (e: 'view-full'): void }>();

function scoreText(value?: number | null): string {
  return value == null ? '—' : Number(value).toFixed(2);
}

const specialTag = computed(() => {
  const v = props.view;
  if (!v) return '';
  if (v.resigned) return '离职冻结';
  if (v.exempttype && v.exempttype !== '0') return '特殊处理';
  return '';
});

interface GroupScoreRow { grpkey: string; name: string; score: number; maxscore: number | null | undefined }
const groupScores = computed<GroupScoreRow[]>(() => {
  const v = props.view;
  const totals = v?.result?.output?.groupTotals;
  const groups = v?.scheme?.groups;
  if (!v || !totals || !groups) return [];
  return groups
    .filter((g) => !(g.parentId == null || g.parentId === '' || g.parentId === 'NONE'))
    .slice()
    .sort((a, b) => (a.sortcode ?? 999) - (b.sortcode ?? 999))
    .map((g) => {
      const gs = g.grpkey ? totals[g.grpkey] : null;
      if (!gs || gs.score == null) return null;
      return { grpkey: g.grpkey ?? g.id, name: g.name, score: gs.score, maxscore: gs.maxscore };
    })
    .filter((x): x is GroupScoreRow => x !== null);
});
</script>

<style scoped>
.pir-card {
  flex-shrink: 0;
  margin-bottom: 14px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  overflow: hidden;
}

.pir-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
}

.pir-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 14px;
  color: var(--el-text-color-primary);
}

.pir-tag {
  margin-left: 2px;
}

.pir-alert {
  margin: 0 16px 12px;
}

.pir-kpi-row {
  display: grid;
  grid-template-columns: 1.2fr 1fr 1fr;
  gap: 10px;
  padding: 0 16px 12px;
}

.pir-kpi {
  padding: 10px 12px;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pir-kpi-lead {
  background: linear-gradient(135deg, var(--el-color-primary), var(--el-color-primary-light-3));
  color: #fff;
}

.pir-kpi-lead .pir-kpi-name {
  color: rgba(255, 255, 255, .85);
}

.pir-kpi-name {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pir-kpi-num {
  font-size: 20px;
  font-weight: 700;
}

.pir-kpi-num small {
  font-size: 12px;
  font-weight: 400;
  opacity: .8;
}

.pir-kpi-val {
  font-size: 16px;
  font-weight: 600;
}

.pir-groups {
  padding: 0 16px 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.pir-groups-title {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding: 2px 0;
}

.pir-group-row {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  padding: 6px 10px;
  background: var(--el-fill-color-lighter);
  border-radius: 6px;
}

.pir-group-name {
  color: var(--el-text-color-regular);
}

.pir-group-score {
  font-weight: 600;
}

.pir-group-score small {
  font-weight: 400;
  color: var(--el-text-color-secondary);
}

@media (max-width: 639px) {
  .pir-kpi-row {
    grid-template-columns: 1fr;
  }
}
</style>
