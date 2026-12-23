<template>
  <!--用户详情「绩效考核」tab：顶部方案总览卡（每方案最新周期结果）→ 点卡下钻该方案历史趋势。
      权限口径在后端：本人零门槛，他人须 perfAnalysis.view；本组件只负责渲染与故障隔离。-->
  <div v-loading="loading" class="php-panel">
    <template v-if="groups.length">
      <!--总览区：每方案一卡，只显最新周期结果；点击切换下方趋势，默认选中全局最新周期所在方案-->
      <div class="php-overview">
        <div
          v-for="g in groups"
          :key="groupKey(g)"
          class="php-oc"
          :class="{ 'is-active': groupKey(g) === selectedKey }"
          @click="selectedKey = groupKey(g)"
        >
          <div class="php-oc-head">
            <span class="php-oc-name" :title="g.projectName">{{ g.projectName }}</span>
            <el-tag size="small" effect="plain" type="info">{{ g.points.length }} 个周期</el-tag>
          </div>
          <div class="php-oc-cycle" :title="latest(g).cycleName">
            {{ latest(g).cycleName }}
            <el-tag v-if="latest(g).archived" size="small" effect="plain" type="warning" class="php-flag">已归档</el-tag>
            <el-tag v-if="latest(g).special" size="small" effect="plain" type="warning" class="php-flag">特殊处理</el-tag>
          </div>
          <div class="php-oc-result">
            <span class="php-oc-score tnum">{{ scoreText(latest(g).totalscore) }}</span>
            <el-tag v-if="latest(g).gradeName" size="small" effect="dark" disable-transitions>
              {{ latest(g).gradeName }}
            </el-tag>
            <span v-if="latest(g).rankNo != null" class="php-oc-rank">第 {{ latest(g).rankNo }} 名</span>
          </div>
        </div>
      </div>

      <!--下钻区：选中方案的历史趋势双轴图＋周期明细表（points/gradeScale 与 MineHistoryView 同构，复用本人结果窗图表）-->
      <div v-if="selectedGroup" class="php-group">
        <div class="php-group-head">
          <span class="php-group-title">{{ selectedGroup.projectName }} · 历史趋势</span>
        </div>
        <Perf_mine_history_chart :view="{ points: selectedGroup.points, gradeScale: selectedGroup.gradeScale }" />
        <el-table :data="selectedGroup.points" size="small" :stripe="true" class="php-table">
          <el-table-column label="考核周期" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.cycleName }}
              <el-tag v-if="row.archived" size="small" effect="plain" type="warning" class="php-flag">已归档</el-tag>
              <el-tag v-if="row.special" size="small" effect="plain" type="warning" class="php-flag">特殊处理</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="考核期间" min-width="170">
            <template #default="{ row }">{{ periodText(row.beginDate, row.endDate) }}</template>
          </el-table-column>
          <el-table-column label="综合总分" min-width="100" align="right">
            <template #default="{ row }">{{ scoreText(row.totalscore) }}</template>
          </el-table-column>
          <el-table-column label="最终等次" min-width="90">
            <template #default="{ row }">{{ row.gradeName || '—' }}</template>
          </el-table-column>
          <el-table-column label="排名" min-width="80" align="center">
            <template #default="{ row }">{{ row.rankNo == null ? '—' : `第 ${row.rankNo} 名` }}</template>
          </el-table-column>
        </el-table>
      </div>
    </template>
    <div v-else-if="!loading" class="php-empty">
      {{ failed ? '绩效数据暂时不可用，请稍后再试' : '暂无已发布的考核结果' }}
    </div>
  </div>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import Perf_mine_history_chart from './perf_mine_history_chart.vue';
import { fmtDate8 } from '../perfcycle/utils/perfcycle';
import { perfcycleAnalysisApi, type PersonHistoryGroup } from '../perfcycle/utils/perfcycleAnalysis';
import type { MineHistoryPoint } from '../perfcycle/utils/perfresult';

defineOptions({ name: 'PerfPersonHistoryPanel' });
const props = defineProps<{ loginname: string }>();

const loading = ref(false);
const failed = ref(false);
const groups = ref<PersonHistoryGroup[]>([]);
/**当前下钻方案（组 key）；数据到达后默认选全局最新周期所在方案 */
const selectedKey = ref<string | null>(null);

function load() {
  if (!props.loginname) return;
  loading.value = true;
  failed.value = false;
  perfcycleAnalysisApi
    .personHistory(props.loginname)
    .then((view) => { groups.value = view?.groups ?? []; })
    .catch(() => {
      //故障隔离：绩效 tab 失败不影响用户详情其他页签
      groups.value = [];
      failed.value = true;
    })
    .finally(() => { loading.value = false; });
}

//开窗即载；同一弹窗切换查看人时 loginname 变化自动重取
watch(() => props.loginname, load, { immediate: true });

const groupKey = (g: PersonHistoryGroup): string => g.projectId ?? `NAME:${g.projectName}`;
/**组内最新周期点：后端已按考核期间升序，末位即最新 */
const latest = (g: PersonHistoryGroup): MineHistoryPoint => g.points[g.points.length - 1];

//数据到达/重取后收敛选中项：仍存在则保持，否则默认选各组末位点中考核止日最大的方案
watch(groups, (gs) => {
  if (!gs.length) {
    selectedKey.value = null;
    return;
  }
  if (selectedKey.value && gs.some((g) => groupKey(g) === selectedKey.value)) {
    return;
  }
  let bestIndex = 0;
  gs.forEach((g, i) => {
    const end = latest(g).endDate ?? '';
    const bestEnd = latest(gs[bestIndex]).endDate ?? '';
    if (end >= bestEnd) { bestIndex = i; }
  });
  selectedKey.value = groupKey(gs[bestIndex]);
});

const selectedGroup = computed(() =>
  groups.value.find((g) => groupKey(g) === selectedKey.value) ?? null);

const periodText = (begin?: string | null, end?: string | null): string => {
  const b = fmtDate8(begin ?? undefined);
  const e = fmtDate8(end ?? undefined);
  return `${b || '—'} ~ ${e || '—'}`;
};
//结果展示面统一两位小数（底层数据与算分过程仍保四位精度）
const scoreText = (v: number | null | undefined): string =>
  v == null ? '—' : Number(v).toFixed(2);
</script>
<style scoped>
.php-panel { min-height: 160px; }

/* 顶部方案总览卡 */
.php-overview {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 10px;
  margin-bottom: 16px;
}
.php-oc {
  border: 1px solid rgba(214, 226, 242, 0.75);
  border-radius: 10px;
  background: #fff;
  padding: 10px 12px;
  cursor: pointer;
  box-shadow: 0 4px 18px -12px rgba(31, 58, 104, 0.25);
  transition: border-color 0.15s, background 0.15s, box-shadow 0.15s;
}
.php-oc:hover {
  border-color: #4d70ce;
}
.php-oc.is-active {
  border-color: #4d70ce;
  background: #f5f8ff;
  box-shadow: 0 8px 22px -12px rgba(52, 89, 188, 0.55);
}
.php-oc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.php-oc-name {
  font-size: 13px;
  font-weight: 700;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.php-oc-cycle {
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.php-oc-result {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.php-oc-score {
  font-size: 17px;
  font-weight: 800;
  color: #25396f;
  letter-spacing: -0.01em;
}
.php-oc-rank {
  margin-left: auto;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}

/* 下钻方案区 */
.php-group {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  padding: 14px 16px 10px;
  background: #fff;
}
.php-group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.php-group-title { font-size: 14px; font-weight: 700; color: var(--el-text-color-primary); }
.php-table { margin-top: 10px; }
.php-flag { margin-left: 6px; }
.php-empty {
  padding: 48px 0;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
