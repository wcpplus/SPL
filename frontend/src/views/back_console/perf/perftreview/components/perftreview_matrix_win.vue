<template>
  <!--盘点矩阵工作台（95% 无头大抽屉）：标准矩阵布局（顶横轴/左纵轴标签，格内人数/配额）+ 拖拽校准-->
  <el-drawer v-model="isOpen" :with-header="false" size="95%" :destroy-on-close="true"
    class="perf-treview-matrix-drawer">
    <div class="mx-root" v-loading="loading">
      <header class="mx-header">
        <div class="mx-title">
          <span class="mx-name">{{ view?.treview?.name || '盘点矩阵' }}</span>
          <el-tag v-if="view" size="small" effect="plain" :type="tstateType">{{ tstateText }}</el-tag>
          <span v-if="view" class="mx-stat">归置率 <b>{{ placedRate }}%</b>（{{ view.placed }}/{{ view.total }}）</span>
        </div>
        <div class="mx-actions">
          <div class="mx-zoom">
            <span class="mx-zoom-label">缩放</span>
            <el-slider v-model="zoom" :min="0.5" :max="1.5" :step="0.1"
              :format-tooltip="(v: number) => Math.round(v * 100) + '%'" style="width: 130px;" />
            <span class="mx-zoom-wheel">Ctrl＋滚轮</span>
          </div>
          <el-select v-model="filterStatus" clearable placeholder="状态标记" size="small" style="width: 130px;">
            <el-option label="已调整" value="moved" />
            <el-option label="无考核数据" value="noData" />
            <el-option label="依法不定档" value="exempt" />
            <el-option label="已离职" value="resigned" />
            <el-option label="账号已注销" value="canceled" />
          </el-select>
          <el-select v-model="filterTag" clearable filterable placeholder="人才标签" size="small" style="width: 140px;">
            <el-option v-for="tag in tagFilterOptions" :key="tag.keyid" :label="tag.name" :value="tag.keyid" />
          </el-select>
          <el-input v-model="keyword" placeholder="姓名/登录名" clearable size="small" style="width: 160px;" />
          <el-button size="small" plain @click="() => gapRef?.openWin(currentId)">缺口清单</el-button>
          <el-button size="small" plain @click="() => auditRef?.openWin(currentId, binNames)">调整记录</el-button>
          <template v-if="canRecalc">
            <el-button size="small" plain @click="doRecalc(false)">重新落格</el-button>
            <el-button size="small" plain type="warning" @click="doRecalc(true)">全部重算</el-button>
          </template>
          <el-button v-if="canFinalize" size="small" type="success" @click="doFinalize">定稿</el-button>
          <el-button v-if="view?.treview?.tstate === '2' && hasPerm('perftreview.finalize')" size="small" type="warning" @click="doReopen">退回修订</el-button>
          <el-button type="primary" plain size="small" @click="load">刷新</el-button>
          <el-button size="small" @click="isOpen = false">关闭</el-button>
        </div>
      </header>

      <div class="mx-body" @wheel.ctrl.prevent="onWheelZoom">
        <template v-if="view">
          <MatrixGrid :axis-x="view.axisX" :axis-y="view.axisY" :members="view.members"
            :can-calibrate="canCalibrate" :quota-map="quotaMap" :zoom="zoom" :filter-member="matchFilter"
            @move="onGridMove" @open-detail="openDetail" />

          <div v-if="unboundTips.length > 0" class="mx-tips">
            <el-alert v-for="tip in unboundTips" :key="tip" type="warning" :closable="false" :title="tip" />
          </div>
        </template>
      </div>
    </div>

    <PersonDetailWin ref="detailRef" @changed="load" />
    <AuditDrawer ref="auditRef" />
    <GapDrawer ref="gapRef" />
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import MatrixGrid from './perftreview_matrix_grid.vue';
import PersonDetailWin from './perftreview_person_detail_win.vue';
import AuditDrawer from './perftreview_audit_drawer.vue';
import GapDrawer from './perftreview_gap_drawer.vue';
import { usePermission } from '@/hook/usePermission';
import {
  getMatrix, listTags, loadTalentTagOptions, moveCell, recalcMatrix, finalizeTreview, reopenTreview, parseQuota,
} from '../utils/perftreview';
import type { MatrixView, MatrixMemberRow, TalentTagOption } from '../utils/perftreview';

const isOpen = ref(false);
const loading = ref(false);
const view = ref<MatrixView | null>(null);
const currentId = ref('');
const keyword = ref('');
const filterStatus = ref('');
const filterTag = ref('');
const detailRef = ref();
const auditRef = ref();
const gapRef = ref();
const dictTagOptions = ref<TalentTagOption[]>([]);
const { hasPerm } = usePermission();

const tstateText = computed(() => ({ '0': '草稿', '1': '盘点中', '2': '已定稿', '9': '作废' }[view.value?.treview?.tstate || ''] || ''));
const tstateType = computed(() => ({ '0': 'info', '1': 'primary', '2': 'success', '9': 'danger' }[view.value?.treview?.tstate || '0'] as 'info' | 'primary' | 'success' | 'danger'));
const canCalibrate = computed(() => view.value?.treview?.tstate === '1' && hasPerm('perftreview.calibrate'));
const canRecalc = computed(() => view.value?.treview?.tstate === '1' && hasPerm('perftreview.edit'));
const canFinalize = computed(() => view.value?.treview?.tstate === '1' && hasPerm('perftreview.finalize'));
const tagFilterOptions = computed(() => {
  const map = new Map<string, { keyid: string; name: string }>();
  dictTagOptions.value.forEach((tag) => map.set(tag.keyid, { keyid: tag.keyid, name: tag.name }));
  view.value?.members.forEach((member) => (member.tags || []).forEach((tag) => {
    if (!map.has(tag.tagkey)) { map.set(tag.tagkey, { keyid: tag.tagkey, name: `${tag.tagnamesnap}（已停用）` }); }
  }));
  return [...map.values()];
});

async function load() {
  if (!currentId.value) { return; }
  loading.value = true;
  try {
    const [matrixData, tagRows, dictRows] = await Promise.all([
      getMatrix(currentId.value),
      listTags(currentId.value),
      loadTalentTagOptions().catch(() => []),
    ]);
    const tagsByMember = new Map<string, typeof tagRows>();
    tagRows.forEach((tag) => {
      const rows = tagsByMember.get(tag.memberkey) || [];
      rows.push(tag);
      tagsByMember.set(tag.memberkey, rows);
    });
    matrixData.members.forEach((member) => { member.tags = tagsByMember.get(member.memberkey) || []; });
    dictTagOptions.value = dictRows;
    view.value = matrixData;
  } catch (e) {
    ElMessage.error((e as Error).message);
  } finally {
    loading.value = false;
  }
}

async function openWin(id: string) {
  currentId.value = id;
  isOpen.value = true;
  await load();
}

function matchFilter(p: MatrixMemberRow): boolean {
  const kw = keyword.value.trim().toLowerCase();
  if (kw && !(p.name.toLowerCase().includes(kw) || p.memberkey.toLowerCase().includes(kw))) { return false; }
  if (filterTag.value && !(p.tags || []).some((tag) => tag.tagkey === filterTag.value)) { return false; }
  if (!filterStatus.value) { return true; }
  switch (filterStatus.value) {
    case 'moved': return p.sourcetype === '2' || p.sourcetype === '3';
    case 'noData': return p.missx === '2' || p.missy === '2';
    case 'exempt': return p.missx === '1' || p.missy === '1';
    case 'resigned': return p.empstatus === '3' || p.empstatus === '4';
    case 'canceled': return p.accountCanceled;
    default: return true;
  }
}

const placedRate = computed(() => view.value && view.value.total > 0 ? Math.round(view.value.placed / view.value.total * 100) : 0);
// 缩放滑杆=内容整体显示比例（CSS zoom，字体/卡片/格子一起缩放，对拖拽坐标影响小于 transform scale）
const zoom = ref(1);
let lastWheelZoomAt = 0;
/** 普通滚轮保持矩阵滚动；Ctrl＋滚轮按滑杆同一档位缩放，80ms 节流防触控板瞬间跳多档 */
function onWheelZoom(event: WheelEvent) {
  if (event.deltaY === 0) { return; }
  if (lastWheelZoomAt && event.timeStamp - lastWheelZoomAt < 80) { return; }
  lastWheelZoomAt = event.timeStamp;
  const delta = event.deltaY < 0 ? 0.1 : -0.1;
  const next = Math.round((zoom.value + delta) * 10) / 10;
  zoom.value = Math.min(1.5, Math.max(0.5, next));
}
/** binId → 档名映射（留痕/详情坐标翻译用） */
const binNames = computed(() => {
  const map: Record<string, string> = {};
  view.value?.axisX.bins.forEach((b) => { map[b.binId] = b.binName; });
  view.value?.axisY.bins.forEach((b) => { map[b.binId] = b.binName; });
  return map;
});

const quotaMap = computed(() => parseQuota(view.value?.treview?.quotajson));
function getOverCellNames(): string[] {
  if (!view.value) { return []; }
  const names: string[] = [];
  for (const by of view.value.axisY.bins) {
    for (const bx of view.value.axisX.bins) {
      const quota = quotaMap.value[`${bx.sortCode},${by.sortCode}`];
      if (!quota || quota.quotaType === '0' || quota.quotaValue == null) { continue; }
      const count = view.value.members.filter((member) => member.curx === bx.binId && member.cury === by.binId).length;
      const over = quota.quotaType === '1'
        ? count > quota.quotaValue
        : view.value.total > 0 && (count / view.value.total * 100) > quota.quotaValue;
      if (over) { names.push(`${bx.binName}×${by.binName}`); }
    }
  }
  return names;
}

function onGridMove(payload: { memberKey: string; targetX: string; targetY: string }) {
  const person = view.value?.members.find((member) => member.memberkey === payload.memberKey);
  if (person) { doMove(person, payload.targetX, payload.targetY); }
}

async function doMove(person: MatrixMemberRow, tx: string, ty: string) {
  if (!canCalibrate.value) { await load(); return; }
  try {
    const updated = await moveCell({
      treviewId: currentId.value, memberKey: person.memberkey,
      targetX: tx, targetY: ty, expectedRevision: person.revision,
    });
    person.curx = updated.curx;
    person.cury = updated.cury;
    person.sourcetype = updated.sourcetype;
    person.revision = updated.revision;
  } catch (e) {
    ElMessage.error((e as Error).message);
    await load();
  }
}

function openDetail(person: MatrixMemberRow) {
  detailRef.value?.openWin(currentId.value, person, canCalibrate.value, binNames.value,
    { axisX: view.value!.axisX, axisY: view.value!.axisY });
}

async function doFinalize() {
  const overNames = getOverCellNames();
  const warn = overNames.length > 0 ? `以下格超编：${overNames.join('、')}。` : '';
  await ElMessageBox.confirm(warn + '定稿后矩阵整体只读，作为正式结论留存。是否定稿？', '定稿', { type: 'warning' });
  try {
    await finalizeTreview(currentId.value);
    ElMessage.success('已定稿');
    await load();
  } catch (e) { ElMessage.error((e as Error).message); }
}

async function doReopen() {
  await ElMessageBox.confirm('退回后重新进入盘点中，可继续修订格位（不解锁名单）。是否退回？', '退回修订', { type: 'warning' });
  try {
    await reopenTreview(currentId.value);
    ElMessage.success('已退回盘点中');
    await load();
  } catch (e) { ElMessage.error((e as Error).message); }
}

async function doRecalc(force: boolean) {
  if (force) {
    await ElMessageBox.confirm('全部重算将按最新绑定覆盖所有人工调整结果，且留痕。是否继续？', '全部重算', { type: 'warning' });
  }
  try {
    await recalcMatrix(currentId.value, force);
    ElMessage.success(force ? '已全部重算' : '已按最新绑定重新落格（保留人工调整）');
    await load();
  } catch (e) { ElMessage.error((e as Error).message); }
}

const unboundTips = computed(() => {
  if (!view.value) { return []; }
  const tips: string[] = [];
  for (const [label, axis] of [['横轴', view.value.axisX], ['纵轴', view.value.axisY]] as const) {
    if (!axis.bindCycle || axis.gradePool.length === 0) { continue; }
    const bound = new Set<string>();
    axis.bins.forEach((b) => b.bindGrades.forEach((g) => bound.add(g)));
    const unbound = axis.gradePool.filter((g) => !bound.has(g.gradeKey));
    if (unbound.length > 0) {
      tips.push(`${label}漏绑等次：${unbound.map((g) => g.gradeName).join('、')}，这些等次的人将停在待归置区`);
    }
  }
  return tips;
});

defineExpose({ openWin });
</script>

<style scoped>
.mx-root { display: flex; flex-direction: column; height: 100%; }
.mx-header {
  display: flex; justify-content: space-between; align-items: center;
  padding: 12px 20px; border-bottom: 1px solid var(--el-border-color-lighter); background: #fff;
}
.mx-title { display: flex; align-items: center; gap: 12px; }
.mx-name { font-size: 16px; font-weight: 600; }
.mx-stat { color: var(--el-text-color-secondary); font-size: 13px; }
.mx-actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.mx-body {
  flex: 1; overflow: auto; padding: 14px 16px;
  background-color: #f4f6f9;
  background-image:
    linear-gradient(rgba(77, 112, 206, 0.05) 1px, transparent 1px),
    linear-gradient(90deg, rgba(77, 112, 206, 0.05) 1px, transparent 1px);
  background-size: 24px 24px;
}
.mx-zoom {
  display: flex; align-items: center; gap: 6px; margin-right: 8px;
}
.mx-zoom-label {
  color: var(--el-text-color-secondary); font-size: 12px; white-space: nowrap;
}
.mx-zoom-wheel { color: var(--el-text-color-secondary); font-size: 12px; white-space: nowrap; }
.mx-tips { margin-top: 12px; display: flex; flex-direction: column; gap: 8px; }
</style>
