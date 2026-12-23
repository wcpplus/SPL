<template>
  <!-- 缺口/缺数清单：配置漏绑 + 人员级未归置/缺数，一次全量拉取后前端筛选。
       纯只读清单（筛选仅本地、无保存数据）：走 EP 默认允许遮罩关闭 -->
  <el-drawer v-model="visible" title="缺口与缺数清单" size="780px"
    @opened="tableReady = true" @closed="tableReady = false">
    <div v-loading="loading" class="gp-root">
      <template v-if="view">
        <div class="gp-summary">
          <div class="gp-stat"><span>问题成员</span><b>{{ view.gapCount }}</b><small>/ {{ view.total }} 人</small></div>
          <div class="gp-stat"><span>未归置</span><b>{{ view.unplacedCount }}</b></div>
          <div class="gp-stat"><span>无考核数据</span><b>{{ view.noDataCount }}</b></div>
          <div class="gp-stat"><span>依法不定档</span><b>{{ view.exemptCount }}</b></div>
          <div class="gp-stat"><span>等次未绑档</span><b>{{ view.unboundCount }}</b></div>
        </div>

        <el-alert v-for="warning in view.configWarnings" :key="warning" :title="warning"
          type="warning" :closable="false" class="gp-warning" />

        <div class="gp-toolbar">
          <el-select v-model="filter" size="small" style="width: 180px;">
            <el-option label="全部问题" value="all" />
            <el-option label="仅看未归置" value="unplaced" />
            <el-option label="仅看无考核数据" value="noData" />
            <el-option label="仅看依法不定档" value="exempt" />
            <el-option label="仅看等次未绑档" value="unbound" />
          </el-select>
          <el-input v-model="keyword" size="small" clearable placeholder="姓名/登录名/机构" style="width: 220px;" />
          <el-button size="small" plain @click="load">刷新</el-button>
        </div>

        <el-table v-if="tableReady" :data="filteredRows" max-height="62vh" stripe border>
          <el-table-column prop="name" label="姓名" width="110" />
          <el-table-column prop="memberkey" label="登录名" width="120" />
          <el-table-column prop="orgname" label="机构" min-width="140" show-overflow-tooltip />
          <el-table-column label="问题" min-width="260">
            <template #default="{ row }">
              <div class="gp-issues">
                <el-tag v-for="issue in row.issues" :key="issue" size="small" effect="plain"
                  :type="issueType(issue)">{{ issue }}</el-tag>
              </div>
            </template>
          </el-table-column>
          <template #empty><span class="el-table__empty-text">没有符合条件的缺口或缺数</span></template>
        </el-table>
      </template>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { getGaps } from '../utils/perftreview';
import type { TreviewGapView, TreviewGapRow } from '../utils/perftreview';

const visible = ref(false);
const loading = ref(false);
const tableReady = ref(false);
const view = ref<TreviewGapView | null>(null);
const treviewId = ref('');
const filter = ref('all');
const keyword = ref('');

const filteredRows = computed(() => (view.value?.rows || []).filter((row) => {
  const kw = keyword.value.trim().toLowerCase();
  if (kw && ![row.name, row.memberkey, row.orgname || ''].some((text) => text.toLowerCase().includes(kw))) {
    return false;
  }
  return matchType(row);
}));

function matchType(row: TreviewGapRow): boolean {
  if (filter.value === 'all') { return true; }
  const predicates: Record<string, (issue: string) => boolean> = {
    unplaced: (issue) => issue.includes('未归置') || issue.includes('未生成格位'),
    noData: (issue) => issue.includes('无考核数据'),
    exempt: (issue) => issue.includes('依法不定档'),
    unbound: (issue) => issue.includes('未绑定轴档'),
  };
  const predicate = predicates[filter.value];
  return predicate ? row.issues.some(predicate) : true;
}

function issueType(issue: string): 'warning' | 'danger' | 'info' {
  if (issue.includes('无考核数据') || issue.includes('未生成格位')) { return 'danger'; }
  if (issue.includes('未绑定')) { return 'warning'; }
  return 'info';
}

async function load() {
  if (!treviewId.value) { return; }
  loading.value = true;
  try {
    view.value = await getGaps(treviewId.value);
  } catch (e) {
    ElMessage.error((e as Error).message);
  } finally {
    loading.value = false;
  }
}

async function openWin(id: string) {
  treviewId.value = id;
  filter.value = 'all';
  keyword.value = '';
  visible.value = true;
  await load();
}

defineExpose({ openWin });
</script>

<style scoped>
.gp-root { min-height: 160px; }
.gp-summary { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 8px; margin-bottom: 12px; }
.gp-stat { background: var(--el-fill-color-light); border-radius: 6px; padding: 10px; text-align: center; }
.gp-stat span { display: block; color: var(--el-text-color-secondary); font-size: 12px; margin-bottom: 4px; }
.gp-stat b { font-size: 22px; color: var(--el-color-primary); }
.gp-stat small { margin-left: 3px; color: var(--el-text-color-secondary); }
.gp-warning { margin-bottom: 8px; }
.gp-toolbar { display: flex; gap: 8px; margin: 12px 0; }
.gp-issues { display: flex; flex-wrap: wrap; gap: 4px; }
</style>
