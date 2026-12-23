<template>
  <Farm_section_dialog v-model="visible" title="归档考核周期" width="min(860px, 100vw - 16px)"
    :show-save="false" :before-close="beforeClose" body-max-height="68vh">
    <div v-loading="loading" class="pa-loading">
      <template v-if="preview">
        <Farm_dialog_section title="周期信息">
          <el-descriptions :column="2" size="small" border>
            <el-descriptions-item label="周期名称">{{ preview.cycleName }}</el-descriptions-item>
            <el-descriptions-item label="所属项目">{{ preview.projectName }}</el-descriptions-item>
          </el-descriptions>
        </Farm_dialog_section>

        <Farm_dialog_section title="归档影响">
          <el-alert type="warning" :closable="false" show-icon
            title="归档不可取消，线上过程数据不再可查；完整底稿保存在受保护的离线归档包中，系统不提供一键恢复。" />
          <div class="pa-summary">
            <div><strong>{{ preview.totalExportRows }}</strong><span>完整导出记录</span></div>
            <div><strong>{{ preview.totalCleanRows }}</strong><span>在线清理记录</span></div>
            <div><strong>{{ preview.attachmentCount }}</strong><span>附件（{{ formatBytes(preview.attachmentBytes) }}）</span></div>
            <div :class="{ 'pa-warning': preview.unfinishedInterviewCount > 0 }">
              <strong>{{ preview.unfinishedInterviewCount }}</strong><span>未完成点评面谈</span>
            </div>
          </div>
          <el-alert v-if="preview.unfinishedInterviewCount > 0" type="error" :closable="false" show-icon
            class="pa-block-alert" title="未完成点评面谈将随周期永久冻结，归档后不能再补签；完整原文仍保留在离线包中。" />
          <el-alert v-if="!preview.canArchive" type="error" :closable="false" show-icon class="pa-block-alert"
            title="当前存在阻断项，请先完成以下工作后再归档：" />
          <ul v-if="preview.blockers.length" class="pa-blockers">
            <li v-for="item in preview.blockers" :key="item">{{ item }}</li>
          </ul>
        </Farm_dialog_section>

        <Farm_dialog_section title="数据处理明细">
          <el-table :data="preview.tables" height="300">
            <el-table-column label="数据内容" min-width="220">
              <template #default="{ row }">{{ tableName(row.tableName) }}</template>
            </el-table-column>
            <el-table-column prop="rowCount" label="记录数" width="100" align="right" />
            <el-table-column label="在线处理" width="190">
              <template #default="{ row }">
                <el-tag :type="row.onlineAction === 'KEEP' ? 'success' : 'warning'" size="small" effect="plain">
                  {{ row.onlineAction === 'KEEP' ? '保留在线统计' : '完整入包后清库' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </Farm_dialog_section>
      </template>
    </div>
    <template #footer>
      <el-button :disabled="archiving" @click="close">取消</el-button>
      <el-button type="danger" :loading="archiving" :disabled="loading || !preview?.canArchive"
        @click="doArchive">确认归档并清理</el-button>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';

interface ArchiveTableRow {
  tableName: string;
  rowCount: number;
  onlineAction: 'KEEP' | 'CLEAN';
}
interface ArchivePreview {
  cycleId: string;
  cycleName: string;
  projectName: string;
  canArchive: boolean;
  blockers: string[];
  unfinishedInterviewCount: number;
  attachmentCount: number;
  attachmentBytes: number;
  totalExportRows: number;
  totalCleanRows: number;
  tables: ArchiveTableRow[];
}

const emit = defineEmits<{ (e: 'archived'): void }>();
const visible = ref(false);
const loading = ref(false);
const archiving = ref(false);
const preview = ref<ArchivePreview | null>(null);
const cycleId = ref('');

const TABLE_NAMES: Record<string, string> = {
  PERF_CYCLE: '周期与冻结配置', PERF_SHEET: '个人正式结果', PERF_RVERSION: '结果版本',
  PERF_RVERSION_ITEM: '版本影响明细', PERF_ETASK: '评价任务', PERF_SCORE: '原始评分票',
  PERF_DYNITEM: '动态指标行', PERF_CHECKIN: '过程沟通', PERF_KEYEVENT: '关键事件',
  PERF_RESOLVE_FAIL: '解析与取数处置台账', PERF_RATER_LIST: '评价人候选名单',
  PERF_CYCLE_WINDOW: '评价窗口', PERF_RECALC_RETRY: '重算队列', PERF_SHARED_SCORE: '共评值',
  PERF_PUBLIC: '公示名单', PERF_APPEAL: '申诉工单', PERF_APPEAL_LOG: '申诉处理日志',
  PERF_RRUN: '结果规则执行记录', PERF_INTERVIEW: '点评面谈记录',
  PERF_RSNAPSHOT_CHUNK: '结果快照块', PERF_AUDIT: '关联审计日志',
};

function openWin(id: string) {
  cycleId.value = id;
  preview.value = null;
  visible.value = true;
  loading.value = true;
  farm2Request.submit(`api/perfcycle/${id}/archive-preview`, RequestTypeEnum.get, loading, undefined, 0)
    .then(resp => { preview.value = resp.data as ArchivePreview; })
    .catch((error: Error) => {
      notice.byError(error.message);
      visible.value = false;
    });
}
defineExpose({ openWin });

function beforeClose(done: () => void) {
  if (!archiving.value) done();
}
function close() {
  if (!archiving.value) visible.value = false;
}
function doArchive() {
  if (!preview.value?.canArchive || archiving.value) return;
  archiving.value = true;
  farm2Request.submit(`api/perfcycle/${cycleId.value}/archive`, RequestTypeEnum.post, archiving, undefined, 0)
    .then(() => {
      notice.bySuccess('周期已归档，完整数据已写入离线归档包');
      visible.value = false;
      emit('archived');
    })
    .catch((error: Error) => notice.byError(error.message));
}
function tableName(key: string): string {
  return TABLE_NAMES[key] ?? key;
}
function formatBytes(bytes: number): string {
  if (!bytes) return '0 B';
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
  return `${(bytes / 1024 / 1024 / 1024).toFixed(2)} GB`;
}
</script>

<style scoped>
.pa-loading { min-height: 120px; }
.pa-summary {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-top: 14px;
}
.pa-summary > div {
  padding: 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  text-align: center;
}
.pa-summary strong { display: block; font-size: 20px; color: var(--el-color-primary); }
.pa-summary span { display: block; margin-top: 4px; color: var(--el-text-color-secondary); font-size: 12px; }
.pa-summary .pa-warning strong { color: var(--el-color-danger); }
.pa-block-alert { margin-top: 12px; }
.pa-blockers { margin: 8px 0 0; padding-left: 22px; color: var(--el-color-danger); }
@media (max-width: 720px) {
  .pa-summary { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
