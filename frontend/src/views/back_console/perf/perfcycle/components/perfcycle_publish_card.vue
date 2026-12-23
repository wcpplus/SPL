<template>
  <section v-if="cstate === '6'" v-loading="loading" class="ppc">
    <div class="ppc-head">
      <div class="ppc-title">
        <span>正式发布检查</span>
        <el-tag v-if="gate?.readyToPublish" size="small" type="success" effect="plain">四道检查已通过</el-tag>
        <el-tag v-else size="small" type="warning" effect="plain">尚有事项未完成</el-tag>
      </div>
      <div class="ppc-actions">
        <el-button size="small" plain :loading="loading" @click="loadGate()">重新检查</el-button>
        <el-button v-if="cstate === '6' && hasPerm('perfCycle.publish')" size="small" type="primary"
          :disabled="!gate?.readyToPublish || publishing" :loading="publishing" @click="confirmPublish()">
          正式发布
        </el-button>
        <el-button v-if="showForce" size="small" type="danger" plain :disabled="!forcePublishable || publishing"
          :loading="publishing" title="只跳过双期限；未办结申诉和结果不完整仍禁止"
          @click="openForcePublish()">
          强制发布
        </el-button>
      </div>
    </div>

    <div class="ppc-gates">
      <div v-for="item in gateItems" :key="item.key" class="ppc-gate" :class="item.passed ? 'is-pass' : 'is-block'">
        <el-icon>
          <CircleCheckFilled v-if="item.passed" />
          <CircleCloseFilled v-else />
        </el-icon>
        <div class="ppc-gate-text">
          <b>{{ item.title }}</b>
          <span>{{ item.detail }}</span>
        </div>
      </div>
    </div>

    <el-alert v-if="cstate === '6' && gate?.laterPublished" type="warning" :closable="false" show-icon
      title="本次属于旧周期补发，不会改变更晚周期已经产生的结果事件" class="ppc-alert" />

    <div v-if="gate && !gate.appealGateOpen" class="ppc-detail">
      <div class="ppc-detail-title">未办结申诉</div>
      <div v-for="item in gate.items" :key="item.appealId" class="ppc-detail-row">
        <span>{{ item.objname }}</span>
        <el-tag size="small" type="warning" effect="plain">{{ item.astateName }}</el-tag>
        <span>已停留 {{ item.stayText }}</span>
      </div>
    </div>
    <div v-if="gate && !gate.resultComplete" class="ppc-detail">
      <div class="ppc-detail-title">结果完整性待处理（{{ gate.completenessErrors.length }}）</div>
      <div v-for="(error, index) in gate.completenessErrors" :key="index" class="ppc-error-row">
        {{ error }}
      </div>
    </div>
  </section>

  <el-dialog v-model="forceVisible" title="强制发布" width="min(520px, calc(100vw - 16px))"
    append-to-body :close-on-click-modal="false" :show-close="!publishing">
    <el-alert type="error" :closable="false" show-icon class="ppc-force-alert"
      title="强制发布将提前结束公示和申诉，员工不能再提交新申诉。" />
    <el-form label-position="top" class="ppc-force-form">
      <el-form-item label="强制发布原因" required :error="forceReasonError">
        <el-input v-model="forceReason" type="textarea" :rows="4" :maxlength="512" show-word-limit
          resize="none" placeholder="请填写必须提前发布的原因" @input="forceReasonError = ''" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="publishing" @click="forceVisible = false">取消</el-button>
      <el-button type="danger" :disabled="publishing" @click="continueForcePublish">继续</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { CircleCheckFilled, CircleCloseFilled } from '@element-plus/icons-vue';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { publishApi, type PublishGateView } from '../utils/perfpublish';

const props = defineProps<{
  cycleId: string;
  cycleName: string;
  cstate: string;
}>();
const emit = defineEmits<{ (e: 'published'): void }>();
const { hasPerm } = usePermission();

const gate = ref<PublishGateView | null>(null);
const loading = ref(false);
const publishing = ref(false);
const forceVisible = ref(false);
const forceReason = ref('');
const forceReasonError = ref('');
let requestSeq = 0;

/** 仅期限尚未同时到期时显示强制入口；另外两道硬闸不过仍置灰，绝不暗示可以跳过。 */
const showForce = computed(() => props.cstate === '6' && hasPerm('perfCycle.forcePublish')
  && !!gate.value && !gate.value.timeAndAppealReady);
const forcePublishable = computed(() => showForce.value && !!gate.value?.appealGateOpen
  && !!gate.value?.resultComplete);

const gateItems = computed(() => {
  const value = gate.value;
  return [
    {
      key: 'publish', title: '① 公示展示到期', passed: !!value?.publishExpired,
      detail: value?.publishExpired ? '已到期' : `截止 ${formatTime(value?.publishEnd)}`,
    },
    {
      key: 'appealEnd', title: '② 申诉受理到期', passed: !!value?.appealExpired,
      detail: value?.appealExpired ? '已到期' : `截止 ${formatTime(value?.appealEnd)}`,
    },
    {
      key: 'appeal', title: '③ 未办结申诉清零', passed: !!value?.appealGateOpen,
      detail: value?.appealGateOpen
        ? '无未办结申诉'
        : `待受理 ${value?.pendingCount ?? 0} · 待处理 ${value?.assignedCount ?? 0} · 处理中 ${value?.handlingCount ?? 0}`,
    },
    {
      key: 'result', title: '④ 结果完整', passed: !!value?.resultComplete,
      detail: value?.resultComplete
        ? '全场结果完整'
        : `${value?.completenessErrors.length ?? 0} 项待处理`,
    },
  ];
});

function formatTime(raw?: string | null): string {
  if (!raw || raw.length < 14) return '—';
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)} `
    + `${raw.slice(8, 10)}:${raw.slice(10, 12)}:${raw.slice(12, 14)}`;
}

function loadGate(): void {
  if (!props.cycleId || props.cstate !== '6') {
    gate.value = null;
    loading.value = false;
    return;
  }
  const cycleId = props.cycleId;
  const seq = ++requestSeq;
  loading.value = true;
  publishApi.gate(cycleId)
    .then((data) => {
      if (seq === requestSeq && props.cycleId === cycleId) gate.value = data;
    })
    .catch((e: Error) => {
      if (seq === requestSeq) notice.byError(e.message);
    })
    .finally(() => {
      if (seq === requestSeq) loading.value = false;
    });
}

function confirmPublish(): void {
  if (!gate.value?.readyToPublish || publishing.value) return;
  const laterWarning = gate.value.laterPublished
    ? '\n本次为补发，不会改变更晚周期已经产生的结果事件。'
    : '';
  ElMessageBox.confirm(`确认正式发布周期「${props.cycleName}」？${laterWarning}`, '正式发布', {
    type: 'warning', confirmButtonText: '确认发布', cancelButtonText: '取消',
  }).then(() => {
    publishing.value = true;
    publishApi.publish(props.cycleId)
      .then(() => {
        notice.bySuccess('周期已正式发布');
        emit('published');
      })
      .catch((e: Error) => {
        notice.byError(e.message);
        loadGate();
      })
      .finally(() => { publishing.value = false; });
  }).catch(() => { /* 取消发布 */ });
}

function openForcePublish(): void {
  if (!forcePublishable.value || publishing.value) return;
  forceReason.value = '';
  forceReasonError.value = '';
  forceVisible.value = true;
}

/** 两段式：先在原因窗看真实后果，再最终确认；取消最终确认仍保留原因供修改。 */
function continueForcePublish(): void {
  if (!forcePublishable.value || publishing.value) return;
  const reason = forceReason.value.trim();
  if (!reason) {
    forceReasonError.value = '强制发布原因不能为空';
    return;
  }
  if (reason.length > 512) {
    forceReasonError.value = '强制发布原因不能超过 512 字';
    return;
  }
  const laterWarning = gate.value?.laterPublished
    ? '\n本次为补发，不会改变更晚周期已经产生的结果事件。'
    : '';
  ElMessageBox.confirm(
    `强制发布将提前结束公示和申诉，员工不能再提交新申诉。确认强制发布周期「${props.cycleName}」？${laterWarning}`,
    '最终确认', { type: 'error', confirmButtonText: '确认强制发布', cancelButtonText: '取消' },
  ).then(() => {
    publishing.value = true;
    publishApi.forcePublish(props.cycleId, reason)
      .then(() => {
        forceVisible.value = false;
        forceReason.value = '';
        notice.bySuccess('周期已强制发布，原因已记入审计');
        emit('published');
      })
      .catch((e: Error) => {
        if (e.message.includes('强制发布原因')) forceReasonError.value = e.message;
        else notice.byError(e.message);
        loadGate();
      })
      .finally(() => { publishing.value = false; });
  }).catch(() => { /* 取消最终确认，保留原因 */ });
}

watch([() => props.cycleId, () => props.cstate], () => {
  requestSeq++;
  gate.value = null;
  forceVisible.value = false;
  forceReason.value = '';
  forceReasonError.value = '';
  loadGate();
}, { immediate: true });
</script>

<style scoped>
.ppc {
  margin-bottom: 14px;
  padding: 14px 20px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}
.ppc-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.ppc-title { display: flex; align-items: center; gap: 10px; font-size: 14px; font-weight: 600; }
.ppc-actions { display: flex; gap: 8px; }
.ppc-gates { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 10px; margin-top: 14px; }
.ppc-gate { display: flex; align-items: flex-start; gap: 9px; min-width: 0; padding: 11px 12px; border: 1px solid; border-radius: 8px; }
.ppc-gate.is-pass { color: var(--el-color-success); background: var(--el-color-success-light-9); border-color: var(--el-color-success-light-7); }
.ppc-gate.is-block { color: var(--el-color-warning); background: var(--el-color-warning-light-9); border-color: var(--el-color-warning-light-7); }
.ppc-gate > .el-icon { flex: none; margin-top: 2px; font-size: 17px; }
.ppc-gate-text { display: flex; flex-direction: column; gap: 5px; min-width: 0; }
.ppc-gate-text b { color: var(--el-text-color-primary); font-size: 13px; }
.ppc-gate-text span { color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.5; word-break: break-word; }
.ppc-alert { margin-top: 12px; }
.ppc-force-alert { margin-bottom: 16px; }
.ppc-force-form { margin-top: 4px; }
.ppc-detail { max-height: 180px; overflow-y: auto; margin-top: 12px; padding: 10px 12px; background: var(--el-fill-color-lighter); border-radius: 8px; }
.ppc-detail-title { margin-bottom: 7px; color: var(--el-text-color-primary); font-size: 13px; font-weight: 600; }
.ppc-detail-row { display: flex; align-items: center; gap: 10px; padding: 4px 0; color: var(--el-text-color-regular); font-size: 12px; }
.ppc-error-row { padding: 4px 0; color: var(--el-color-danger); font-size: 12px; line-height: 1.6; }
@media (max-width: 1000px) { .ppc-gates { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 600px) { .ppc-gates { grid-template-columns: 1fr; } }
</style>
