<template>
  <div class="pcal-tab" v-loading="loading">
    <!--评价期收口护栏与动作已上收至顶部阶段状态卡，本页签只做引导-->
    <el-alert v-if="cstate === '4'" type="info" :closable="false" show-icon class="pcal-guard-hint"
      title="评价期进行中：请在顶部阶段卡查看收口护栏并执行「评价收口」，收口生成第 1 版结果基线后本页签展示考核结果。" />

    <template v-else-if="resultVisible">
      <!--公示与申诉期限、开始公示已上收至顶部阶段状态卡；本页签聚焦结果校准与名单勾选-->
      <div class="pd-pane-card pcal-card">
        <!--筛选条：机构子树/等次/姓名；名单勾选计数与保存按钮贴右-->
        <div class="pcal-filters">
          <el-input v-model="filters.keyword" placeholder="姓名 / 登录名" clearable class="pcal-filter-kw"
            @keyup.enter="reload" @clear="reload" />
          <el-select v-if="sheetView && !sheetView.noGrade" v-model="filters.grade" placeholder="等次" clearable
            class="pcal-filter-grade" @change="reload">
            <el-option v-for="g in sheetView?.gradeOptions ?? []" :key="g.key" :label="g.name" :value="g.key" />
          </el-select>
          <el-input :model-value="orgName" placeholder="按机构筛选（含下级）" readonly class="pcal-filter-org">
            <template #append>
              <el-button @click="orgWinRef?.openWin(true)">选择机构</el-button>
            </template>
          </el-input>
          <el-button v-if="filters.orgId" link type="info" @click="clearOrg">清除机构</el-button>
          <el-button type="primary" plain @click="reload">查询</el-button>
          <div v-if="cstate === '7'" class="pcal-interview-actions">
            <el-button type="primary" plain :disabled="!interviewAddableIds.length" @click="openAssign()">添加点评面谈（{{
              interviewAddableIds.length }}）</el-button>
            <el-button type="danger" plain :disabled="!interviewDeleteIds.length" @click="batchDelete">删除点评面谈（{{
              interviewDeleteIds.length }}）</el-button>
          </div>
          <template v-if="canManagePublicity && cstate === '6'">
            <span class="pcal-sel-count">已选 {{ draftSelected.size }} 人</span>
            <el-tooltip placement="top" effect="light">
              <template #content>
                <div>公示期每个人默认可以查看自己的考核结果；</div>
                <div>勾选并保存为公示的人员，表示其结果可以被所有人看到。</div>
              </template>
              <el-icon class="pcal-pub-help">
                <QuestionFilled />
              </el-icon>
            </el-tooltip>
            <el-button type="primary" :disabled="!(sheetView?.editable)" :loading="saving" @click="savePublicity">
              保存公示名单
            </el-button>
          </template>
        </div>

        <div class="pd-table-wrap">
          <el-table :data="sheetView?.rows ?? []" stripe height="100%">
            <el-table-column v-if="cstate === '7'" width="52" align="center" fixed="left">
              <template #header><el-checkbox :model-value="interviewAll" :indeterminate="interviewSome"
                  @change="toggleInterviewAll" /></template>
              <template #default="{ row }"><el-checkbox :model-value="interviewSelected.has(row.sheetId)"
                  @change="toggleInterview(row.sheetId)" /></template>
            </el-table-column>
            <!--独立勾选列：124 点码且 editable 才可操作，冻结后只显状态；与姓名/公示状态同属左固定区-->
            <el-table-column v-if="canManagePublicity && cstate === '6'" width="56" align="center" fixed="left">
              <template #header>
                <el-checkbox :model-value="allChecked" :indeterminate="someChecked" :disabled="!(sheetView?.editable)"
                  @change="toggleAll" />
              </template>
              <template #default="{ row }">
                <el-checkbox :model-value="draftSelected.has(row.sheetId)" :disabled="!(sheetView?.editable)"
                  @change="toggleOne(row.sheetId)" />
              </template>
            </el-table-column>
            <el-table-column prop="objname" label="姓名" min-width="100" fixed="left" show-overflow-tooltip />
            <el-table-column prop="orgname" label="机构" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.orgname || '—' }}</template>
            </el-table-column>
            <!--公示状态列：以服务端存库值 row.selected 为准（勾选草稿未保存不改变本列）；左固定-->
            <el-table-column v-if="canManagePublicity" label="公示状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.selected ? 'success' : 'info'" effect="plain">
                  {{ row.selected ? '已公示' : '未入选' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column v-if="cstate === '7'" label="点评面谈状态" width="110" align="center">
              <template #default="{ row }">
                <el-link :type="isInterviewPending(row) ? 'danger' : 'primary'" underline="always"
                  @click="onInterviewStatusClick(row)">
                  {{ interviewText(row) }}
                </el-link>
              </template>
            </el-table-column>
            <el-table-column label="对照等次" width="90" align="center">
              <template #default="{ row }">{{ row.origrade || '—' }}</template>
            </el-table-column>
            <el-table-column label="最终等次" width="100" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.gradeName" size="small" effect="plain">{{ row.gradeName }}</el-tag>
                <span v-else class="pcal-none">—</span>
              </template>
            </el-table-column>
            <el-table-column label="总分" width="110" align="right">
              <template #header>
                <span class="pcal-th">
                  总分
                  <el-tooltip v-if="showCalibration" effect="light" placement="top">
                    <template #content>
                      <div>先修原始输入，再预览全场影响；每次提交生成一个版本。</div>
                      <div>完成校准时会逐人检查必需结果，之后锁直接校准入口。</div>
                    </template>
                    <el-icon class="pcal-th-icon">
                      <InfoFilled />
                    </el-icon>
                  </el-tooltip>
                </span>
              </template>
              <template #default="{ row }">
                <el-link v-if="row.totalscore != null" type="primary" underline="always" @click="openResult(row)">
                  {{ Number(row.totalscore).toFixed(4) }}
                </el-link>
                <span v-else class="pcal-none">—</span>
              </template>
            </el-table-column>
            <el-table-column v-if="showCalibration" label="校准" width="72" align="center">
              <template #default="{ row }">
                <el-button type="primary" link @click="openEditor(row)">校准</el-button>
              </template>
            </el-table-column>
            <el-table-column label="版本" width="80" align="center">
              <template #default="{ row }">
                <el-link type="primary" underline="always" @click="openVersions(row)">v{{ row.versionNo ?? 1
                }}</el-link>
                <el-tooltip v-if="row.linkedVersion" content="本次变化来自其他主对象的校准版本" placement="top">
                  <el-tag size="small" type="warning" effect="plain" class="pcal-link-tag">联动</el-tag>
                </el-tooltip>
                <el-tooltip v-if="row.appealAdjusted" content="当前锚点版本来自申诉办结重算" placement="top">
                  <el-tag size="small" type="success" effect="plain" class="pcal-link-tag">已调整</el-tag>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column label="排名" width="90" align="center">
              <template #default="{ row }">{{ row.rankno == null ? '—' : `${row.rankno}/${row.rosterSize ?? '—'}`
              }}</template>
            </el-table-column>
            <el-table-column label="系数" width="90" align="right">
              <template #default="{ row }">{{ row.coef == null ? '1.0000' : Number(row.coef).toFixed(4) }}</template>
            </el-table-column>
            <el-table-column label="状态" min-width="120">
              <template #default="{ row }">
                <el-tag v-if="row.exempttype && row.exempttype !== '0'" size="small" type="warning"
                  effect="plain">特殊处理</el-tag>
                <el-tag v-else-if="row.pendingReason || !row.computable" size="small" type="danger" effect="plain">
                  {{ pendingText(row.pendingReason) || '暂不能出分' }}
                </el-tag>
                <el-tag v-else-if="row.notEntered" size="small" type="danger" effect="plain">未入最终等次</el-tag>
                <el-tag v-else size="small" type="success" effect="plain">正常</el-tag>
              </template>
            </el-table-column>


            <el-table-column label="最近调整" width="120" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.lastTime">{{ row.lastUser || '—' }}</span>
                <span v-else>—</span>
              </template>
            </el-table-column>
            <template #empty><span class="el-table__empty-text">暂无考核表结果</span></template>
          </el-table>
        </div>

        <el-alert v-if="canManagePublicity && cstate === '6' && sheetView && !sheetView.editable" type="warning"
          :closable="false" show-icon title="名单已冻结：公示截止后或周期已发布，只能查看不能增删。" class="pcal-blockers" />
      </div>
    </template>
    <el-alert v-else type="info" :closable="false" title="进入评价中后可执行评价收口；收口后在此校准结果。" />

    <Perfcalibration_edit_win ref="editorRef" @saved="onSaved" />
    <!--P6-8 单方版管理窗口：只读读点评内容，完成记录可重开，所有记录可删除-->
    <Perfinterview_manage_win ref="interviewRef" @changed="onSaved" />
    <Perfinterview_assign_win ref="assignRef" @changed="onSaved" />
    <Org_choose :choosehandle="onOrgChosen" ref="orgWinRef" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { InfoFilled, QuestionFilled } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import Org_choose from '@/components/datas/org_choose.vue';
import Perfcalibration_edit_win from './perfcalibration_edit_win.vue';
import Perfinterview_manage_win from '../../perfinterview/components/perfinterview_manage_win.vue';
import Perfinterview_assign_win from '../../perfinterview/components/perfinterview_assign_win.vue';
import { interviewApi } from '../../perfinterview/utils/perfinterview';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { publicityApi } from '../utils/perfpublic';
import { pendingText } from '../../components/perfScoreTree';
import {
  calibrationApi,
  type CalibrationCycleRow, type CalibrationCycleView, type CalibrationFilter,
} from '../utils/perfcalibration';

const props = defineProps<{ cycleId: string; cstate: string }>();
const emit = defineEmits<{ (e: 'changed'): void }>();
const { hasPerm } = usePermission();
const canEdit = computed(() => hasPerm('perfCalibration.edit'));
/** 公示管理 124 点码：控制勾选列与名单保存；开始公示已上收阶段状态卡 */
const canManagePublicity = computed(() => hasPerm('perfPublic.manage'));
/** R4F：结果tab的全部点评面谈管理跟121结果界面权限，不再另卡136。 */
const interviewSelected = ref<Set<string>>(new Set());
const interviewAddableIds = computed(() => [...interviewSelected.value].filter(id => ['NONE', 'MISSING'].includes(sheetView.value?.rows.find(r => r.sheetId === id)?.interviewStatus || '')));
const interviewDeleteIds = computed(() => sheetView.value?.rows.filter(r => interviewSelected.value.has(r.sheetId) && r.interviewId).map(r => r.interviewId!) ?? []);
const interviewAll = computed(() => (sheetView.value?.rows.length ?? 0) > 0 && sheetView.value!.rows.every(r => interviewSelected.value.has(r.sheetId)));
const interviewSome = computed(() => (sheetView.value?.rows.some(r => interviewSelected.value.has(r.sheetId)) ?? false) && !interviewAll.value);
const loading = ref(false);
const saving = ref(false);
const sheetView = ref<CalibrationCycleView | null>(null);
const showCalibration = computed(() => canEdit.value && props.cstate === '5' && !!sheetView.value && !sheetView.value.completed);
/** 只接受最后一次结果请求，防止筛选/刷新并发时较晚返回的旧响应覆盖新数据 */
let sheetsRequestSeq = 0;
const editorRef = ref<InstanceType<typeof Perfcalibration_edit_win>>();
const interviewRef = ref<InstanceType<typeof Perfinterview_manage_win>>();
const assignRef = ref<InstanceType<typeof Perfinterview_assign_win>>();
const orgWinRef = ref<InstanceType<typeof Org_choose>>();
const resultVisible = computed(() => ['5', '6', '7', '8'].includes(props.cstate));

const filters = ref<CalibrationFilter>({ orgId: null, grade: null, keyword: '' });
const orgName = ref('');
/**
 * 名单勾选草稿：仅首次全量响应建立基线，之后任何筛选/刷新都不改用户草稿；
 * 保存成功后置 draftNeedsReset，再用全量存库值重建，防止取消勾选被筛选响应重新勾回。
 */
const draftSelected = ref<Set<string>>(new Set());
let draftNeedsReset = true;

const allChecked = computed(() => {
  const rows = sheetView.value?.rows ?? [];
  return rows.length > 0 && rows.every((r) => draftSelected.value.has(r.sheetId));
});
const someChecked = computed(() => {
  const rows = sheetView.value?.rows ?? [];
  return rows.some((r) => draftSelected.value.has(r.sheetId)) && !allChecked.value;
});

function activate() {
  reload();
}
function reload() {
  //4 态收口护栏已上收阶段卡，本页签只在 5+ 态装载结果表
  if (resultVisible.value) {
    loadSheets();
  }
}
function loadSheets() {
  const requestSeq = ++sheetsRequestSeq;
  const requestCycleId = props.cycleId;
  const requestFilters: CalibrationFilter = { ...filters.value };
  const hasFilter = !!(requestFilters.orgId || requestFilters.grade || requestFilters.keyword?.trim());
  const resetDraft = draftNeedsReset && !hasFilter;
  loading.value = true;
  calibrationApi.sheets(requestCycleId, requestFilters)
    .then((data) => {
      if (requestSeq !== sheetsRequestSeq || requestCycleId !== props.cycleId) { return; }
      sheetView.value = data;
      const liveIds = new Set(data.rows.map(r => r.sheetId)); interviewSelected.value = new Set([...interviewSelected.value].filter(id => liveIds.has(id)));
      if (resetDraft) {
        draftSelected.value = new Set(data.rows.filter((r) => r.selected).map((r) => r.sheetId));
        draftNeedsReset = false;
      }
      //普通筛选与刷新只更新展示行，绝不把存库 selected 合回用户尚未保存的草稿。
    })
    .catch((error: Error) => {
      if (requestSeq === sheetsRequestSeq && requestCycleId === props.cycleId) { notice.byError(error.message); }
    })
    .finally(() => {
      if (requestSeq === sheetsRequestSeq) { loading.value = false; }
    });
}
function toggleOne(sheetId: string) {
  const next = new Set(draftSelected.value);
  if (next.has(sheetId)) { next.delete(sheetId); } else { next.add(sheetId); }
  draftSelected.value = next;
}
function toggleAll(checked: boolean) {
  const next = new Set(draftSelected.value);
  for (const row of sheetView.value?.rows ?? []) {
    if (checked) { next.add(row.sheetId); } else { next.delete(row.sheetId); }
  }
  draftSelected.value = next;
}
function onOrgChosen(org: { id: string; name: string }) {
  filters.value.orgId = org.id;
  orgName.value = org.name;
  reload();
}
function clearOrg() {
  filters.value.orgId = null;
  orgName.value = '';
  reload();
}
function savePublicity() {
  saving.value = true;
  publicityApi.save(props.cycleId, [...draftSelected.value])
    .then((data) => {
      notice.bySuccess(`公示名单已保存：新增 ${data.added} 人，移出 ${data.removed} 人，共 ${data.total} 人`);
      //保存后清筛选重拉全量，明确重建一次权威基线
      draftNeedsReset = true;
      filters.value = { orgId: null, grade: null, keyword: '' };
      orgName.value = '';
      loadSheets();
      //同步刷新阶段卡“已公示”人数；仅保存成功触发，勾选草稿不提前改变统计
      emit('changed');
    })
    .catch((error: Error) => notice.byError(error.message))
    .finally(() => { saving.value = false; });
}
function openResult(row: CalibrationCycleRow) {
  editorRef.value?.openWin(row.sheetId, true, 'edit');
}
function openEditor(row: CalibrationCycleRow) {
  editorRef.value?.openWin(row.sheetId, !showCalibration.value, 'edit');
}
function openVersions(row: CalibrationCycleRow) {
  editorRef.value?.openWin(row.sheetId, true, 'versions');
}
function openInterview(row: CalibrationCycleRow) {
  interviewRef.value?.openWin(true, row.sheetId);
}
function interviewText(row: CalibrationCycleRow) { return row.interviewStatus === 'FINISHED' ? '完成' : row.interviewStatus === 'NONE' ? '未进行' : '执行中'; }
/** 执行中（已分配待提交 ASSIGNED 或缺点评人 MISSING）=待办，红色字体；未进行/完成保持常规色 */
function isInterviewPending(row: CalibrationCycleRow) { return row.interviewStatus !== 'NONE' && row.interviewStatus !== 'FINISHED'; }
function onInterviewStatusClick(row: CalibrationCycleRow) {
  if (row.interviewStatus === 'NONE') openAssign([row.sheetId]);
  else openInterview(row);
}
function openAssign(ids?: string[]) { const targets = ids ?? interviewAddableIds.value; if (targets.length) assignRef.value?.openWin(true, targets); }
function toggleInterview(id: string) { const next = new Set(interviewSelected.value); if (next.has(id)) next.delete(id); else next.add(id); interviewSelected.value = next; }
function toggleInterviewAll(checked: boolean) { interviewSelected.value = checked ? new Set(sheetView.value?.rows.map(r => r.sheetId) ?? []) : new Set(); }
function batchDelete() {
  const ids = interviewDeleteIds.value; if (!ids.length) return;
  ElMessageBox.confirm(`确认删除所选 ${ids.length} 条点评面谈记录？点评正文与确认记录将移除。`, '批量删除', { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }).then(() => {
    interviewApi.batchDelete(ids, '考核结果批量删除').then(result => {
      const failed = result.filter(r => !r.success); interviewSelected.value = new Set(); loadSheets(); emit('changed');
      if (failed.length) notice.byError(`成功 ${result.length - failed.length} 条，失败 ${failed.length} 条：${failed.map(r => r.error).join('；')}`); else notice.bySuccess(`已删除 ${result.length} 条点评面谈记录`);
    }).catch((e: Error) => notice.byError(e.message));
  }).catch(() => { });
}
function onSaved() {
  loadSheets();
  emit('changed');
}
defineExpose({ activate, reload });
</script>

<style>
/*根节点填满页签：4 态引导自然流，5+ 态结果卡纵向 flex 仅表体内滚*/
.pcal-tab {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.pcal-tab .pcal-card {
  flex: 1;
}

.pcal-tab .pcal-guard-hint {
  flex: 0 0 auto;
}

.pcal-tab .pcal-blockers {
  margin-top: 12px;
  flex: 0 0 auto;
}

.pcal-tab .pcal-link-tag {
  margin-left: 4px;
}

.pcal-tab .pcal-none {
  color: var(--el-text-color-placeholder);
}

.pcal-tab .pcal-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 12px 0;
  flex: 0 0 auto;
}

.pcal-tab .pcal-interview-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  flex: 0 0 auto;
}

.pcal-tab .pcal-interview-actions .el-button + .el-button {
  margin-left: 0;
}

.pcal-tab .pcal-filter-kw {
  width: 128px;
}

.pcal-tab .pcal-filter-grade {
  width: 128px;
}

.pcal-tab .pcal-filter-org {
  width: 240px;
}

.pcal-tab .pcal-sel-count {
  margin-left: auto;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  white-space: nowrap;
}

.pcal-tab .pcal-pub-help {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 16px;
}

.pcal-tab .pcal-pub-help:hover {
  color: var(--el-color-primary);
}

.pcal-tab .pcal-th {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.pcal-tab .pcal-th-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 14px;
}

.pcal-tab .pcal-th-icon:hover {
  color: var(--el-color-primary);
}
</style>
