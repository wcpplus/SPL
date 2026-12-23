<template>
  <Farm_section_dialog v-model="isOpen" :title="dialogTitle" width="1020px" :show-save="false"
    body-max-height="70vh">
    <template #footer>
      <template v-if="wizard">
        <el-button @click="isOpen = false">关闭</el-button>
        <el-button v-if="step > 0" @click="stepError = ''; step--">上一步</el-button>
        <el-button v-if="step < 2" type="primary" :loading="saving" @click="nextStep">下一步</el-button>
        <el-button v-if="step === 2 && isDraft" type="success" :loading="generating" @click="generate">生成矩阵</el-button>
        <el-button v-if="step === 2 && !isDraft" type="primary" :loading="saving" @click="finish">完成</el-button>
      </template>
      <template v-else>
        <el-button @click="isOpen = false">关闭</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        <el-button v-if="isDraft" type="success" :loading="generating" @click="generate">生成矩阵</el-button>
      </template>
    </template>

    <div v-loading="loading">
      <el-steps v-if="wizard" :active="step" align-center class="tf-steps" finish-status="success">
        <el-step title="基本信息" />
        <el-step title="矩阵两轴配置" />
        <el-step title="成员名单" />
      </el-steps>
      <el-alert v-if="stepError" :title="stepError" type="error" show-icon :closable="false" class="tf-step-err" />

      <!-- 第一步：基本信息 -->
      <div v-show="!wizard || step === 0">
        <Farm_dialog_section title="基本信息">
          <el-form label-width="90px" label-position="left">
            <el-form-item label="项目名称" required>
              <el-input v-model="form.name" maxlength="128" placeholder="如：2026 年度人才盘点（名称自描述含年度/期次）" />
            </el-form-item>
            <el-form-item label="说明">
              <el-input v-model="form.note" type="textarea" :rows="2" maxlength="200" />
            </el-form-item>
          </el-form>
        </Farm_dialog_section>
      </div>

      <!-- 第二步：两轴配置 -->
      <div v-show="!wizard || step === 1">
        <Farm_dialog_section title="横轴（X）配置">
          <AxisEditor :config="axisX" :cycle-options="cycleOptions" :locked="!isDraft"
            @change="onAxisChange('x', $event)" />
        </Farm_dialog_section>
        <Farm_dialog_section title="纵轴（Y）配置" style="margin-top: 12px;">
          <AxisEditor :config="axisY" :cycle-options="cycleOptions" :locked="!isDraft"
            @change="onAxisChange('y', $event)" />
        </Farm_dialog_section>
        <Farm_dialog_section title="格子配额" style="margin-top: 12px;">
          <QuotaGrid v-model="quotaMap" :axis-x="axisX" :axis-y="axisY" :readonly="!isDraft" />
        </Farm_dialog_section>
      </div>

      <!-- 第三步：成员名单（独立面板组件） -->
      <div v-show="!wizard || step === 2">
        <Farm_dialog_section title="成员名单">
          <MemberPanel ref="memberPanelRef" :treview-id="editId" :cycle-xid="axisX.cycleId"
            :cycle-yid="axisY.cycleId" :is-draft="isDraft" />
        </Farm_dialog_section>
      </div>
    </div>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import AxisEditor from './perftreview_axis_editor.vue';
import MemberPanel from './perftreview_member_panel.vue';
import QuotaGrid from './perftreview_quota_grid.vue';
import {
  getTreview, saveTreview, listCycleOptions, generateMatrix,
  parseAxis, parseQuota, NONE,
} from '../utils/perftreview';
import type { AxisConfig, CycleOption, TreviewDetail, QuotaMap } from '../utils/perftreview';

const emit = defineEmits<{ (e: 'changed'): void }>();

const isOpen = ref(false);
const loading = ref(false);
const saving = ref(false);
const generating = ref(false);

const wizard = ref(true);
const step = ref(0);
const stepError = ref('');
const isEdit = ref(false);
const editId = ref('');
const isDraft = ref(true);
const revision = ref(0);

const form = ref({ name: '', note: '' });
const cycleOptions = ref<CycleOption[]>([]);
const axisX = ref<AxisConfig>(emptyAxis());
const axisY = ref<AxisConfig>(emptyAxis());
const quotaMap = ref<QuotaMap>({});
const memberPanelRef = ref();

const dialogTitle = computed(() => isEdit.value ? '盘点项目配置' : '新建盘点项目');

function emptyAxis(): AxisConfig {
  return { bindCycle: false, cycleId: NONE, gradePool: [], bins: [] };
}

async function loadCycles() {
  try { cycleOptions.value = await listCycleOptions(); } catch { /* 空下拉 */ }
}

async function openWin() {
  reset();
  wizard.value = true;
  isOpen.value = true;
  await loadCycles();
}

async function openEdit(id: string) {
  reset();
  wizard.value = true;
  isOpen.value = true;
  loading.value = true;
  try {
    await loadCycles();
    const detail = await getTreview(id);
    fillFromDetail(detail);
  } finally {
    loading.value = false;
  }
}

function fillFromDetail(detail: TreviewDetail) {
  isEdit.value = true;
  editId.value = detail.id;
  isDraft.value = detail.tstate === '0';
  revision.value = detail.revision;
  form.value = { name: detail.name, note: detail.note || '' };
  axisX.value = parseAxis(detail.axisxjson);
  axisY.value = parseAxis(detail.axisyjson);
  quotaMap.value = parseQuota(detail.quotajson);
}

function reset() {
  wizard.value = true;
  step.value = 0;
  stepError.value = '';
  isEdit.value = false;
  editId.value = '';
  isDraft.value = true;
  revision.value = 0;
  form.value = { name: '', note: '' };
  axisX.value = emptyAxis();
  axisY.value = emptyAxis();
  quotaMap.value = {};
}

function onAxisChange(which: 'x' | 'y', next: AxisConfig) {
  if (which === 'x') { axisX.value = next; } else { axisY.value = next; }
}

/** 保存项目（新建 add / 已建 edit），含基本信息+两轴配置 */
async function saveProject(): Promise<string> {
  const isUpdate = isEdit.value;
  const payload = {
    id: isUpdate ? editId.value : null,
    name: form.value.name,
    note: form.value.note || null,
    cyclexid: axisX.value.bindCycle ? axisX.value.cycleId : NONE,
    cycleyid: axisY.value.bindCycle ? axisY.value.cycleId : NONE,
    axisxjson: JSON.stringify(axisX.value),
    axisyjson: JSON.stringify(axisY.value),
    scopesnapjson: null,
    quotajson: Object.keys(quotaMap.value).length > 0 ? JSON.stringify(quotaMap.value) : null,
    revision: isUpdate ? revision.value : null,
  };
  const result = await saveTreview(payload, isUpdate, saving);
  if (isUpdate) {
    revision.value += 1;
    emit('changed');
    return editId.value;
  }
  isEdit.value = true;
  editId.value = result as string;
  isDraft.value = true;
  revision.value = 0;
  emit('changed');
  return editId.value;
}

async function nextStep() {
  stepError.value = '';
  if (step.value === 0) {
    if (!form.value.name.trim()) { stepError.value = '请填写项目名称'; return; }
    step.value = 1;
    return;
  }
  if (step.value === 1) {
    const axisErr = validateAxis(axisX.value, '横轴') || validateAxis(axisY.value, '纵轴');
    if (axisErr) { stepError.value = axisErr; return; }
    try {
      await saveProject();
      step.value = 2;
    } catch (e) {
      stepError.value = (e as Error)?.message || '保存失败，请检查两轴配置';
    }
  }
}

function validateAxis(axis: AxisConfig, label: string): string {
  if (axis.bins.length < 2 || axis.bins.length > 6) {
    return `${label}档数量须 2~6 个，当前 ${axis.bins.length} 个`;
  }
  if (axis.bins.some((b) => !b.binName || !b.binName.trim())) {
    return `${label}存在未命名的轴档`;
  }
  const names = new Set<string>();
  for (const b of axis.bins) {
    if (names.has(b.binName.trim())) { return `${label}轴档名称重复：${b.binName}`; }
    names.add(b.binName.trim());
  }
  if (axis.bindCycle && (!axis.cycleId || axis.cycleId === NONE)) {
    return `${label}已导入周期绑定，但未选择周期`;
  }
  const seen = new Set<string>();
  for (const b of axis.bins) {
    for (const g of b.bindGrades) {
      if (seen.has(g)) { return `${label}等次 ${g} 绑定了多个轴档`; }
      seen.add(g);
    }
  }
  return '';
}

async function save() {
  if (!form.value.name.trim()) { ElMessage.warning('请填写项目名称'); return; }
  const axisErr = validateAxis(axisX.value, '横轴') || validateAxis(axisY.value, '纵轴');
  if (axisErr) { ElMessage.warning(axisErr); return; }
  try {
    await saveProject();
    ElMessage.success('已保存');
    isOpen.value = false;
  } catch (e) {
    ElMessage.error((e as Error)?.message || '保存失败');
  }
}

/** 非草稿（已生成矩阵）编辑的最后一步：保存并关闭 */
async function finish() {
  try {
    await saveProject();
    ElMessage.success('已保存');
    isOpen.value = false;
  } catch (e) {
    ElMessage.error((e as Error)?.message || '保存失败');
  }
}

async function generate() {
  const cnt = memberPanelRef.value?.memberCount ?? 0;
  if (cnt === 0) {
    ElMessage.warning('成员名单为空，请先添加成员再生成矩阵');
    return;
  }
  await ElMessageBox.confirm(
    `将以当前 ${cnt} 名成员生成矩阵并进入盘点中，生成后轴档数量/身份锁定。是否继续？`,
    '生成矩阵', { type: 'warning' });
  generating.value = true;
  try {
    await saveProject();
    await generateMatrix(editId.value);
    ElMessage.success('矩阵已生成，可在列表查看矩阵');
    emit('changed');
    isOpen.value = false;
  } catch (e) {
    ElMessage.error((e as Error)?.message || '生成矩阵失败');
  } finally {
    generating.value = false;
  }
}

defineExpose({ openWin, openEdit });
</script>

<style scoped>
.tf-steps {
  margin-bottom: 18px;
}
.tf-step-err {
  margin-bottom: 14px;
}
</style>
