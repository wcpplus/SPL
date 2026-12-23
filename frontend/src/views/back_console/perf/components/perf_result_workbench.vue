<template>
  <!--
    结果工作台公共组件（P5-R3c 零行为重构第二步）。
    校准窗与申诉处理窗共用：左任务卡（系数区由外壳插槽注入，申诉不插即整块消失）+右评价表单
    +二级预览弹窗+附件槽位。所有网络请求只走注入的 api 适配器，禁止直连任一业务 API 单例。
  -->
  <div v-if="tasks.length" class="prw-workspace">
    <aside class="prw-task-nav" aria-label="校准任务列表">
      <template v-if="$slots.coef">
        <slot name="coef" />
        <div class="prw-coef-divider" aria-hidden="true"></div>
      </template>
      <div class="prw-task-nav__head">
        <span>评价任务</span>
        <span class="prw-task-nav__count">{{ tasks.length }}</span>
      </div>
      <div class="prw-task-list">
        <button v-for="task in tasks" :key="task.key" type="button" class="prw-task-card"
          :class="{ 'is-active': selectedTask?.key === task.key }" @click="selectTask(task)">
          <span class="prw-task-card__title" :title="task.title">{{ task.title }}</span>
          <span class="prw-task-card__meta" :title="taskKindLabel(task)">{{ taskKindLabel(task) }}</span>
          <span class="prw-task-card__states">
            <span v-if="task.readOnly" class="prw-task-state prw-task-state--readonly">只读</span>
            <span v-if="taskDirty(task)" class="prw-task-state prw-task-state--dirty">已修改</span>
            <span v-if="taskHasError(task)" class="prw-task-state prw-task-state--error">值有误</span>
          </span>
        </button>
      </div>
    </aside>

    <div v-if="selectedTask" class="prw-task-form">
      <div class="prw-task-form__head">
        <div class="prw-task-form__identity">
          <span class="prw-task-form__title" :title="selectedTask.title">{{ selectedTask.title }}</span>
          <span class="prw-task-form__subtitle">
            {{ taskKindLabel(selectedTask) }} · {{ selectedTask.items.length }} 项指标
          </span>
        </div>
        <el-tag v-if="selectedTask.readOnly" size="small" type="info" effect="plain">只读</el-tag>
        <el-tag v-else-if="selectedTask.items.some((item) => canManageRows(item))" size="small"
          type="primary" effect="plain">可维护本任务动态行</el-tag>
      </div>
      <div class="prw-task-form__body">
        <template v-for="item in selectedTask.items" :key="item.gitem.id">
          <Perf_row_form :name="item.gitem.indname || item.gitem.indkey"
            :indkey="item.gitem.indkey" :disabled="!canEdit || item.channel.readOnly"
            :view-only="channelViewOnly(item)" :values="valueDefs(item)"
            :order-values="item.gitem.values" :rows="item.rows" :dynamic="item.gitem.dynamicadd === '1'"
            :lock-rows="!canEdit || !canManageRows(item)"
            :dynamic-empty-text="canManageRows(item) ? '暂无动态行，可点击加行' : '暂无动态行'"
            empty-text="（本任务无可填写字段）" :placeholder-of="slotPlaceholderOf"
            :model-of="(vk, ri) => slotOf(item, ri, vk)"
            :options-of="(def) => Array.isArray(def.options) ? def.options : []"
            :state-of="(vk, ri) => stateOf(item, ri, vk)"
            :echo-groups="echoGroups(item)" :echo-text-of="echoTextFor(item)"
            :mod-of="(vk, ri) => modText(item, ri, vk)"
            :error-of="(vk, ri) => fieldError(item, ri, vk)"
            @value-input="(def, ri, patch) => onValueInput(item, ri, def.valuekey, patch)"
            @slot-click="(def, ri) => onSlotClick(item, ri, def)"
            @add-row="onAddRow(item)" @remove-row="(ri) => onRemoveRow(item, ri)"
            @move-row="(from, to) => onMoveRow(item, from, to)">
            <template #name-tail>
              <el-tag v-if="item.gitem.dynamicadd === '1'" size="small" effect="plain" type="info">
                动态行
              </el-tag>
            </template>
            <template #echo-value="{ src, valuekey, rowIdx, text }">
              <el-link v-if="isAttachmentValue(item, valuekey) && text" type="primary"
                underline="never" @click="onEchoSlotClick(item, src, rowIdx, valuekey)">
                {{ text }}
              </el-link>
              <span v-else>{{ text || '—' }}</span>
            </template>
          </Perf_row_form>
        </template>
        <div v-if="!selectedTask.items.length" class="prw-empty">本任务没有可校准的人工输入行</div>
      </div>
    </div>
  </div>
  <div v-else class="prw-empty">暂无可校准的评价任务</div>

  <!--二级窗：可编辑用户走“预览校验→通过后才给提交”，只读用户看当前落库结果（预览接口需编辑权限，不调用）。-->
  <Farm_section_dialog v-model="previewWinVisible" :title="canEdit ? '预览校验' : '结果依据'"
    width="min(980px, calc(100vw - 40px))" :show-save="false" body-max-height="64vh"
    :close-on-click-modal="false" :before-close="onPreviewWinClose" class="prw-preview-dialog">
    <template v-if="!canEdit">
      <Farm_dialog_section title="当前结果依据">
        <el-alert type="info" :closable="false" show-icon class="prw-alert"
          title="只读视图展示当前已落库结果；历史校准的全场联动影响可在“版本历史”页查看。" />
        <!--KPI 卡行：视觉语言对齐「我的考核结果」窗，替代原 el-descriptions 四格条，总分/等次一眼可见-->
        <div v-if="currentOutput" class="prw-kpi-row">
          <div class="prw-kpi prw-kpi-lead">
            <span class="prw-kpi-ico"><el-icon><Trophy /></el-icon></span>
            <div class="prw-kpi-body">
              <span class="prw-kpi-name">当前总分</span>
              <span class="prw-kpi-num">{{ scoreText(currentOutput.totalScore) }}</span>
            </div>
          </div>
          <div class="prw-kpi">
            <span class="prw-kpi-ico ico-soft"><el-icon><Medal /></el-icon></span>
            <div class="prw-kpi-body">
              <span class="prw-kpi-name">最终等次</span>
              <span class="prw-kpi-val">
                <el-tag v-if="currentOutput.grade?.finalGrade" size="small" effect="dark" disable-transitions>
                  {{ currentOutput.grade.finalGrade }}
                </el-tag>
                <span v-else class="prw-kpi-num">—</span>
              </span>
            </div>
          </div>
          <div class="prw-kpi">
            <span class="prw-kpi-ico ico-soft"><el-icon><Aim /></el-icon></span>
            <div class="prw-kpi-body">
              <span class="prw-kpi-name">对照等次</span>
              <span class="prw-kpi-val">
                <el-tag v-if="currentOutput.grade?.gradeByScoreOnly" size="small" type="info" effect="dark"
                  disable-transitions>
                  {{ currentOutput.grade.gradeByScoreOnly }}
                </el-tag>
                <span v-else class="prw-kpi-num">—</span>
              </span>
            </div>
          </div>
          <div class="prw-kpi">
            <span class="prw-kpi-ico ico-soft"><el-icon><Rank /></el-icon></span>
            <div class="prw-kpi-body">
              <span class="prw-kpi-name">排名</span>
              <span class="prw-kpi-num">
                <template v-if="currentOutput.grade?.rankNo != null">
                  {{ currentOutput.grade.rankNo }}<small>/{{ currentOutput.grade.rosterSize ?? '—' }}</small>
                </template>
                <template v-else>—</template>
              </span>
            </div>
          </div>
        </div>
        <el-alert v-if="currentOutput && !currentOutput.computable" type="warning" :closable="false" show-icon
          :title="pendingText(currentOutput.pendingReason) || '当前结果尚不可计算'" class="prw-alert" />
        <div v-if="!currentOutput" class="prw-empty">当前尚无落库结果可展示</div>
      </Farm_dialog_section>

      <!--算分依据独立分区卡：得分树+定档时间线同属"分数怎么算出来"的证据链，
          分区命名与「我的考核结果」窗对齐；无落库结果时整卡不渲染-->
      <Farm_dialog_section v-if="currentOutput" title="算分依据">
        <Perf_score_drill_tree :output="currentOutput" :structure="treeStructure" />
        <div v-if="currentTimeline.length" class="prw-timeline">
          <div class="prw-subhead">定档时间线</div>
          <Perf_grade_timeline :steps="currentTimeline" />
        </div>
      </Farm_dialog_section>
    </template>

    <template v-else>
      <Farm_dialog_section title="校验与影响">
        <el-alert v-for="(text, idx) in preview?.deletionWarnings ?? []" :key="`del-${idx}-${text}`" type="warning"
          :closable="false" show-icon :title="text" class="prw-alert" />
        <el-alert v-for="(text, idx) in preview?.validationErrors ?? []" :key="`err-${idx}-${text}`" type="error"
          :closable="false" show-icon :title="`必填校验：${text}`" class="prw-alert" />
        <el-alert v-for="(text, idx) in preview?.warnings ?? []" :key="`warn-${idx}-${text}`" type="info"
          :closable="false" :title="text" class="prw-alert" />
        <div v-loading="previewing && !preview" class="prw-preview-loading">
          <template v-if="preview">
            <div class="prw-kpi-row">
              <div class="prw-kpi prw-kpi-lead">
                <span class="prw-kpi-ico"><el-icon><Trophy /></el-icon></span>
                <div class="prw-kpi-body">
                  <span class="prw-kpi-name">预览总分</span>
                  <span class="prw-kpi-num">{{ scoreText(preview.targetResult.output?.totalScore) }}</span>
                  <!--前后变化行：数据源=impacts 主对象行，与下方受影响人表同源同值；首次出分无前值则整行不渲染-->
                  <span v-if="mainImpact && mainImpact.beforescore != null" class="prw-kpi-delta">
                    {{ scoreText(mainImpact.beforescore) }} → {{ scoreText(mainImpact.afterscore) }}
                    <em v-if="mainScoreDelta" class="prw-kpi-badge"
                      :class="(mainScoreDelta ?? 0) > 0 ? 'prw-kpi-badge--up' : 'prw-kpi-badge--down'">
                      {{ mainScoreDeltaText }}
                    </em>
                  </span>
                </div>
              </div>
              <div class="prw-kpi">
                <span class="prw-kpi-ico ico-soft"><el-icon><Medal /></el-icon></span>
                <div class="prw-kpi-body">
                  <span class="prw-kpi-name">最终等次</span>
                  <span class="prw-kpi-val">
                    <el-tag v-if="preview.targetResult.output?.grade?.finalGrade" size="small" effect="dark"
                      disable-transitions>
                      {{ preview.targetResult.output.grade.finalGrade }}
                    </el-tag>
                    <span v-else class="prw-kpi-num">—</span>
                  </span>
                  <span v-if="mainImpact && mainImpact.beforegrade" class="prw-kpi-delta"
                    :class="{ 'is-changed': finalGradeChanged }">
                    {{ impactText(mainImpact.beforegrade) }} → {{ impactText(mainImpact.aftergrade) }}
                  </span>
                </div>
              </div>
              <div class="prw-kpi">
                <span class="prw-kpi-ico ico-soft"><el-icon><Aim /></el-icon></span>
                <div class="prw-kpi-body">
                  <span class="prw-kpi-name">对照等次</span>
                  <span class="prw-kpi-val">
                    <el-tag v-if="preview.targetResult.output?.grade?.gradeByScoreOnly" size="small" type="info"
                      effect="dark" disable-transitions>
                      {{ preview.targetResult.output.grade.gradeByScoreOnly }}
                    </el-tag>
                    <span v-else class="prw-kpi-num">—</span>
                  </span>
                  <span v-if="mainImpact && mainImpact.beforeorigrade" class="prw-kpi-delta"
                    :class="{ 'is-changed': origGradeChanged }">
                    {{ impactText(mainImpact.beforeorigrade) }} → {{ impactText(mainImpact.afterorigrade) }}
                  </span>
                </div>
              </div>
              <div class="prw-kpi">
                <span class="prw-kpi-ico ico-soft"><el-icon><Rank /></el-icon></span>
                <div class="prw-kpi-body">
                  <span class="prw-kpi-name">排名</span>
                  <span class="prw-kpi-num">
                    <template v-if="preview.targetResult.output?.grade?.rankNo != null">
                      {{ preview.targetResult.output.grade.rankNo }}<small>/{{ preview.targetResult.output.grade.rosterSize ?? '—' }}</small>
                    </template>
                    <template v-else>—</template>
                  </span>
                  <span v-if="mainImpact && mainImpact.beforerank != null" class="prw-kpi-delta"
                    :class="{ 'is-changed': rankChanged }">
                    {{ mainImpact.beforerank }} → {{ impactText(mainImpact.afterrank) }}
                  </span>
                </div>
              </div>
            </div>
            <Impact_table :impacts="preview.impacts" />
          </template>
          <div v-else-if="!previewing" class="prw-empty">尚未生成预览，请点底部“重新预览”试算</div>
        </div>
      </Farm_dialog_section>

      <!--算分依据独立分区卡：得分树+定档时间线从「校验与影响」抽出，避免单卡层级过乱；
          仅试算 output 就绪时渲染，加载中不出空卡-->
      <Farm_dialog_section v-if="previewOutput" title="算分依据">
        <Perf_score_drill_tree :output="previewOutput" :structure="treeStructure" />
        <div v-if="previewTimeline.length" class="prw-timeline">
          <div class="prw-subhead">定档时间线</div>
          <Perf_grade_timeline :steps="previewTimeline" />
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section v-if="previewValid" :title="submitText">
        <el-input :model-value="reason" type="textarea" :rows="2" :maxlength="reasonMaxlength" show-word-limit
          :placeholder="reasonPlaceholder"
          @update:model-value="(v: string) => emit('update:reason', v)" />
        <div class="prw-submit-tip">{{ reasonTip }}</div>
      </Farm_dialog_section>
    </template>

    <template #footer>
      <div class="prw-footer">
        <el-button :disabled="submitting" @click="previewWinVisible = false">关 闭</el-button>
        <template v-if="canEdit">
          <el-button type="primary" plain :loading="previewing" @click="doPreview">重新预览</el-button>
          <el-button v-if="previewValid" type="success" :loading="submitting" @click="doSubmit">{{ submitText }}</el-button>
        </template>
      </div>
    </template>
  </Farm_section_dialog>

  <PerfindicatorPreviewValueWin ref="valueWinRef" :upload-url="api.uploadUrl" @confirm="onSlotConfirm" />
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { Aim, Medal, Rank, Trophy } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_row_form from './perf_row_form.vue';
import Perf_grade_timeline from '../perfproject/designer/perf_grade_timeline.vue';
import PerfindicatorPreviewValueWin
  from '../perfindicator/components/perfindicator_preview_value_win.vue';
import Impact_table from '../perfcycle/components/perfcalibration_impact_table.vue';
import Perf_score_drill_tree from './perf_score_drill_tree.vue';
import { pendingText, structureFromCalibration, type ScoreTreeStructure }
  from './perfScoreTree';
import notice from '@/components/msg/FarmNotice';
import { slotPlaceholderOf, slotStateOf, type SlotVal } from '../utils/perfslot';
import { echoTextOf as formatEchoRaw, genRowKey, slotValToRaw, toSlotVal } from '../perfetask/utils/perfetask';
import { modMarkText, type SharedModMark } from '../perfetask/utils/perfshared';
import type { IndicatorValueForm } from '../perfindicator/utils/perfindicator';
import type { GradeTimelineStep } from '../perfproject/utils/perfproject';
import {
  buildDrafts, buildPayload, fingerprint, mirrorItemOf, mirrorUnitsOf,
  type Channel, type DraftRow, type EchoGroup, type ItemDraft, type TaskDraft,
  type WorkbenchApiAdapter,
} from './perfResultWorkbench';
import {
  type CalibrationImpact, type CalibrationPreview, type CalibrationRequest,
  type CalibrationSheetView, type CalibrationValueDef,
} from '../perfcycle/utils/perfcalibration';

const props = withDefaults(defineProps<{
  /** 外壳已加载的视图数据（含方案快照、三类行、附件元数据与落库结果） */
  view: CalibrationSheetView;
  /** 可编辑态由外壳按宿主周期状态计算，组件内不写死任何 CSTATE */
  canEdit: boolean;
  /** 原因/办结意见，v-model 双向，必填规则与文案由外壳注入 */
  reason: string;
  /** 当前人员系数（外壳持有编辑权，组件只随提交报文透传，申诉宿主传原值） */
  coef: number;
  /** 网络适配器：preview/submit/上传地址全部由宿主注入 */
  api: WorkbenchApiAdapter;
  submitText?: string;
  submitConfirmTitle?: string;
  submitConfirmMessage?: (impactCount: number) => string;
  submitSuccessText?: string;
  reasonPlaceholder?: string;
  reasonTip?: string;
  /** 意见框最大长度（校准原因 512；申诉处理意见 4000，由宿主注入） */
  reasonMaxlength?: number;
  /** 意见未填时的就地错误文案（宿主化，公共件不得写死"校准原因"） */
  reasonRequiredText?: string;
}>(), {
  submitText: '提交校准',
  submitConfirmTitle: '提交校准',
  submitSuccessText: '校准已提交，全场结果与版本已更新',
  reasonPlaceholder: '必填：说明本次校准原因；一次提交生成一个业务版本',
  reasonTip: '预览与当前草稿一致、必填校验已通过，可以提交。',
  reasonMaxlength: 512,
  reasonRequiredText: '请填写校准原因',
});

const emit = defineEmits<{
  (e: 'update:reason', value: string): void;
  (e: 'saved'): void;
}>();

const drafts = ref<TaskDraft[]>([]);
/** 共填只读槽回显列固定源名，与评价期共填窗 perfetask_shared_score_win 的 SHOW_ONLY_SOURCE 同值。 */
const SHARED_SHOW_ONLY_SOURCE = '只读展示';
const selectedTaskKey = ref('');
const previewing = ref(false);
const submitting = ref(false);
const preview = ref<CalibrationPreview | null>(null);
const previewKey = ref('');
const previewWinVisible = ref(false);
/** 任务卡“已修改”标记依赖这三个集合，使用响应式集合保证录入后立即更新。 */
const dirtyValueIds = reactive(new Set<string>());
const dirtyDynIds = reactive(new Set<string>());
const deletedDynIds = reactive(new Set<string>());
/** 历史校准可能让多个任务引用同一 DYNID；记录实际操作任务，避免重复或串任务提交行更新。 */
const dirtyDynTaskById = reactive(new Map<string, string>());
const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();
const slotContext = ref<{ item: ItemDraft; channel: Channel; rowIdx: number; valuekey: string } | null>(null);

/** 视图数据到达或切换时重建草稿并清空全部脏状态与旧预览。 */
watch(() => props.view, (data) => {
  drafts.value = buildDrafts(data);
  //注意：tasks 计算属性在本 watch 之后声明，immediate 回调在 setup 期同步执行，
  //此时引用 tasks 会撞 TDZ（暂时性死区），直接取 drafts 首项（vue-watch-tdz-ordering 坑）
  selectedTaskKey.value = drafts.value[0]?.key ?? '';
  dirtyValueIds.clear();
  dirtyDynIds.clear();
  deletedDynIds.clear();
  dirtyDynTaskById.clear();
  invalidatePreview();
}, { immediate: true });

/** 只读“结果依据”弹窗直接展示当前落库结果，不调需编辑权限的预览接口。 */
const currentOutput = computed(() => props.view.result.output ?? null);
/** 得分树归一化结构（校准方案快照 → 公共组件入参） */
const treeStructure = computed<ScoreTreeStructure>(() =>
  structureFromCalibration(props.view.scheme));
const currentTimeline = computed<GradeTimelineStep[]>(
  () => props.view.result.output?.grade?.timeline ?? []);
const previewTimeline = computed<GradeTimelineStep[]>(
  () => preview.value?.targetResult.output?.grade?.timeline ?? []);
/** 试算输出快照：独立「算分依据」卡的渲染闸与得分树入参，空值时整卡不挂载 */
const previewOutput = computed(() => preview.value?.targetResult.output ?? null);

/*---------------- 卡片前后变化行（与受影响人表同源：impacts 中 impacttype='1' 的主对象行） ----------------*/

const mainImpact = computed<CalibrationImpact | null>(
  () => preview.value?.impacts.find((item) => item.impacttype === '1') ?? null);
/** 总分差值，4 位小数对齐；无前值或差值为 0 时返回空值，徽章不渲染 */
const mainScoreDelta = computed<number | null>(() => {
  const impact = mainImpact.value;
  if (!impact || impact.beforescore == null || impact.afterscore == null) { return null; }
  return Number((impact.afterscore - impact.beforescore).toFixed(4));
});
const mainScoreDeltaText = computed(() => {
  const delta = mainScoreDelta.value;
  if (!delta) { return ''; }
  return `${delta > 0 ? '+' : ''}${delta.toFixed(4)}`;
});
/** 等次/排名只标"有变动"（橙色），不做好坏染色：等次上升未必红、排名进退语义随场景变化 */
const finalGradeChanged = computed(() => {
  const impact = mainImpact.value;
  return !!impact && !!impact.beforegrade && impact.beforegrade !== impact.aftergrade;
});
const origGradeChanged = computed(() => {
  const impact = mainImpact.value;
  return !!impact && !!impact.beforeorigrade && impact.beforeorigrade !== impact.afterorigrade;
});
const rankChanged = computed(() => {
  const impact = mainImpact.value;
  return !!impact && impact.beforerank != null && impact.beforerank !== impact.afterrank;
});
function impactText(value?: string | number | null): string {
  return value == null || value === '' ? '—' : String(value);
}

/** 左侧任务列表与右侧草稿共用同一份任务模型，切换时不重建任何行。 */
const tasks = computed<TaskDraft[]>(() => drafts.value);
const selectedTask = computed<TaskDraft | undefined>(() =>
  tasks.value.find((task) => task.key === selectedTaskKey.value) ?? tasks.value[0]);

function scoreText(value?: number | null): string {
  return value == null ? '—' : Number(value).toFixed(4);
}

function canManageRows(item: ItemDraft): boolean {
  if (item.gitem.dynamicadd !== '1' || item.channel.kind === 'dyn' || item.channel.readOnly) {
    return false;
  }
  //共填动态行是组级注册表，仅第一通道（对齐评价期 canManageDyn）可增删调序
  if (item.channel.kind === 'shared') {
    return taskOf(item)?.firstChannel === true;
  }
  const unit = unitOf(item);
  // 与原评价表单一致：锁行镜像单元的行数跟随前排源，校准中也不能自行增删调序。
  return !(unit?.showRowLock && unit.showUnits?.length);
}

/** item 归属任务（共填通道卡的 firstChannel/宇宙等挂在任务上）。 */
function taskOf(item: ItemDraft): TaskDraft | undefined {
  return drafts.value.find((task) => task.items.includes(item));
}

/** 共填行 modjson 解析缓存：shared row id → valuekey → 最后修改痕迹。 */
const sharedModById = computed(() => {
  const map = new Map<string, Record<string, SharedModMark>>();
  for (const row of props.view.sharedRows) {
    if (!row.modjson) { continue; }
    try {
      map.set(row.id, JSON.parse(row.modjson) as Record<string, SharedModMark>);
    } catch {
      //坏痕迹不阻塞工作台，与评价期快照校验的容错口径分开（痕迹仅展示用途）
    }
  }
  return map;
});
function taskKindLabel(task: TaskDraft): string {
  return task.kind === 'score' ? '评分' : task.kind === 'shared' ? '共填' : '动态行';
}
function selectTask(task: TaskDraft) {
  selectedTaskKey.value = task.key;
}
function unitOf(item: ItemDraft) {
  return props.view.scheme.units.find((unit) => unit.id === item.channel.unitId);
}
function valueDefs(item: ItemDraft): CalibrationValueDef[] {
  //共填通道：白名单由后端 sharedChannels 宇宙投影到 item（null=全可评），与评价期共填窗同尺
  if (item.channel.kind === 'shared') {
    const all = item.gitem.values ?? [];
    return item.writableValueKeys == null ? all
      : all.filter((def) => item.writableValueKeys!.has(def.valuekey));
  }
  if (item.channel.kind !== 'score') { return item.gitem.values ?? []; }
  const unit = unitOf(item);
  if (!unit?.ratablejson) { return item.gitem.values ?? []; }
  try {
    const parsed = JSON.parse(unit.ratablejson) as Record<string, { values?: string[] }>;
    if (!Object.prototype.hasOwnProperty.call(parsed, item.gitem.id)) { return item.gitem.values ?? []; }
    const allowed = new Set(parsed[item.gitem.id]?.values ?? []);
    return (item.gitem.values ?? []).filter((def) => allowed.has(def.valuekey));
  } catch {
    return item.gitem.values ?? [];
  }
}
function sourceItemOf(item: ItemDraft, predicate: (candidate: ItemDraft) => boolean): ItemDraft | undefined {
  for (const task of drafts.value) {
    const source = task.items.find((candidate) => candidate.gitem.id === item.gitem.id && predicate(candidate));
    if (source) { return source; }
  }
  return undefined;
}
/**
 * 前排字段级回显（与实时评价 SchemeViewAssembler 的 echoUnits 同口径）：
 * 仅评分任务、本单元 showUnits 指向的同组源单元、且 showValues 白名单放行的字段才回显。
 * 动态/静态指标一视同仁：各单元动态行是各自独立的记录（ID 不同），只能按行号与源单元自有行对齐，
 * 不再追加整行回显——本任务只保留自己的行，前排值以同一卡片左侧灰文呈现，右边仍是本单元录入槽。
 * 源单元在本窗必须已有评分票（即左侧已有其任务卡）才回显；零票单元的“代补票”是另一切片，不凭空铺行。
 */
function echoGroups(item: ItemDraft): EchoGroup[] {
  //共填只读展示槽：值是同张共填表的合并当前值，不归属当前通道——固定源名与评价期共填窗
  //SHOW_ONLY_SOURCE 同尺（真实填写人由值后的 mod 痕迹表达，不冠当前卡名误导归属）
  if (item.channel.kind === 'shared') {
    if (!item.showOnlyValueKeys.size) { return []; }
    const defs = (item.gitem.values ?? []).filter((def) => item.showOnlyValueKeys.has(def.valuekey));
    return defs.length ? [{ unitName: SHARED_SHOW_ONLY_SOURCE, values: defs }] : [];
  }
  if (item.channel.kind !== 'score') { return []; }
  const unit = unitOf(item);
  if (!unit?.showUnits?.length) { return []; }
  const allowed = new Set(unit.showValues?.[item.gitem.id] ?? []);
  if (!allowed.size) { return []; }
  const defs = (item.gitem.values ?? []).filter((def) => allowed.has(def.valuekey));
  if (!defs.length) { return []; }
  return unit.showUnits.flatMap((unitKey) => {
    const sourceUnit = props.view.scheme.units.find((candidate) =>
      candidate.groupId === item.gitem.groupId && candidate.unitkey === unitKey);
    if (!sourceUnit) { return []; }
    const source = sourceScoreItemOf(item, sourceUnit.name);
    return source
      ? [{ unitName: sourceUnit.name, evaltype: sourceUnit.evaltype, values: defs }]
      : [];
  });
}
/** 按回显源单元名定位同指标的源评分项（同评价组内单元名唯一；匿名多通道各自独立成卡，不走前排回显）。 */
function sourceScoreItemOf(item: ItemDraft, sourceUnitName: string): ItemDraft | undefined {
  const sourceUnit = props.view.scheme.units.find((candidate) =>
    candidate.groupId === item.gitem.groupId && candidate.name === sourceUnitName);
  if (!sourceUnit) { return undefined; }
  return sourceItemOf(item, (candidate) =>
    candidate.channel.kind === 'score' && candidate.channel.unitId === sourceUnit.id);
}
function channelViewOnly(item: ItemDraft): boolean {
  return valueDefs(item).length === 0 && echoGroups(item).length > 0;
}
function echoTextFor(item: ItemDraft) {
  // 公共组件回传的第一参数是回显源单元名（EchoGroup.unitName），不是任务键
  return (sourceUnitName: string, valuekey: string, rowIdx: number): string => {
    const def = item.gitem.values.find((candidate) => candidate.valuekey === valuekey);
    if (!def) { return ''; }
    //共填单源：只读槽的值就在本 item 行内（共享数据已按 dynId 播种），附最后修改痕迹
    if (item.channel.kind === 'shared') {
      const text = formatEchoRaw(rawOf(item, rowIdx, valuekey), { ...def, assist: def.assist ?? false });
      if (!text) { return ''; }
      const rowId = item.rows[rowIdx]?.rowId;
      const mark = rowId ? sharedModById.value.get(rowId)?.[valuekey] : undefined;
      const mod = modMarkText(mark);
      return mod ? `${text}（${mod}）` : text;
    }
    const source = sourceScoreItemOf(item, sourceUnitName);
    if (!source) { return ''; }
    // 动态行按行号对齐源单元自有行（与实时评价 echoTextOf 同口径）；静态指标恒单行 rowIdx=0
    return formatEchoRaw(rawOf(source, rowIdx, valuekey), { ...def, assist: def.assist ?? false });
  };
}
function isAttachmentValue(item: ItemDraft, valuekey: string): boolean {
  return item.gitem.values.some((def) => def.valuekey === valuekey && def.valuetype === '7');
}
/** 可写槽下方最后修改人灰文（共填 modjson；环评票无值槽痕迹，恒空串）。 */
function modText(item: ItemDraft, rowIdx: number, valuekey: string): string {
  if (item.channel.kind !== 'shared') { return ''; }
  const rowId = item.rows[rowIdx]?.rowId;
  const mark = rowId ? sharedModById.value.get(rowId)?.[valuekey] : undefined;
  return modMarkText(mark);
}
function rawOf(item: ItemDraft, rowIdx: number, valuekey: string) {
  return item.rows[rowIdx]?.values[valuekey];
}
function slotOf(item: ItemDraft, rowIdx: number, valuekey: string): SlotVal | undefined {
  const def = item.gitem.values.find((value) => value.valuekey === valuekey);
  return def ? toSlotVal(rawOf(item, rowIdx, valuekey), def.valuetype) : undefined;
}
function stateOf(item: ItemDraft, rowIdx: number, valuekey: string) {
  const def = item.gitem.values.find((value) => value.valuekey === valuekey);
  if (!def) { return { filled: false, err: false, text: '' }; }
  return slotStateOf(def, slotOf(item, rowIdx, valuekey),
    (opt) => def.options?.find((option) => option.value === opt)?.label ?? opt);
}
function fieldError(item: ItemDraft, rowIdx: number, valuekey: string): string {
  const def = item.gitem.values.find((value) => value.valuekey === valuekey);
  return def ? stateOf(item, rowIdx, valuekey).err ? '数值超出允许范围' : '' : '';
}

function taskDirty(task: TaskDraft): boolean {
  const deleted = [...deletedDynIds].some((id) => dirtyDynTaskById.get(id) === task.key);
  return deleted || task.items.some((item) => item.rows.some((row) =>
    !!row.rowKey || !!(row.rowId && dirtyValueIds.has(row.rowId))
    || (row.dynId !== 'NONE' && dirtyDynIds.has(row.dynId)
      && dirtyDynTaskById.get(row.dynId) === task.key)));
}
function taskHasError(task: TaskDraft): boolean {
  return task.items.some((item) => item.rows.some((_row, rowIdx) =>
    valueDefs(item).some((def) => stateOf(item, rowIdx, def.valuekey).err)));
}

function setRaw(item: ItemDraft, rowIdx: number, valuekey: string,
  raw: string | number | string[] | null) {
  if (!props.canEdit || item.channel.readOnly) { return; }
  const row = item.rows[rowIdx];
  if (!row) { return; }
  row.values[valuekey] = raw;
  if (row.dynId && row.dynId !== 'NONE' && !deletedDynIds.has(row.dynId)) {
    dirtyDynIds.add(row.dynId);
    dirtyDynTaskById.set(row.dynId, item.channel.taskKey);
  }
  if (row.rowId && !(row.dynId && deletedDynIds.has(row.dynId))) { dirtyValueIds.add(row.rowId); }
  //共填是组级单事实：同指标同 dynId 的其他通道卡共享同一行，编辑任一格全部卡同步展示，
  //只读槽也跟随底层事实变化；脏标记/去重由本卡统一承担，peer 仅同步值不再重复记账
  if (item.channel.kind === 'shared' && row.dynId) {
    for (const task of drafts.value) {
      for (const peer of task.items) {
        if (peer === item || peer.channel.kind !== 'shared' || peer.gitem.id !== item.gitem.id) { continue; }
        const peerRow = peer.rows.find((candidate) => candidate.dynId === row.dynId);
        if (peerRow) { peerRow.values[valuekey] = raw; }
      }
    }
  }
  invalidatePreview();
}
function onValueInput(item: ItemDraft, rowIdx: number, valuekey: string, patch: Partial<SlotVal>) {
  const def = item.gitem.values.find((value) => value.valuekey === valuekey);
  if (!def) { return; }
  const slot: SlotVal = slotOf(item, rowIdx, valuekey) ?? { num: null, opt: '', txt: '', files: [] };
  Object.assign(slot, patch);
  setRaw(item, rowIdx, valuekey, slotValToRaw(slot, def.valuetype));
}
function onSlotClick(item: ItemDraft, rowIdx: number, slotDef: { valuekey: string }, forceReadOnly = false) {
  const def = item.gitem.values.find((value) => value.valuekey === slotDef.valuekey);
  if (!def) { return; }
  slotContext.value = { item, channel: item.channel, rowIdx, valuekey: def.valuekey };
  const current = slotOf(item, rowIdx, def.valuekey) ?? { num: null, opt: '', txt: '', files: [] };
  const form: IndicatorValueForm = {
    valuekey: def.valuekey, name: def.name, valuetype: def.valuetype,
    minval: def.minval, maxval: def.maxval, scale: def.scale, unit: def.unit,
    options: (def.options ?? []).map((option) => ({ ...option, score: option.score ?? null })),
    exnames: def.exnames ?? '', isrequired: def.isrequired ?? (def.assist ? '0' : '1'),
    inputtip: def.inputtip ?? null, validlen: def.validlen ?? null,
  };
  // 附件元数据凭票行 ID 反查 fileMetas；前排回显附件点击时 item 即源任务，取到的自然是源票附件
  const metaRowId = item.rows[rowIdx]?.rowId;
  const kind = item.channel.kind === 'shared' ? 'shared' : 'score';
  const metas = metaRowId ? props.view.fileMetas[kind]?.[metaRowId]?.[def.valuekey] ?? [] : [];
  valueWinRef.value?.openWin(form, current, metas, forceReadOnly || !props.canEdit || item.channel.readOnly);
}
/** 前排回显附件点击（公共件回传源单元名）：定位源评分项后以只读方式打开预览，不回写本任务草稿 */
function onEchoSlotClick(item: ItemDraft, sourceUnitName: string, rowIdx: number, valuekey: string) {
  const source = sourceScoreItemOf(item, sourceUnitName);
  const def = item.gitem.values.find((candidate) => candidate.valuekey === valuekey);
  if (source && def) { onSlotClick(source, rowIdx, def, true); }
}
function onSlotConfirm(valuekey: string, slot: SlotVal) {
  const ctx = slotContext.value;
  if (!ctx || ctx.valuekey !== valuekey) { return; }
  const def = ctx.item.gitem.values.find((value) => value.valuekey === valuekey);
  if (def) { setRaw(ctx.item, ctx.rowIdx, valuekey, slotValToRaw(slot, def.valuetype)); }
}

/** 共评组同指标的其他通道卡：动态行是组级注册表，多卡须共享行序与删除事实（值同步见 setRaw）。 */
function sharedPeerItems(item: ItemDraft): ItemDraft[] {
  if (item.channel.kind !== 'shared') { return []; }
  const peers: ItemDraft[] = [];
  for (const task of drafts.value) {
    for (const peer of task.items) {
      if (peer !== item && peer.channel.kind === 'shared' && peer.gitem.id === item.gitem.id) {
        peers.push(peer);
      }
    }
  }
  return peers;
}
function onAddRow(item: ItemDraft) {
  if (!props.canEdit || !canManageRows(item)) { return; }
  const rowKey = genRowKey();
  // 取现有行最大 sortcode +10，避免撞号或重载后按 sortcode 重排时跳位
  const nextSort = item.rows.reduce((max, r) => Math.max(max, r.sortcode ?? 0), 0) + 10;
  item.rows.push({ key: rowKey, dynId: '', rowKey, sortcode: nextSort,
    values: {}, rowId: '' });
  //锁行镜像联动：镜像单元同指标同步铺空行，行数严格跟随前排（与实时评价 expectedMirrorRows 同语义）。
  //镜像行以 rowKey 挂账，提交时由后端按通道建独立 dynitem+评分票；主管在此行只填自己宇宙内的评分
  for (const mirrorUnit of mirrorUnitsOf(props.view.scheme.units, item)) {
    const mirror = mirrorItemOf(drafts.value, item, mirrorUnit.id);
    if (!mirror) { continue; }
    const mirrorKey = genRowKey();
    const mirrorSort = mirror.rows.reduce((max, r) => Math.max(max, r.sortcode ?? 0), 0) + 10;
    mirror.rows.push({ key: `${mirror.channel.taskKey}|${mirrorKey}`, dynId: '', rowKey: mirrorKey,
      sortcode: mirrorSort, values: {}, rowId: '' });
  }
  invalidatePreview();
}
function onRemoveRow(item: ItemDraft, rowIdx: number) {
  if (!props.canEdit || !canManageRows(item)) { return; }
  const row = item.rows[rowIdx];
  if (!row) { return; }
  ElMessageBox.confirm(`确认删除当前任务的第 ${rowIdx + 1} 行？`,
    '删除动态行', { type: 'warning', confirmButtonText: '确认删除' }).then(() => {
      item.rows.splice(rowIdx, 1);
      if (row.dynId) {
        deletedDynIds.add(row.dynId);
        dirtyDynTaskById.set(row.dynId, item.channel.taskKey);
        dirtyDynIds.delete(row.dynId);
        if (row.rowId) { dirtyValueIds.delete(row.rowId); }
      }
      //锁行镜像联动：同位置镜像行一并移除（含值尾行同样删除，后端级联清其票与附件），
      //保证锁行单元行数始终等于前排；未提交的镜像新行（无 dynId）直接从草稿摘除即可
      for (const mirrorUnit of mirrorUnitsOf(props.view.scheme.units, item)) {
        const mirror = mirrorItemOf(drafts.value, item, mirrorUnit.id);
        const mirrorRow = mirror?.rows[rowIdx];
        if (!mirror || !mirrorRow) { continue; }
        mirror.rows.splice(rowIdx, 1);
        if (mirrorRow.dynId) {
          deletedDynIds.add(mirrorRow.dynId);
          dirtyDynTaskById.set(mirrorRow.dynId, mirror.channel.taskKey);
          dirtyDynIds.delete(mirrorRow.dynId);
          if (mirrorRow.rowId) { dirtyValueIds.delete(mirrorRow.rowId); }
        }
      }
      //共评组：其他通道卡同步摘除同一注册表行；删除账本第一卡已记（Set 同 ID 天然去重），peer 不重复记账
      if (item.channel.kind === 'shared' && row.dynId) {
        for (const peer of sharedPeerItems(item)) {
          const idx = peer.rows.findIndex((r) => r.dynId === row.dynId);
          if (idx >= 0) { peer.rows.splice(idx, 1); }
        }
      }
      invalidatePreview();
    }).catch(() => { /*取消*/ });
}
function onMoveRow(item: ItemDraft, from: number, to: number) {
  if (!props.canEdit || !canManageRows(item) || from === to || !item.rows[from] || !item.rows[to]) { return; }
  const [row] = item.rows.splice(from, 1);
  item.rows.splice(to, 0, row);
  // 行内全是本任务自有行，按新位次重排 sortcode 并标脏，提交时随 dynOps.updated 落库
  item.rows.forEach((r, idx) => {
    r.sortcode = (idx + 1) * 10;
    if (r.dynId && !deletedDynIds.has(r.dynId)) {
      dirtyDynIds.add(r.dynId);
      dirtyDynTaskById.set(r.dynId, item.channel.taskKey);
    }
  });
  //锁行镜像联动：镜像单元同一指标的行做完全相同的位置交换。镜像行整体移动（评分值、票行 ID、
  //dynId 随行走），保证“评分始终评价同一件工作”；主管无调序权，其行序只能由源单元调序带动
  for (const mirrorUnit of mirrorUnitsOf(props.view.scheme.units, item)) {
    const mirror = mirrorItemOf(drafts.value, item, mirrorUnit.id);
    if (!mirror || !mirror.rows[from] || !mirror.rows[to]) { continue; }
    const [mirrorRow] = mirror.rows.splice(from, 1);
    mirror.rows.splice(to, 0, mirrorRow);
    mirror.rows.forEach((r, idx) => {
      r.sortcode = (idx + 1) * 10;
      if (r.dynId && !deletedDynIds.has(r.dynId)) {
        dirtyDynIds.add(r.dynId);
        dirtyDynTaskById.set(r.dynId, mirror.channel.taskKey);
      }
    });
  }
  //共评组：动态行是组级注册表，其他通道卡按 dynId 跟随同一行序与位次；
  //脏标记只由第一通道卡承担（buildPayload 按 taskKey 匹配），peer 仅同步顺序不重复记账
  if (item.channel.kind === 'shared') {
    const order = item.rows.map((r) => r.dynId);
    for (const peer of sharedPeerItems(item)) {
      peer.rows.sort((a, b) => {
        const ia = order.indexOf(a.dynId);
        const ib = order.indexOf(b.dynId);
        return (ia < 0 ? Number.MAX_SAFE_INTEGER : ia) - (ib < 0 ? Number.MAX_SAFE_INTEGER : ib);
      });
      peer.rows.forEach((r, idx) => { r.sortcode = (idx + 1) * 10; });
    }
  }
  invalidatePreview();
}

/** 把组件响应式状态收口成纯函数入参；报文装配逻辑在 perfResultWorkbench.ts。 */
function currentPayload(): CalibrationRequest {
  return buildPayload({
    view: props.view,
    tasks: drafts.value,
    reason: props.reason,
    coef: props.coef,
    deletedDynIds,
    dirtyDynIds,
    dirtyDynTaskById,
    dirtyValueIds,
  });
}
const previewValid = computed(() => !!preview.value
  && (preview.value.validationErrors?.length ?? 0) === 0
  && previewKey.value === fingerprint(currentPayload()));
/** 系数等外壳状态变化时调用，使旧预览失效（指纹已变，提交按钮同步消失）。 */
function invalidatePreview() {
  preview.value = null;
  previewKey.value = '';
}
/** 草稿脏检查（不含系数/原因，那两项由外壳自行判定）。 */
function isDirty(): boolean {
  return dirtyValueIds.size > 0 || dirtyDynIds.size > 0 || deletedDynIds.size > 0
    || drafts.value.some((task) => task.items.some((item) => item.rows.some((row) => row.rowKey)));
}

/** 预览请求序号：关窗改草稿再开窗可能并发多次试算，乱序返回时只认最后一次，旧响应丢弃防过期预览覆盖。 */
let previewRequestSeq = 0;
function doPreview() {
  const seq = ++previewRequestSeq;
  previewing.value = true;
  const body = currentPayload();
  props.api.preview(body).then((data) => {
    if (seq !== previewRequestSeq) { return; }
    preview.value = data;
    previewKey.value = fingerprint(body);
  }).catch((error: Error) => {
    if (seq === previewRequestSeq) { notice.byError(error.message); }
  }).finally(() => {
    if (seq === previewRequestSeq) { previewing.value = false; }
  });
}
/** 打开二级窗：草稿一改动预览就被作废，没有有效预览时开窗自动试算，省一次手动点击。 */
function openPreview() {
  previewWinVisible.value = true;
  if (props.canEdit && !preview.value) {
    doPreview();
  }
}
/** 提交请求在途时禁止关二级窗：成功路径由 doSubmit 直接置 v-model，不走本钩子。 */
function onPreviewWinClose(done: () => void) {
  if (submitting.value) { return; }
  done();
}
function doSubmit() {
  if (!previewValid.value || !preview.value) { return; }
  if (!props.reason.trim()) {
    notice.byError(props.reasonRequiredText);
    return;
  }
  const impactCount = preview.value.impacts.length;
  ElMessageBox.confirm(
    props.submitConfirmMessage?.(impactCount)
      ?? '确认提交本次校准？',
    props.submitConfirmTitle, { type: 'warning', confirmButtonText: '确认提交' }).then(() => {
      submitting.value = true;
      props.api.submit(currentPayload()).then(() => {
        notice.bySuccess(props.submitSuccessText);
        previewWinVisible.value = false;
        emit('saved');
      }).catch((error: Error) => notice.byError(error.message))
        .finally(() => { submitting.value = false; });
    }).catch(() => { /*取消*/ });
}

/** 外壳"保存草稿"等宿主动作取当前草稿报文（与预览/提交同一装配口径，含 expectedInputTimes 锚点）。 */
function getPayload(): CalibrationRequest {
  return currentPayload();
}

/**
 * 申诉宿主导出的草稿请求体回填（buildPayload 的逆操作）：申诉草稿存块、不转正正式输入，
 * 重新打开办案窗时按 DRAFT 快照还原工作台录入态与脏集合。校准宿主不调用，零行为影响。
 * 必须在 view 到达、buildDrafts 完成后调用。
 */
function applyDraftRequest(body: CalibrationRequest): void {
  const scoreById = new Map<string, { item: ItemDraft; row: DraftRow }>();
  //共填是组级单事实：同一 shared row/dynId 在每个通道卡各有一份 row 副本，索引必须一对多，
  //否则后建卡（如领导点评）覆盖先建卡，草稿只回填到只读展示侧、可编辑卡反而空白（真机回归）
  const sharedById = new Map<string, Array<{ item: ItemDraft; row: DraftRow }>>();
  const rowByDyn = new Map<string, Array<{ task: TaskDraft; item: ItemDraft; row: DraftRow }>>();
  for (const task of drafts.value) {
    for (const item of task.items) {
      for (const row of item.rows) {
        if (row.rowId) {
          if (item.channel.kind === 'shared') {
            const list = sharedById.get(row.rowId) ?? [];
            list.push({ item, row });
            sharedById.set(row.rowId, list);
          } else {
            scoreById.set(row.rowId, { item, row });
          }
        }
        if (row.dynId && row.dynId !== 'NONE') {
          const list = rowByDyn.get(row.dynId) ?? [];
          list.push({ task, item, row });
          rowByDyn.set(row.dynId, list);
        }
      }
    }
  }
  //静态票值变更：merge 到对应票行并标脏，办结时重新进 scoreChanges/sharedChanges
  for (const change of body.scoreChanges ?? []) {
    const hit = scoreById.get(change.id);
    if (hit) {
      Object.assign(hit.row.values, change.values);
      dirtyValueIds.add(hit.row.rowId);
      invalidatePreview();
    }
  }
  for (const change of body.sharedChanges ?? []) {
    const hits = sharedById.get(change.id);
    if (hits?.length) {
      //同一共享行的全部通道副本同步草稿值（可写卡回显、只读卡回显同源），脏标记 rowId 为 Set 只记一次
      for (const hit of hits) {
        Object.assign(hit.row.values, change.values);
      }
      dirtyValueIds.add(change.id);
      invalidatePreview();
    }
  }
  //动态行更新：按 dynId 归位，值/位次同步全部通道副本；脏记账归属第一通道卡，与提交口径一致
  for (const upd of body.dynOps?.updated ?? []) {
    const hits = rowByDyn.get(upd.dynId);
    if (hits?.length) {
      for (const hit of hits) {
        Object.assign(hit.row.values, upd.values);
        if (upd.sortcode != null) { hit.row.sortcode = upd.sortcode; }
      }
      const owner = hits.find((h) => h.task.firstChannel) ?? hits[0];
      dirtyDynIds.add(upd.dynId);
      dirtyDynTaskById.set(upd.dynId, owner.item.channel.taskKey);
      invalidatePreview();
    }
  }
  //新增动态行：评分通道按 templateId 精确定位 item，共填按 sharedValue 定位
  for (const add of body.dynOps?.added ?? []) {
    const item = locateItemForAdd(add);
    if (!item) { continue; }
    item.rows.push({
      key: `${item.channel.taskKey}|${add.rowKey}`, dynId: '', rowKey: add.rowKey,
      sortcode: add.sortcode ?? (item.rows.length + 1) * 10, values: { ...add.values }, rowId: '',
    });
    invalidatePreview();
  }
  //删除：从全部承载 item 摘除并登记，提交时级联清票与附件
  for (const dynId of body.dynOps?.deletedIds ?? []) {
    for (const task of drafts.value) {
      for (const item of task.items) {
        const idx = item.rows.findIndex((r) => r.dynId === dynId);
        if (idx >= 0) {
          const [removed] = item.rows.splice(idx, 1);
          deletedDynIds.add(dynId);
          dirtyDynIds.delete(dynId);
          if (removed.rowId) { dirtyValueIds.delete(removed.rowId); }
          invalidatePreview();
        }
      }
    }
  }
  //updated 只改了行对象的 sortcode，数组顺序仍停在 buildDrafts 的正式表旧位次；
  //回填末尾按新位次统一重排（与 buildDrafts 同尺：sortcode 升序、key 兜底），
  //否则保存草稿时的调序重开后丢失（真机回归）。无位次变更的行重排幂等，环评/共填一视同仁。
  for (const task of drafts.value) {
    for (const item of task.items) {
      item.rows.sort((a, b) => a.sortcode - b.sortcode || a.key.localeCompare(b.key));
    }
  }
}

function locateItemForAdd(add: CalibrationRequest['dynOps']['added'][number]): ItemDraft | undefined {
  for (const task of drafts.value) {
    for (const item of task.items) {
      if (item.gitem.groupId !== add.groupId || item.gitem.indkey !== add.indkey) { continue; }
      if (add.channelValues?.length) {
        const templateId = add.channelValues[0]?.templateId;
        if (item.channel.kind === 'score' && item.channel.templateId === templateId) { return item; }
      } else if (item.channel.kind === 'shared') {
        //共填动态行只归第一通道卡（与评价期 canManageDyn 同尺），避免落到无加行权的通道
        if (task.firstChannel) { return item; }
      }
    }
  }
  return undefined;
}

defineExpose({
  openPreview, invalidatePreview, isDirty, getPayload, applyDraftRequest,
  isSubmitting: () => submitting.value,
});
</script>

<style>
/* 工作台与预览弹窗样式统一 prw- 前缀：组件被两个宿主复用且弹窗 teleport 到 body，
   全局类名必须唯一，避免与校准窗 pcal- 或将来申诉窗样式互串。 */
.prw-workspace { display: grid; flex: 1 1 auto; grid-template-columns: 230px minmax(0, 1fr); gap: 14px; align-items: stretch; min-height: 0; }
/*grid item 默认 min-height:auto 会被内容撑破剩余高度，必须显式归 0，内部内滚才生效（左栏同理）。*/
.prw-task-nav { display: flex; flex-direction: column; min-width: 0; min-height: 0; padding: 8px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-fill-color-light); overflow: hidden; }
.prw-coef-divider { flex: none; margin: 9px 1px; border-top: 1px solid var(--el-border-color-lighter); }
.prw-task-nav__head { display: flex; align-items: center; justify-content: space-between; padding: 2px 3px 8px; color: var(--el-text-color-regular); font-size: 13px; font-weight: 600; }
.prw-task-nav__count { min-width: 22px; padding: 1px 6px; border-radius: 10px; background: var(--el-fill-color); color: var(--el-text-color-secondary); font-size: 12px; font-weight: 400; text-align: center; }
.prw-task-list { flex: 1 1 auto; min-height: 0; display: flex; flex-direction: column; gap: 6px; overflow-y: auto; padding-right: 2px; }
.prw-task-card { display: block; width: 100%; min-width: 0; padding: 8px 9px; border: 1px solid var(--el-border-color-lighter); border-left: 3px solid transparent; border-radius: 6px; background: #fff; color: var(--el-text-color-primary); font: inherit; text-align: left; cursor: pointer; transition: border-color .15s, background-color .15s; }
.prw-task-card:hover { border-color: var(--el-color-primary-light-5); }
.prw-task-card.is-active { border-color: var(--el-color-primary-light-5); border-left-color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.prw-task-card__title, .prw-task-card__meta { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.prw-task-card__title { font-size: 13px; font-weight: 600; line-height: 20px; }
.prw-task-card__meta { margin-top: 2px; color: var(--el-text-color-secondary); font-size: 11.5px; line-height: 18px; }
.prw-task-card__states { display: flex; flex-wrap: wrap; gap: 4px 9px; margin-top: 5px; }
.prw-task-card__states:empty { display: none; }
.prw-task-state { font-size: 11px; line-height: 16px; }
.prw-task-state--readonly { color: var(--el-text-color-placeholder); }
.prw-task-state--dirty { color: var(--el-color-warning-dark-2); }
.prw-task-state--error { color: var(--el-danger); }
.prw-task-form { display: flex; flex-direction: column; min-width: 0; min-height: 0; height: 100%; }
.prw-task-form__head { flex: none; display: flex; align-items: center; gap: 8px; min-width: 0; margin: 0 0 10px; padding: 0 2px; }
.prw-task-form__identity { display: flex; flex: 1; flex-direction: column; min-width: 0; }
.prw-task-form__title { overflow: hidden; color: var(--el-text-color-primary); font-size: 15px; font-weight: 600; line-height: 22px; text-overflow: ellipsis; white-space: nowrap; }
.prw-task-form__subtitle { color: var(--el-text-color-secondary); font-size: 12px; line-height: 18px; }
/*右栏只有表单区滚动：任务标题行固定在顶部，长表单不把标题带走。*/
.prw-task-form__body { flex: 1 1 auto; min-width: 0; min-height: 0; overflow-y: auto; padding: 2px 4px 2px 2px; }
.prw-empty { color: var(--el-text-color-secondary); padding: 16px 0; text-align: center; }
.prw-preview-dialog .prw-alert { margin-bottom: 12px; }
/* KPI 结果卡行：对齐「我的考核结果」窗视觉语言（主卡品牌蓝渐变，余卡白底软图标），
   替代原 el-descriptions 四格条，让试算总分与等次一眼可见。
   弹窗 teleport 到 body 且本样式块非 scoped，统一挂 .prw-preview-dialog 限定，类名保持 prw- 全局唯一。 */
.prw-preview-dialog .prw-kpi-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin: 12px 0;
}
.prw-preview-dialog .prw-kpi {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 16px;
  /*白卡在白底外层上靠浅蓝描边+柔和下投影浮起，尺寸参数与结果窗 mr-kpi 同尺*/
  border: 1px solid rgba(214, 226, 242, 0.75);
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 4px 18px -12px rgba(31, 58, 104, 0.25);
}
.prw-preview-dialog .prw-kpi-lead {
  color: #fff;
  border-color: transparent;
  background: linear-gradient(135deg, #4D70CE 0%, #2B4A9C 100%);
  box-shadow: 0 12px 26px -12px rgba(52, 89, 188, 0.55);
}
.prw-preview-dialog .prw-kpi-ico {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, 0.18);
  color: #fff;
  font-size: 19px;
}
.prw-preview-dialog .prw-kpi-ico.ico-soft {
  background: var(--perf-bg, #eef2fc);
  color: #4D70CE;
}
.prw-preview-dialog .prw-kpi-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.prw-preview-dialog .prw-kpi-name {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.prw-preview-dialog .prw-kpi-lead .prw-kpi-name { color: rgba(255, 255, 255, 0.78); }
.prw-preview-dialog .prw-kpi-num {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
  color: var(--el-text-color-primary);
  /*等宽数字直接内置，不依赖门户 .tnum（后台控制台无该类），分数变动时数字不抖位*/
  font-variant-numeric: tabular-nums;
  font-feature-settings: "tnum";
  letter-spacing: -0.015em;
}
.prw-preview-dialog .prw-kpi-lead .prw-kpi-num { color: #fff; }
.prw-preview-dialog .prw-kpi-num small { font-size: 13px; font-weight: 500; }
.prw-preview-dialog .prw-kpi-val {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
}
/* 卡片前后变化行：白卡用橙色表达"有变动"，不做好坏判断；蓝主卡上换浅橙；
   只有总分差值徽章使用绿涨红跌（数值增减语义明确） */
.prw-preview-dialog .prw-kpi-delta {
  /*弹性换行：蓝主卡变化行（前后值+差值徽章）在窄 body 里一行放不下时，徽章整体掉第二行，
    禁止 nowrap 把内容顶出卡片（真机回归）；白卡内容短（D → D）不受影响仍单行*/
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  column-gap: 6px;
  row-gap: 2px;
  margin-top: 3px;
  font-size: 11.5px;
  line-height: 1.4;
  color: var(--el-text-color-secondary);
  font-variant-numeric: tabular-nums;
  font-feature-settings: "tnum";
}
.prw-preview-dialog .prw-kpi-lead .prw-kpi-delta { color: rgba(255, 255, 255, 0.75); }
.prw-preview-dialog .prw-kpi-delta.is-changed {
  color: var(--el-color-warning-dark-2);
  font-weight: 600;
}
.prw-preview-dialog .prw-kpi-lead .prw-kpi-delta.is-changed { color: #ffd596; }
.prw-kpi-badge {
  flex: none;
  font-style: normal;
  padding: 0 7px;
  border-radius: 10px;
  font-size: 11px;
  font-weight: 700;
  line-height: 17px;
}
.prw-kpi-badge--up {
  background: rgba(103, 194, 158, 0.22);
  color: #b6efd9;
}
.prw-kpi-badge--down {
  background: rgba(245, 108, 108, 0.24);
  color: #ffc6c6;
}
.prw-preview-dialog .prw-preview-loading { min-height: 180px; }
.prw-preview-dialog .prw-timeline { margin-top: 16px; }
.prw-preview-dialog .prw-subhead { font-weight: 600; margin-bottom: 8px; }
.prw-preview-dialog .prw-muted, .prw-preview-dialog .prw-submit-tip { color: var(--el-text-color-secondary); font-size: 13px; }
.prw-preview-dialog .prw-submit-tip { margin-top: 8px; }
.prw-preview-dialog .prw-footer { display: flex; justify-content: flex-end; gap: 8px; }
@media (max-width: 900px) {
  .prw-workspace { grid-template-columns: 200px minmax(0, 1fr); gap: 10px; }
  .prw-preview-dialog .prw-kpi-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
/*手机门户档：KPI 卡留白/字号收紧，两列栅格保留*/
@media (max-width: 639px) {
  .prw-preview-dialog .prw-kpi-row { gap: 8px; }
  .prw-preview-dialog .prw-kpi { gap: 8px; padding: 10px 12px; border-radius: 12px; }
  .prw-preview-dialog .prw-kpi-ico { width: 32px; height: 32px; font-size: 16px; }
  .prw-preview-dialog .prw-kpi-num { font-size: 19px; }
}
@media (max-width: 720px) {
  /*窄屏上下堆叠并回到自然文档流：仅最外层滚动，避免两栏各自钉高或内容被裁。*/
  .prw-workspace { grid-template-columns: 1fr; height: auto; }
  .prw-task-nav { height: auto; overflow: visible; }
  .prw-task-list { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); max-height: 220px; }
  .prw-task-form { height: auto; }
  .prw-task-form__body { overflow: visible; }
}
</style>
