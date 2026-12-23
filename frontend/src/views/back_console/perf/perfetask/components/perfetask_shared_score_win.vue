<template>
  <!--F7-S3 刀7 共评组共填大窗（员工填写/历史回看 + 管理员只读同构）：
      数据双通道=共填视图（合并当前值/痕迹/附件/宇宙/动态注册表）+ 老 scheme 结构面（不挑组型）。
      与环评评分窗的本质差异：全组共填一张当前值表，本通道只写宇宙内值槽，无撤回、无 etag、
      动态行仅第一位评价人可增删；提交后本人只读，修改走管理员重开。-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="min(1080px, calc(100vw - 16px))"
    :show-save="false" dialog-max-height="calc(100vh - 200px)"
    :close-on-click-modal="false" :before-close="onBeforeClose">
    <div v-loading="loading" class="psw-body">
      <template v-if="view && scheme">
        <!--================ 分区1：任务信息与状态 =================-->
        <Farm_dialog_section>
          <template #title>
            <span>评价任务信息</span>
            <!--标题右侧操作区：组类型标签打头，动态行增删权标识（仅第一位评价人）+过程数据入口，容器统一靠右与间距-->
            <span class="psw-title-actions">
              <!--本窗仅共评组任务可入，类型标签固定「共评」青标，与 029 列表「组类型」列同色-->
              <el-tag size="small" effect="plain" class="psw-type-tag psw-type-tag--shared">共评</el-tag>
              <el-tag v-if="view.canManageDyn" size="small" type="primary" effect="plain"
                title="本通道为组内第一位评价人，可新增/删除动态行；其他通道只能填写值">
                动态行管理通道
              </el-tag>
              <el-tooltip v-if="!adminView && hostRow?.ANONYMOUS !== '1'" placement="top"
                content="查看被评人考核期内的过程沟通与关键事件（只读）">
                <el-button type="primary" size="small" class="psw-process-btn" icon="ChatLineSquare"
                  @click="processDrawerOpen = true">过程数据</el-button>
              </el-tooltip>
            </span>
          </template>
          <!--人物横幅（与环评评分窗同件）：头像走 view.objkey 富化字段，无 objkey 时降级默认头像/首字；
              组类型「共评」青标在上方标题右侧操作区（过程数据按钮旁）-->
          <PerfPersonBanner :objkey="view?.objkey" :objname="displayObjName"
            :project-name="scheme?.projectName"
            :cycle-name="displayCycleName" :group-name="displayGroupName"
            :unit-name="displayUnitName" />
          <div class="psw-tags">
            <el-tag v-if="adminView" size="small" type="info" effect="plain">管理员只读</el-tag>
            <el-tag v-else-if="view.tstate === '2'" size="small" type="success" effect="plain">已提交·只读</el-tag>
            <el-tag v-else-if="view.tstate === '4'" size="small" type="danger" effect="plain">已关闭·只读</el-tag>
            <el-tag v-if="view.reopenflag === '1' && view.tstate === '1'" size="small" type="warning"
              effect="plain">补评/返工</el-tag>
          </div>
          <!--定格：末窗关闭/强停/人工关闭后共评行 FROZEN=1，整窗只读-->
          <el-alert v-if="view.frozen" type="warning" :closable="false" show-icon class="psw-alert"
            title="本组共评内容已定格，当前只读；如需补改请联系管理员走重开通道" />
          <!--待评但窗口不可写的两种态-->
          <el-alert v-if="view.tstate === '1' && view.wstate === '1'" type="info" :closable="false"
            show-icon class="psw-alert" title="评价窗口尚未开放，当前内容只读" />
          <el-alert v-if="view.tstate === '1' && view.wstate === '3' && view.reopenflag !== '1'"
            type="info" :closable="false" show-icon class="psw-alert"
            title="评价窗口已关闭，当前内容只读；如需修改请联系管理员重开" />
        </Farm_dialog_section>

        <!--================ 分区2：评价指标（perf_row_form 第五宿主） =================-->
        <Farm_dialog_section title="评价指标">
          <el-alert type="info" :closable="false" class="psw-alert"
            title="全组共填一张表：仅本通道负责的值槽可编辑，其余只读；值槽下方显示最后修改人与时间。" />
          <el-alert v-if="hasDynamicGitem && !view.canManageDyn" type="info" :closable="false"
            class="psw-alert" title="动态行由排第一位的评价人通道负责增删，本通道只填写值。" />
          <template v-for="d in drafts" :key="d.gitem.gitemId">
            <Perf_row_form :name="d.gitem.indname || d.gitem.gitemId" :indkey="d.gitem.indkey || ''"
              :tip-html="d.gitem.tipHtml || ''" :view-only="cardViewOnly(d)" :disabled="!canWrite"
              :values="rowValueDefs(d)" :order-values="d.gitem.values"
              :rows="d.rows" :dynamic="d.gitem.dynamicadd === '1'" :lock-rows="cardLockRows(d)"
              empty-text="（本通道对此指标无槽位权限）"
              :dynamic-empty-text="dynamicEmptyTextOf(d)" :placeholder-of="slotPlaceholderOf"
              :model-of="(vk, ri) => d.rows[ri]?.[vk]"
              :options-of="(def) => optionsOf(d.gitem, def.valuekey)"
              :state-of="(vk, ri) => stateOf(d, vk, ri)"
              :echo-groups="echoGroups(d)" :echo-text-of="echoTextOf(d)"
              :error-of="(vk, ri) => fieldError(d, vk, ri)"
              :mod-of="(vk, ri) => modText(d, vk, ri)"
              :system-slot-of="(vk, ri) => isSystemSlot(d, vk, ri)"
              @value-input="(val, ri, patch) => onValueInput(d, val, ri, patch)"
              @slot-click="(val, ri) => onSlotClick(d, val, ri)"
              @add-row="onAddRow(d)" @remove-row="(ri) => onRemoveRow(d, ri)"
              @move-row="(from, to) => onMoveRow(d, from, to)">
              <template #name-tail>
                <el-tag v-if="d.gitem.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
              </template>
              <!--只读展示槽接管：附件型渲染可点文件链接（槽位行内），其余走默认文本-->
              <template #echo-value="{ valuekey, rowIdx, text }">
                <template v-if="isReadonlyAttachment(d, valuekey)">
                  <span class="psw-echo-files">
                    <el-link v-for="f in fileMetasOf(d, valuekey, rowIdx)" :key="f.id" type="primary"
                      underline="never" @click="openReadonlyAttachment(d, valuekey, rowIdx)">
                      <el-icon class="psw-echo-file-icon"><Paperclip /></el-icon>{{ f.title || f.filename }}
                    </el-link>
                    <span v-if="!fileMetasOf(d, valuekey, rowIdx).length">—</span>
                  </span>
                </template>
                <span>{{ text || '—' }}</span>
              </template>
            </Perf_row_form>
          </template>
          <el-empty v-if="!drafts.length" description="本组没有可评指标（或组内尚未挂接指标）"
            :image-size="70" />
        </Farm_dialog_section>
      </template>
    </div>
    <template #footer>
      <div class="psw-footer">
        <!--三出口同尺：底部关闭也走 before-close 脏检查（无脏数据内部 done 秒关，与原直关等价）-->
        <el-button @click="onBeforeClose(() => (visible = false))">关 闭</el-button>
        <!--共评无撤回端点：提交后本人只读，修改走管理员重开；只读/定格/管理员模式不出写按钮-->
        <template v-if="canWrite">
          <el-button type="primary" plain :loading="saving" @click="saveShared">保 存</el-button>
          <el-button type="success" :loading="submitting" @click="onSubmit">提 交</el-button>
        </template>
      </div>
    </template>
    <!--单值紧凑录入窗（长文本/多选项/附件点槽；附件走 094 上传，与环评评分窗同件）-->
    <PerfindicatorPreviewValueWin ref="valueWinRef" @confirm="onSlotConfirm" />
    <!--过程数据只读抽屉（过程沟通+关键事件，与环评评分窗共用）-->
    <Perfprocess_view_drawer v-model="processDrawerOpen" :etask-id="view?.etaskId ?? ''"
      :person-name="displayObjName" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue';
import { onBeforeRouteLeave } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perf_row_form from '@/views/back_console/perf/components/perf_row_form.vue';
import PerfPersonBanner from '@/views/back_console/perf/components/perf_person_banner.vue';
import PerfindicatorPreviewValueWin
  from '@/views/back_console/perf/perfindicator/components/perfindicator_preview_value_win.vue';
import Perfprocess_view_drawer
  from '@/views/back_console/perf/perfprocess/components/perfprocess_view_drawer.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { IndicatorValueForm } from '@/views/back_console/perf/perfindicator/utils/perfindicator';
import { slotStateOf, slotPlaceholderOf, type SlotVal } from '@/views/back_console/perf/utils/perfslot';
import {
  ETASK_API, echoTextOf as formatEchoRaw, genRowKey, slotValToRaw,
  type AttachmentView, type EtaskRow, type SchemeGitem, type SchemeValue, type SchemeView,
} from '../utils/perfetask';
import {
  SHARED_API, buildSharedDrafts, buildSharedSaveDto, isSharedRequiredSlot, isShowOnlySlot,
  isSystemMark, isWritableSlot, modMarkText,
  type SharedGitemDraft, type SharedRowView, type SharedView,
} from '../utils/perfshared';

/** perf_row_form 值定义最小面（与环评评分窗同构；isrequired 按共评 N20 口径宿主补） */
interface RowValueDef {
  valuekey: string;
  name: string;
  valuetype: string;
  isrequired?: string | null;
  assist?: boolean;
  scale?: number | null;
  minval?: number | null;
  maxval?: number | null;
  unit?: string | null;
  validlen?: number | null;
  inputtip?: string | null;
  exnames?: string | null;
}

/** 只读展示槽在 perf_row_form 回显列组里的固定源名（值=同张共填表的合并当前值） */
const SHOW_ONLY_SOURCE = '只读展示';

const props = defineProps<{ modelValue: boolean }>();
const emit = defineEmits<{
  'update:modelValue': [boolean];
  /** 保存/提交成功后通知列表刷新（计数与行态） */
  changed: [];
}>();
const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const loading = ref(false);
const adminView = ref(false);
/** 列表宿主行（提供被评人/周期/组名等展示名，共填视图本身不带这些列） */
const hostRow = ref<EtaskRow | null>(null);
/** 管理面 /query 不富化姓名，由宿主解析后显式覆盖 */
const objNameOverride = ref('');
/** 管理面周期/组名同样不富化（admin-view 仅回 ID），宿主用名称映射显式覆盖 */
const cycleNameOverride = ref('');
const groupNameOverride = ref('');
const view = ref<SharedView | null>(null);
const scheme = ref<SchemeView | null>(null);
const drafts = ref<SharedGitemDraft[]>([]);
/** 脏标志单一来源：录入/行增删置 true，保存成功或重新取视图置 false */
const dirty = ref(false);
const saving = ref(false);
const submitting = ref(false);
/** 必填红字仅在首次提交尝试后显示；越界类错误实时显示 */
const submitAttempted = ref(false);
/** 会话内已删的已存动态行 ID（保存成功随视图重载清空） */
const deletedDynIds = ref<string[]>([]);
const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();
/** 过程数据抽屉（与环评评分窗同一组件） */
const processDrawerOpen = ref(false);
const pending = ref<{ gitemId: string; valuekey: string; rowIdx: number }>({
  gitemId: '', valuekey: '', rowIdx: -1,
});

const winTitle = computed(() => {
  const name = displayObjName.value;
  //与环评评分窗同构：管理员恒"管理员查看"，待评显"评分"，已交/已关历史态显"查看"；
  //组类型语义由列表"组类型"列与窗内共评提示承担，标题不再用独立措辞
  if (adminView.value) {
    return `管理员查看：${name}`;
  }
  return view.value && view.value.tstate === '1' ? `评分：${name}` : `查看：${name}`;
});

const displayObjName = computed(() =>
  objNameOverride.value || hostRow.value?.OBJNAME || hostRow.value?.SHEETID || '—');
const displayCycleName = computed(() =>
  cycleNameOverride.value || hostRow.value?.CYCLENAME || view.value?.cycleId || '—');
const displayGroupName = computed(() =>
  groupNameOverride.value || hostRow.value?.GROUPNAME || view.value?.groupId || '—');
const displayUnitName = computed(() => view.value?.unitName || view.value?.unitId || '—');

/**
 * 可写谓词（与服务端三闸同尺子的 UI 投影）：非管理员、任务待评、未定格、
 * 窗口开着（WSTATE=2）或关窗重开特许（REOPENFLAG=1）。服务端共同锁兜底，不仅靠本标记。
 */
const canWrite = computed(() => {
  const v = view.value;
  if (adminView.value || !v || v.readonly || v.frozen) {
    return false;
  }
  return v.wstate === '2' || (v.wstate === '3' && v.reopenflag === '1');
});

const hasDynamicGitem = computed(() => drafts.value.some((d) => d.gitem.dynamicadd === '1'));

/*------------------------------ 打开取数：共填视图+结构面并行 ------------------------------*/

const openWin = async (row: EtaskRow, asAdmin = false, objName = '',
  groupName = '', cycleName = ''): Promise<void> => {
  adminView.value = asAdmin;
  hostRow.value = row;
  objNameOverride.value = objName;
  groupNameOverride.value = groupName;
  cycleNameOverride.value = cycleName;
  visible.value = true;
  loading.value = true;
  view.value = null;
  scheme.value = null;
  drafts.value = [];
  dirty.value = false;
  submitAttempted.value = false;
  deletedDynIds.value = [];
  try {
    const viewApi = asAdmin ? SHARED_API.adminView(row.ID) : SHARED_API.view(row.ID);
    const schemeApi = asAdmin ? ETASK_API.adminScheme(row.ID) : ETASK_API.scheme(row.ID);
    const [vResp, sResp] = await Promise.all([
      farm2Request.submit(viewApi, RequestTypeEnum.get, undefined),
      farm2Request.submit(schemeApi, RequestTypeEnum.get, undefined),
    ]);
    view.value = (vResp as DataResponse).data as SharedView;
    scheme.value = (sResp as DataResponse).data as SchemeView;
    drafts.value = buildSharedDrafts(scheme.value, view.value);
  } catch (e) {
    notice.byError((e as Error).message);
    visible.value = false;
  } finally {
    loading.value = false;
  }
};
/** P6-4 门户挂载：切视图不触发路由守卫，适配层据此做切视图脏检查（路由离开仍走 onBeforeRouteLeave） */
defineExpose({ openWin, isDirty: () => dirty.value });

/*------------------------------ 宇宙三态/必填红星/锁行 ------------------------------*/

const writableDefs = (g: SchemeGitem): SchemeValue[] => {
  const v = view.value;
  if (!v) {
    return [];
  }
  return g.values.filter((d) => isWritableSlot(v, g.gitemId, d.valuekey));
};

/** 只读展示槽：SHOWVALUEJSON 内且非本通道可写（可写重叠不重复灰显） */
const showOnlyDefs = (g: SchemeGitem): SchemeValue[] => {
  const v = view.value;
  if (!v) {
    return [];
  }
  return g.values.filter((d) => isShowOnlySlot(v, g.gitemId, d.valuekey));
};

/** 红星口径=服务端 N20：可写、非佐证、数字(3)/单选(11)才必填；文本/日期/附件不卡提交 */
const toRowValueDef = (gitemId: string, v: SchemeValue): RowValueDef => ({
  valuekey: v.valuekey,
  name: v.name,
  valuetype: v.valuetype,
  isrequired: view.value && isSharedRequiredSlot(view.value, gitemId, v) ? '1' : '0',
  assist: v.assist,
  scale: v.scale,
  minval: v.minval,
  maxval: v.maxval,
  unit: v.unit,
  validlen: v.validlen,
  inputtip: v.inputtip,
  exnames: v.exnames,
});

const rowValueDefs = (d: SharedGitemDraft): RowValueDef[] =>
  writableDefs(d.gitem).map((v) => toRowValueDef(d.gitem.gitemId, v));

/** 只看不填=本通道在该挂接上没有任何可写槽（宇宙空集/纯展示挂接） */
const cardViewOnly = (d: SharedGitemDraft): boolean => writableDefs(d.gitem).length === 0;

/** 动态行锁：只读态或非第一位评价人通道时禁增删（服务端 canManageDyn 同尺硬拒） */
const cardLockRows = (d: SharedGitemDraft): boolean =>
  d.gitem.dynamicadd === '1' && (!canWrite.value || !view.value?.canManageDyn);

/**
 * 挂账2：纯动态指标第一位评价人未建行时，后续通道（无加行权）卡体一片空白无解释，
 * 补人话说清"不是故障、在等谁"；第一位通道开窗即自动补本地空行，走不到此分支。
 */
const dynamicEmptyTextOf = (d: SharedGitemDraft): string =>
  d.gitem.dynamicadd === '1' && d.rows.length === 0
    ? '第一位评价人尚未创建评价行，本通道暂无可填内容；待其建行后此处可填写。'
    : '';

/*------------------------------ perf_row_form 回调接线 ------------------------------*/

const optionsOf = (g: SchemeGitem, valuekey: string) => {
  const def = g.values.find((v) => v.valuekey === valuekey);
  return (def?.options || []).map((o) => ({ value: o.value, label: o.label, score: o.score ?? null }));
};

const stateOf = (d: SharedGitemDraft, valuekey: string, rowIdx: number) => {
  const def = d.gitem.values.find((v) => v.valuekey === valuekey);
  if (!def) {
    return { filled: false, err: false, text: '' };
  }
  return slotStateOf(def, d.rows[rowIdx]?.[valuekey],
    (opt) => def.options?.find((o) => o.value === opt)?.label || '');
};

/** 回显列组：固定单源"只读展示"，值取同张共填表的合并当前值（不是他人票快照，N19） */
const echoGroups = (d: SharedGitemDraft) => {
  const defs = showOnlyDefs(d.gitem);
  return defs.length
    ? [{ unitName: SHOW_ONLY_SOURCE, values: defs.map((v) => toRowValueDef(d.gitem.gitemId, v)) }]
    : [];
};

/** 按 dynId 找当前共评行（本地新增行尚无共评行，返 undefined） */
const currentRowView = (d: SharedGitemDraft, rowIdx: number): SharedRowView | undefined => {
  const v = view.value;
  if (!v) {
    return undefined;
  }
  const item = v.items.find((it) => it.gitemId === d.gitem.gitemId);
  const dynId = d.dynIds[rowIdx];
  return item?.rows.find((r) => r.dynId === dynId);
};

const echoTextOf = (d: SharedGitemDraft) =>
  (_source: string, valuekey: string, rowIdx: number): string => {
    const def = d.gitem.values.find((v) => v.valuekey === valuekey);
    const row = currentRowView(d, rowIdx);
    if (!def || !row) {
      return '';
    }
    //附件型只读槽不显示"N 个附件"文本，改由卡片下方可点附件列表承载（支持预览/下载）
    if (def.valuetype === '7') {
      return '';
    }
    const text = formatEchoRaw(row.values[valuekey], def);
    if (!text) {
      return '';
    }
    //只读展示槽同样挂最后修改痕迹（N19：只看当前值+痕迹，不还原来源历史）
    const mod = modMarkText(row.mod?.[valuekey]);
    return mod ? `${text}（${mod}）` : text;
  };

/** 最后修改痕迹灰文（无记录返空串，卡片件不占位） */
const modText = (d: SharedGitemDraft, valuekey: string, rowIdx: number): string =>
  modMarkText(currentRowView(d, rowIdx)?.mod?.[valuekey]);

/** F7-S4：该槽当前是否系统采集值（mod.source=system；人工改存后即转人工、徽章消失） */
const isSystemSlot = (d: SharedGitemDraft, valuekey: string, rowIdx: number): boolean =>
  isSystemMark(currentRowView(d, rowIdx)?.mod?.[valuekey]);

const onValueInput = (d: SharedGitemDraft, val: RowValueDef, rowIdx: number,
  patch: Partial<SlotVal>): void => {
  if (!canWrite.value) {
    return;
  }
  if (!d.rows[rowIdx]) {
    d.rows[rowIdx] = {};
  }
  const cur = d.rows[rowIdx][val.valuekey] || { num: null, opt: '', txt: '' };
  d.rows[rowIdx][val.valuekey] = { ...cur, ...patch };
  dirty.value = true;
};

const onAddRow = (d: SharedGitemDraft): void => {
  if (!canWrite.value || !view.value?.canManageDyn) {
    return;
  }
  d.rows.push({});
  d.dynIds.push('');
  d.rowKeys.push(genRowKey());
  dirty.value = true;
};

const onRemoveRow = (d: SharedGitemDraft, rowIdx: number): void => {
  if (!canWrite.value || !view.value?.canManageDyn) {
    return;
  }
  const dynId = d.dynIds[rowIdx];
  ElMessageBox.confirm('确认删除该行？行内各通道当前值将一并删除。',
    '删除动态行', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
    })
    .then(() => {
      //已存行动态 ID 记账，保存时进 dynOps.deletedIds（级联删共评行+整销附件）；本地新增行直接丢弃
      if (dynId) {
        deletedDynIds.value.push(dynId);
      }
      d.rows.splice(rowIdx, 1);
      d.dynIds.splice(rowIdx, 1);
      d.rowKeys.splice(rowIdx, 1);
      dirty.value = true;
    })
    .catch(() => { /*取消*/ });
};

/**同一函数同步移动当前值、动态行 ID、临时键，所有通道仍按同一 dynId 取行*/
const onMoveRow = (d: SharedGitemDraft, fromIdx: number, toIdx: number): void => {
  if (!canWrite.value || !view.value?.canManageDyn
    || fromIdx < 0 || toIdx < 0 || fromIdx >= d.rows.length || toIdx >= d.rows.length) {
    return;
  }
  const row = d.rows.splice(fromIdx, 1)[0];
  const dynId = d.dynIds.splice(fromIdx, 1)[0];
  const rowKey = d.rowKeys.splice(fromIdx, 1)[0];
  d.rows.splice(toIdx, 0, row);
  d.dynIds.splice(toIdx, 0, dynId);
  d.rowKeys.splice(toIdx, 0, rowKey);
  dirty.value = true;
};

/*------------------------------ 点槽紧凑录入窗 ------------------------------*/

const toIndicatorForm = (gitemId: string, v: SchemeValue): IndicatorValueForm => ({
  valuekey: v.valuekey,
  name: v.name,
  valuetype: v.valuetype,
  minval: v.minval,
  maxval: v.maxval,
  scale: v.scale,
  unit: v.unit,
  options: (v.options || []).map((o) => ({ label: o.label, value: o.value, score: o.score ?? null })),
  exnames: v.exnames ?? '',
  isrequired: view.value && isSharedRequiredSlot(view.value, gitemId, v) ? '1' : '0',
  inputtip: v.inputtip ?? null,
  validlen: v.validlen ?? null,
});

const onSlotClick = (d: SharedGitemDraft, val: RowValueDef, rowIdx: number): void => {
  if (cardViewOnly(d)) {
    return;
  }
  //只读查看：仅附件槽允许点击开只读附件窗（预览/下载），其余录入控件保持禁用
  const readOnly = !canWrite.value;
  if (readOnly && val.valuetype !== '7') {
    return;
  }
  const sd = d.gitem.values.find((v) => v.valuekey === val.valuekey);
  if (!sd) {
    return;
  }
  pending.value = { gitemId: d.gitem.gitemId, valuekey: val.valuekey, rowIdx };
  valueWinRef.value?.openWin(toIndicatorForm(d.gitem.gitemId, sd),
    d.rows[rowIdx]?.[val.valuekey] || { num: null, opt: '', txt: '', files: [] },
    fileMetasOf(d, val.valuekey, rowIdx),
    readOnly);
};

/** 附件回显：当前共评行 fileMetas 按值槽取（动态行按 dynId 对齐，静态行取 NONE） */
const fileMetasOf = (d: SharedGitemDraft, valuekey: string, rowIdx: number): AttachmentView[] =>
  currentRowView(d, rowIdx)?.fileMetas?.[valuekey] ?? [];

/** 只读展示的附件槽判定：附件型且属 SHOWVALUEJSON 展示范围、非本通道可写 */
const isReadonlyAttachment = (d: SharedGitemDraft, valuekey: string): boolean => {
  const v = view.value;
  const def = d.gitem.values.find((x) => x.valuekey === valuekey);
  return !!v && def?.valuetype === '7'
    && isShowOnlySlot(v, d.gitem.gitemId, valuekey);
};

/** 只读附件点击：开紧凑窗只读模式（内部 File_view_win 预览+下载），不回写草稿 */
const openReadonlyAttachment = (
  d: SharedGitemDraft, valuekey: string, rowIdx: number,
): void => {
  const def = d.gitem.values.find((x) => x.valuekey === valuekey);
  const metas = fileMetasOf(d, valuekey, rowIdx);
  if (!def || !metas.length) {
    return;
  }
  const slot: SlotVal = { num: null, opt: '', txt: '', files: metas.map((m) => m.id) };
  valueWinRef.value?.openWin(toIndicatorForm(d.gitem.gitemId, def), slot, metas, true);
};

const onSlotConfirm = (valuekey: string, sv: SlotVal): void => {
  const d = drafts.value.find((x) => x.gitem.gitemId === pending.value.gitemId);
  if (!d) {
    return;
  }
  const ri = pending.value.rowIdx;
  if (!d.rows[ri]) {
    d.rows[ri] = {};
  }
  d.rows[ri][valuekey] = { num: sv.num, opt: sv.opt, txt: sv.txt, files: sv.files ?? [] };
  dirty.value = true;
};

/*============================ 本地校验 + 保存/提交 ============================*/

/** 单行本通道可写槽的非空 raw（空槽不传 key 的语义在载荷装配器内统一处理） */
const rowRawValues = (d: SharedGitemDraft, rowIdx: number): Record<string, string | number | string[]> => {
  const out: Record<string, string | number | string[]> = {};
  for (const def of writableDefs(d.gitem)) {
    const raw = slotValToRaw(d.rows[rowIdx]?.[def.valuekey], def.valuetype);
    if (raw !== null) {
      out[def.valuekey] = raw;
    }
  }
  return out;
};

/** 全空的本地新增行：不进载荷也不产生校验错误 */
const rowIsEmptyNew = (d: SharedGitemDraft, ri: number): boolean =>
  d.gitem.dynamicadd === '1' && !d.dynIds[ri] && Object.keys(rowRawValues(d, ri)).length === 0;

/**
 * 单字段错误文案（''=无错）：数字越界/非法选项实时；必填（仅 3/11 非佐证）首次提交尝试后铺红字。
 * 与服务端 N20 提交闸同尺，文本/日期/附件不参与必填。
 */
const fieldError = (d: SharedGitemDraft, valuekey: string, ri: number): string => {
  const def = writableDefs(d.gitem).find((v) => v.valuekey === valuekey);
  if (!def || cardViewOnly(d) || rowIsEmptyNew(d, ri)) {
    return '';
  }
  const cur = d.rows[ri]?.[valuekey];
  if (def.valuetype === '3' && cur?.num != null) {
    if (def.minval != null && cur.num < def.minval) {
      return `不能低于 ${def.minval}`;
    }
    if (def.maxval != null && cur.num > def.maxval) {
      return `不能超过 ${def.maxval}`;
    }
  }
  if (def.valuetype === '11' && cur?.opt
    && !(def.options || []).some((o) => o.value === cur.opt)) {
    return '选项值不合法';
  }
  if (submitAttempted.value && view.value
    && isSharedRequiredSlot(view.value, d.gitem.gitemId, def)) {
    const empty = def.valuetype === '3' ? cur?.num == null : !cur?.opt;
    if (empty) {
      return def.valuetype === '11' ? `请选择${def.name}` : `请填写${def.name}`;
    }
  }
  return '';
};

const hasFieldErrors = (): boolean => {
  for (const d of drafts.value) {
    if (cardViewOnly(d)) {
      continue;
    }
    for (let ri = 0; ri < d.rows.length; ri++) {
      for (const def of writableDefs(d.gitem)) {
        if (fieldError(d, def.valuekey, ri)) {
          return true;
        }
      }
    }
  }
  return false;
};

/** 保存阻断：只看越界/非法选项（保存允许不完整，必填不拦） */
const hasBlockingErrors = (): boolean => {
  for (const d of drafts.value) {
    if (cardViewOnly(d)) {
      continue;
    }
    for (let ri = 0; ri < d.rows.length; ri++) {
      if (rowIsEmptyNew(d, ri)) {
        continue;
      }
      for (const def of writableDefs(d.gitem)) {
        const cur = d.rows[ri]?.[def.valuekey];
        if (def.valuetype === '3' && cur?.num != null) {
          if ((def.minval != null && cur.num < def.minval)
            || (def.maxval != null && cur.num > def.maxval)) {
            return true;
          }
        }
        if (def.valuetype === '11' && cur?.opt
          && !(def.options || []).some((o) => o.value === cur.opt)) {
          return true;
        }
      }
    }
  }
  return false;
};

const scrollFirstError = (): void => {
  nextTick(() => {
    document.querySelector('.gp-card__err')?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
};

/** 保存后重取共填视图：刷合并当前值/痕迹/附件/动态行真实 ID（结构面周期内不可变不重拉） */
const reloadAfterSave = async (): Promise<void> => {
  const id = view.value!.etaskId;
  const api = adminView.value ? SHARED_API.adminView(id) : SHARED_API.view(id);
  const resp = await farm2Request.submit(api, RequestTypeEnum.get, undefined);
  view.value = (resp as DataResponse).data as SharedView;
  drafts.value = buildSharedDrafts(scheme.value!, view.value);
  deletedDynIds.value = [];
  dirty.value = false;
  submitAttempted.value = false;
};

const saveShared = async (): Promise<void> => {
  if (!view.value || saving.value) {
    return;
  }
  if (hasBlockingErrors()) {
    scrollFirstError();
    return;
  }
  saving.value = true;
  try {
    const dto = buildSharedSaveDto(view.value, drafts.value, deletedDynIds.value);
    await farm2Request.submit(SHARED_API.save(view.value.etaskId),
      RequestTypeEnum.post, saving, dto);
    await reloadAfterSave();
    notice.bySuccess('共填内容已保存');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    saving.value = false;
  }
};

const onSubmit = async (): Promise<void> => {
  if (!view.value || submitting.value) {
    return;
  }
  submitAttempted.value = true;
  if (hasFieldErrors()) {
    scrollFirstError();
    return;
  }
  try {
    await ElMessageBox.confirm(
      '提交后本人将不能再修改，确认提交？',
      '共填提交确认', {
        type: 'warning',
        confirmButtonText: '确认提交',
        cancelButtonText: '取消',
      });
  } catch {
    return; //取消不提示
  }
  submitting.value = true;
  try {
    const dto = buildSharedSaveDto(view.value, drafts.value, deletedDynIds.value);
    await farm2Request.submit(SHARED_API.submit(view.value.etaskId),
      RequestTypeEnum.post, submitting, dto);
    dirty.value = false;
    submitAttempted.value = false;
    notice.bySuccess('共评任务已提交');
    emit('changed');
    visible.value = false;
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
};

/*---------------- 三层离开拦截（大窗钩子+浏览器 beforeunload+仓内首个路由守卫） ----------------*/

const onBeforeClose = (done: () => void): void => {
  if (!dirty.value) {
    done();
    return;
  }
  //嵌套 ElMessageBox 确认后不依赖 done（包装弹窗+双层 overlay 下 done 时序会被吞，
  //实测点确认不关）：直接置受控 v-model=false，el-dialog 响应 prop 变化确定性关闭
  ElMessageBox.confirm('有未保存的修改，关闭后将丢失。确认关闭？', '离开确认', {
    type: 'warning',
    confirmButtonText: '放弃修改并关闭',
    cancelButtonText: '继续填写',
  }).then(() => { visible.value = false; }).catch(() => { /*留下继续填*/ });
};

const onBeforeUnload = (e: BeforeUnloadEvent): void => {
  if (dirty.value) {
    e.preventDefault();
    e.returnValue = '';
  }
};

onMounted(() => window.addEventListener('beforeunload', onBeforeUnload));
onUnmounted(() => window.removeEventListener('beforeunload', onBeforeUnload));

onBeforeRouteLeave(() => {
  if (!dirty.value) {
    return true;
  }
  return ElMessageBox.confirm('有未保存的修改，离开后将丢失。确认离开？', '离开确认', {
    type: 'warning',
    confirmButtonText: '放弃修改并离开',
    cancelButtonText: '继续填写',
  }).then(() => true).catch(() => false);
});
</script>

<style scoped>
.psw-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.psw-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

/*组类型标签：共评=青色（与 029 列表「组类型」列同色），环评蓝标在环评窗同名类下*/
.psw-type-tag--shared {
  color: var(--el-color-cyan-600, #08979c);
  border-color: var(--el-color-cyan-500, #13c2c2);
  background: var(--el-color-cyan-50, #e6fffb);
}

/*无任务态标签时整行不占位*/
.psw-tags:empty {
  display: none;
}

.psw-alert {
  margin-bottom: 10px;
}

/*卡片标题右侧操作区：整体靠右，tag 与按钮 8px 间距*/
.psw-title-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  /*窄屏标题右侧标签+过程数据按钮防挤压*/
  flex-wrap: wrap;
  justify-content: flex-end;
}

.psw-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  /*窄屏三按钮（关闭/存草稿/提交）防挤压换行*/
  flex-wrap: wrap;
}
/*移动门户：隐藏“过程数据”入口（窄屏不提供该只读下钻，PC 宽屏不受影响）*/
@media (max-width: 639px) {
  .psw-process-btn {
    display: none;
  }
}

/*只读展示附件：回显槽位内的可点文件链接（与"只读展示"源名垂直居中对齐）*/
.psw-echo-files {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  align-items: center;
  line-height: 1.6;
}
.psw-echo-files :deep(.el-link) {
  vertical-align: middle;
}
.psw-echo-file-icon {
  margin-right: 3px;
}
</style>
