<template>
  <div class="seed-export">
    <div class="title">初始化 SQL 导出</div>
    <el-alert type="info" :closable="false" class="tip">
      <p>勾选配制成果 → 预览核对 → 下载 SQL。守卫口径：只装缺失、不覆盖既有行、可重复执行；版本类自动配套"旧版置历史"。</p>
      <p>配制注意：流程/规则<b>绑角色不绑岗位</b>（岗位属客户组织数据，只警示不导出）；角色 KEYID 一经发布不改。</p>
    </el-alert>

    <div v-loading="metaLoading" class="groups">
      <div v-for="g in groups" :key="g.key" class="group">
        <div class="group-head">
          <span class="group-name">{{ g.title }}</span>
          <span class="group-count">{{ g.options.length }} 项可选</span>
          <el-button link type="primary" size="small" @click="selectAll(g)">全选</el-button>
          <el-button link size="small" @click="selections[g.key] = []">清空</el-button>
        </div>
        <el-select v-model="selections[g.key]" multiple filterable collapse-tags :max-collapse-tags="3"
          :placeholder="'选择要导出的' + g.title" style="width: 100%">
          <el-option v-for="opt in g.options" :key="opt.id" :value="opt.id" :label="opt.label">
            <span>{{ opt.label }}</span>
            <span class="opt-sub">{{ opt.sub }}</span>
          </el-option>
        </el-select>
      </div>
    </div>

    <div class="opts-row">
      <el-switch v-model="includeCascadeRoles" active-text="级联带出引用到的角色（含权限行）" />
    </div>

    <div class="btn-row">
      <el-button type="primary" plain :loading="previewLoading" :disabled="selectedTotal === 0" @click="doPreview">
        预览（{{ selectedTotal }} 项已选）
      </el-button>
      <el-button type="primary" :loading="downloadLoading"
        :disabled="selectedTotal === 0 || (preview !== null && preview.blockCount > 0)" @click="doDownload">
        下载 SQL
      </el-button>
    </div>

    <!--预览结果-->
    <div v-if="preview" class="preview">
      <el-alert v-if="preview.blockCount > 0" type="error" :closable="false"
        :title="'存在 ' + preview.blockCount + ' 条阻断项，请先处理后再下载'" />
      <div class="pv-total">共 {{ preview.totalRows }} 行（{{ preview.groups.length }} 个分组）</div>
      <el-table :data="preview.groups" size="small" border>
        <el-table-column prop="title" label="分组" min-width="140" />
        <el-table-column prop="rows" label="行数" width="80" align="right" />
        <el-table-column label="明细" min-width="260">
          <template #default="scope">
            <span v-for="t in scope.row.tables" :key="t.table" class="tbl-tag">{{ t.table }}({{ t.rows }})</span>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="preview.warnings.length" class="warn-list">
        <div v-for="(w, i) in preview.warnings" :key="i" class="warn-item">
          <el-tag :type="w.level === 'BLOCK' ? 'danger' : (w.level === 'WARN' ? 'warning' : 'info')"
            size="small" effect="plain">{{ w.refType }}</el-tag>
          <span>{{ w.message }}</span>
        </div>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 初始化 SQL 导出面板：10 组勾选 → preview（统计+三档警示）→ 下载。
 * 阻断项（BLOCK）存在时禁用下载。
 */
import { computed, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResponse } from '@/types/commons/DataResponse';

interface SeedOption { id: string; label: string; sub: string }
interface MetaGroup { key: string; title: string; options: SeedOption[]; optionCount: number }
interface WarnItem { level: string; refType: string; refId: string; message: string }
interface PreviewGroup { title: string; rows: number; tables: Array<{ table: string; rows: number }> }
interface PreviewResult { groups: PreviewGroup[]; totalRows: number; warnings: WarnItem[]; blockCount: number }

const emit = defineEmits<{ (e: 'close'): void }>();

const groups = ref<MetaGroup[]>([]);
const selections = reactive<Record<string, string[]>>({});
const includeCascadeRoles = ref(true);
const metaLoading = ref(false);
const previewLoading = ref(false);
const downloadLoading = ref(false);
const preview = ref<PreviewResult | null>(null);

const selectedTotal = computed(() =>
  Object.values(selections).reduce((sum, ids) => sum + (ids?.length ?? 0), 0));

const selectAll = (g: MetaGroup) => {
  selections[g.key] = g.options.map(o => o.id);
};

const buildPayload = () => ({
  selections: Object.fromEntries(Object.entries(selections).filter(([, ids]) => ids && ids.length > 0)),
  includeCascadeRoles: includeCascadeRoles.value,
});

const doPreview = async () => {
  previewLoading.value = true;
  farm2Request.submit('api/devtools/seedExport/preview', RequestTypeEnum.post, previewLoading, buildPayload())
    .then((resp: DataResponse) => {
      preview.value = resp.data as PreviewResult;
    }).catch((err: Error) => {
      notice.byError(err.message);
    });
};

const doDownload = async () => {
  downloadLoading.value = true;
  try {
    await farm2Request.downloadReport('api/devtools/seedExport/download', buildPayload(),
      'seed_export.sql', undefined, () => { downloadLoading.value = false; });
    notice.bySuccess('已生成并下载');
  } catch (err) {
    notice.byError(err instanceof Error ? err.message : '导出失败');
  }
};

onMounted(() => {
  metaLoading.value = true;
  farm2Request.submit('api/devtools/seedExport/meta', RequestTypeEnum.get, metaLoading)
    .then((resp: DataResponse) => {
      groups.value = (resp.data as MetaGroup[]) || [];
      groups.value.forEach(g => { selections[g.key] = []; });
    }).catch((err: Error) => {
      notice.byError(err.message);
    });
});
</script>
<style scoped>
.seed-export { padding: 0 4px; }
.title { font-size: 16px; font-weight: 600; margin-bottom: 12px; }
.tip { margin-bottom: 16px; }
.tip p { margin: 2px 0; font-size: 12px; line-height: 1.6; }
.group { margin-bottom: 12px; }
.group-head { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.group-name { font-weight: 600; font-size: 13px; }
.group-count { font-size: 12px; color: var(--el-text-color-secondary); flex: 1; }
.opt-sub { float: right; font-size: 12px; color: var(--el-text-color-secondary); margin-left: 12px; }
.opts-row { margin: 8px 0; }
.btn-row { display: flex; gap: 12px; margin: 12px 0 16px; }
.pv-total { font-weight: 600; margin: 8px 0; }
.tbl-tag {
  display: inline-block; margin: 2px 6px 2px 0; padding: 0 6px;
  background: var(--el-fill-color-light); border-radius: 3px; font-size: 12px;
}
.warn-list { margin-top: 12px; max-height: 300px; overflow-y: auto; }
.warn-item { display: flex; align-items: center; gap: 8px; padding: 4px 0; font-size: 12px; }
</style>
