<template>
  <el-drawer v-model="isOpenWin" :title="'变更历史：' + targetName" size="640px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="100%">
      <el-table-column label="时间" width="140">
        <template #default="scope">{{ dic.formatTime14(scope.row.OPTIME) }}</template>
      </el-table-column>
      <el-table-column label="动作" width="110">
        <template #default="scope">
          <el-tag size="small" effect="plain" :type="actionTagType(scope.row.ACTION)">
            {{ AUDIT_ACTION_MAP[scope.row.ACTION] || scope.row.ACTION }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="OPERNAME" label="操作人" width="90" />
      <el-table-column prop="REASON" label="原因" min-width="120" show-overflow-tooltip />
      <el-table-column label="变更内容" min-width="220">
        <template #default="scope">
          <div v-for="(line, i) in changeLines(scope.row)" :key="i" class="audit-change-line">{{ line }}</div>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loadingFlag && rows.length === 0" description="暂无变更记录" />
  </el-drawer>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//变更历史抽屉：perf_audit OBJTYPE='TARGET' 按时间倒序；前后值 JSON 逐字段"旧→新"展示
import { ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataResponse } from '@/types/commons/DataResponse';
import dic, { AUDIT_ACTION_MAP, AUDIT_FIELD_MAP } from '../utils/dictinarys';
import type { PerfAuditRow } from '../utils/perftarget';

const isOpenWin = ref(false);
const loadingFlag = ref(false);
const rows = ref<PerfAuditRow[]>([]);
const targetName = ref('');

const actionTagType = (action: string): 'primary' | 'success' | 'info' | 'warning' | 'danger' => {
  if (action === 'DELETE' || action === 'DISABLE') return 'danger';
  if (action === 'ENABLE') return 'success';
  if (action === 'ALIGN_DEL') return 'warning';
  return 'primary';
};

/**前后值 JSON 解析为"字段：旧→新"行 */
const changeLines = (row: PerfAuditRow): string[] => {
  const lines: string[] = [];
  try {
    const before = row.BEFOREVAL ? JSON.parse(row.BEFOREVAL) : {};
    const after = row.AFTERVAL ? JSON.parse(row.AFTERVAL) : {};
    const keys = new Set([...Object.keys(before), ...Object.keys(after)]);
    for (const key of keys) {
      const label = AUDIT_FIELD_MAP[key] || key;
      const b = before[key] ?? '（空）';
      const a = after[key] ?? '（空）';
      if (key === 'CONTENT' && (String(b).length > 30 || String(a).length > 30)) {
        lines.push(`${label}：已修改（内容较长不展开）`);
      } else {
        lines.push(`${label}：${b} → ${a}`);
      }
    }
  } catch {
    lines.push('（变更内容解析失败）');
  }
  return lines;
};

const loadRows = (id: string) => {
  loadingFlag.value = true;
  farm2Request.submit('api/perftarget/' + id + '/audits', RequestTypeEnum.get, loadingFlag, null)
    .then((response: DataResponse) => {
      const result = response.data as unknown as DataResult;
      rows.value = ((result?.data || []) as unknown as PerfAuditRow[]);
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { loadingFlag.value = false; });
};

const openWin = (target: { ID: string; NAME: string }) => {
  targetName.value = target.NAME;
  isOpenWin.value = true;
  loadRows(target.ID);
};

defineExpose({ openWin });
</script>
<style scoped>
.audit-change-line {
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
  word-break: break-all;
}
</style>
