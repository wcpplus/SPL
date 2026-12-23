<template>
  <!-- 全场调整记录（TR-25）：按时间序列全部操作，可按人员/操作人筛选，定稿后只读。
       纯只读清单（筛选仅本地过滤、无保存数据）：不写 close-on-click-modal，走 EP 默认允许遮罩关闭 -->
  <el-drawer v-model="visible" title="全场调整记录" size="720px">
    <div class="ad-filter">
      <el-input v-model="memberKw" placeholder="按成员登录名筛选" clearable size="small" style="width: 200px;" />
      <el-input v-model="operKw" placeholder="按操作人筛选" clearable size="small" style="width: 180px;" />
    </div>
    <el-table v-loading="loading" :data="filtered" size="small" max-height="76vh" stripe border>
      <el-table-column label="时间" width="150">
        <template #default="{ row }">{{ fmtTime(row.ctime) }}</template>
      </el-table-column>
      <el-table-column prop="memberkey" label="成员" width="110">
        <template #default="{ row }">{{ row.memberkey === 'NONE' ? '（项目级）' : row.memberkey }}</template>
      </el-table-column>
      <el-table-column prop="opername" label="操作人" width="100" />
      <el-table-column label="动作" width="110">
        <template #default="{ row }">{{ AUDIT_ACTION_MAP[row.action] || row.action }}</template>
      </el-table-column>
      <el-table-column label="从 → 到" min-width="170">
        <template #default="{ row }">
          <span v-if="row.action !== 'TAG' && (row.beforeval || row.afterval)">{{ binLabel(row.beforeval, binNames) }} → {{ binLabel(row.afterval, binNames) }}</span>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="理由/说明" min-width="140" show-overflow-tooltip />
      <template #empty>
        <span class="el-table__empty-text">暂无调整记录</span>
      </template>
    </el-table>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { listAudit, AUDIT_ACTION_MAP, binLabel } from '../utils/perftreview';
import type { AuditRow } from '../utils/perftreview';

const visible = ref(false);
const loading = ref(false);
const audits = ref<AuditRow[]>([]);
const memberKw = ref('');
const operKw = ref('');
const binNames = ref<Record<string, string>>({});

const filtered = computed(() => audits.value.filter((a) => {
  if (memberKw.value && !a.memberkey.includes(memberKw.value.trim())) { return false; }
  if (operKw.value && !(a.opername.includes(operKw.value.trim()) || a.operkey.includes(operKw.value.trim()))) { return false; }
  return true;
}));

async function openWin(treviewId: string, names: Record<string, string>) {
  visible.value = true;
  binNames.value = names || {};
  memberKw.value = '';
  operKw.value = '';
  loading.value = true;
  try {
    audits.value = await listAudit(treviewId);
  } catch { audits.value = []; } finally { loading.value = false; }
}

function fmtTime(raw: string): string {
  if (!raw || raw.length < 14) { return raw; }
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)} ${raw.slice(8, 10)}:${raw.slice(10, 12)}`;
}

defineExpose({ openWin });
</script>

<style scoped>
.ad-filter {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}
</style>
