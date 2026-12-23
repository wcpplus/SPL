<template>
  <el-table :data="impacts" stripe max-height="360" class="pcal-impact-table">
    <el-table-column prop="objname" label="受影响人" min-width="110" show-overflow-tooltip>
      <template #default="{ row }">
        <span>{{ row.objname }}</span>
        <el-tag v-if="row.impacttype === '1'" size="small" effect="plain" class="pcal-impact-tag">主对象</el-tag>
        <el-tag v-else size="small" type="warning" effect="plain" class="pcal-impact-tag">联动</el-tag>
      </template>
    </el-table-column>
    <el-table-column label="总分前 → 后" min-width="150" align="center">
      <template #default="{ row }">{{ score(row.beforescore) }} → {{ score(row.afterscore) }}</template>
    </el-table-column>
    <el-table-column label="对照等次前 → 后" min-width="140" align="center">
      <template #default="{ row }">{{ text(row.beforeorigrade) }} → {{ text(row.afterorigrade) }}</template>
    </el-table-column>
    <el-table-column label="最终等次前 → 后" min-width="140" align="center">
      <template #default="{ row }">{{ text(row.beforegrade) }} → {{ text(row.aftergrade) }}</template>
    </el-table-column>
    <el-table-column label="排名前 → 后" min-width="110" align="center">
      <template #default="{ row }">{{ text(row.beforerank) }} → {{ text(row.afterrank) }}</template>
    </el-table-column>
    <el-table-column label="结果说明" min-width="180" show-overflow-tooltip>
      <template #default="{ row }">{{ row.afterpending || evidenceText(row.afterevidence) }}</template>
    </el-table-column>
    <template #empty><span class="el-table__empty-text">暂无结果变化</span></template>
  </el-table>
</template>

<script setup lang="ts">
import type { CalibrationImpact } from '../utils/perfcalibration';

defineProps<{ impacts: CalibrationImpact[] }>();
function score(value?: number | null): string {
  return value == null ? '—' : Number(value).toFixed(4);
}
function text(value?: string | number | null): string {
  return value == null || value === '' ? '—' : String(value);
}
function evidenceText(raw?: string | null): string {
  if (!raw) { return '结果有效'; }
  try {
    const evidence = JSON.parse(raw) as { computable?: boolean; grade?: { notEntered?: boolean; notEnteredPath?: string[] } };
    if (evidence.grade?.notEntered) {
      return `有分但未入档${evidence.grade.notEnteredPath?.length ? `：${evidence.grade.notEnteredPath.join(' / ')}` : ''}`;
    }
    return evidence.computable === false ? '暂不能出分' : '结果有效';
  } catch {
    return '—';
  }
}
</script>

<style>
.pcal-impact-table { margin-top: 10px; }
.pcal-impact-table .pcal-impact-tag { margin-left: 6px; }
</style>
