<template>
  <Farm_section_dialog v-model="visible" :title="title" width="min(1080px,calc(100vw - 16px))" :show-save="false"
    body-max-height="68vh" :before-close="beforeClose">
    <div v-loading="loading" class="pie-body">
      <template v-if="current">
        <div class="pie-summary">
          <span>{{ current.cycleName || current.cycleId }}</span>
          <el-divider direction="vertical" />
          <span>{{ current.objName || current.objKey }}</span>
          <el-tag size="small" effect="plain" :type="interviewStatus(current).type">{{ interviewStatus(current).label
          }}</el-tag>
          <el-date-picker v-if="canEdit()" v-model="raterDate" type="date" value-format="YYYYMMDD"
            placeholder="点评面谈日期（不填默认提交日期）" class="pie-date" :disabled="working" />
          <span v-else class="pie-date-text">点评面谈日期：{{ formatDate8(current.intvDate) }}</span>
          <span class="pie-rev">页面版本 v{{ current.contentRev }}</span>
        </div>
        <!--P7-2 点评人写点评的结果依据卡（仅办理中渲染；票行已在后端剥离，折叠态本地记忆）-->
        <perf_interview_result_card v-if="canEdit()" :view="resultBundle?.result ?? null" :loading="resultLoading"
          @view-full="openFullResult" />
        <Farm_dialog_section :key="`${current.id}-${current.contentRev}`" class="pie-editor-card"
          :class="{ 'pie-editor-card--working': working }">
          <Tiptap_editor v-if="canEdit()" ref="contentEditor" :key="`${current.id}-${current.contentRev}`"
            app-key="PERF_INTERVIEW_RATER" :app-id="current.id ?? 'NONE'"
            :button-keys="['BOLD', 'ITALIC', 'STRIKE', 'BLOCKQUOTE', 'LIST', 'HR']" :save-able="false" />
          <div v-else class="pie-readonly farm-content farm-view-content"
            v-html="current.raterContent || '<span class=pie-empty>点评人尚未提交</span>'"></div>
        </Farm_dialog_section>
      </template>
    </div>
    <template #footer>
      <div class="pie-footer">
        <span class="pie-confirm-time">
          确认时间：{{ formatTime14(current?.raterTime) }}
        </span>
        <div class="pie-footer-actions">
          <el-button @click="closeWindow">关闭</el-button>
          <perf_ai_interview_btn v-if="canEdit()" :interview-id="current?.id ?? ''" :disabled="working"
            @start="onAiStart" @finished="onAiFinished" />
          <el-button v-if="canEdit()" type="primary" :loading="working" @click="saveContent()">保存</el-button>
          <el-button v-if="canEdit()" type="primary" plain :loading="working" @click="confirmSign()">确认提交</el-button>
        </div>
      </div>
    </template>
    <!--P7-2 完整结果观察窗（点评人模式，记录级授权口；el-dialog 自动管理嵌套 z-index）-->
    <Perfconfirm_mine_result_win ref="fullResultWin" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Tiptap_editor from '@/views/web_page/editor/tiptap_editor.vue';
import perf_ai_interview_btn from './perf_ai_interview_btn.vue';
import perf_interview_result_card from './perf_interview_result_card.vue';
import Perfconfirm_mine_result_win from '@/views/back_console/perf/perfconfirm/components/perfconfirm_mine_result_win.vue';
import notice from '@/components/msg/FarmNotice';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import {
  formatDate8, formatTime14, interviewApi, interviewStatus,
  type InterviewResultBundle, type InterviewView,
} from '../utils/perfinterview';

type EditorApi = {
  getHtml: () => string; setHtml: (html: string) => void; setEditable: (editable: boolean) => void;
  /** P7-2：AI 初稿追加用 insertContent，保留 Tiptap 撤销栈（setHtml 会清空 Ctrl+Z 历史） */
  insertHtml: (html: string) => void;
};

const emit = defineEmits<{ (e: 'changed'): void; (e: 'closed'): void }>();
const userStore = useUserInfoStore();
const visible = ref(false);
//P6-4 门户挂载：自管弹窗关闭即通知宿主复位 singleton 状态，防"关后打不开"（后台页不监听则为空操作）
watch(visible, (v) => { if (!v) emit('closed'); });
const loading = ref(false);
const working = ref(false);
const current = ref<InterviewView | null>(null);
const raterDate = ref('');
const contentEditor = ref();
/** P7-2 点评人视角结果依据（票行后端已剥离；故障隔离，加载失败不拖垮办理窗） */
const resultBundle = ref<InterviewResultBundle | null>(null);
const resultLoading = ref(false);
const fullResultWin = ref<InstanceType<typeof Perfconfirm_mine_result_win>>();
let requestSeq = 0;

const login = computed(() => userStore.user?.loginname ?? '');
const title = computed(() => current.value
  ? `点评面谈 · ${current.value.objName || current.value.objKey}${canEdit() ? '' : ' · 只读查看'}`
  : '点评面谈');

/** P6-8 单方版：只有点评人本人、记录未完成（未确认）时可编辑；被点评人恒只读。 */
function canEdit() {
  const row = current.value;
  if (!row || row.readOnly || row.raterSign === '1') return false;
  return row.interviewerKey === login.value;
}
function setWorking(value: boolean) {
  working.value = value;
  (contentEditor.value as EditorApi | undefined)?.setEditable(!value);
}

/*---------------- P7-2 考核结果依据：记录级授权口，故障隔离不拖垮办理窗 ----------------*/
function loadInterviewResult(id: string, seq: number) {
  resultLoading.value = true;
  interviewApi.interviewResult(id)
    .then(bundle => {
      if (seq === requestSeq) resultBundle.value = bundle;
    })
    .catch(() => {
      //静默：结果卡只是辅助依据，加载失败时点评人仍可正常办理（智能点评素材口另有独立报错）
      if (seq === requestSeq) resultBundle.value = null;
    })
    .finally(() => {
      if (seq === requestSeq) resultLoading.value = false;
    });
}
function openFullResult() {
  if (!current.value?.id) return;
  fullResultWin.value?.openRaterWin(current.value.id, current.value.cycleName);
}

/*---------------- P7-2 智能点评：生成中复用 working 锁窗，结束后追加（不覆盖手写草稿） ----------------*/
function onAiStart() {
  setWorking(true);
}
function onAiFinished(html: string) {
  setWorking(false);
  if (!html) return; //停止/异常/空响应：组件内已兜底为空串，不追加
  //组件内已完成剥 think+消毒；insertHtml 保撤销栈，hr 分隔手写稿与 AI 稿
  (contentEditor.value as EditorApi | undefined)?.insertHtml(`<hr/>${html}`);
}

function openWin(open: boolean, id: string) {
  if (!open) { visible.value = false; return; }
  if (!id) return;
  const seq = ++requestSeq;
  visible.value = true;
  current.value = null;
  resultBundle.value = null;
  loading.value = true;
  interviewApi.participantDetail(id).then(async view => {
    if (seq !== requestSeq) return;
    current.value = view;
    raterDate.value = view.intvDate || '';
    await nextTick();
    (contentEditor.value as EditorApi | undefined)?.setHtml(view.raterContent || '');
    loadInterviewResult(id, seq);
  }).catch((e: Error) => {
    if (seq === requestSeq) { notice.byError(e.message); visible.value = false; }
  }).finally(() => {
    if (seq === requestSeq) loading.value = false;
  });
}
/** P6-4 门户 keep-alive 停用时主动关窗，防 teleport 弹窗游离 */
function closeWin() {
  openWin(false, '');
}
defineExpose({ openWin, closeWin });

function apply(view: InterviewView) {
  current.value = view;
  raterDate.value = view.intvDate || '';
  nextTick(() => {
    (contentEditor.value as EditorApi | undefined)?.setHtml(view.raterContent || '');
    (contentEditor.value as EditorApi | undefined)?.setEditable(!working.value);
  });
  emit('changed');
}
function saveContent() {
  const row = current.value;
  const editor = contentEditor.value as EditorApi | undefined;
  if (!row || !canEdit() || working.value || !editor) return;
  setWorking(true);
  interviewApi.saveParticipant(row.id!, {
    content: editor.getHtml(), expectedContentRev: row.contentRev,
    intvDate: raterDate.value || null,
  }).then(view => {
    apply(view);
    notice.bySuccess('点评内容已保存');
  }).catch((e: Error) => notice.byError(e.message))
    .finally(() => { setWorking(false); });
}
function confirmSign() {
  const row = current.value;
  const editor = contentEditor.value as EditorApi | undefined;
  if (!row || !canEdit() || !editor) return;
  ElMessageBox.confirm('确认提交后点评面谈立即完成并锁定，不能修改或撤回，如需修改请管理员重开。', '确认提交', {
    type: 'warning', confirmButtonText: '确认提交', cancelButtonText: '取消',
  }).then(() => {
    setWorking(true);
    return interviewApi.saveParticipant(row.id!, {
      content: editor.getHtml(), expectedContentRev: row.contentRev,
      intvDate: raterDate.value || null,
    });
  }).then(saved => {
    apply(saved);
    return interviewApi.sign(row.id!, saved.contentRev);
  }).then(view => {
    apply(view);
    visible.value = false;
    notice.bySuccess('点评面谈已提交完成');
  }).catch((e: Error | unknown) => {
    if (e instanceof Error) notice.byError(e.message);
  }).finally(() => { setWorking(false); });
}
function beforeClose(done: () => void) {
  if (working.value) return;
  done();
}
function closeWindow() {
  beforeClose(() => { visible.value = false; });
}
</script>

<style scoped>
.pie-body {
  min-height: 180px;
  /* P7-2：高度与外壳 body-max-height=68vh 同值，构成 flex 限高链——
     摘要行/结果依据卡固定占位，编辑器吃掉剩余高度并在其内部滚动，弹窗整体不被内容撑高 */
  height: 68vh;
  display: flex;
  flex-direction: column;
}

.pie-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  flex-shrink: 0;
  margin-bottom: 14px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}

.pie-date {
  width: 150px;
}

.pie-date-text {
  color: var(--el-text-color-regular);
  font-size: 13px;
}

.pie-rev {
  margin-left: auto;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.pie-editor-card {
  display: flex;
  flex-direction: column;
  /* 不再固定 52vh：flex 吃掉摘要行与结果卡之外的剩余高度，min-height 保底防压没 */
  flex: 1 1 auto;
  min-height: 240px;
  padding: 0;
  overflow: hidden;
}

.pie-editor-card--working {
  pointer-events: none;
}

/* 高度链：pie-editor-card(flex列) → 分区卡(flex:1) → fds-body(flex:1,min-h:0)
   → common-layout(100%) → el-main(内滚)，任一环缺 min-height:0 都会把弹窗整体撑高 */
.pie-editor-card :deep(.farm-dialog-section) {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.pie-editor-card :deep(.fds-body) {
  flex: 1;
  min-height: 0;
}

.pie-editor-card :deep(.common-layout),
.pie-editor-card :deep(.common-layout > .el-container) {
  height: 100%;
  min-height: 0;
}

.pie-editor-card :deep(.common-layout > .el-container > .el-header) {
  height: auto;
}

.pie-editor-card :deep(.common-layout > .el-container > .el-main) {
  min-height: 0;
}

.pie-readonly {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
  padding: 20px;
  background: #fff;
  overflow-wrap: anywhere;
}

.pie-empty {
  color: var(--el-text-color-placeholder);
}

.pie-footer {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  width: 100%;
}

.pie-confirm-time {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.pie-footer-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.pie-footer-actions .el-button+.el-button {
  margin-left: 0;
}

/* P6-9 手机门户档：摘要行/页脚纵向堆叠，编辑区压低给半屏键盘留余量（断点同其他绩效弹窗 639px） */
@media (max-width:639px) {
  /* 手机端遵循大弹窗规范：fsd-body 不限高、整窗随遮罩层滚动，故解除 PC flex 限高链 */
  .pie-body {
    height: auto;
    display: block;
  }

  .pie-summary {
    padding: 10px 12px;
    gap: 8px;
  }

  .pie-rev {
    margin-left: 0;
    width: 100%;
  }

  .pie-editor-card {
    flex: none;
    height: 44vh;
    min-height: 220px;
  }

  .pie-readonly {
    padding: 14px;
  }

  .pie-confirm-time {
    width: 100%;
  }

  .pie-footer-actions {
    margin-left: 0;
    width: 100%;
    justify-content: flex-end;
  }
}
</style>
