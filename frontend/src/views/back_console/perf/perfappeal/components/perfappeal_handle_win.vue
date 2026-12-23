<template>
  <!--
    申诉处理办案外壳（点码 131，落位纪律 §20.6 六条）：
    ①顶部独立工单上下文卡 ②处理日志同级页签 ③退回/恢复在底部操作区与保存草稿/预览同排（标题栏只留状态标签）
    ④办结意见占预览弹窗原因框同位（文案/必填宿主注入）⑤不插 coef 插槽=系数区整块消失
    ⑥按钮文案全部宿主化；公共工作台全程只打注入的 /perfappeal/* 请求。
  -->
  <Farm_section_dialog v-model="visible" :title="winTitle"
    width="min(1180px, calc(100vw - 16px))" :show-save="false" body-max-height="60vh"
    :close-on-click-modal="false" :before-close="onBeforeClose" class="pa-dialog">
    <template #header="{ titleId, titleClass }">
      <span :id="titleId" :class="titleClass" role="heading" aria-level="2">{{ winTitle }}</span>
      <span class="pa-title-tags">
        <el-tag size="small" type="warning" effect="plain">{{ appeal?.astateName }}</el-tag>
        <el-tag v-if="appeal?.writable" size="small" type="primary" effect="plain">处理中</el-tag>
        <el-tag v-else size="small" type="info" effect="plain">只读</el-tag>
      </span>
    </template>

    <div v-loading="loading" class="pa-body">
      <template v-if="appeal">
        <!--①工单上下文卡：不进左右栏，独立于工作台之外-->
        <Farm_dialog_section title="" class="pa-context-section">
          <div class="pa-context">
            <div class="pa-context-grid">
              <div class="pa-context-item"><span class="pa-label">工单编号</span>{{ appeal.appealId }}</div>
              <div class="pa-context-item"><span class="pa-label">考核周期</span>{{ appeal.cycleName ?? appeal.cycleId }}</div>
              <div class="pa-context-item"><span class="pa-label">被考核人</span>{{ appeal.objname }}</div>
              <div class="pa-context-item"><span class="pa-label">提交时间</span>{{ fmtAppealTime(appeal.ctime) }}</div>
              <div class="pa-context-item"><span class="pa-label">受理截止</span>{{ fmtAppealTime(appeal.deadline) }}</div>
              <div class="pa-context-item">
                <span class="pa-label">来源</span>{{ appeal.sourceName }}
                <template v-if="appeal.source === '2'">
                  （{{ contactwayText(appeal.contactway) }}<template v-if="appeal.proxyreason"> · {{ appeal.proxyreason }}</template>）
                </template>
              </div>
            </div>
            <div class="pa-reason">
              <span class="pa-label">申诉理由</span>
              <div class="pa-reason-text">{{ appeal.reason }}</div>
            </div>
            <div v-if="appeal.evidence.length" class="pa-evidence">
              <span class="pa-label">证据附件（{{ appeal.evidence.length }}）</span>
              <span v-for="file in appeal.evidence" :key="file.id" class="pa-evidence-item">
                <el-icon class="pa-evidence-icon"><Paperclip /></el-icon>
                <el-button link type="primary" @click="previewFile(file.id)">
                  {{ file.filename || file.title || file.id }}
                </el-button>
                <el-button link type="primary" @click="downloadFile(file.id)">下载</el-button>
              </span>
            </div>
          </div>
        </Farm_dialog_section>

        <el-alert v-if="!appeal.writable" type="info" :closable="false" show-icon class="pa-readonly-alert"
          :title="appeal.writableBlockReason || '当前工单不可编辑，仅展示结果依据与处理日志。'" />

        <el-tabs v-model="activeTab" class="pa-tabs">
          <el-tab-pane label="办案工作台" name="workbench" class="pa-workbench-pane">
            <Farm_dialog_section title="" class="pa-workspace-section">
              <Perf_result_workbench
                ref="workbenchRef" :view="appeal.workbench" :can-edit="appeal.writable"
                :reason="opinion" :coef="1" :api="apiAdapter"
                submit-text="确认办结" submit-confirm-title="申诉办结"
                :submit-confirm-message="finishConfirmMessage"
                reason-placeholder="必填：填写本次处理意见（4000 字以内）；零修改办结将生成维持原值版本"
                reason-tip="预览与当前草稿一致、必填校验已通过，可以办结；办结后正式结果与版本更新。"
                :reason-maxlength="4000" reason-required-text="请填写处理意见"
                @update:reason="onOpinionInput" @saved="onFinished">
                <!--不插 #coef 插槽：系数区与分隔线整块消失，系数由校准环节负责-->
              </Perf_result_workbench>
            </Farm_dialog_section>
          </el-tab-pane>

          <el-tab-pane :label="`处理日志（${appeal.logs.length}）`" name="logs" class="pa-logs-pane">
            <Farm_dialog_section title="全过程处理日志（只读）">
              <el-table :data="appeal.logs" stripe max-height="420">
                <el-table-column label="时间" width="165">
                  <template #default="{ row }">{{ fmtAppealTime(row.ctime) }}</template>
                </el-table-column>
                <el-table-column prop="actionName" label="动作" width="110" />
                <el-table-column label="操作人" width="120">
                  <template #default="{ row }">{{ row.operatorName || '—' }}</template>
                </el-table-column>
                <el-table-column label="原因/内容" min-width="260">
                  <template #default="{ row }">
                    <div v-if="row.reason" class="pa-log-reason">{{ row.reason }}</div>
                    <div class="pa-log-content">{{ row.content || '—' }}</div>
                  </template>
                </el-table-column>
                <template #empty><span class="el-table__empty-text">暂无处理日志</span></template>
              </el-table>
            </Farm_dialog_section>
          </el-tab-pane>
        </el-tabs>
      </template>
    </div>

    <template #footer>
      <!--四个动作同排：工单级（恢复/退回）两页签都在，页签级（保存/预览）仅工作台页签；只读整排只剩关闭-->
      <div class="pa-footer">
        <el-button @click="onBeforeClose(() => (visible = false))">关 闭</el-button>
        <template v-if="appeal?.writable">
          <el-button plain @click="restoreRef?.openWin(appeal)">恢复版本</el-button>
          <el-button type="warning" plain @click="returnRef?.openWin(appeal)">退回受理</el-button>
          <template v-if="activeTab === 'workbench'">
            <el-button type="primary" plain :loading="saving" @click="saveDraft">保存草稿</el-button>
            <el-button type="primary" @click="workbenchRef?.openPreview()">预览/办结</el-button>
          </template>
        </template>
      </div>
    </template>
  </Farm_section_dialog>

  <Perfappeal_return_win ref="returnRef" @returned="onAppealChanged" />
  <Perfappeal_restore_win ref="restoreRef" @restored="onRestored" />
  <!--附件预览抽屉（图片直显/PDF·Office 走转换服务），与本人申诉详情同范式-->
  <File_view_win ref="fileViewRef" />
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { Paperclip } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import File_view_win from '@/views/web_page/know/components/file_view_win.vue';
import Perf_result_workbench from '../../components/perf_result_workbench.vue';
import { fingerprint, type WorkbenchApiAdapter } from '../../components/perfResultWorkbench';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import type {
  CalibrationRequest,
} from '../../perfcycle/utils/perfcalibration';
import Perfappeal_return_win from './perfappeal_return_win.vue';
import Perfappeal_restore_win from './perfappeal_restore_win.vue';
import {
  handlerApi, fmtAppealTime, contactwayText,
  type AppealDraftBody, type HandlerAppeal, type HandlerTaskRow,
} from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'changed'): void; (e: 'closed'): void }>();

const visible = ref(false);
const loading = ref(false);
const saving = ref(false);
const activeTab = ref<'workbench' | 'logs'>('workbench');
const appeal = ref<HandlerAppeal | null>(null);
const opinion = ref('');
/** 当前工单草稿编辑版本（ABA 防护），保存/恢复成功后按响应更新，不信页面旧值 */
const editRev = ref(0);
/**
 * 保存点指纹：最后一次已落库状态（无草稿=正式输入基线，有草稿=草稿回填状态）的报文指纹。
 * 公共件 isDirty 是相对正式输入的差异（草稿不改正式输入，存完仍为 true），
 * 关窗须比对指纹偏离保存点才能区分"已存草稿"与"保存后的新改动"。fingerprint 内部不含 reason。
 */
const savedFingerprint = ref<string | null>(null);
const workbenchRef = ref<InstanceType<typeof Perf_result_workbench>>();
const returnRef = ref<InstanceType<typeof Perfappeal_return_win>>();
const restoreRef = ref<InstanceType<typeof Perfappeal_restore_win>>();
const fileViewRef = ref<InstanceType<typeof File_view_win>>();

function previewFile(fileId: string): void {
  fileViewRef.value?.openWin(fileId, '', true);
}
function downloadFile(fileId: string): void {
  window.open(farm2Request.getFullPath(`api/files/download/${fileId}`), '_blank');
}

const winTitle = computed(() =>
  appeal.value ? `申诉处理 · ${appeal.value.objname}` : '申诉处理');

/** 适配器：公共工作台的全部网络动作收口到 /perfappeal/*，handle 用户零 /perfcalibration 调用 */
const apiAdapter: WorkbenchApiAdapter = {
  preview: (body) =>
    handlerApi.preview(appealId(), toDraftBody(body)).then((wrapper) => wrapper.preview),
  submit: (body) =>
    handlerApi.finish(appealId(), { ...toDraftBody(body), result: opinion.value.trim() }),
  uploadUrl: handlerApi.uploadUrl,
};

function appealId(): string {
  return appeal.value?.appealId ?? '';
}

/** 当前工作台报文指纹（fingerprint 内部已剥 reason，意见由外壳独立判定）；公共件未挂载时给空串。 */
function currentFingerprint(): string {
  const workbench = workbenchRef.value;
  return workbench ? fingerprint(workbench.getPayload()) : '';
}

/** 校准报文 → 申诉草稿报文：剥 coef/reason，挂当前草稿编辑版本 */
function toDraftBody(body: CalibrationRequest): AppealDraftBody {
  return {
    sheetId: body.sheetId,
    expectedDraftEditRev: editRev.value,
    scoreChanges: body.scoreChanges,
    sharedChanges: body.sharedChanges,
    dynOps: body.dynOps,
    expectedInputTimes: body.expectedInputTimes,
  };
}

function finishConfirmMessage(): string {
  return '确认办结本申诉？办结后工单不可再编辑。';
}

function openWin(row: HandlerTaskRow): void {
  visible.value = true;
  activeTab.value = 'workbench';
  reload(row.appealId);
}

async function reload(appealIdValue: string): Promise<void> {
  loading.value = true;
  appeal.value = null;
  opinion.value = '';
  savedFingerprint.value = null;
  try {
    const data = await handlerApi.handleView(appealIdValue);
    appeal.value = data;
    editRev.value = data.draftEditRev ?? 0;
    //view 到达后公共件先 buildDrafts，再回填块里的未办结草稿（正式输入视图本身不含草稿）
    await nextTick();
    if (data.draftPresent && data.draftSnapshots?.DRAFT) {
      try {
        const draft = JSON.parse(data.draftSnapshots.DRAFT) as CalibrationRequest;
        workbenchRef.value?.applyDraftRequest(draft);
      } catch (e) {
        notice.byError(`草稿回填失败：${(e as Error).message}`);
      }
    }
    //回填完成后再等一帧，以落库状态建立保存点（有草稿=草稿态，无草稿=正式输入基线）
    await nextTick();
    savedFingerprint.value = currentFingerprint();
  } catch (e) {
    notice.byError((e as Error).message);
    visible.value = false;
  } finally {
    loading.value = false;
  }
}

async function saveDraft(): Promise<void> {
  if (!appeal.value || !workbenchRef.value) { return; }
  saving.value = true;
  try {
    const body = toDraftBody(workbenchRef.value.getPayload());
    const view = await handlerApi.saveDraft(appeal.value.appealId, body);
    editRev.value = view.draftEditRev;
    if (appeal.value) {
      appeal.value.draftEditRev = view.draftEditRev;
      appeal.value.draftPresent = true;
    }
    notice.bySuccess('草稿已保存，可随时关闭窗口稍后继续');
    //保存点推进到当前状态：此后无新改动关窗不再弹丢失提示
    savedFingerprint.value = currentFingerprint();
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    saving.value = false;
  }
}

function onOpinionInput(value: string): void {
  opinion.value = value;
}

/** 公共件 submit（办结）成功事件：关窗并刷新任务列表 */
function onFinished(): void {
  notice.bySuccess('申诉已办结，全场结果与版本已更新');
  visible.value = false;
  emit('changed');
}

/** 退回成功：工单已离开本人处理队列，关窗刷新 */
function onAppealChanged(): void {
  visible.value = false;
  emit('changed');
}

/** 恢复成功：重拉办案视图并按新草稿回填（工单仍在本人队列，窗口保持打开） */
function onRestored(): void {
  if (appeal.value) {
    void reload(appeal.value.appealId);
  }
}

/** 门户切视图脏检查与关窗确认共用同一判定：正式修改偏离最后保存点，或处理意见尚未办结。 */
function isDirty(): boolean {
  if (!visible.value) {
    return false;
  }
  const workbenchDirty = !!workbenchRef.value?.isDirty()
    && currentFingerprint() !== savedFingerprint.value;
  return workbenchDirty || !!opinion.value.trim();
}

function onBeforeClose(done: () => void): void {
  if (!isDirty()) {
    done();
    return;
  }
  const workbenchDirty = !!workbenchRef.value?.isDirty()
    && currentFingerprint() !== savedFingerprint.value;
  const message = workbenchDirty
    ? '关闭后未保存的修改将丢失，确认关闭？'
    : '处理意见尚未办结，关闭后将丢失，确认关闭？';
  ElMessageBox.confirm(message,
    '未办结修改', { type: 'warning', confirmButtonText: '放弃修改并关闭' })
    .then(() => { visible.value = false; done(); })
    .catch(() => { /*继续编辑*/ });
}

function closeWin(): void {
  visible.value = false;
}

/**门户 singleton 关闭回写；后台原页面不监听 closed，行为不变 */
watch(visible, (value) => {
  if (!value) emit('closed');
});

defineExpose({ openWin, closeWin, isDirty });
</script>

<style>
/*外壳样式 pa- 前缀全局唯一，避免与校准 pcal-/公共件 prw- 互串。*/
.pa-dialog .fsd-body { display: flex; flex-direction: column; height: 60vh; overflow: hidden; }
.pa-dialog .pa-body { display: flex; flex: 1 1 auto; flex-direction: column; min-width: 0; min-height: 0; }
.pa-dialog .pa-title-tags { display: inline-flex; gap: 6px; margin-left: 12px; vertical-align: middle; }
.pa-dialog .pa-context-section { flex: none; margin-bottom: 10px; }
.pa-dialog .pa-context { padding: 4px 2px; }
.pa-dialog .pa-context-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px 18px; }
.pa-dialog .pa-context-item { font-size: 13px; color: var(--el-text-color-primary); min-width: 0; }
.pa-dialog .pa-label { display: inline-block; margin-right: 8px; color: var(--el-text-color-secondary); }
.pa-dialog .pa-reason { margin-top: 10px; }
.pa-dialog .pa-reason-text {
  margin-top: 4px; max-height: 96px; overflow-y: auto; padding: 8px 10px;
  background: var(--el-fill-color-light); border-radius: 6px; font-size: 13px; line-height: 20px;
}
.pa-dialog .pa-evidence { margin-top: 10px; display: flex; flex-wrap: wrap; gap: 6px 14px; align-items: center; }
.pa-dialog .pa-evidence-item { font-size: 13px; display: inline-flex; align-items: center; gap: 2px; }
.pa-dialog .pa-evidence-icon { color: var(--el-text-color-secondary); }
.pa-dialog .pa-readonly-alert { flex: none; margin-bottom: 10px; }
.pa-dialog .pa-tabs { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; }
.pa-dialog .pa-tabs .el-tabs__content { flex: 1 1 auto; min-height: 0; overflow: hidden; }
.pa-dialog .pa-tabs .el-tab-pane { height: 100%; min-height: 0; }
.pa-dialog .pa-workbench-pane { display: flex; flex-direction: column; overflow: hidden; }
.pa-dialog .pa-workspace-section { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; margin-bottom: 0; overflow: hidden; }
.pa-dialog .pa-workspace-section .fds-body { display: flex; flex: 1 1 auto; flex-direction: column; min-height: 0; overflow: hidden; }
.pa-dialog .pa-logs-pane { overflow-y: auto; }
.pa-dialog .pa-log-reason { color: var(--el-color-warning-dark-2); font-size: 12px; }
.pa-dialog .pa-log-content { font-size: 13px; }
.pa-dialog .pa-footer { display: flex; justify-content: flex-end; gap: 8px; }
@media (max-width: 720px) {
  .pa-dialog .fsd-body { height: auto; overflow-y: auto; }
  .pa-dialog .pa-body, .pa-dialog .pa-tabs { flex: none; height: auto; }
  .pa-dialog .pa-tabs .el-tabs__content { flex: none; overflow: visible; }
  .pa-dialog .pa-tabs .el-tab-pane { height: auto; }
  .pa-dialog .pa-workbench-pane, .pa-dialog .pa-workspace-section,
  .pa-dialog .pa-workspace-section .fds-body { display: block; overflow: visible; }
  .pa-dialog .pa-logs-pane { overflow: visible; }
  .pa-dialog .pa-context-grid { grid-template-columns: 1fr; }
}
</style>
