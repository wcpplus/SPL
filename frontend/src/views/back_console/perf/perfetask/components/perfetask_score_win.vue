<template>
  <Farm_section_dialog v-model="visible" :title="winTitle" width="min(1080px, calc(100vw - 16px))"
    :show-save="false" dialog-max-height="calc(100vh - 200px)"
    :close-on-click-modal="false" :before-close="onBeforeClose">
    <div v-loading="loading" class="psw-body">
      <template v-if="ticket && scheme">
        <!--================ 分区1：评价任务信息与任务护栏 =================-->
        <Farm_dialog_section>
          <template #title>
            <span>评价任务信息</span>
            <!--标题右侧操作区：组类型标签+过程数据入口（与共评窗同容器；匿名/管理员查看不挂过程数据）-->
            <span class="psw-title-actions">
              <el-tag v-if="bannerTypeKind === 'eval'" size="small" effect="plain"
                class="psw-type-tag psw-type-tag--eval">环评</el-tag>
              <el-tooltip v-if="!adminView && ticket.anonymous !== '1'" placement="top"
                content="查看被评人考核期内的过程沟通与关键事件（只读）">
                <el-button type="primary" size="small" class="psw-process-btn" icon="ChatLineSquare"
                  @click="processDrawerOpen = true">过程数据</el-button>
              </el-tooltip>
            </span>
          </template>
          <!--人物横幅：头像+被评人大名+机构岗位副行，三项任务元信息右置（窄屏自动堆叠）；
              人员档案详情在花名册与过程数据抽屉可查-->
          <PerfPersonBanner :objkey="ticket.objkey" :objname="ticket.objname"
            :orgname="ticket.orgname" :postname="ticket.postname"
            :project-name="scheme.projectName"
            :cycle-name="ticket.cycleName" :group-name="hostGroupName"
            :unit-name="ticket.unitName || scheme.unitName || ''" />
          <!--任务态标签（区别于人员属性，独立一行）-->
          <div class="psw-tags">
            <el-tag v-if="ticket.anonymous === '1'" size="small" effect="plain" type="info">匿名评价</el-tag>
            <el-tag v-if="ticket.reopenflag === '1'" size="small" effect="plain" type="warning">补评/返工</el-tag>
            <el-tag v-if="ticket.forceflag === '1'" size="small" effect="plain" type="warning">已强制放行填写顺序护栏</el-tag>
            <el-tag v-if="readonly" size="small" :type="ticket.tstate === '2' ? 'success' : 'info'" effect="plain">
              {{ ticket.tstate === '2' ? '已提交·只读' : '只读' }}
            </el-tag>
          </div>
          <!--F3-4 NOTE 分流：重开特许票显黄色「重开说明」，普通退票维持红色「退回原因」（提交成功后服务端清空）-->
          <el-alert v-if="ticket.returnNote && ticket.reopenflag === '1'" type="warning" :closable="false"
            show-icon class="psw-alert" :title="`重开说明：${ticket.returnNote}`" />
          <el-alert v-else-if="ticket.returnNote" type="error" :closable="false" show-icon class="psw-alert"
            :title="`退回原因：${ticket.returnNote}`" />
          <!--D-26 填写顺序护栏：未就绪且未旁路=整窗只读并点名前排单元-->
          <el-alert v-if="guardBlocked" type="warning" :closable="false" show-icon class="psw-alert"
            :title="`填写顺序护栏未就绪，请先完成：${(ticket.prereqNames || []).join('、')}`"
            description="护栏放行前本窗不可填写；如确需跳过，请联系管理员使用强制放行。" />
          <!--已关窗的已交票：无写入口，F3-4 统一重开通道（不挂死链）-->
          <el-alert v-if="readonly && ticket.wstate === '3'" type="info" :closable="false" show-icon
            class="psw-alert" title="评价窗口已关闭，当前内容只读；如需修改请联系管理员走补评/返工通道" />
        </Farm_dialog_section>

        <!--================ 分区2：评价指标（perf_row_form 第四宿主） =================-->
        <Farm_dialog_section title="评价指标">
          <el-alert v-if="closedEchoUnits.length" type="info" :closable="false" class="psw-alert"
            :title="`前排单元「${closedEchoUnits.map((u) => u.unitName).join('、')}」窗口已关，其回显可能不完整`" />
          <!--锁行镜像收缩：前排删行后本窗对应尾行（含已填值）同步移除，保存时后端清理孤儿行-->
          <el-alert v-if="mirrorTrimmedNames.length" type="warning" :closable="false" show-icon
            class="psw-alert"
            :title="`前排评价人删除了动态行，以下指标中您填写的尾行数据已同步移除：${mirrorTrimmedNames.join('、')}`" />
          <template v-for="d in drafts" :key="d.gitem.gitemId">
            <Perf_row_form :name="d.gitem.indname || d.gitem.gitemId" :indkey="d.gitem.indkey || ''"
              :tip-html="d.gitem.tipHtml || ''" :view-only="cardViewOnly(d)" :disabled="!canEdit"
              :values="rowValueDefs(d.gitem)" :order-values="d.gitem.values"
              :rows="d.rows" :dynamic="d.gitem.dynamicadd === '1'" :lock-rows="cardLockRows(d)"
              empty-text="（该单元不评此指标）" :placeholder-of="slotPlaceholderOf"
              :model-of="(vk, ri) => d.rows[ri]?.[vk]"
              :options-of="(def) => optionsOf(d.gitem, def.valuekey)"
              :state-of="(vk, ri) => stateOf(d, vk, ri)"
              :echo-groups="echoGroups(d)" :echo-text-of="echoTextOf(d)"
              :error-of="(vk, ri) => fieldError(d, vk, ri)"
              @value-input="(val, ri, patch) => onValueInput(d, val, ri, patch)"
              @slot-click="(val, ri) => onSlotClick(d, val, ri)"
              @add-row="onAddRow(d)" @remove-row="(ri) => onRemoveRow(d, ri)"
              @move-row="(from, to) => onMoveRow(d, from, to)">
              <template #name-tail>
                <el-tag v-if="d.gitem.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
              </template>
              <!--前排回显接管：附件型渲染可点文件链接（只读紧凑窗预览/下载），其余走默认文本；
                  接插槽后公共件对空值格也会渲染，空值统一显 —（与共评窗同构）-->
              <template #echo-value="{ src, valuekey, rowIdx, text }">
                <template v-if="isEchoAttachment(d, valuekey)">
                  <span class="psw-echo-files">
                    <el-link v-for="f in echoFileMetasOf(d, src, valuekey, rowIdx)" :key="f.id"
                      type="primary" underline="never"
                      @click="openEchoAttachment(d, src, valuekey, rowIdx)">
                      <el-icon class="psw-echo-file-icon"><Paperclip /></el-icon>{{ f.title || f.filename }}
                    </el-link>
                    <span v-if="!echoFileMetasOf(d, src, valuekey, rowIdx).length">—</span>
                  </span>
                </template>
                <span v-else>{{ text || '—' }}</span>
              </template>
            </Perf_row_form>
            <!--动态指标：同单元其他评价人的正式行只读灰条（匿名/实名同形，不显评价人身份；
                跨单元评价人的行不在此显示，由上方锁行镜像+前排回显承担，刀7 后端按单元过滤）-->
            <div v-for="fr in d.foreignRows" :key="fr.id" class="psw-foreign">
              <span class="psw-foreign-tag">已提交行（只读）</span>
              <span v-for="def in visibleValues(d.gitem)" :key="def.valuekey" class="psw-foreign-val">
                <i>{{ def.name }}</i>
                <!--B 切片：他人动态行附件槽渲染可点文件链接，只读紧凑窗预览/下载，其余类型走原文案-->
                <template v-if="def.valuetype === '7'">
                  <span class="psw-echo-files">
                    <el-link v-for="f in fr.fileMetas?.[def.valuekey] ?? []" :key="f.id"
                      type="primary" underline="never" @click="openForeignAttachment(def, fr)">
                      <el-icon class="psw-echo-file-icon"><Paperclip /></el-icon>{{ f.title || f.filename }}
                    </el-link>
                    <span v-if="!(fr.fileMetas?.[def.valuekey]?.length)">—</span>
                  </span>
                </template>
                <template v-else>{{ formatEchoRaw(fr.values[def.valuekey], def) || '—' }}</template>
              </span>
            </div>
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
        <template v-if="ticket">
          <!--管理员只读查看：任何票态都不出写按钮-->
          <template v-if="!adminView && ticket.tstate === '1' && writable">
            <!--待评且窗口可写（开窗或补评特许）：存草稿+提交；护栏未就绪禁用（服务端同尺子硬校）-->
            <el-button type="primary" plain :loading="saving" :disabled="guardBlocked"
              @click="saveDraft">存草稿</el-button>
            <el-button type="success" :loading="submitting" :disabled="guardBlocked"
              @click="onSubmit">提 交</el-button>
          </template>
          <!--已交且开窗：本人撤回（关窗后无写入口，分区1已提示 F3-4 通道）-->
          <el-button v-else-if="!adminView && ticket.tstate === '2' && ticket.wstate === '2'" type="warning"
            plain :loading="withdrawing" @click="onWithdraw">撤 回</el-button>
        </template>
      </div>
    </template>
    <!--单值紧凑录入窗（长文本/多选项点槽；附件型 7 组件内置禁用留 F3-3）-->
    <PerfindicatorPreviewValueWin ref="valueWinRef" @confirm="onSlotConfirm" />
    <!--过程数据只读抽屉（过程沟通+关键事件；匿名/管理员查看不挂入口）-->
    <Perfprocess_view_drawer v-model="processDrawerOpen" :etask-id="ticket?.etaskId ?? ''"
      :person-name="ticket?.objname ?? null" />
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
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { IndicatorValueForm } from '@/views/back_console/perf/perfindicator/utils/perfindicator';
import { slotStateOf, slotPlaceholderOf, type SlotVal } from '@/views/back_console/perf/utils/perfslot';
import {
  ETASK_API, STATIC_DYN, echoTextOf as formatEchoRaw, genRowKey, parseValuesJson, slotValToRaw,
  toSlotVal,
  type AttachmentView,
  type DraftSaveBody, type DynRowInputBody, type DynRowView, type EtaskRow,
  type ForeignRow, type GitemDraft, type ItemInputBody, type RowInputBody, type SchemeEchoUnit,
  type SchemeGitem, type SchemeValue, type SchemeView, type TicketView,
} from '../utils/perfetask';
import Perfprocess_view_drawer from '@/views/back_console/perf/perfprocess/components/perfprocess_view_drawer.vue';
import { groupTypeKind } from '../utils/perfshared';

/** perf_row_form 值定义最小面（组件内 RowValueDef 结构化兼容；isrequired 按 D-39 宿主补） */
interface RowValueDef {
  valuekey: string;
  name: string;
  valuetype: string;
  isrequired?: string | null;
  /**佐证值：详情 popover 标注"佐证，不计分"（结构化兼容，其他宿主可不传）*/
  assist?: boolean;
  scale?: number | null;
  minval?: number | null;
  maxval?: number | null;
  unit?: string | null;
  validlen?: number | null;
  inputtip?: string | null;
  /**F3-3 附件型（7）扩展名白名单（逗号分隔，空=全局白名单）*/
  exnames?: string | null;
}

const props = defineProps<{ modelValue: boolean }>();
const emit = defineEmits<{
  'update:modelValue': [boolean];
  /** 草稿/提交/撤回成功后通知列表刷新（计数与行态） */
  changed: [];
}>();
const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const loading = ref(false);
const ticket = ref<TicketView | null>(null);
const scheme = ref<SchemeView | null>(null);
const drafts = ref<GitemDraft[]>([]);
/** 脏标志单一来源：任何录入/行增删置 true，保存成功或重新取票置 false */
const dirty = ref(false);
const saving = ref(false);
const submitting = ref(false);
const withdrawing = ref(false);
const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();
/** 过程数据抽屉（替代原内联"期中过程数据"分区） */
const processDrawerOpen = ref(false);
/** 列表宿主行（提供评价组名等展示列，TicketView 不含组名） */
const hostRow = ref<EtaskRow | null>(null);
/** 管理面 /query 不富化组名，宿主用 groupNames 映射显式覆盖 */
const groupNameOverride = ref('');
/** 评价组展示名：宿主覆盖 → /mine 富化 GROUPNAME → 退化组 ID */
const hostGroupName = computed(() =>
  groupNameOverride.value || hostRow.value?.GROUPNAME || ticket.value?.groupId || '—');
/** 组类型标签：与 029 列表同函数判定，仅环评组挂蓝标，聚合/引用组不挂（列表显「—」同口径） */
const bannerTypeKind = computed<'' | 'eval' | 'shared'>(
  () => (hostRow.value && groupTypeKind(hostRow.value) === 'eval' ? 'eval' : ''));
const pending = ref<{ gitemId: string; valuekey: string; rowIdx: number }>({
  gitemId: '', valuekey: '', rowIdx: -1,
});

const winTitle = computed(() => {
  if (!ticket.value) {
    return adminView.value ? '管理员查看' : '我的评价';
  }
  //管理员只读查看恒显"查看"，与员工本人"评分/查看"口径区分
  if (adminView.value) {
    return `管理员查看：${ticket.value.objname}`;
  }
  return ticket.value.tstate === '2' ? `查看：${ticket.value.objname}` : `评分：${ticket.value.objname}`;
});

/** F3-4 管理员只读模式（028 列表"查看"入口）：强制只读，不随票态/窗口态放开任何写控件 */
const adminView = ref(false);

/** 已交票=历史只读（护栏置灰另算；关窗待评的补评票仍可写）；管理员模式恒只读 */
const readonly = computed(() => adminView.value || ticket.value?.tstate === '2');
/** D-26 护栏未就绪且未强制旁路：整窗不可填写 */
const guardBlocked = computed(() =>
  !!ticket.value && !ticket.value.prereqReady && ticket.value.forceflag !== '1');
const canEdit = computed(() => !readonly.value && !guardBlocked.value);
/** 写入口谓词（与后端 D-30 同尺子）：开窗 WSTATE=2，或关窗补评特许 REOPENFLAG=1 */
const writable = computed(() => {
  const t = ticket.value;
  if (!t) {
    return false;
  }
  return t.wstate === '2' || (t.wstate === '3' && t.reopenflag === '1');
});
const closedEchoUnits = computed(() =>
  (scheme.value?.echoUnits || []).filter((u) => u.wstate === '3'));

/*------------------------------ 打开取票：ticket+scheme 并行 ------------------------------*/

const openWin = async (row: EtaskRow, asAdmin = false, groupName = ''): Promise<void> => {
  adminView.value = asAdmin;
  hostRow.value = row;
  groupNameOverride.value = groupName;
  visible.value = true;
  loading.value = true;
  ticket.value = null;
  scheme.value = null;
  drafts.value = [];
  mirrorTrimmedNames.value = [];
  dirty.value = false;
  submitAttempted.value = false;
  try {
    //管理员只读走 093 旁路端点（跳过服务层属主硬条）；员工走本人端点
    const ticketApi = asAdmin ? ETASK_API.adminTicket(row.ID) : ETASK_API.ticket(row.ID);
    const schemeApi = asAdmin ? ETASK_API.adminScheme(row.ID) : ETASK_API.scheme(row.ID);
    const [tResp, sResp] = await Promise.all([
      farm2Request.submit(ticketApi, RequestTypeEnum.get, undefined),
      farm2Request.submit(schemeApi, RequestTypeEnum.get, undefined),
    ]);
    ticket.value = (tResp as DataResponse).data as TicketView;
    scheme.value = (sResp as DataResponse).data as SchemeView;
    buildDrafts();
  } catch (e) {
    notice.byError((e as Error).message);
    visible.value = false;
  } finally {
    loading.value = false;
  }
};
/** P6-4 门户挂载：切视图不触发路由守卫，适配层据此做切视图脏检查（路由离开仍走 onBeforeRouteLeave） */
defineExpose({ openWin, isDirty: () => dirty.value });

/*------------------------------ 窗内草稿装配（ticket×scheme → GitemDraft[]） ------------------------------*/

const fillRow = (slot: Record<string, SlotVal>, values: Record<string, unknown>, g: SchemeGitem): void => {
  for (const def of g.values) {
    const sv = toSlotVal(values[def.valuekey], def.valuetype);
    if (sv) {
      slot[def.valuekey] = sv;
    }
  }
};

/**本次取票中因前排源删行而被同步裁掉含值尾行的指标名（窗内告警用，每次取票重置）*/
const mirrorTrimmedNames = ref<string[]>([]);

const buildDrafts = (): void => {
  const t = ticket.value!;
  const s = scheme.value!;
  const trimmedNames: string[] = [];
  const itemByGid = new Map((t.items || []).map((it) => [it.gitemId, it]));
  const dynRows: DynRowView[] = t.dynRows || [];
  drafts.value = s.gitems.map((g) => {
    const item = itemByGid.get(g.gitemId);
    if (g.dynamicadd !== '1') {
      //静态指标：单行 NONE，票值回填
      const rows: Array<Record<string, SlotVal>> = [{}];
      const staticRow = item?.rows.find((r) => r.dynId === STATIC_DYN);
      if (staticRow) {
        fillRow(rows[0], staticRow.values, g);
      }
      return { gitem: g, rows, dynIds: [STATIC_DYN], rowKeys: [genRowKey()], foreignRows: [] };
    }
    //动态指标：我的票行（dynId≠NONE）先行
    const myTicketRows = (item?.rows || []).filter((r) => r.dynId !== STATIC_DYN);
    const rows: Array<Record<string, SlotVal>> = myTicketRows.map((r) => {
      const slot: Record<string, SlotVal> = {};
      fillRow(slot, r.values, g);
      return slot;
    });
    const dynIds: string[] = myTicketRows.map((r) => r.dynId);
    //首保新行：mine 的 dynitem 尚无 score 票行（历史两阶段协议残留），值从 valuesjson 兜底回填
    const known = new Set(dynIds);
    for (const d of dynRows.filter((x) => x.mine && !known.has(x.id))) {
      const slot: Record<string, SlotVal> = {};
      fillRow(slot, parseValuesJson(d.valuesjson), g);
      rows.push(slot);
      dynIds.push(d.id);
    }
    const lock = lockRowsOf(g);
    if (rows.length === 0) {
      if (lock) {
        //锁行镜像：按回显源首张票行动态行数建行（全空，行由前排镜像、禁增删）；
        //源 0 行时目标即 0，不强行铺行——锁行单元行数严格跟随前排
        const n = expectedMirrorRows(g.gitemId);
        for (let i = 0; i < n; i++) {
          rows.push({});
          dynIds.push('');
        }
      } else {
        rows.push({});
        dynIds.push('');
      }
    } else if (lock) {
      //锁行镜像严格对齐前排源行数：少则补空尾行，多则收缩（锁行单元不拥有行，
      //含值尾行同样移除；保存时后端全量同步清理孤儿 dynitem，D-29 引用硬拦兜底）
      const target = expectedMirrorRows(g.gitemId);
      while (rows.length < target) {
        rows.push({});
        dynIds.push('');
      }
      while (rows.length > target) {
        const tail = rows[rows.length - 1];
        if (tail && Object.keys(tail).length > 0) {
          trimmedNames.push(g.indname || g.gitemId);
        }
        rows.pop();
        dynIds.pop();
      }
    }
    //rowKeys 与 rows/dynIds 严格平行（每重新取票生成一轮，仅作请求内临时键）
    const rowKeys = rows.map(() => genRowKey());
    //他人正式行（mine=false 且 ROWSTATE=2；草稿行服务端已不下发）；B 切片带附件元数据
    const foreignRows: ForeignRow[] = dynRows
      .filter((d) => !d.mine && d.rowstate === '2')
      .map((d) => ({
        id: d.id,
        values: parseValuesJson(d.valuesjson),
        sortcode: d.sortcode,
        fileMetas: d.fileMetas ?? null,
      }));
    return { gitem: g, rows, dynIds, rowKeys, foreignRows };
  });
  mirrorTrimmedNames.value = [...new Set(trimmedNames)];
};

/** 锁行镜像期望行数=各回显源首张票行动态行数最大值 */
const expectedMirrorRows = (gitemId: string): number => {
  let n = 0;
  for (const eu of scheme.value!.echoUnits) {
    const cnt = eu.tickets[0]?.items.find((i) => i.gitemId === gitemId)?.rows.length || 0;
    n = Math.max(n, cnt);
  }
  return n;
};

/*------------------------------ 宇宙三态/必填红星/只读/锁行 ------------------------------*/

/** 宇宙：undefined=全可评（null/缺键）；空 Set=只看不填；非空=白名单 */
const universeOf = (gitemId: string): Set<string> | undefined => {
  const u = scheme.value?.unit.universe;
  if (!u || !Object.prototype.hasOwnProperty.call(u, gitemId)) {
    return undefined;
  }
  return new Set(u[gitemId]);
};

const visibleValues = (g: SchemeGitem): SchemeValue[] => {
  const uni = universeOf(g.gitemId);
  return uni ? g.values.filter((v) => uni.has(v.valuekey)) : g.values;
};

/** SchemeValue→公共件最小面（D-39：isrequired 按宇宙内非 assist 口径宿主补，佐证显式透传供详情 popover） */
const toRowValueDef = (v: SchemeValue): RowValueDef => ({
  valuekey: v.valuekey,
  name: v.name,
  valuetype: v.valuetype,
  isrequired: v.assist ? '0' : '1',
  assist: v.assist,
  scale: v.scale,
  minval: v.minval,
  maxval: v.maxval,
  unit: v.unit,
  validlen: v.validlen,
  inputtip: v.inputtip,
  exnames: v.exnames,
});

/** D-39：本人可填值定义（已按宇宙过滤） */
const rowValueDefs = (g: SchemeGitem): RowValueDef[] => visibleValues(g).map(toRowValueDef);

/** 只看不填=宇宙空数组（与只读锁定 disabled 区分：前者无本人值槽，后者有槽但禁用） */
const cardViewOnly = (d: GitemDraft): boolean => {
  const uni = universeOf(d.gitem.gitemId);
  return !!uni && uni.size === 0;
};

const lockRowsOf = (g: SchemeGitem): boolean =>
  g.dynamicadd === '1' && !!scheme.value?.unit.showRowLock && scheme.value.echoUnits.length > 0;

const cardLockRows = (d: GitemDraft): boolean => !canEdit.value || lockRowsOf(d.gitem);

/*------------------------------ perf_row_form 回调接线 ------------------------------*/

const optionsOf = (g: SchemeGitem, valuekey: string) => {
  const def = g.values.find((v) => v.valuekey === valuekey);
  return (def?.options || []).map((o) => ({ value: o.value, label: o.label, score: o.score ?? null }));
};

const stateOf = (d: GitemDraft, valuekey: string, rowIdx: number) => {
  const def = d.gitem.values.find((v) => v.valuekey === valuekey);
  if (!def) {
    return { filled: false, err: false, text: '' };
  }
  return slotStateOf(def, d.rows[rowIdx]?.[valuekey],
    (opt) => def.options?.find((o) => o.value === opt)?.label || '');
};

/**
 * 回显列组：每源一组，字段=SHOWVALUES 配置允许的全量值定义。
 * 注意不过滤可评宇宙——宇宙外但配置了前排回显的字段以纯回显行展示（同试算页蓝本 cardEchoGroups）。
 */
const echoGroups = (d: GitemDraft): Array<{ unitName: string; evaltype?: string | null; values: RowValueDef[] }> => {
  const allow = new Set(scheme.value!.unit.showValues?.[d.gitem.gitemId] || []);
  const echoDefs = d.gitem.values.filter((v) => allow.has(v.valuekey)).map(toRowValueDef);
  return scheme.value!.echoUnits.map((eu) => ({
    unitName: eu.unitName,
    //F6-5：7 型源在公共件回显来源处挂"系统采集"徽章
    evaltype: eu.evaltype,
    values: echoDefs,
  })).filter((grp) => grp.values.length > 0);
};

/**
 * 回显格文本：取源单元首张票（引擎 putIfAbsent 同口径）。
 * 动态行按行号对齐（跨单元动态行是各自独立的 dynitem、ID 不同，按 dynId 永远匹配不上）；
 * 静态行取 NONE，无 NONE 回落首行。
 */
const echoTextOf = (d: GitemDraft) => (unitName: string, valuekey: string, rowIdx: number): string => {
  const eu: SchemeEchoUnit | undefined = scheme.value!.echoUnits.find((x) => x.unitName === unitName);
  const def = d.gitem.values.find((v) => v.valuekey === valuekey);
  if (!eu || !def) {
    return '';
  }
  const item = eu.tickets[0]?.items.find((i) => i.gitemId === d.gitem.gitemId);
  if (!item) {
    return '';
  }
  const row = d.gitem.dynamicadd === '1'
    ? item.rows[rowIdx]
    : (item.rows.find((r) => r.dynId === STATIC_DYN) || item.rows[0]);
  return formatEchoRaw(row?.values[valuekey], def);
};

/** 前排回显附件槽判定：值定义为附件型（7）；能否回显已由 echoGroups 的 SHOWVALUES 白名单兜底 */
const isEchoAttachment = (d: GitemDraft, valuekey: string): boolean =>
  d.gitem.values.some((v) => v.valuekey === valuekey && v.valuetype === '7');

/**
 * 前排回显附件元数据：取源单元首张票同挂接行的 fileMetas，
 * 动态行按行号对齐、静态行取 NONE（无 NONE 回落首行），与 echoTextOf 完全同口径。
 */
const echoFileMetasOf = (
  d: GitemDraft, unitName: string, valuekey: string, rowIdx: number,
): AttachmentView[] => {
  const eu: SchemeEchoUnit | undefined =
    scheme.value?.echoUnits.find((x) => x.unitName === unitName);
  const item = eu?.tickets[0]?.items.find((i) => i.gitemId === d.gitem.gitemId);
  if (!item) {
    return [];
  }
  const row = d.gitem.dynamicadd === '1'
    ? item.rows[rowIdx]
    : (item.rows.find((r) => r.dynId === STATIC_DYN) || item.rows[0]);
  return row?.fileMetas?.[valuekey] ?? [];
};

/** 回显附件点击：开紧凑窗只读模式（内部预览+下载），不回写本人草稿 */
const openEchoAttachment = (
  d: GitemDraft, unitName: string, valuekey: string, rowIdx: number,
): void => {
  const def = d.gitem.values.find((v) => v.valuekey === valuekey);
  const metas = echoFileMetasOf(d, unitName, valuekey, rowIdx);
  if (!def || !metas.length) {
    return;
  }
  const slot: SlotVal = { num: null, opt: '', txt: '', files: metas.map((m) => m.id) };
  valueWinRef.value?.openWin(toIndicatorForm(def), slot, metas, true);
};

/** B 切片：他人动态行灰条附件点击，同走只读紧凑窗（预览/下载），不回写本人草稿 */
const openForeignAttachment = (def: SchemeValue, fr: ForeignRow): void => {
  const metas = fr.fileMetas?.[def.valuekey] ?? [];
  if (!metas.length) {
    return;
  }
  const slot: SlotVal = { num: null, opt: '', txt: '', files: metas.map((m) => m.id) };
  valueWinRef.value?.openWin(toIndicatorForm(def), slot, metas, true);
};

const onValueInput = (d: GitemDraft, val: RowValueDef, rowIdx: number,
  patch: Partial<SlotVal>): void => {
  if (!canEdit.value) {
    return;
  }
  if (!d.rows[rowIdx]) {
    d.rows[rowIdx] = {};
  }
  const cur = d.rows[rowIdx][val.valuekey] || { num: null, opt: '', txt: '' };
  d.rows[rowIdx][val.valuekey] = { ...cur, ...patch };
  dirty.value = true;
};

const onAddRow = (d: GitemDraft): void => {
  if (!canEdit.value || cardLockRows(d)) {
    return;
  }
  d.rows.push({});
  d.dynIds.push('');
  d.rowKeys.push(genRowKey());
  dirty.value = true;
};

const onRemoveRow = (d: GitemDraft, rowIdx: number): void => {
  if (!canEdit.value || cardLockRows(d)) {
    return;
  }
  d.rows.splice(rowIdx, 1);
  d.dynIds.splice(rowIdx, 1);
  d.rowKeys.splice(rowIdx, 1);
  dirty.value = true;
};

/**同一函数同步移动值、动态行 ID、临时键，避免行身份与填写值错位*/
const onMoveRow = (d: GitemDraft, fromIdx: number, toIdx: number): void => {
  if (!canEdit.value || cardLockRows(d)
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

const toIndicatorForm = (v: SchemeValue): IndicatorValueForm => ({
  valuekey: v.valuekey,
  name: v.name,
  valuetype: v.valuetype,
  minval: v.minval,
  maxval: v.maxval,
  scale: v.scale,
  unit: v.unit,
  options: (v.options || []).map((o) => ({ label: o.label, value: o.value, score: o.score ?? null })),
  exnames: v.exnames ?? '',
  isrequired: v.assist ? '0' : '1',
  inputtip: v.inputtip ?? null,
  validlen: v.validlen ?? null,
});

const onSlotClick = (d: GitemDraft, val: RowValueDef, rowIdx: number): void => {
  if (cardViewOnly(d)) {
    return;
  }
  //只读查看（已提交票）：仅附件槽允许点击，开只读附件窗做预览/下载；其余录入控件在公共件内保持禁用
  const readOnly = !canEdit.value;
  if (readOnly && val.valuetype !== '7') {
    return;
  }
  const sd = d.gitem.values.find((v) => v.valuekey === val.valuekey);
  if (!sd) {
    return;
  }
  pending.value = { gitemId: d.gitem.gitemId, valuekey: val.valuekey, rowIdx };
  valueWinRef.value?.openWin(toIndicatorForm(sd),
    d.rows[rowIdx]?.[val.valuekey] || { num: null, opt: '', txt: '', files: [] },
    fileMetasOf(d, val.valuekey, rowIdx),
    readOnly);
};

/**
 * F3-3 取已存附件回显元数据：从 ticket 对应票行的 fileMetas 按值槽取，
 * 动态行按 dynId 对齐、静态行取 NONE（无 NONE 回落首行，与 echoTextOf 同口径）。
 */
const fileMetasOf = (d: GitemDraft, valuekey: string, rowIdx: number): AttachmentView[] => {
  const item = ticket.value?.items?.find((i) => i.gitemId === d.gitem.gitemId);
  if (!item) {
    return [];
  }
  const row = d.gitem.dynamicadd === '1'
    ? item.rows.find((r) => r.dynId === d.dynIds[rowIdx])
    : (item.rows.find((r) => r.dynId === STATIC_DYN) || item.rows[0]);
  return row?.fileMetas?.[valuekey] ?? [];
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
  //F3-3 files 槽随三槽一并回写（非附件型为空数组，消费方忽略）
  d.rows[ri][valuekey] = { num: sv.num, opt: sv.opt, txt: sv.txt, files: sv.files ?? [] };
  dirty.value = true;
};

/*============================ M3 草稿/提交/撤回 + 三层离开拦截 ============================*/

/** 单行非空 raw 值（空槽不传 key；全量覆盖语义下缺键=该值清空；F3-3 附件值为 ID 数组） */
const rowRawValues = (d: GitemDraft, rowIdx: number): Record<string, string | number | string[]> => {
  const out: Record<string, string | number | string[]> = {};
  for (const def of visibleValues(d.gitem)) {
    const raw = slotValToRaw(d.rows[rowIdx]?.[def.valuekey], def.valuetype);
    if (raw !== null) {
      out[def.valuekey] = raw;
    }
  }
  return out;
};

/**
 * 组装全量写入载荷。动态新行（dynId 空）凭 rowKey 同时进 dynRows 注册表与票值行，
 * 服务端同事务注册真实 ID 并回连（一次提交含新行，无需先存草稿）；
 * 全空的新增起步行不落库（避免空 dynitem 垃圾，已存行空值保留，提交口必填另拦）。
 */
const buildDto = (): DraftSaveBody => {
  const items: ItemInputBody[] = [];
  const dynRows: DynRowInputBody[] = [];
  for (const d of drafts.value) {
    const g = d.gitem;
    if (g.dynamicadd === '1') {
      if (cardViewOnly(d)) {
        continue; //只看不填：不注册动态行、不发票行
      }
      const rows: RowInputBody[] = [];
      d.dynIds.forEach((dynId, ri) => {
        const values = rowRawValues(d, ri);
        if (!dynId && Object.keys(values).length === 0) {
          return; //全空新增行不落库
        }
        dynRows.push({
          id: dynId || null,
          rowKey: d.rowKeys[ri],
          indkey: g.indkey || '',
          valuesjson: JSON.stringify(values),
          sortcode: ri + 1,
        });
        //已存行挂真实 ID；新行留空 dynId、带 rowKey 由服务端同事务解析
        rows.push(dynId
          ? { dynId, values }
          : { rowKey: d.rowKeys[ri], values });
      });
      items.push({ gitemId: g.gitemId, indkey: g.indkey || '', rows });
    } else if (!cardViewOnly(d)) {
      items.push({
        gitemId: g.gitemId,
        indkey: g.indkey || '',
        rows: [{ dynId: STATIC_DYN, values: rowRawValues(d, 0) }],
      });
    }
  }
  return {
    etaskId: ticket.value!.etaskId,
    etag: ticket.value!.etag ?? null,
    items,
    dynRows,
  };
};

/*---------------- 字段级本地校验（错误就地铺红字，不弹右上角通知） ----------------*/

/** 必填红字仅在首次提交尝试后显示；越界类错误实时显示，不看此开关 */
const submitAttempted = ref(false);

/** 全空新增起步行：不进写入载荷，不产生校验错误（与 buildDto 过滤口径一致） */
const rowIsEmptyNew = (d: GitemDraft, ri: number): boolean =>
  d.gitem.dynamicadd === '1' && !d.dynIds[ri]
  && Object.keys(rowRawValues(d, ri)).length === 0;

/**
 * 单字段错误文案（''=无错）：数字越界/非法选项实时校验；
 * 必填缺失在首次提交尝试后铺红字；全空起步行与只看不填卡豁免。
 */
const fieldError = (d: GitemDraft, valuekey: string, ri: number): string => {
  const def = visibleValues(d.gitem).find((v) => v.valuekey === valuekey);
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
  if (submitAttempted.value && !def.assist) {
    const empty = def.valuetype === '3'
      ? cur?.num == null
      : def.valuetype === '11'
        ? !cur?.opt
        : def.valuetype === '7'
          //F3-3 附件型：空数组/未传=未填；槽位"已传 N 个附件"与必填判定必须同口径
          ? !(cur?.files && cur.files.length > 0)
          : !(cur?.txt && cur.txt.trim());
    if (empty) {
      return def.valuetype === '11' ? `请选择${def.name}`
        : def.valuetype === '7' ? `请上传${def.name}`
          : `请填写${def.name}`;
    }
  }
  return '';
};

/** 全表是否存在字段级错误（required 受 submitAttempted 控制） */
const hasFieldErrors = (): boolean => {
  for (const d of drafts.value) {
    if (cardViewOnly(d)) {
      continue;
    }
    for (let ri = 0; ri < d.rows.length; ri++) {
      for (const def of visibleValues(d.gitem)) {
        if (fieldError(d, def.valuekey, ri)) {
          return true;
        }
      }
    }
  }
  return false;
};

/** 存草稿阻断检查：只看越界/非法选项（草稿允许不完整，必填不拦），不受 submitAttempted 影响 */
const hasBlockingErrors = (): boolean => {
  for (const d of drafts.value) {
    if (cardViewOnly(d)) {
      continue;
    }
    for (let ri = 0; ri < d.rows.length; ri++) {
      if (rowIsEmptyNew(d, ri)) {
        continue;
      }
      for (const def of visibleValues(d.gitem)) {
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

/** 滚动到第一个错误字段（错误 DOM 顺序=卡片/行/字段顺序，取首个即可） */
const scrollFirstError = (): void => {
  nextTick(() => {
    document.querySelector('.gp-card__err')?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
};

/** 保存后重新取票：刷新 etag/动态行真实 ID/他人行（scheme 周期内不可变不重拉） */
const reloadAfterSave = async (): Promise<void> => {
  const id = ticket.value!.etaskId;
  const resp = await farm2Request.submit(ETASK_API.ticket(id), RequestTypeEnum.get, undefined);
  ticket.value = (resp as DataResponse).data as TicketView;
  buildDrafts();
  dirty.value = false;
  submitAttempted.value = false;
};

const saveDraft = async (): Promise<void> => {
  if (!ticket.value || saving.value) {
    return;
  }
  //草稿不查必填，但越界/非法值先就地拦截（服务端 draft 三校验同尺子）
  if (hasBlockingErrors()) {
    scrollFirstError();
    return;
  }
  saving.value = true;
  try {
    await farm2Request.submit(ETASK_API.draft, RequestTypeEnum.post, saving, buildDto());
    await reloadAfterSave();
    notice.bySuccess('草稿已保存');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    saving.value = false;
  }
};

const onSubmit = async (): Promise<void> => {
  if (!ticket.value || submitting.value) {
    return;
  }
  //首次提交尝试后铺必填红字；有错就地提示并滚动定位，不发请求、不弹右上角通知
  submitAttempted.value = true;
  if (hasFieldErrors()) {
    scrollFirstError();
    return;
  }
  try {
    await ElMessageBox.confirm('确认提交本次评价？', '提交确认', {
      type: 'warning',
      confirmButtonText: '确认提交',
      cancelButtonText: '取消',
    });
  } catch {
    return; //取消不提示
  }
  submitting.value = true;
  try {
    await farm2Request.submit(ETASK_API.submit, RequestTypeEnum.post, submitting, buildDto());
    //提交成功即关窗（窗内无需再刷新只读态）；列表经 changed 事件刷新，下次开窗 openWin 全量重置
    dirty.value = false;
    submitAttempted.value = false;
    notice.bySuccess('评价已提交');
    emit('changed');
    visible.value = false;
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
};

const onWithdraw = async (): Promise<void> => {
  const t = ticket.value;
  if (!t || withdrawing.value) {
    return;
  }
  try {
    await ElMessageBox.confirm('确认撤回该任务？', '撤回确认', {
      type: 'warning',
      confirmButtonText: '确认撤回',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  withdrawing.value = true;
  try {
    await farm2Request.submit(ETASK_API.withdraw, RequestTypeEnum.post, withdrawing, { id: t.etaskId });
    await reloadAfterSave();
    notice.bySuccess('已撤回，可继续编辑');
    emit('changed');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    withdrawing.value = false;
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

/*组类型标签：环评=系统蓝（与 029 列表「组类型」列同色），共评青标在共评窗同名类下*/
.psw-type-tag--eval {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}

/*无任务态标签时整行不占位（人物横幅与下方 alert 直接衔接）*/
.psw-tags:empty {
  display: none;
}

.psw-alert {
  margin-top: 10px;
}

/*卡片标题右侧操作区：整体靠右，标签与按钮 8px 间距（与共评窗 .psw-title-actions 同构）*/
.psw-title-actions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  /*窄屏标题区允许换行，长标题不被右侧操作压碎*/
  flex-wrap: wrap;
  justify-content: flex-end;
}

/*他人正式动态行：只读灰条，值名前缀+人话值横排*/
.psw-foreign {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 18px;
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
  border: 1px dashed var(--el-border-color);
}

.psw-foreign-tag {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
  border-radius: 4px;
  padding: 2px 8px;
}

.psw-foreign-val {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.psw-foreign-val i {
  font-style: normal;
  color: var(--el-text-color-placeholder);
  margin-right: 4px;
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

/*前排回显附件：回显槽位内的可点文件链接（与回显源名垂直居中对齐，同共评窗）*/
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
