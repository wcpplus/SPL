<template>
  <!--周期启动向导（P4-F1-4）：选项目→期间命名→校验报告→名单预览；大窗灰底白卡规范件-->
  <Farm_section_dialog v-model="visible" title="启动考核周期"
    width="min(800px, calc(100vw - 16px))" :show-save="false"
    body-max-height="60vh" :close-on-click-modal="false" class="cw-dialog">
    <el-steps :active="step - 1" align-center class="cw-steps">
      <el-step title="选择项目" />
      <el-step title="期间与命名" />
      <el-step title="校验报告" />
      <el-step title="名单预览" />
    </el-steps>

    <!--第一步：选项目（仅个人型；活动周期由 prepare 服务端拦截）-->
    <div v-show="step === 1" class="cw-pane">
      <Farm_dialog_section title="考核项目">
        <el-select v-model="projectId" filterable placeholder="请选择考核项目"
          :loading="projectLoading" style="width: 100%">
          <el-option v-for="p in projectOptions" :key="p.ID" :label="p.NAME" :value="p.ID">
            <span>{{ p.NAME }}</span>
            <span class="cw-option-key">{{ p.PROKEY }}</span>
          </el-option>
        </el-select>
        <div class="cw-tip">仅已发布的考核项目可启动周期，草稿项目请先在「考核项目」中发布；已有进行中周期的项目在下一步会被拦截，请先强停旧周期。</div>
      </Farm_dialog_section>
    </div>

    <!--第二步：期间与命名-->
    <div v-show="step === 2" class="cw-pane">
      <Farm_dialog_section title="考核期间与周期名">
        <el-form label-width="110px" class="cw-form">
          <el-form-item label="周期名称" required>
            <el-input v-model="form.name" maxlength="128" show-word-limit style="width: 100%" />
          </el-form-item>
          <el-form-item label="考核期间" required>
            <el-date-picker v-model="dateRange" type="daterange" value-format="YYYYMMDD"
              range-separator="至" start-placeholder="起" end-placeholder="止" style="width: 100%" />
          </el-form-item>
          <el-form-item v-if="view?.project?.confirmdays != null" label="目标确认">
            <span class="cw-tip-inline">
              该项目需目标确认，确认期限 {{ view.project.confirmdays }} 个工作日（仅展示，启动后在确认卡提示截止日）
            </span>
          </el-form-item>
        </el-form>
      </Farm_dialog_section>
    </div>

    <!--第三步：校验报告-->
    <div v-show="step === 3" class="cw-pane">
      <Farm_dialog_section title="发布前校验（error=0 才能启动）">
        <div class="cw-report-summary">
          <el-tag type="danger" effect="plain">错误 {{ view?.validate.errorCount ?? 0 }}</el-tag>
          <el-tag type="warning" effect="plain">提醒 {{ view?.validate.warningCount ?? 0 }}</el-tag>
        </div>
        <el-table v-if="view?.validate.errors?.length" :data="view.validate.errors" class="cw-report-table">
          <el-table-column prop="code" label="规则" width="90" />
          <el-table-column prop="message" label="问题" min-width="320" show-overflow-tooltip />
          <el-table-column label="定位" min-width="160">
            <template #default="{ row }">{{ row.loc?.name ?? '—' }}</template>
          </el-table-column>
        </el-table>
        <el-table v-if="view?.validate.warnings?.length" :data="view.validate.warnings" class="cw-report-table">
          <el-table-column prop="code" label="规则" width="90" />
          <el-table-column prop="message" label="提醒" min-width="320" show-overflow-tooltip />
          <el-table-column label="定位" min-width="160">
            <template #default="{ row }">{{ row.loc?.name ?? '—' }}</template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!view?.validate.errors?.length && !view?.validate.warnings?.length"
          description="无错误与提醒" :image-size="70" />
      </Farm_dialog_section>
    </div>

    <!--第四步：名单预览-->
    <div v-show="step === 4" class="cw-pane">
      <Farm_dialog_section>
        <template #title>
          <span>规模与门槛</span>
        </template>
        <el-alert v-if="view?.gate === 'block'" type="error" :closable="false" show-icon class="cw-gate">
          <template #title>
            预计冻结 360 名单 {{ view.stats.raterListRows }} 行，超过阻断门槛，启动按钮已禁用。
            请先为 360 评价人组配置评价人数（抽样）后重新预览。
          </template>
        </el-alert>
        <el-alert v-else-if="view?.gate === 'warn'" type="warning" :closable="false" show-icon class="cw-gate">
          <template #title>
            预计冻结 360 名单 {{ view.stats.raterListRows }} 行、评价任务约 {{ view.stats.etaskEstimate }} 个，
            名单规模较大，启动耗时可能较长，请确认后再启动。
          </template>
        </el-alert>
        <div class="cw-stat-tags">
          <Perfcycle_stat_tag v-for="t in statTags" :key="t.text" :text="t.text" :type="t.type" :tip="t.tip" />
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section>
        <template #title>
          <span>花名册（勾选后可剔除/批量改系数；调整仅本期有效）</span>
          <!--R46：系数恒生效，说明图标常驻解释自动乘法与双乘提醒-->
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div class="cw-coef-tip">
                <div><b>负荷与价值系数 COEF</b>：按人调节总分的旋钮，默认 1.0000（如负荷不足调 0.8、关键岗位调 1.2）。</div>
                <div>总分默认聚合（按权重合计/平均/累加）时系统自动把总分乘上系数，仅作用一次；自定义公式模式不自动乘，需在公式中显式引用 {sheet.coef}。</div>
                <div>系数放大后总分仍受根组上限钳制；若公式中已手写 *{sheet.coef}，请勿再依赖自动乘法以免重复计算。</div>
                <div>此处调整只对本场考核生效并记入审计，不回写考核方案定义。</div>
              </div>
            </template>
            <el-icon class="cw-title-icon"><InfoFilled /></el-icon>
          </el-tooltip>
        </template>
        <div class="farm2-data-buttons-operators cw-roster-ops">
          <el-button type="primary" plain icon="Plus" :loading="adding" :disabled="starting"
            @click="openUserChoose()">加人</el-button>
          <el-button type="warning" plain icon="Remove" :disabled="!selection.length"
            @click="removeSelected()">剔除所选（{{ selection.length }}）</el-button>
          <el-button plain icon="EditPen" :disabled="!selection.length"
            @click="batchCoef()">批量改系数</el-button>
          <el-button v-if="removedLogins.length" plain @click="clearRemoved()">撤销全部剔除</el-button>
        </div>
        <el-table ref="rosterTableRef" :data="pagedRows" row-key="loginname" stripe class="cw-roster-table"
          :row-class-name="rowClass" @selection-change="onSelectionChange">
          <el-table-column type="selection" width="55" reserve-selection />
          <el-table-column label="姓名" min-width="100" fixed="left">
            <template #default="{ row }">
              {{ row.name || row.loginname }}
              <el-tag v-if="row._added" size="small" type="success" effect="plain" class="cw-mini-tag">临时加人</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="loginname" label="登录名" min-width="120" show-overflow-tooltip />
          <el-table-column label="机构" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.orgname ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="主岗" min-width="130" show-overflow-tooltip>
            <template #default="{ row }">{{ row.postname ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="直属上级" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.mgrkey === 'NONE'" class="cw-none">无</span>
              <span v-else>{{ row.mgrname || row.mgrkey }}</span>
            </template>
          </el-table-column>
          <el-table-column label="提示" min-width="220">
            <template #default="{ row }">
              <div v-if="row.flags?.length" class="cw-flag-line">
                <template v-for="(f, i) in row.flags" :key="f">
                  <span v-if="i > 0" class="cw-flag-sep">；</span>
                  <span class="cw-flag-item" :class="'is-' + (FLAG_DICT[f]?.type ?? 'info')">
                    {{ FLAG_DICT[f]?.label ?? f }}
                  </span>
                </template>
              </div>
              <span v-else class="cw-tip-inline">—</span>
            </template>
          </el-table-column>
          <el-table-column label="系数 COEF" width="150">
            <template #default="{ row }">
              <el-input-number v-model="row.coef" :min="0" :max="99999.9999" :step="0.1" :precision="4"
                controls-position="right" class="cw-coef" :disabled="removedSet.has(row.loginname)" />
            </template>
          </el-table-column>
          <el-table-column label="状态/操作" width="100" fixed="right">
            <template #default="{ row }">
              <el-button v-if="removedSet.has(row.loginname)" link type="primary" size="small"
                @click="undoRemove(row.loginname)">撤销剔除</el-button>
              <el-button v-else-if="row._added" link type="danger" size="small"
                @click="removeAdded(row.loginname)">移除加人</el-button>
              <span v-else class="cw-tip-inline">正常</span>
            </template>
          </el-table-column>
        </el-table>
        <div class="cw-pager">
          <el-pagination background layout="total, prev, pager, next" :total="rows.length"
            :page-size="PAGE_SIZE" v-model:current-page="page" />
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section v-if="view?.groups?.length"
        title="360 评价人组规模（仅被评分单元引用的组）">
        <el-table :data="view?.groups ?? []" class="cw-sub-table">
          <el-table-column prop="name" label="组名" min-width="150" show-overflow-tooltip />
          <el-table-column label="模式" width="100">
            <template #default="{ row }">{{ row.pickmode === '2' ? 'HR圈定' : '直接发卷' }}</template>
          </el-table-column>
          <el-table-column label="候选/抽样" width="110">
            <template #default="{ row }">
              {{ row.candidateCount }}<span v-if="row.ratercount != null"> / 抽 {{ row.ratercount }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="freezeRows" label="冻结行数" width="100" />
          <el-table-column prop="etaskEstimate" label="预计任务" width="100" />
          <el-table-column label="下限不足表数" width="110">
            <template #default="{ row }">
              <span :class="{ 'cw-danger-text': row.shortageSheets > 0 }">{{ row.shortageSheets }}</span>
            </template>
          </el-table-column>
          <el-table-column label="说明" min-width="140">
            <template #default="{ row }">
              <el-tag v-if="row.needPick" size="small" type="warning" effect="plain">启动后需 HR 圈定</el-tag>
              <span v-else-if="row.shortageSheets" class="cw-danger-text">将登记失败台账，不阻断启动</span>
              <span v-else class="cw-tip-inline">—</span>
            </template>
          </el-table-column>
        </el-table>
      </Farm_dialog_section>

      <!--零配置（无单元配窗）时整块隐藏：运行期手动建窗入口在周期详情的评价窗口卡片（需手动黄标+建窗按钮）-->
      <Farm_dialog_section v-if="view?.windows?.length" title="评价窗口（待开）">
        <el-table :data="view?.windows ?? []" class="cw-sub-table">
          <el-table-column prop="groupName" label="评价组" min-width="130" />
          <el-table-column prop="unitName" label="评价人单元" min-width="130" />
          <el-table-column label="窗起" min-width="120">
            <template #default="{ row }">{{ fmtDay(row.winBegin) }}</template>
          </el-table-column>
          <el-table-column label="窗止" min-width="120">
            <template #default="{ row }">{{ fmtDay(row.winEnd) }}</template>
          </el-table-column>
        </el-table>
        <div class="cw-tip">窗口按周期结束日 D±N 物化到各评价人单元；若第二步调整过考核期间，实际窗口以启动时按最终结束日计算为准。</div>
      </Farm_dialog_section>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button v-if="step > 1" @click="back()">上一步</el-button>
      <el-button v-if="step < 4" type="primary" :loading="prepareLoading"
        :disabled="step === 1 && !projectId" @click="next()">下一步</el-button>
      <el-button v-if="step === 4" type="primary" :loading="starting"
        :disabled="adding || view?.gate === 'block' || !effectiveCount" @click="doStart()">
        启动（{{ effectiveCount }} 张考核表）
      </el-button>
    </template>
  </Farm_section_dialog>

  <!--加人选择器（multi，回 loginname 数组；服务端启用闸兜底）-->
  <Localuser_choose ref="userChooseRef" :choose-handle="onUsersChosen" />
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import {
  FLAG_DICT, fmtDay,
  type PrepareView, type ProjectOptionRow, type RosterRow, type StartDto, type StartResult,
} from '../utils/perfcycle';
import Perfcycle_stat_tag from './perfcycle_stat_tag.vue';

/**规模与门槛标签（条件项为 0 不显示）；tip=图标悬停白话说明 */
const statTags = computed<{ text: string; type: 'info' | 'warning' | 'danger'; tip: string }[]>(() => {
  const s = view.value?.stats;
  if (!s) return [];
  const tags: { text: string; type: 'info' | 'warning' | 'danger'; tip: string }[] = [
    {
      text: `考核表 ${s.sheetCount}`, type: 'info',
      tip: '每位考核对象创建一张考核表，表上冻结启动时点的机构/岗位/直属上级快照；启动后调岗不影响本场考核（调岗不重算）。',
    },
  ];
  //没有 360（无被引用组/候选为 0）时，360 名单与评价任务两个标签都不展示（评价任务此时必然为 0）
  if (s.raterListRows > 0) {
    tags.push({
      text: `360 名单 ${s.raterListRows}`, type: 'info',
      tip: '360 评价人组冻结到本周期的候选名单总行数（各被评人 × 被引用组候选数之和）；抽签未中签者也留痕，开窗时只向中签或有效候选发评价任务。',
    });
    tags.push({
      text: `评价任务约 ${s.etaskEstimate}`, type: 'info',
      tip: '开窗后预计生成的评价任务数量；HR 圈定模式的组需人工圈定后才发任务，不计入本估算。',
    });
  }
  if (s.noManagerCount) {
    tags.push({
      text: `无上级 ${s.noManagerCount}`, type: 'danger',
      tip: '这些人没有启用状态的直属上级，目标确认环节无法走上级复核，只能由管理员强制确认；不影响本次启动。',
    });
  }
  if (s.noMainPostCount) {
    tags.push({
      text: `无主岗 ${s.noMainPostCount}`, type: 'warning',
      tip: '临时加人或没有在任主岗的人员，机构/岗位快照记为 NONE；不影响启动，可在花名册看到对应黄标。',
    });
  }
  if (s.multiMainPostCount) {
    tags.push({
      text: `多主岗 ${s.multiMainPostCount}`, type: 'warning',
      tip: '一人存在多条在任主岗记录（数据异常），已按任职开始日最新的一条做快照；建议事后在员工管理清理脏数据。',
    });
  }
  if (s.resolveFailEstimate) {
    tags.push({
      text: `不足下限台账预计 ${s.resolveFailEstimate}`, type: 'danger',
      tip: '这些考核表上 360 组的有效评价人数将少于"最少有效票"，启动时登记失败台账（按引用的评分单元逐条记录），不阻断启动，开窗处置时可见。',
    });
  }
  return tags;
});

const emit = defineEmits<{ (e: 'success'): void }>();

const PAGE_SIZE = 100;
const visible = ref(false);
const step = ref(1);
const projectLoading = ref(false);
const prepareLoading = ref(false);
const starting = ref(false);
const adding = ref(false);
/**使关闭重开、换项目前的加人回包失效，防止旧名单写入新向导 */
let addPreviewSeq = 0;
const projectOptions = ref<ProjectOptionRow[]>([]);
const projectId = ref('');
const view = ref<PrepareView | null>(null);
const form = ref({ name: '', begindate: '', enddate: '' });
const dateRange = ref<[string, string] | null>(null);

//花名册本地调整态
const rows = ref<RosterRow[]>([]);
const removedSet = ref<Set<string>>(new Set());
const addedLogins = ref<string[]>([]);
const selection = ref<RosterRow[]>([]);
const page = ref(1);
const userChooseRef = ref<InstanceType<typeof Localuser_choose>>();
/**花名册表格实例（剔除/换项目后清勾选，配合 reserve-selection） */
const rosterTableRef = ref();

const removedLogins = computed(() => [...removedSet.value]);
const pagedRows = computed(() =>
  rows.value.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE));
const effectiveCount = computed(() => rows.value.length - removedSet.value.size);

function resetAll() {
  addPreviewSeq += 1;
  adding.value = false;
  step.value = 1;
  projectId.value = '';
  view.value = null;
  form.value = { name: '', begindate: '', enddate: '' };
  dateRange.value = null;
  rows.value = [];
  removedSet.value = new Set();
  addedLogins.value = [];
  selection.value = [];
  page.value = 1;
}

function openWin() {
  resetAll();
  visible.value = true;
  loadProjects();
}
defineExpose({ openWin });

function loadProjects() {
  projectLoading.value = true;
  //PUB-6：仅已发布项目可启动周期，草稿不在下拉出现（服务端 prepare/start 另有硬闸）
  farm2Request.search('api/perfproject/query', {
    page: 1,
    pageSize: 200,
    rules: [{ key: 'PUBSTATE', value: '1', compara: '=' }],
  }, projectLoading)
    .then((remote: DataResult) => {
      projectOptions.value = (remote.data ?? []) as ProjectOptionRow[];
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { projectLoading.value = false; });
}

function next() {
  if (step.value === 1) {
    loadPrepare();
    return;
  }
  if (step.value === 2) {
    if (!form.value.name?.trim()) { notice.byError('周期名不能为空'); return; }
    if (form.value.name.length > 128) { notice.byError('周期名不能超过 128 字'); return; }
    if (!dateRange.value || dateRange.value.length !== 2) { notice.byError('请选择考核期间'); return; }
    form.value.begindate = dateRange.value[0];
    form.value.enddate = dateRange.value[1];
    step.value = 3;
    return;
  }
  if (step.value === 3) {
    if ((view.value?.validate.errorCount ?? 0) > 0) {
      notice.byError('校验存在错误，请先在方案设计页修正后重新预览');
      return;
    }
    step.value = 4;
  }
}

function back() {
  if (step.value > 1) step.value -= 1;
}

function loadPrepare() {
  addPreviewSeq += 1;
  adding.value = false;
  prepareLoading.value = true;
  farm2Request.submit('api/perfcycle/prepare', RequestTypeEnum.post, prepareLoading,
    { projectid: projectId.value }, 0)
    .then((resp) => {
      view.value = resp.data as PrepareView;
      const v = view.value;
      rows.value = (v.roster ?? []).map((r) => ({ ...r, flags: [...r.flags] }));
      //跨项目重新预览必须清调整态（审查 S1）：reserve-selection 会按 loginname 跨数据
      //保留勾选，旧 removedSet 会把上个项目的剔除静默带到本项目名单
      removedSet.value = new Set();
      addedLogins.value = [];
      selection.value = [];
      page.value = 1;
      rosterTableRef.value?.clearSelection();
      if (v.defaults) {
        form.value.name = v.defaults.name;
        form.value.begindate = v.defaults.begindate;
        form.value.enddate = v.defaults.enddate;
        dateRange.value = [v.defaults.begindate, v.defaults.enddate];
      } else {
        //不定期：名称给建议值，期间手选
        form.value.name = v.suggestName ?? '';
        form.value.begindate = '';
        form.value.enddate = '';
        dateRange.value = null;
      }
      step.value = 2;
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

/*---------------- 第四步：加人/剔除/系数 ----------------*/

function openUserChoose() {
  userChooseRef.value?.openWin(true);
}

function onUsersChosen(logins: string[]) {
  const existing = new Set(rows.value.map((r) => r.loginname));
  const newLogins = logins.filter((login) => !existing.has(login));
  if (!newLogins.length) return;
  const requestSeq = ++addPreviewSeq;
  const requestProjectId = projectId.value;
  adding.value = true;
  //临时加人也由服务端装载真实主岗/直属上级；前端只追加新行，不动已剔除、系数和勾选状态
  farm2Request.submit('api/perfcycle/prepare', RequestTypeEnum.post, null, {
    projectid: requestProjectId,
    addedLogins: [...addedLogins.value, ...newLogins],
    removedLogins: removedLogins.value,
  }, 0).then((resp) => {
    if (requestSeq !== addPreviewSeq || requestProjectId !== projectId.value) return;
    const preview = resp.data as PrepareView;
    const profileMap = new Map((preview.roster ?? []).map((r) => [r.loginname, r]));
    const additions = newLogins.map((login) => {
      const profile = profileMap.get(login);
      if (!profile) throw new Error(`未获取到人员「${login}」的预览信息，请重试`);
      return { ...profile, flags: [...(profile.flags ?? [])], _added: true };
    });
    rows.value.push(...additions);
    addedLogins.value.push(...newLogins);
    //统计/360 规模/窗口/阻断闸按本次最终名单同步；本地剔除、系数与勾选状态不被覆盖
    if (view.value) {
      view.value = {
        ...view.value,
        stats: preview.stats,
        groups: preview.groups,
        windows: preview.windows,
        gate: preview.gate,
      };
    }
    notice.bySuccess(`已加入 ${additions.length} 人，岗位和直属上级已按当前人事数据载入`);
  }).catch((msg: Error) => {
    if (requestSeq === addPreviewSeq && requestProjectId === projectId.value) {
      notice.byError(msg.message);
    }
  }).finally(() => {
    if (requestSeq === addPreviewSeq) adding.value = false;
  });
}

function onSelectionChange(sel: RosterRow[]) {
  selection.value = sel;
}

function removeSelected() {
  for (const row of selection.value) {
    if (row._added) {
      //临时加人行直接移除
      rows.value = rows.value.filter((r) => r.loginname !== row.loginname);
      addedLogins.value = addedLogins.value.filter((l) => l !== row.loginname);
    } else {
      removedSet.value.add(row.loginname);
    }
  }
  //清空勾选（审查 W6）：残留 selection 会在"撤销全部剔除"后再点剔除时整批误剔除
  rosterTableRef.value?.clearSelection();
  selection.value = [];
  notice.bySuccess('已标记剔除，启动按钮显示剩余考核表数；可在操作列撤销');
}

function undoRemove(login: string) {
  removedSet.value.delete(login);
}

function clearRemoved() {
  removedSet.value = new Set();
}

function removeAdded(login: string) {
  rows.value = rows.value.filter((r) => r.loginname !== login);
  addedLogins.value = addedLogins.value.filter((l) => l !== login);
}

function batchCoef() {
  ElMessageBox.prompt('应用到所选人员的系数 COEF（非负，不超过 99999.9999，4 位小数）', '批量改系数', {
    confirmButtonText: '应用',
    cancelButtonText: '取消',
    inputValidator: (v: string) => {
      if (!/^\d{1,5}(\.\d{1,4})?$/.test(v ?? '')) {
        return '请输入非负数字，最多 4 位小数';
      }
      return Number(v) <= 99999.9999 || '系数不能超过 99999.9999';
    },
  }).then(({ value }) => {
    const coef = Number(value);
    for (const row of selection.value) {
      if (!removedSet.value.has(row.loginname)) row.coef = coef;
    }
    notice.bySuccess(`已更新 ${selection.value.length} 人的系数`);
  }).catch(() => { });
}

function rowClass({ row }: { row: RosterRow }) {
  return removedSet.value.has(row.loginname) ? 'cw-row-removed' : '';
}

/*---------------- 启动 ----------------*/

function doStart() {
  if (!effectiveCount.value) { notice.byError('考核对象为 0 人，不能启动'); return; }
  const coefMap: Record<string, number> = {};
  for (const r of rows.value) {
    if (removedSet.value.has(r.loginname)) continue;
    if (r.coef !== 1) coefMap[r.loginname] = r.coef;
  }
  const payload: StartDto = {
    projectid: projectId.value,
    name: form.value.name.trim(),
    begindate: form.value.begindate,
    enddate: form.value.enddate,
    addedLogins: [...addedLogins.value],
    removedLogins: removedLogins.value,
    coefMap,
  };
  starting.value = true;
  //timeout 0：大名单启动可能较长，axios 不做前端超时（服务端 uk/闸已兜底防重复）
  farm2Request.submit('api/perfcycle/start', RequestTypeEnum.post, starting, payload, 0)
    .then((resp) => {
      const r = resp.data as StartResult;
      notice.bySuccess(`周期「${r.cycleName}」已启动：${r.sheetCount} 张考核表、`
        + `${r.raterListRows} 行 360 名单、${r.resolveFailCount} 条台账`);
      visible.value = false;
      emit('success');
    })
    .catch((msg: Error) => notice.byError(msg.message));
}
</script>

<style>
/*弹窗 teleport 到 body：外壳布局用唯一类名限定，不改 farm_section_dialog 公共件。
  步骤条固定，当前步骤的内容区承担纵向滚动，避免整个弹窗正文滚动。*/
.cw-dialog .fsd-body {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.cw-dialog .cw-steps {
  flex: none;
}
.cw-dialog .cw-pane {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}
</style>

<style scoped>
.cw-steps {
  margin: 6px 0 20px;
}
/*规范件 farm_dialog_section 默认 padding-bottom=2px，卡内表格/标签条会贴下边框；
  向导内补齐到与顶部对称的 16px（不改共用件，避免影响设计器等其他页面）*/
:deep(.farm-dialog-section) {
  padding-bottom: 16px;
}
.cw-pane {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.cw-form {
  max-width: 640px;
}
.cw-option-key {
  float: right;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.cw-tip {
  margin-top: 10px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.7;
}
.cw-title-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 15px;
  margin-left: 2px;
}
.cw-title-icon:hover {
  color: var(--el-color-primary);
}
.cw-coef-tip {
  max-width: 340px;
  line-height: 1.7;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.cw-tip-inline {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.cw-report-summary {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}
.cw-report-table {
  margin-bottom: 12px;
}
.cw-gate {
  margin-bottom: 12px;
}
.cw-stat-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.cw-roster-ops {
  margin-bottom: 10px;
}
.cw-roster-table,
.cw-sub-table {
  width: 100%;
}
.cw-coef {
  width: 130px;
}
.cw-mini-tag {
  margin: 2px 4px 2px 0;
}
/*提示列：纯文本可换行（长文案不再被标签截断）*/
.cw-flag-line {
  line-height: 1.7;
  word-break: break-word;
}
.cw-flag-sep {
  color: var(--el-text-color-secondary);
  margin: 0 2px;
}
.cw-flag-item.is-danger {
  color: var(--el-color-danger);
}
.cw-flag-item.is-warning {
  color: var(--el-color-warning-dark);
}
.cw-flag-item.is-info {
  color: var(--el-text-color-regular);
}
.cw-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.cw-none {
  color: var(--el-color-danger);
}
.cw-danger-text {
  color: var(--el-color-danger);
  font-weight: 600;
}
:deep(.cw-row-removed) {
  --el-table-row-hover-bg-color: var(--el-fill-color-light);
}
:deep(.cw-row-removed td) {
  color: var(--el-text-color-placeholder);
  background: var(--el-fill-color-light);
}
</style>
