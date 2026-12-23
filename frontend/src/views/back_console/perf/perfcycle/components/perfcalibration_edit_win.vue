<template>
  <Farm_section_dialog v-model="visible" :title="`结果校准 · ${view?.sheet.objname ?? ''}`"
    width="min(1180px, calc(100vw - 16px))" :show-save="false" body-max-height="60vh"
    :close-on-click-modal="false" :before-close="onBeforeClose" class="pcal-edit-dialog">
    <template #header="{ titleId, titleClass }">
      <span :id="titleId" :class="titleClass" role="heading" aria-level="2">结果校准 · {{ view?.sheet.objname ?? '' }}</span>
      <el-tooltip effect="light" placement="bottom-start" popper-class="pcal-title-help">
        <template #content>
          <div>左侧维护人员系数并选择评价任务，右侧按原评价表单修改。</div>
          <div>匿名单元不会返回评价人真实身份；数据提取值只读。</div>
          <div>动态行新增、删除和调序仅在正式提交时生效。</div>
        </template>
        <el-icon class="pcal-title-info" aria-label="校准操作说明"><InfoFilled /></el-icon>
      </el-tooltip>
      <span class="pcal-title-tags">
        <el-tag v-if="view?.sheet.exempttype && view.sheet.exempttype !== '0'" size="small" type="warning" effect="plain">特殊处理</el-tag>
        <el-tag v-if="view?.result.resigned" size="small" type="info" effect="plain">离职事实已冻结</el-tag>
        <el-tag v-if="view?.result.pureRecordProject" size="small" type="info" effect="plain">纯记录项目</el-tag>
        <el-tag v-if="view?.completed" size="small" type="success" effect="plain">校准已完成 · 只读</el-tag>
      </span>
    </template>
    <div v-loading="loading" class="pcal-body">
      <template v-if="view">
        <el-tabs v-model="activeTab" class="pcal-tabs">
          <el-tab-pane :label="canEdit ? '校准编辑' : '结果与输入'" name="edit" class="pcal-edit-pane">
            <Farm_dialog_section title="" class="pcal-workspace-section">
              <Perf_result_workbench
                ref="workbenchRef" :view="view" :can-edit="canEdit" :reason="reason" :coef="coef"
                :api="apiAdapter" @update:reason="onReasonInput" @saved="onSaved">
                <template #coef>
                  <div class="pcal-coef-pane">
                    <div class="pcal-coef-head"><span>人员系数</span></div>
                    <el-input-number v-model="coef" :min="0" :max="99999.9999" :precision="4" :step="0.1"
                      :disabled="!canEdit" class="pcal-coef-input" @change="onCoefChange" />
                    <div class="pcal-muted pcal-coef-tip">本场既有系数，修改后由引擎重算；不能直接填写总分、等次或排名。</div>
                  </div>
                </template>
              </Perf_result_workbench>
            </Farm_dialog_section>
          </el-tab-pane>

          <el-tab-pane :label="`版本历史（${versions.length}）`" name="versions" class="pcal-versions-pane">
            <Farm_dialog_section title="连续版本（只读，不提供恢复入口）">
              <el-table :data="versions" stripe max-height="360" @row-click="openVersion">
                <el-table-column label="版本" width="80" align="center">
                  <template #default="{ row }">v{{ row.version.versionno }}</template>
                </el-table-column>
                <el-table-column label="来源" width="110">
                  <template #default="{ row }">
                    <span>{{ sourceText(row.version.source) }}</span>
                    <el-tag v-if="row.relation === 'LINK'" size="small" type="warning" effect="plain" class="pcal-impact-tag">
                      联动 · {{ row.sourceObjname || '其他主对象' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="version.reason" label="原因/摘要" min-width="220" show-overflow-tooltip />
                <el-table-column prop="version.cuserkey" label="操作人" width="120" show-overflow-tooltip />
                <el-table-column label="操作时间" width="165">
                  <template #default="{ row }">{{ fmtCalibTime(row.version.ctime) }}</template>
                </el-table-column>
                <el-table-column label="全场版本" width="100" align="center" prop="version.resultrev" />
                <el-table-column label="操作" width="90" align="center">
                  <template #default="{ row }"><el-button type="primary" link @click.stop="openVersion(row)">查看</el-button></template>
                </el-table-column>
                <template #empty><span class="el-table__empty-text">暂无版本</span></template>
              </el-table>
            </Farm_dialog_section>
            <template v-if="versionDetail">
              <el-alert v-if="selectedVersionEntry?.relation === 'LINK'" type="warning" :closable="false" show-icon
                class="pcal-alert"
                :title="`这是主对象「${selectedVersionEntry.sourceObjname || '其他人'}」的校准版本；你作为联动人，变化见下表。输入快照属于主对象。`" />
              <Farm_dialog_section :title="`版本 v${versionDetail.version.versionno} · 前后结果与联动影响`">
                <Impact_table :impacts="versionDetail.items" />
              </Farm_dialog_section>
              <Farm_dialog_section title="输入与结果快照摘要">
                <div class="pcal-snapshot-grid">
                  <div v-for="key in snapshotKeys" :key="key" class="pcal-snapshot-card">
                    <div class="pcal-subhead">{{ snapshotName(key) }}</div>
                    <div>{{ snapshotSummary(key) }}</div>
                  </div>
                </div>
                <div class="pcal-hash">方案指纹：{{ versionDetail.version.confhash }}</div>
                <div class="pcal-hash">外部事实指纹：{{ versionDetail.version.exthash }}</div>
              </Farm_dialog_section>
            </template>
          </el-tab-pane>
        </el-tabs>
      </template>
    </div>
    <template #footer>
      <div class="pcal-footer">
        <el-button @click="onBeforeClose(() => (visible = false))">关 闭</el-button>
        <el-button v-if="activeTab === 'edit'" type="primary" @click="workbenchRef?.openPreview()">
          {{ canEdit ? '预览/提交' : '查看结果依据' }}
        </el-button>
      </div>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_result_workbench from '../../components/perf_result_workbench.vue';
import Impact_table from './perfcalibration_impact_table.vue';
import notice from '@/components/msg/FarmNotice';
import {
  calibrationApi, fmtCalibTime,
  type CalibrationSheetView, type CalibrationVersionDetail, type CalibrationVersionEntry,
} from '../utils/perfcalibration';
import type { WorkbenchApiAdapter } from '../../components/perfResultWorkbench';

const emit = defineEmits<{ (e: 'saved'): void }>();
const visible = ref(false);
const loading = ref(false);
const activeTab = ref<'edit' | 'versions'>('edit');
const view = ref<CalibrationSheetView | null>(null);
const coef = ref(1);
const reason = ref('');
const reasonTouched = ref(false);
const versions = ref<CalibrationVersionEntry[]>([]);
const versionDetail = ref<CalibrationVersionDetail | null>(null);
const selectedVersionEntry = ref<CalibrationVersionEntry | null>(null);
const readonlyByCaller = ref(false);
const snapshotKeys = ['BEFOREINPUT', 'AFTERINPUT', 'BEFORERESULT', 'AFTERRESULT'] as const;
const workbenchRef = ref<InstanceType<typeof Perf_result_workbench>>();

/** 校准宿主适配器：公共工作台的全部请求只打 /perfcalibration，申诉宿主将注入另一套同构接口。 */
const apiAdapter: WorkbenchApiAdapter = {
  preview: (body) => calibrationApi.preview(body),
  submit: (body) => calibrationApi.submit(body),
  uploadUrl: calibrationApi.uploadUrl,
};

const canEdit = computed(() => !!view.value && !readonlyByCaller.value
  && !view.value.completed && view.value.cstate === '5');

function openWin(sheetId: string, readonly = false, tab: 'edit' | 'versions' = 'edit') {
  visible.value = true;
  loading.value = true;
  activeTab.value = tab;
  readonlyByCaller.value = readonly;
  //view 置空会卸载公共工作台，重新加载后新实例天然重置草稿/脏集合/预览，无需逐项清场
  view.value = null;
  versionDetail.value = null;
  selectedVersionEntry.value = null;
  reason.value = '';
  reasonTouched.value = false;
  calibrationApi.sheet(sheetId).then((data) => {
    view.value = data;
    coef.value = Number(data.sheet.coef ?? 1);
    versions.value = data.versions;
  }).catch((error: Error) => notice.byError(error.message))
    .finally(() => { loading.value = false; });
}

function onReasonInput(value: string) {
  reason.value = value;
  reasonTouched.value = true;
}
/** 系数变化使旧预览失效；提交报文里的 coef 由外壳透传，工作台自身不持有系数。 */
function onCoefChange() {
  workbenchRef.value?.invalidatePreview();
}
function onSaved() {
  reasonTouched.value = false;
  visible.value = false;
  emit('saved');
}

function scoreText(value?: number | null): string {
  return value == null ? '—' : Number(value).toFixed(4);
}
function sourceText(source: string): string {
  return source === '0' ? '评价收口基线' : source === '1' ? '校准' : '申诉办结';
}
function snapshotName(key: string): string {
  return ({ BEFOREINPUT: '修改前人工输入', AFTERINPUT: '修改后人工输入',
    BEFORERESULT: '修改前结果', AFTERRESULT: '修改后结果' } as Record<string, string>)[key] || key;
}

function openVersion(row: CalibrationVersionEntry) {
  selectedVersionEntry.value = row;
  versionDetail.value = null;
  calibrationApi.version(row.version.id).then((data) => { versionDetail.value = data; })
    .catch((error: Error) => notice.byError(error.message));
}
function snapshotSummary(key: typeof snapshotKeys[number]): string {
  const value = versionDetail.value?.snapshots[key] as Record<string, unknown> | undefined;
  if (!value) { return '—'; }
  if (key.endsWith('INPUT')) {
    const scores = Array.isArray(value.scoreRows) ? value.scoreRows.length : 0;
    const shared = Array.isArray(value.sharedRows) ? value.sharedRows.length : 0;
    const dyn = Array.isArray(value.dynItems) ? value.dynItems.length : 0;
    return `环评值 ${scores} 行 · 共填值 ${shared} 行 · 动态行 ${dyn} 行`;
  }
  const output = value.output as { totalScore?: number; grade?: { finalGrade?: string; rankNo?: number } } | undefined;
  return `总分 ${scoreText(output?.totalScore)} · 等次 ${output?.grade?.finalGrade || '—'} · 排名 ${output?.grade?.rankNo ?? '—'}`;
}
function onBeforeClose(done: () => void) {
  //草稿脏态问工作台，系数与原因 touched 是外壳自有状态，三者任一为真即提示放弃
  const dirty = !!workbenchRef.value?.isDirty()
    || coef.value !== Number(view.value?.sheet.coef ?? 1) || reasonTouched.value;
  if (!dirty || workbenchRef.value?.isSubmitting()) {
    done();
    return;
  }
  ElMessageBox.confirm('当前校准草稿尚未提交，关闭后草稿和预览将丢失。确认关闭？', '未提交修改',
    { type: 'warning', confirmButtonText: '放弃草稿并关闭' }).then(() => {
      reasonTouched.value = false;
      visible.value = false;
    }).catch(() => { /*继续编辑*/ });
}

defineExpose({ openWin });
</script>

<style>
/*主窗只提供固定空间，不在外层滚动；滚动分别属于左任务、右表单与版本历史。
  工作台与预览弹窗样式已随公共组件迁入 perf_result_workbench.vue（prw- 前缀）。*/
.pcal-edit-dialog .fsd-body { display: flex; flex-direction: column; height: 60vh; overflow: hidden; }
.pcal-edit-dialog .pcal-body { display: flex; flex: 1 1 auto; flex-direction: column; min-width: 0; min-height: 0; }
.pcal-edit-dialog .pcal-tabs { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; }
.pcal-edit-dialog .pcal-tabs .el-tabs__content { flex: 1 1 auto; min-height: 0; overflow: hidden; }
.pcal-edit-dialog .pcal-tabs .el-tab-pane { height: 100%; min-height: 0; }
.pcal-edit-dialog .pcal-edit-pane { display: flex; flex-direction: column; overflow: hidden; }
.pcal-edit-dialog .pcal-workspace-section { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; margin-bottom: 0; overflow: hidden; }
.pcal-edit-dialog .pcal-workspace-section .fds-body { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; overflow: hidden; }
.pcal-edit-dialog .pcal-versions-pane { overflow-y: auto; }
.pcal-edit-dialog .pcal-title-info { margin-left: 8px; color: var(--el-text-color-secondary); font-size: 15px; vertical-align: middle; cursor: help; }
.pcal-title-help { max-width: 460px; line-height: 20px; }
.pcal-edit-dialog .pcal-title-tags { display: inline-flex; gap: 6px; margin-left: 12px; vertical-align: middle; }
.pcal-edit-dialog .pcal-title-tags:empty { display: none; }
.pcal-edit-dialog .pcal-muted { color: var(--el-text-color-secondary); font-size: 13px; }
.pcal-edit-dialog .pcal-alert { margin-bottom: 12px; }
/*系数区经插槽渲染在工作台左栏顶部，样式仍归校准外壳（申诉宿主不插该插槽即整块消失）。*/
.pcal-coef-pane { flex: none; }
.pcal-coef-head { display: flex; align-items: center; justify-content: space-between; padding: 2px 3px 8px; color: var(--el-text-color-regular); font-size: 13px; font-weight: 600; }
.pcal-coef-input { width: 100%; }
.pcal-coef-tip { margin-top: 6px; font-size: 12px; line-height: 17px; }
.pcal-edit-dialog .pcal-footer { display: flex; justify-content: flex-end; gap: 8px; }
.pcal-edit-dialog .pcal-snapshot-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.pcal-edit-dialog .pcal-snapshot-card { background: var(--el-fill-color-light); border-radius: 6px; padding: 12px; }
.pcal-edit-dialog .pcal-hash { margin-top: 10px; color: var(--el-text-color-secondary); font-size: 12px; word-break: break-all; }
.pcal-edit-dialog .pcal-subhead { font-weight: 600; margin-bottom: 8px; }
.pcal-edit-dialog .pcal-impact-tag { margin-left: 6px; }
@media (max-width: 720px) {
  /*窄屏上下堆叠并回到自然文档流：仅最外层滚动，避免两栏各自钉高或内容被裁。*/
  .pcal-edit-dialog .fsd-body { height: auto; overflow-y: auto; }
  .pcal-edit-dialog .pcal-body, .pcal-edit-dialog .pcal-tabs { flex: none; height: auto; }
  .pcal-edit-dialog .pcal-tabs .el-tabs__content { flex: none; overflow: visible; }
  .pcal-edit-dialog .pcal-tabs .el-tab-pane { height: auto; }
  .pcal-edit-dialog .pcal-edit-pane { display: block; overflow: visible; }
  .pcal-edit-dialog .pcal-workspace-section, .pcal-edit-dialog .pcal-workspace-section .fds-body { display: block; overflow: visible; }
  .pcal-edit-dialog .pcal-versions-pane { overflow: visible; }
  .pcal-edit-dialog .pcal-snapshot-grid { grid-template-columns: 1fr; }
}
</style>
