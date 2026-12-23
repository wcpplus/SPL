<template>
  <!-- 盘点人员详情窗：顶部人员信息卡片（复用 UserInfoCard）+ 用户详情链接 + 盘点信息 + 移动轨迹 -->
  <el-dialog v-model="visible" title="盘点详情" width="620px" :close-on-click-modal="false" class="pd-dialog">
    <template v-if="member">
      <!-- 顶部人员卡片 + 用户详情链接 -->
      <div class="pd-head">
        <UserInfoCard :loginname="member.memberkey" />
        <el-link type="primary" class="pd-profile-link" :underline="false" @click="openProfile">
          用户详情<el-icon><ArrowRight /></el-icon>
        </el-link>
      </div>

      <!-- 盘点信息 -->
      <div class="pd-section-title">盘点信息</div>
      <el-descriptions :column="2" border size="small" class="pd-desc">
        <el-descriptions-item label="横轴等次">{{ member.gradex }}</el-descriptions-item>
        <el-descriptions-item label="纵轴等次">{{ member.gradey }}</el-descriptions-item>
        <el-descriptions-item label="系统原始格">{{ binLabel(`${member.origx},${member.origy}`, binNames) }}</el-descriptions-item>
        <el-descriptions-item label="当前格">{{ binLabel(`${member.curx},${member.cury}`, binNames) }}</el-descriptions-item>
        <el-descriptions-item label="落格来源">{{ SOURCE_MAP[member.sourcetype] || member.sourcetype }}</el-descriptions-item>
        <el-descriptions-item label="缺数标记">{{ missText }}</el-descriptions-item>
      </el-descriptions>

      <div class="pd-section-title pd-title-with-action">
        <span>人才标签</span>
        <el-button v-if="running" size="small" plain type="primary" @click="openTagWin">编辑标签</el-button>
      </div>
      <div class="pd-tags">
        <el-tag v-for="tag in member.tags || []" :key="tag.tagkey" size="small" effect="plain"
          class="pd-talent-tag" :style="talentTagStyle(tag.tagkey)">
          <span class="pd-tag-dot" :style="{ background: talentTagColor(tag.tagkey) }" />{{ tag.tagnamesnap }}
        </el-tag>
        <span v-if="!(member.tags || []).length" class="pd-empty">暂无标签</span>
      </div>

      <div v-if="hasAxisXResult || hasAxisYResult" class="pd-section-title">结果依据</div>
      <div v-if="hasAxisXResult || hasAxisYResult" class="pd-drill-actions">
        <div v-if="hasAxisXResult" class="pd-drill-row">
          <span class="pd-axis-name">横轴</span>
          <el-tag size="small" effect="plain">{{ axisGradeText('X') }}</el-tag>
          <el-button v-if="canDrillX" size="small" plain @click="() => openDrill('X')">查看得分树</el-button>
        </div>
        <div v-if="hasAxisYResult" class="pd-drill-row">
          <span class="pd-axis-name">纵轴</span>
          <el-tag size="small" effect="plain">{{ axisGradeText('Y') }}</el-tag>
          <el-button v-if="canDrillY" size="small" plain @click="() => openDrill('Y')">查看得分树</el-button>
        </div>
      </div>

      <div v-if="running && hasOrig" class="pd-restore">
        <el-button size="small" type="primary" plain icon="RefreshLeft" :loading="restoring"
          @click="doRestore">一键恢复自动定位</el-button>
      </div>

      <div class="pd-section-title">操作轨迹</div>
      <el-timeline v-if="audits.length > 0" class="pd-timeline">
        <el-timeline-item v-for="a in audits" :key="a.id" :timestamp="fmtTime(a.ctime)" placement="top">
          <div class="pd-audit-line">
            <b>{{ a.opername }}</b> {{ AUDIT_ACTION_MAP[a.action] || a.action }}
            <template v-if="a.action !== 'TAG' && (a.beforeval || a.afterval)">（{{ binLabel(a.beforeval, binNames) }} → {{ binLabel(a.afterval, binNames) }}）</template>
            <span v-if="a.reason" class="pd-reason">{{ a.reason }}</span>
          </div>
        </el-timeline-item>
      </el-timeline>
      <div v-else class="pd-empty">暂无操作记录</div>
    </template>

    <!-- 用户详情窗口（复用 localuser 多页签弹窗；bizReadonly=业务只读，隐藏办理入职/转正/调岗等操作按钮） -->
    <UserDetailWin ref="profileRef" :biz-readonly="true" />
    <TagEditWin ref="tagRef" @saved="onTagsSaved" />
    <Farm_section_dialog v-model="drillVisible" :title="drillTitle" width="980px" :show-save="false">
      <template #footer><el-button @click="drillVisible = false">关 闭</el-button></template>
      <div v-loading="drillLoading" class="pd-drill-body">
        <el-alert v-if="drillError" :title="drillError" type="warning" :closable="false" class="pd-drill-error" />
        <Farm_dialog_section>
          <template #title>
            <span>算分依据</span>
            <span v-if="drillSourceText" class="pd-drill-source" :title="drillSourceText">{{ drillSourceText }}</span>
          </template>
          <Perf_score_drill_tree v-if="drillView?.result?.output"
            :output="drillView.result.output" :structure="drillStructure" />
          <div v-else-if="!drillLoading && !drillError" class="pd-empty">当前没有可展示的得分树</div>
        </Farm_dialog_section>
      </div>
    </Farm_section_dialog>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { ArrowRight } from '@element-plus/icons-vue';
import UserInfoCard from '@/components/datas/user_info_card.vue';
import UserDetailWin from '@/views/system/localuser/components/user_detail_win.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_score_drill_tree from '../../components/perf_score_drill_tree.vue';
import TagEditWin from './perftreview_tag_win.vue';
import { structureFromCalibration, type ScoreTreeStructure } from '../../components/perfScoreTree';
import { usePermission } from '@/hook/usePermission';
import { personAudit, restoreCell, getDrillSheet, talentTagColor, talentTagStyle, SOURCE_MAP, MISS_MAP, AUDIT_ACTION_MAP, NONE, binLabel } from '../utils/perftreview';
import type { MatrixMemberRow, AuditRow, AxisConfig, TreviewTag, TreviewDrillSheetView } from '../utils/perftreview';

const emit = defineEmits<{ (e: 'changed'): void }>();

const visible = ref(false);
const restoring = ref(false);
const member = ref<MatrixMemberRow | null>(null);
const audits = ref<AuditRow[]>([]);
const treviewId = ref('');
const running = ref(false);
const binNames = ref<Record<string, string>>({});
const profileRef = ref();
const tagRef = ref();
const axisX = ref<AxisConfig | null>(null);
const axisY = ref<AxisConfig | null>(null);
const { hasPerm } = usePermission();
const hasAxisXResult = computed(() => !!axisX.value?.bindCycle);
const hasAxisYResult = computed(() => !!axisY.value?.bindCycle);
const canDrillX = computed(() => !!axisX.value?.bindCycle && hasPerm('perftreview.drill'));
const canDrillY = computed(() => !!axisY.value?.bindCycle && hasPerm('perftreview.drill'));
const drillVisible = ref(false);
const drillLoading = ref(false);
const drillError = ref('');
const drillView = ref<TreviewDrillSheetView | null>(null);
const drillAxis = ref<'X' | 'Y'>('X');
const drillTitle = computed(() => `${drillAxis.value === 'X' ? '横轴' : '纵轴'}结果依据 · ${member.value?.name || ''}`);
const drillSourceText = computed(() => {
  if (!drillView.value) { return ''; }
  const parts: string[] = [];
  if (drillView.value.projectName) { parts.push(`绩效项目：${drillView.value.projectName}`); }
  if (drillView.value.cycleName) { parts.push(`考核周期：${drillView.value.cycleName}`); }
  return parts.join('　·　');
});
const drillStructure = computed<ScoreTreeStructure>(() => drillView.value
  ? structureFromCalibration(drillView.value.scheme) : { groups: [], units: [], gitems: [] });
let drillRequestSeq = 0;

const hasOrig = computed(() => member.value && (member.value.origx !== NONE || member.value.origy !== NONE));
const missText = computed(() => {
  if (!member.value) { return ''; }
  const parts: string[] = [];
  if (member.value.missx !== '0') { parts.push('横轴' + (MISS_MAP[member.value.missx] || '')); }
  if (member.value.missy !== '0') { parts.push('纵轴' + (MISS_MAP[member.value.missy] || '')); }
  return parts.length ? parts.join('、') : '无';
});

async function openWin(id: string, m: MatrixMemberRow, isRunning: boolean,
  names: Record<string, string>, axes: { axisX: AxisConfig; axisY: AxisConfig }) {
  treviewId.value = id;
  member.value = m;
  running.value = isRunning;
  binNames.value = names || {};
  axisX.value = axes.axisX;
  axisY.value = axes.axisY;
  drillRequestSeq++;
  drillVisible.value = false;
  drillError.value = '';
  drillView.value = null;
  visible.value = true;
  try {
    audits.value = await personAudit(id, m.memberkey);
  } catch { audits.value = []; }
}

/** 打开用户详情：先按登录名取完整用户行，再调多页签用户详情窗口 */
async function openProfile() {
  if (!member.value) { return; }
  try {
    const res = await farm2Request.search('api/localuser/query',
      { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: member.value.memberkey, compara: '=' }] }, ref(false));
    const row = (res.data as Record<string, unknown>[])?.[0];
    if (row) {
      profileRef.value?.openWin(row);
    } else {
      ElMessage.warning('未找到该用户');
    }
  } catch (e) {
    ElMessage.error((e as Error).message);
  }
}

async function doRestore() {
  if (!member.value) { return; }
  restoring.value = true;
  try {
    await restoreCell({ treviewId: treviewId.value, memberKey: member.value.memberkey, expectedRevision: member.value.revision });
    ElMessage.success('已恢复自动定位');
    emit('changed');
    visible.value = false;
  } catch (e) {
    ElMessage.error((e as Error).message);
  } finally {
    restoring.value = false;
  }
}

function openTagWin() {
  if (!member.value) { return; }
  tagRef.value?.openWin(treviewId.value, member.value.memberkey, member.value.name, member.value.tags || []);
}

function onTagsSaved(tags: TreviewTag[]) {
  if (member.value) { member.value.tags = tags; }
  emit('changed');
}

function axisGradeText(axis: 'X' | 'Y'): string {
  if (!member.value) { return '—'; }
  const miss = axis === 'X' ? member.value.missx : member.value.missy;
  if (miss === '1') { return '依法不定档'; }
  if (miss === '2') { return '无考核数据'; }
  const gradeKey = axis === 'X' ? member.value.gradex : member.value.gradey;
  if (!gradeKey || gradeKey === NONE) { return '未出等次'; }
  const config = axis === 'X' ? axisX.value : axisY.value;
  const grade = config?.gradePool.find((item) => item.gradeKey === gradeKey);
  return grade?.gradeName ? `${grade.gradeName}（${gradeKey}）` : gradeKey;
}

async function openDrill(axis: 'X' | 'Y') {
  if (!member.value) { return; }
  const seq = ++drillRequestSeq;
  drillAxis.value = axis;
  drillView.value = null;
  drillError.value = '';
  drillVisible.value = true;
  drillLoading.value = true;
  try {
    const data = await getDrillSheet(treviewId.value, member.value.memberkey, axis);
    if (seq === drillRequestSeq && drillVisible.value) { drillView.value = data; }
  } catch (e) {
    if (seq === drillRequestSeq) { drillError.value = (e as Error).message; }
  } finally {
    if (seq === drillRequestSeq) { drillLoading.value = false; }
  }
}

watch(drillVisible, (open) => {
  if (!open) {
    drillRequestSeq++;
    drillLoading.value = false;
  }
});

function fmtTime(raw: string): string {
  if (!raw || raw.length < 14) { return raw; }
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)} ${raw.slice(8, 10)}:${raw.slice(10, 12)}:${raw.slice(12, 14)}`;
}

defineExpose({ openWin });
</script>

<style scoped>
.pd-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 8px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  margin-bottom: 16px;
}
.pd-profile-link {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 2px;
  font-size: 13px;
}
.pd-section-title {
  font-size: 14px;
  font-weight: 600;
  margin: 14px 0 10px;
  color: var(--el-text-color-primary);
}
.pd-title-with-action { display: flex; align-items: center; justify-content: space-between; }
.pd-tags { display: flex; flex-wrap: wrap; gap: 6px; min-height: 24px; }
.pd-talent-tag :deep(.el-tag__content) { display: inline-flex; align-items: center; gap: 5px; }
.pd-tag-dot { width: 7px; height: 7px; border-radius: 50%; flex: none; }
.pd-drill-actions { display: flex; flex-direction: column; align-items: flex-start; gap: 8px; }
.pd-drill-row { display: flex; align-items: center; gap: 8px; }
.pd-axis-name { min-width: 32px; color: var(--el-text-color-regular); font-size: 13px; }
.pd-drill-body { min-height: 120px; }
.pd-drill-source {
  margin-left: auto;
  min-width: 0;
  max-width: calc(100% - 100px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  font-weight: 400;
}
.pd-drill-error { margin-bottom: 12px; }
.pd-desc {
  margin-bottom: 4px;
}
.pd-restore {
  margin: 12px 0;
}
.pd-timeline {
  padding-left: 4px;
  max-height: 320px;
  overflow-y: auto;
}
.pd-audit-line {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.pd-reason {
  color: var(--el-text-color-secondary);
  margin-left: 6px;
}
.pd-empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0;
}
</style>
