<template>
  <!--F7-S2 共评组测试录入体（2026-11-19 重构对齐 perf_test_eval_body 统一卡片件 perf_row_form；
      2026-12 卡片视觉也统一到环评样本卡：pte-card 主题，人工通道=绿「通道 N」标、7 型提取通道=蓝「系统采集」标）：
      共评组全组共填一张合成票，按评价人通道分区——每通道只渲染 RATABLEJSON 可写槽、
      SHOWVALUEJSON 的只读槽以单源回显组展示同张票当前值；动态行仅第一位通道可增删。
      数据模型对齐环评试算体（SlotVal 三槽），保存仍输出合成票（SHARED_UNIT_ID/SHARED_RATER_KEY）。
      沙盒：附件槽走 sandbox 紧凑窗禁用上传，与环评试算体同件。-->
  <div class="gts">
    <div class="gts-tip">
      <i>ⓘ</i>共评组全组共填一张合成票，按评价人通道分工录入：每个通道只能编辑自己负责的值槽，
      只读回显槽展示同张票的当前值；动态行增删由第一位评价人通道负责。
    </div>

    <!--通道分区：第一位通道含动态行增删入口，其余通道动态指标锁行只填值。
        2026-12 卡片视觉统一环评样本卡（pte-card 主题）：人工通道=绿「通道 N」标，7 型提取通道=蓝「系统采集」标-->
    <div v-for="(ch, ci) in channels" :key="ch.unit.id"
      :class="['gts-channel', 'pte-card', { 'pte-card--extract': ch.extract }]">
      <div class="gts-channel-head pte-card-head">
        <span v-if="ch.extract" class="pte-card-tag pte-card-tag--sys">系统采集</span>
        <span v-else class="pte-card-tag">通道 {{ ci + 1 }}</span>
        <span class="gts-channel-name">{{ ch.unit.name }}</span>
        <span class="gts-channel-sub">{{ ci === 0 ? '第一位评价人 · 动态行增删权' : '评价人通道' }}</span>
        <el-tag size="small" :type="ch.writableCount ? 'primary' : 'info'" effect="plain">
          可填 {{ ch.writableCount }} 槽 · 只读 {{ ch.readableCount }} 槽
        </el-tag>
      </div>
      <el-alert v-if="hasDynamic && ci !== 0" type="info" :closable="false" class="gts-channel-alert"
        title="动态行由排第一位的评价人通道负责增删，本通道只填写值。" />
      <!--人工通道卡身缩进 20px（同环评样本卡）；提取通道工具条/子卡贴边（同环评系统采集卡），不挂缩进类-->
      <div :class="['gts-channel-body', { 'pte-card-body': !ch.extract }]">
        <!--F7-S4：7 型数据提取通道——只展示接管槽，值从数据池实时取（不落库）；值槽恒可编辑，取数自动填入可手工覆盖-->
        <template v-if="ch.extract">
          <div class="pte-toolbar">
            <el-radio-group v-model="rangeOf(ch.unit.id).key" size="small"
              @change="(k: RangeKey) => onRangeKeyChange(ch.unit.id, k)">
              <el-radio-button v-for="o in RANGE_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</el-radio-button>
            </el-radio-group>
            <el-date-picker v-if="rangeOf(ch.unit.id).key === 'custom'"
              :model-value="[rangeOf(ch.unit.id).begin, rangeOf(ch.unit.id).end]"
              type="daterange" value-format="YYYYMMDD" size="small" range-separator="至"
              start-placeholder="起" end-placeholder="止"
              @update:model-value="(v: [string, string] | null) => v && onCustomRangeStr(ch.unit.id, v)" />
            <el-button type="primary" size="small" :loading="!!extractLoading[ch.unit.id]"
              @click="runExtract(ch)">从数据池取数</el-button>
            <el-tooltip placement="top" effect="light" popper-class="ext-tip">
              <template #content>
                <div class="ext-tip-line">取数与生产运行期同一套口径（聚合/缺采/默认值）。</div>
                <div class="ext-tip-line">结果仅在测试窗内，点底部「存入测试数据」才落库。</div>
                <div class="ext-tip-line">机构主体在试算花名册无 orgid，会按缺采收口。</div>
              </template>
              <el-icon class="ext-info"><InfoFilled /></el-icon>
            </el-tooltip>
          </div>
          <div v-for="g in ch.gitems" :key="g.id" class="pte-sub-card">
            <div class="pte-sub-card-head">
              <span class="pte-sub-card-name">{{ g.indname || g.indkey || g.id }}</span>
              <el-tag v-if="itemState(ch, g) === 'collected'" size="small" type="success" effect="plain">已采</el-tag>
              <el-tag v-else-if="itemState(ch, g) === 'blocked'" size="small" type="danger" effect="plain">缺采</el-tag>
              <el-tag v-else-if="itemState(ch, g) === 'skipped'" size="small" type="info" effect="plain">跳过</el-tag>
              <el-tag v-else size="small" type="info" effect="plain">待取数</el-tag>
              <el-popover v-if="diagList(ch, g).length" placement="top" :width="340" trigger="hover">
                <template #reference>
                  <el-icon class="ext-diag-icon"
                    :class="{ 'is-zero': diagList(ch, g).some((d) => d.poolRowCount === 0) }">
                    <InfoFilled />
                  </el-icon>
                </template>
                <div class="ext-diag">
                  <div class="ext-diag-range">
                    数据池查询键 SUBJECTKEY：<code class="ext-diag-key">{{ person }}</code>
                  </div>
                  <div class="ext-diag-range">区间：{{ rangeOf(ch.unit.id).begin }} ~ {{ rangeOf(ch.unit.id).end }}</div>
                  <div v-for="v in managedDefs(ch, g)" :key="v.valuekey" class="ext-diag-row">
                    <div class="ext-diag-slot">{{ v.name }}（{{ v.valuekey }}）</div>
                    <template v-if="slotDiag(ch, g, v.valuekey)">
                      <div>注册行：{{ slotDiag(ch, g, v.valuekey)!.regNames.join('、') || '未配置（取不到数的常见原因）' }}</div>
                      <div>主体类型：{{ slotDiag(ch, g, v.valuekey)!.subjectTypes.join('、') || '—' }}</div>
                      <div>
                        SUBJECTKEY：
                        <code class="ext-diag-key">{{ subjectKeyText(slotDiag(ch, g, v.valuekey)!) }}</code>
                      </div>
                      <div>聚合方式：{{ POOL_AGGR_NAME[slotDiag(ch, g, v.valuekey)!.aggr] || slotDiag(ch, g, v.valuekey)!.aggr }}</div>
                      <div>
                        池内匹配行数：
                        <span :class="{ 'ext-diag-zero': slotDiag(ch, g, v.valuekey)!.poolRowCount === 0 }">
                          {{ slotDiag(ch, g, v.valuekey)!.poolRowCount }}
                        </span>
                      </div>
                      <div>零行策略：{{ MISSING_TEXT[slotDiag(ch, g, v.valuekey)!.missing] || slotDiag(ch, g, v.valuekey)!.missing }}</div>
                    </template>
                    <div v-else class="ext-diag-empty">取数后显示诊断</div>
                  </div>
                  <div class="ext-diag-hint">人类型按登录名匹配池行，SUBJECTKEY 须与数据池推送的 subjectKey 完全一致；填中文标签会取不到数。</div>
                </div>
              </el-popover>
            </div>
            <div v-for="v in managedDefs(ch, g)" :key="v.valuekey" class="pte-slot">
              <div class="pte-slot-label">
                {{ v.name }} <span class="pte-slot-key">{{ v.valuekey }}</span>
                <el-tag v-if="slotMeta(ch, g, v.valuekey)?.defaultValue" size="small" type="info" effect="plain">默认值</el-tag>
                <span v-else-if="(slotMeta(ch, g, v.valuekey)?.srcCount ?? 0) > 0" class="pte-slot-count">
                  池行 {{ slotMeta(ch, g, v.valuekey)?.srcCount }}
                </span>
              </div>
              <div class="pte-slot-entry">
                <!--值槽恒可编辑（与环评提取卡同尺）：取数自动填入、可随时手工覆盖-->
                <el-input-number v-if="v.valuetype === '3'"
                  :model-value="slotRaw(ch, g, v.valuekey)?.num ?? null" size="small"
                  :controls="false" placeholder="取数自动填入"
                  @update:model-value="(n: number | null) => onManualEdit(g, v, { num: n })" />
                <el-select v-else-if="v.valuetype === '11'"
                  :model-value="slotRaw(ch, g, v.valuekey)?.opt ?? ''" size="small"
                  placeholder="取数自动填入，可手工选" clearable
                  @update:model-value="(o: string) => onManualEdit(g, v, { opt: o })">
                  <el-option v-for="opt in parseOptions(v.options)" :key="opt.value"
                    :value="opt.value" :label="opt.label" />
                </el-select>
                <el-input v-else
                  :model-value="slotRaw(ch, g, v.valuekey)?.txt ?? ''" size="small"
                  placeholder="取数自动填入"
                  @update:model-value="(t: string) => onManualEdit(g, v, { txt: t })" />
              </div>
            </div>
          </div>
        </template>
        <template v-if="!ch.extract">
        <Perf_row_form v-for="g in ch.gitems" :key="g.id"
          :name="g.indname" :indkey="g.indkey"
          :view-only="writableValues(ch, g).length === 0"
          :values="writableValues(ch, g)" :order-values="g.values" :rows="draft[g.id] || []"
          :dynamic="g.dynamicadd === '1'" :lock-rows="g.dynamicadd === '1' && ci !== 0"
          empty-text="（本通道对此指标无槽位权限）" :placeholder-of="slotPlaceholderOf"
          :model-of="(vk, ri) => draft[g.id]?.[ri]?.[vk]"
          :options-of="(v) => toValueForm(g, v as GitemValueView).options ?? []"
          :echo-groups="echoGroups(ch, g)" :echo-text-of="echoTextOf(ch, g)"
          :state-of="(vk, ri) => cardSlotState(ch, g, vk, ri)"
          @value-input="(val, ri, patch) => onInlineInput(g, ri, val.valuekey, patch)"
          @slot-click="(val, ri) => openTestSlot(g, ri, val as GitemValueView)"
          @add-row="addRow(g.id)" @remove-row="(ri) => removeRow(g.id, ri)"
          @move-row="(from, to) => moveRow(g.id, from, to)">
          <template #name-tail>
            <el-tag v-if="g.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
          </template>
        </Perf_row_form>
        </template>
        <el-empty v-if="ch.gitems.length === 0" description="本组没有可评指标（或组内尚未挂接指标）"
          :image-size="60" class="gp-empty" />
      </div>
    </div>

    <div class="gts-footer-note">
      带 <span class="gts-req">*</span> 的为必填项，真实共评提交时未填无法提交（测试数据可强行存入）；
      一次存入=本人在本组合成票整体覆盖，他人通道的票原样保留。
    </div>
    <div class="gts-save">
      <el-button type="success" :loading="saving" @click="save">存入测试数据</el-button>
    </div>

    <!--沙盒紧凑窗：附件型禁用上传（无落库通道），其余类型与真实表单同件-->
    <PerfindicatorPreviewValueWin ref="valueWinRef" sandbox @confirm="onSlotConfirm" />
  </div>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//F7-S2 共评组测试录入体：宿主 perf_test_entry_win 经 openSharedWin 装入。
//2026-11-19 重构：渲染统一到 perf_row_form（与环评试算体同件），draft 改 SlotVal 三槽，
//通道三态/动态行首位通道增删/合成票保存格式等共评语义不变。
import { ref, computed, reactive, h } from 'vue';
import { ElMessageBox } from 'element-plus';
import { InfoFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import {
  parseRatablejson, parseExtractEvalRef, POOL_AGGR_NAME,
  type GitemNode, type GitemValueView, type RatableEntry, type UnitNode,
} from '../utils/perfproject';
import Perf_row_form from '../../components/perf_row_form.vue';
import {
  slotStateOf, slotPlaceholderOf, parseOptions, toValueForm, type SlotVal,
} from '../../utils/perfslot';
//F7-S4 取数纯逻辑收口公共件（环评体 7 型卡接入后两体共用，防两处复制漏改）
import {
  RANGE_OPTIONS, MISSING_TEXT, defaultRange, applyRangeKey, fetchExtract,
  type RangeKey, type ExtractRange, type SlotMeta, type SlotDiag,
} from '../utils/perfExtract';
import PerfindicatorPreviewValueWin
  from '../../perfindicator/components/perfindicator_preview_value_win.vue';

const emit = defineEmits<{ saved: [] }>();

/**宿主 init 入参 */
interface SharedEntryInit {
  name: string;
  items: GitemNode[];
  units: UnitNode[];
  ctx: { tdataId: string; groupId: string };
  personCtx?: { person: string; tickets: unknown[]; sharedTickets?: unknown[] };
}

const saving = ref(false);
const items = ref<GitemNode[]>([]);
const units = ref<UnitNode[]>([]);
const ctx = reactive({ tdataId: '', groupId: '' });
const person = ref('');
/**本人合成票回显源（全量槽位，含只读展示槽的合并值） */
const mine = ref<SharedTicket | null>(null);
/**窗内草稿：gitemId→行（每行 valuekey→SlotVal 三槽），动态行可多行 */
const draft = ref<Record<string, Array<Record<string, SlotVal>>>>({});

const SHARED_UNIT_ID = 'NONE';
const SHARED_RATER_KEY = 'SHARED';
/**只读展示槽在 perf_row_form 回显列组里的固定源名（值=同张合成票当前值） */
const SHOW_ONLY_SOURCE = '只读展示';

/*--------------------------------- F7-S4 7 型模拟取数（纯逻辑见 utils/perfExtract） ---------------------------------*/

/**每通道独立的取数范围/加载态/结局标记/槽元数据/人工修正开关 */
const extractRange = reactive<Record<string, ExtractRange>>({});
const extractLoading = reactive<Record<string, boolean>>({});
/**unitId → gitemId → collected/blocked/skipped */
const extractItemState = reactive<Record<string, Record<string, 'collected' | 'blocked' | 'skipped'>>>({});
/**unitId → gitemId → valuekey → 槽元数据（池行数/默认值标记） */
const extractSlotMeta = reactive<Record<string, Record<string, Record<string, SlotMeta>>>>({});
/**unitId → gitemId → valuekey → 取数诊断（注册行/主体/聚合/池行数/零行策略） */
const extractDiag = reactive<Record<string, Record<string, Record<string, SlotDiag>>>>({});
function rangeOf(unitId: string): ExtractRange {
  //渲染期只读：初始化已在 channels computed 中完成，避免 render 期间写 reactive 触发更新异常
  return extractRange[unitId] ?? defaultRange();
}
function onRangeKeyChange(unitId: string, key: RangeKey) {
  applyRangeKey(rangeOf(unitId), key);
}
/**el-date-picker value-format=YYYYMMDD 时回传字符串数组 */
function onCustomRangeStr(unitId: string, dates: [string, string] | null) {
  if (!dates || dates.length !== 2 || !dates[0] || !dates[1]) {
    return;
  }
  rangeOf(unitId).begin = dates[0];
  rangeOf(unitId).end = dates[1];
}
function itemState(ch: Channel, g: GitemNode): 'collected' | 'blocked' | 'skipped' | '' {
  return extractItemState[ch.unit.id]?.[g.id] || '';
}
function slotMeta(ch: Channel, g: GitemNode, vk: string): SlotMeta | undefined {
  return extractSlotMeta[ch.unit.id]?.[g.id]?.[vk];
}
function slotDiag(ch: Channel, g: GitemNode, vk: string): SlotDiag | undefined {
  return extractDiag[ch.unit.id]?.[g.id]?.[vk];
}
function diagList(ch: Channel, g: GitemNode): SlotDiag[] {
  return managedDefs(ch, g).map((v) => slotDiag(ch, g, v.valuekey)).filter(Boolean) as SlotDiag[];
}
/**实际查询键（SUBJECTKEY）：人=登录名/标签原文、公司=NONE、机构=试算提示；多注册行顿号连接 */
function subjectKeyText(diag: SlotDiag): string {
  return (diag.subjectKeys ?? []).join('、') || '—';
}

/**调试算取数端点（不落库），结果写入草稿与状态标记 */
async function runExtract(ch: Channel): Promise<void> {
  if (!person.value) {
    notice.byError('缺少被评人上下文');
    return;
  }
  const range = rangeOf(ch.unit.id);
  if (!range.begin || !range.end) {
    notice.byError('请先选择取数日期范围');
    return;
  }
  extractLoading[ch.unit.id] = true;
  try {
    const data = await fetchExtract(ch.unit.id, person.value, range);
    extractItemState[ch.unit.id] = {};
    extractSlotMeta[ch.unit.id] = {};
    extractDiag[ch.unit.id] = {};
    if (data?.skipped) {
      for (const g of ch.gitems) {
        extractItemState[ch.unit.id][g.id] = 'skipped';
      }
      notice.byError('该单元触发跳过策略（零行+skip），共评 7 型已禁用此策略，请检查配置');
      return;
    }
    for (const item of data?.items || []) {
      extractItemState[ch.unit.id][item.gitemId] =
        item.state === 'blocked' ? 'blocked' : 'collected';
      extractSlotMeta[ch.unit.id][item.gitemId] = {};
      if (item.diagnostics) {
        extractDiag[ch.unit.id][item.gitemId] = item.diagnostics;
      }
      const g = ch.gitems.find((x) => x.id === item.gitemId);
      if (item.state === 'blocked') {
        //缺采：清掉该挂接接管槽的旧草稿值，避免展示陈旧数据
        clearManagedDraft(ch, item.gitemId);
        continue;
      }
      (draft.value[item.gitemId] ||= [{}]);
      (draft.value[item.gitemId][0] ||= {});
      for (const [vk, slot] of Object.entries(item.slots)) {
        const def = g?.values?.find((v) => v.valuekey === vk);
        const sv = def ? toSlotVal(slot.value, def) : undefined;
        if (sv) {
          draft.value[item.gitemId][0][vk] = sv;
        }
        extractSlotMeta[ch.unit.id][item.gitemId][vk] = {
          srcCount: slot.srcCount, defaultValue: slot.defaultValue,
        };
      }
    }
    notice.bySuccess('取数完成，确认无误后点「存入测试数据」');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    extractLoading[ch.unit.id] = false;
  }
}

/**blocked 结局：移除该挂接全部接管槽的草稿值（动态行首刀不涉及，恒静态 NONE 行） */
function clearManagedDraft(ch: Channel, gitemId: string) {
  const rows = draft.value[gitemId];
  if (!rows?.length) {
    return;
  }
  const managed = ch.managedSlots[gitemId] || new Set<string>();
  for (const vk of managed) {
    delete rows[0][vk];
  }
}

/**7 型接管槽的当前草稿值（供卡片直接渲染/编辑） */
function managedDefs(ch: Channel, g: GitemNode): GitemValueView[] {
  const managed = ch.managedSlots[g.id] || new Set<string>();
  return g.values.filter((v) => managed.has(v.valuekey));
}
function slotRaw(ch: Channel, g: GitemNode, vk: string): SlotVal | undefined {
  return draft.value[g.id]?.[0]?.[vk];
}
/**值槽手工填写/覆盖写草稿（值槽恒可编辑；取数自动填入后也可直接改，随合成票落库） */
function onManualEdit(g: GitemNode, v: GitemValueView, patch: Partial<SlotVal>) {
  (draft.value[g.id] ||= [{}]);
  (draft.value[g.id][0] ||= {});
  const cur = draft.value[g.id][0][v.valuekey] || { num: null, opt: '', txt: '' };
  draft.value[g.id][0][v.valuekey] = { ...cur, ...patch };
}

type SharedRow = { dynId: string; values: Record<string, unknown> };
type SharedTicket = {
  objkey: string; groupId: string; unitId: string; raterKey: string;
  items: Array<{ gitemId: string; indkey?: string; rows: SharedRow[] }>;
};

/*--------------------------------- 通道视图模型 ---------------------------------*/

/**
 * 人工通道对某挂接是否有任何槽位权限（三态宇宙）：
 * RATABLEJSON 缺该挂接键=全可评（保留）；有键且值非空=可写（保留）；
 * 空集=只看不填，仅当 SHOWVALUEJSON 含只读槽才保留；两者皆无=无权限，整卡隐藏。
 */
function channelGitemVisible(
  writable: Record<string, RatableEntry>,
  readable: Record<string, RatableEntry>,
  g: GitemNode,
): boolean {
  if (!Object.prototype.hasOwnProperty.call(writable, g.id)) {
    return true; //缺键=全可评 wildcard
  }
  const writableKeys = writable[g.id]?.values ?? [];
  if (writableKeys.length > 0) {
    return true;
  }
  //只看不填：SHOWVALUEJSON 中存在不在可写范围的只读槽
  return (readable[g.id]?.values ?? []).some((vk) => !isWritable(writable, g.id, vk));
}

interface Channel {
  unit: UnitNode;
  writable: Record<string, RatableEntry>;
  /**SHOWVALUEJSON 与 RATABLEJSON 同构 {gid:{values:[]}}，复用同一解析器（坏 JSON 容错返空对象） */
  readable: Record<string, RatableEntry>;
  gitems: GitemNode[];
  writableCount: number;
  readableCount: number;
  /**F7-S4：7 型数据提取通道标记 */
  extract: boolean;
  /**7 型：挂接 ID → 接管值槽集（只渲染这些槽） */
  managedSlots: Record<string, Set<string>>;
}

const channels = computed<Channel[]>(() =>
  units.value.slice().sort((a, b) => a.sortcode - b.sortcode).map((unit) => {
    const isExtract = unit.evaltype === '7';
    const managedSlots: Record<string, Set<string>> = {};
    if (isExtract) {
      //parseExtractEvalRef 已解包 values 层：items[gid] 即 valuekey→配置 的 Map
      const parsed = parseExtractEvalRef(unit.evalref);
      for (const [gid, entry] of Object.entries(parsed.items ?? {})) {
        managedSlots[gid] = new Set(Object.keys(entry ?? {}));
      }
    }
    const writable = parseRatablejson(unit.ratablejson);
    const readable = parseRatablejson(unit.showvaluejson);
    //7 型只展示 EVALREF 接管的挂接与槽位；人工通道过滤掉既不可写也不可读（无槽位权限）的挂接
    const gitems = isExtract
      ? items.value.filter((g) => managedSlots[g.id] && managedSlots[g.id].size > 0)
      : items.value.filter((g) => channelGitemVisible(writable, readable, g));
    let writableCount = 0;
    let readableCount = 0;
    for (const g of gitems) {
      if (isExtract) {
        writableCount += managedSlots[g.id]?.size || 0;
        continue;
      }
      const entry = writable[g.id];
      writableCount += entry ? entry.values.length : g.values.length;
      readableCount += (readable[g.id]?.values || [])
        .filter((vk) => !isWritable(writable, g.id, vk)).length;
    }
    return { unit, writable, readable, gitems, writableCount, readableCount,
      extract: isExtract, managedSlots };
  }));

const hasDynamic = computed(() => items.value.some((g) => g.dynamicadd === '1'));

/**本通道对某挂接的可写槽（三态：缺键=全可评；空集=只看不填返回空集） */
function writableSet(ch: Channel, gitemId: string): Set<string> | undefined {
  if (!Object.prototype.hasOwnProperty.call(ch.writable, gitemId)) {
    return undefined;
  }
  return new Set(ch.writable[gitemId]?.values ?? []);
}
function isWritable(ratable: Record<string, RatableEntry>, gitemId: string, vk: string): boolean {
  if (!Object.prototype.hasOwnProperty.call(ratable, gitemId)) {
    return true;
  }
  return (ratable[gitemId]?.values || []).includes(vk);
}
/**可写槽定义（喂 perf_row_form.values） */
function writableValues(ch: Channel, g: GitemNode): GitemValueView[] {
  const allowed = writableSet(ch, g.id);
  return allowed === undefined ? g.values : g.values.filter((v) => allowed.has(v.valuekey));
}
/**只读展示槽：SHOWVALUEJSON 内且不在可写范围（可写重叠不重复灰显） */
function showOnlyValues(ch: Channel, g: GitemNode): GitemValueView[] {
  const keys = ch.readable[g.id]?.values || [];
  return g.values.filter((v) => keys.includes(v.valuekey)
    && !isWritable(ch.writable, g.id, v.valuekey));
}
/**回显列组：固定单源，值取同张草稿的合并当前值 */
function echoGroups(ch: Channel, g: GitemNode) {
  const defs = showOnlyValues(ch, g);
  return defs.length ? [{ unitName: SHOW_ONLY_SOURCE, values: defs }] : [];
}
/**回显人话值（11 显档名、3 带单位），与环评试算体同尺 */
function formatEchoRaw(raw: unknown, def: GitemValueView | undefined): string {
  if (raw === undefined || raw === null || raw === '') {
    return '';
  }
  if (def?.valuetype === '11') {
    return parseOptions(def.options).find((o) => o.value === String(raw))?.label || String(raw);
  }
  if (def?.valuetype === '3' && def.unit) {
    return `${raw} ${def.unit}`;
  }
  return String(raw);
}
function echoTextOf(ch: Channel, g: GitemNode) {
  return (_source: string, vk: string, ri: number): string => {
    const def = g.values.find((v) => v.valuekey === vk);
    const slot = draft.value[g.id]?.[ri]?.[vk];
    if (!def || !slot) {
      return '';
    }
    const raw = def.valuetype === '3'
      ? slot.num
      : def.valuetype === '11' ? (slot.opt || null) : (slot.txt || null);
    return formatEchoRaw(raw, def);
  };
}

/*--------------------------------- 槽态与点槽/行内录入 ---------------------------------*/

/**槽三态（喂统一件 stateOf），口径同环评试算体 cardSlotState */
function cardSlotState(ch: Channel, g: GitemNode, valuekey: string, rowIdx: number) {
  const v = writableValues(ch, g).find((x) => x.valuekey === valuekey);
  if (!v) {
    return { filled: false, err: false, text: '' };
  }
  return slotStateOf(v, draft.value[g.id]?.[rowIdx]?.[valuekey],
    (opt) => parseOptions(v.options).find((o) => o.value === opt)?.label || '');
}

const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();
const pending = ref<{ gitemId: string; rowIdx: number; valuekey: string }>({
  gitemId: '', rowIdx: -1, valuekey: '',
});

function openTestSlot(g: GitemNode, rowIdx: number, v: GitemValueView) {
  const cur = draft.value[g.id]?.[rowIdx]?.[v.valuekey]
    || { num: null, opt: '', txt: '', files: [] };
  pending.value = { gitemId: g.id, rowIdx, valuekey: v.valuekey };
  valueWinRef.value?.openWin(toValueForm(g, v), { ...cur });
}
/**紧凑窗 confirm 首参即 valuekey（组件契约，与环评试算体同件） */
function onSlotConfirm(valuekey: string, sv: SlotVal) {
  const { gitemId, rowIdx } = pending.value;
  const key = valuekey || pending.value.valuekey;
  if (!gitemId || !key) {
    return;
  }
  (draft.value[gitemId] ||= [{}]);
  (draft.value[gitemId][rowIdx] ||= {})[key] = {
    num: sv.num, opt: sv.opt, txt: sv.txt, files: sv.files ?? [],
  };
}
/**行内直录回写（数字/日期/短文本/少选项） */
function onInlineInput(g: GitemNode, rowIdx: number, valuekey: string, patch: Partial<SlotVal>) {
  (draft.value[g.id] ||= [{}]);
  (draft.value[g.id][rowIdx] ||= {});
  const cur = draft.value[g.id][rowIdx][valuekey] || { num: null, opt: '', txt: '' };
  draft.value[g.id][rowIdx][valuekey] = { ...cur, ...patch };
}

/*--------------------------------- 动态行（仅第一位通道） ---------------------------------*/

function addRow(gitemId: string) {
  (draft.value[gitemId] ||= []).push({});
}
function removeRow(gitemId: string, idx: number) {
  ElMessageBox.confirm('确认删除该行？行内各通道当前值将一并删除。',
    '删除动态行', { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' })
    .then(() => {
      draft.value[gitemId]?.splice(idx, 1);
      if (!draft.value[gitemId]) {
        draft.value[gitemId] = [];
      }
    })
    .catch(() => { /*取消*/ });
}
function moveRow(gitemId: string, fromIdx: number, toIdx: number) {
  const rows = draft.value[gitemId];
  if (!rows || fromIdx < 0 || toIdx < 0 || fromIdx >= rows.length || toIdx >= rows.length) {
    return;
  }
  rows.splice(toIdx, 0, rows.splice(fromIdx, 1)[0]);
}

/*--------------------------------- 原始值↔三槽转换（同环评试算体口径） ---------------------------------*/

function rawValue(cur: SlotVal | undefined, v: GitemValueView): string | number | null {
  if (!cur) {
    return null;
  }
  if (v.valuetype === '3') {
    return cur.num;
  }
  if (v.valuetype === '11') {
    return cur.opt || null;
  }
  return cur.txt || null;
}
function toSlotVal(raw: unknown, v: GitemValueView): SlotVal | undefined {
  if (raw === null || raw === undefined) {
    return undefined;
  }
  if (v.valuetype === '3') {
    const n = Number(raw);
    return { num: Number.isFinite(n) ? n : null, opt: '', txt: '' };
  }
  if (v.valuetype === '11') {
    return { num: null, opt: String(raw), txt: '' };
  }
  return { num: null, opt: '', txt: String(raw) };
}

/*--------------------------------- 初始化与保存 ---------------------------------*/

const init = (p: SharedEntryInit) => {
  items.value = [...p.items].sort((a, b) => a.sortcode - b.sortcode);
  units.value = [...p.units].sort((a, b) => a.sortcode - b.sortcode);
  ctx.tdataId = p.ctx.tdataId;
  ctx.groupId = p.ctx.groupId;
  person.value = p.personCtx?.person || '';
  const tickets = (p.personCtx?.sharedTickets || []) as SharedTicket[];
  mine.value = tickets.find((t) => t.objkey === person.value) || null;
  draft.value = buildDraftFromTicket();
  //7 型通道预初始化取数范围（此时 units 已就绪，模板只读不写 reactive）
  for (const u of units.value) {
    if (u.evaltype === '7' && !extractRange[u.id]) {
      extractRange[u.id] = defaultRange();
    }
  }
};
defineExpose({ init, saveGroup: save });

/**合成票→窗内三槽草稿：静态恒一行 NONE；动态以票行位次序建行，
 * 零行时自动补一条空行（对齐环评试算体开窗即有一行；行增删归第一位通道，全通道共享该行） */
function buildDraftFromTicket(): Record<string, Array<Record<string, SlotVal>>> {
  const next: Record<string, Array<Record<string, SlotVal>>> = {};
  for (const g of items.value) {
    const item = mine.value?.items.find((it) => it.gitemId === g.id);
    if (g.dynamicadd !== '1') {
      const row: Record<string, SlotVal> = {};
      const sr = item?.rows.find((r) => r.dynId === 'NONE') ?? item?.rows[0];
      if (sr) {
        for (const v of g.values) {
          const sv = toSlotVal(sr.values[v.valuekey], v);
          if (sv) {
            row[v.valuekey] = sv;
          }
        }
      }
      next[g.id] = [row];
      continue;
    }
    const dynRows = (item?.rows || []).map((sr) => {
      const row: Record<string, SlotVal> = {};
      for (const v of g.values) {
        const sv = toSlotVal(sr.values[v.valuekey], v);
        if (sv) {
          row[v.valuekey] = sv;
        }
      }
      return row;
    });
    //动态指标零行：有评价人通道即补一空行，供第一位通道直接录入（与环评 rowsForUnit=[{}] 对齐）
    if (dynRows.length === 0 && units.value.length > 0) {
      dynRows.push({});
    }
    next[g.id] = dynRows;
  }
  return next;
}

/**组装本人合成票：每个挂接只出一个 item，多通道可写槽合并到同一批行
 * （旧实现按通道 flatMap 致同 gitem 多 item，回填 find 只取首个，非首通道值如领导点评 v006 丢失）。
 * 只读展示槽不进保存，空槽跳过；动态零行不出项。*/
function buildTicket(): SharedTicket {
  const itemsPayload = items.value.flatMap((g) => {
    //聚合该挂接在所有通道的可写槽定义（同槽位多通道配可写时去重，理论上重叠按可写处理）
    const defs: GitemValueView[] = [];
    const seenKeys = new Set<string>();
    for (const ch of channels.value) {
      //F7-S4：7 型只落 EVALREF 接管槽，人工通道走 RATABLEJSON 可写槽
      const slotDefs = ch.extract ? managedDefs(ch, g) : writableValues(ch, g);
      for (const v of slotDefs) {
        if (!seenKeys.has(v.valuekey)) {
          seenKeys.add(v.valuekey);
          defs.push(v);
        }
      }
    }
    if (defs.length === 0) {
      return [];
    }
    const draftRows = draft.value[g.id] || [];
    const rows = draftRows.map((row, ri) => {
      const values: Record<string, string | number> = {};
      for (const v of defs) {
        const raw = rawValue(row[v.valuekey], v);
        if (raw !== null && raw !== '') {
          values[v.valuekey] = raw;
        }
      }
      return { dynId: g.dynamicadd === '1' ? `d${ri + 1}` : 'NONE', values };
    });
    return rows.length ? [{ gitemId: g.id, indkey: g.indkey || '', rows }] : [];
  });
  return {
    objkey: person.value,
    groupId: ctx.groupId,
    unitId: SHARED_UNIT_ID,
    raterKey: SHARED_RATER_KEY,
    items: itemsPayload,
  };
}

/*---------------- 未填预检（与环评试算体同尺：只提醒不硬拦，测试数据允许强存） ----------------*/

/**某行某槽是否为空：数字看 num、单选取 opt、文本/日期看 txt；附件型不参与必填 */
function isSlotEmpty(v: GitemValueView, slot: SlotVal | undefined): boolean {
  if (v.valuetype === '3') {
    return slot?.num == null;
  }
  if (v.valuetype === '11') {
    return !slot?.opt;
  }
  return !(slot?.txt && slot.txt.trim());
}

/**收集未填项：必填缺口（isrequired=1，附件除外）+计分缺口（3/11 未填，去重后单列） */
function collectGaps(): { required: string[]; residual: string[] } {
  const required: string[] = [];
  const residual: string[] = [];
  for (const ch of channels.value) {
    for (const g of ch.gitems) {
      const defs = ch.extract ? managedDefs(ch, g) : writableValues(ch, g);
      (draft.value[g.id] || []).forEach((row, ri) => {
        const rowTag = g.dynamicadd === '1' ? `（行${ri + 1}）` : '';
        for (const v of defs) {
          const empty = isSlotEmpty(v, row[v.valuekey]);
          if (!empty) {
            continue;
          }
          const label = `${ch.unit.name}·${g.indname}${rowTag}·${v.name}`;
          if (v.isrequired === '1' && v.valuetype !== '7') {
            required.push(label);
          } else if (v.valuetype === '3' || v.valuetype === '11') {
            residual.push(label);
          }
        }
      });
    }
  }
  return { required, residual: residual.filter((x) => !required.includes(x)) };
}

async function save(): Promise<boolean> {
  if (!person.value) {
    notice.byError('缺少被评人上下文');
    return false;
  }
  //数据质量预检：有未填项时确认一次（测试数据可强行存入，与环评试算体一致）；
  //注意这区别于已移除的"覆盖本人票"无条件确认——仅在真有缺口时才出现
  const { required, residual } = collectGaps();
  if (required.length > 0 || residual.length > 0) {
    const lines: string[] = [];
    if (required.length > 0) {
      lines.push(`以下必填项未填，真实共评提交时无法提交（测试数据可强行存入）：${required.slice(0, 6).join('、')}`
        + `${required.length > 6 ? ` 等 ${required.length} 处` : ''}`);
    }
    if (residual.length > 0) {
      lines.push(`以下计分值未填，存入后运算时对应数据会按「异常」处理：${residual.slice(0, 6).join('、')}`
        + `${residual.length > 6 ? ` 等 ${residual.length} 处` : ''}`);
    }
    try {
      await ElMessageBox.confirm(
        h('div', lines.map((t, i) => h('p', { style: `margin:${i === 0 ? '0 0 8px' : '0'}` }, t))),
        '存在未填项', { type: 'warning', confirmButtonText: '仍要存入' });
    } catch {
      return false;
    }
  }
  const ticket = buildTicket();
  //覆盖本人合成票是"存入"按钮的天然语义（他人票保留、可反复重存、无不可逆后果），
  //与环评试算体对齐：不做无条件二次确认，直接落库，成功以 toast 反馈
  saving.value = true;
  try {
    //4 型组后端只认 sharedTickets（validateGroupData 丢弃其余键）；
    //旧实现错读 tickets 导致本人票被后端丢弃（"存不上"）且残留共评票原样回写
    const resp = await farm2Request.submit(
      `api/perftdata/${ctx.tdataId}/groupdata/${ctx.groupId}`,
      RequestTypeEnum.get, undefined) as { data?: { sharedTickets?: SharedTicket[] } };
    const body = resp.data || {};
    const others = (body.sharedTickets || []).filter((t) => t.objkey !== person.value);
    await farm2Request.submit(`api/perftdata/${ctx.tdataId}/groupdata/${ctx.groupId}`,
      RequestTypeEnum.put, undefined,
      { dataJson: JSON.stringify({ ...body, sharedTickets: [...others, ticket] }) });
    notice.bySuccess('已存入共评测试数据');
    emit('saved');
    return true;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return false;
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.gts {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.gts-tip {
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-radius: 6px;
  padding: 8px 10px;
}
/*通道分区：卡片皮（边框/底色/卡头虚线/标签）由弹窗壳 pte-card 统一主题接管，这里只留纵向布局；
  2026-12 视觉统一环评样本卡，原绿色左边条退役（提取通道仍靠 pte-card--extract 蓝边条区分）*/
.gts-channel {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
/*卡头视觉由 pte-card-head 接管，本类只保留名字/副标题/右侧统计 tag 的局部排版*/
.gts-channel-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--el-text-color-primary);
}
.gts-channel-sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.gts-channel-head .el-tag {
  margin-left: auto;
}
.gts-channel-alert {
  margin: 0;
}
/*卡身：提取通道不挂 pte-card-body 时，由此保留纵向布局（人工通道缩进由 pte-card-body 提供）*/
.gts-channel-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.gp-empty {
  margin: 8px 0;
}
.gts-footer-note {
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
}
.gts-req {
  color: var(--el-color-danger);
  font-style: normal;
}
.gts-save {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}
/*F7-S4 7 型取数区：卡片皮/工具条/子卡/值槽行已收口到弹窗壳 pte-* 统一主题（pte-toolbar/pte-sub-card/pte-slot），
  这里只留本组件特有的提示图标与诊断弹层（el-popover 渲染在 body，scoped 随 data-v 仍生效）*/
.ext-info {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 16px;
  margin-left: auto;
}
.ext-tip-line {
  line-height: 1.7;
}
.ext-diag-icon {
  margin-left: auto;
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 15px;
}
.ext-diag-icon.is-zero {
  color: var(--el-color-danger);
}
.ext-diag {
  font-size: 12px;
  line-height: 1.8;
  color: var(--el-text-color-regular);
}
.ext-diag-range {
  font-weight: 600;
  margin-bottom: 6px;
  padding-bottom: 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.ext-diag-row {
  padding: 4px 0;
}
.ext-diag-row + .ext-diag-row {
  border-top: 1px dashed var(--el-border-color-lighter);
}
.ext-diag-slot {
  font-weight: 600;
  margin-bottom: 2px;
}
.ext-diag-zero {
  color: var(--el-color-danger);
  font-weight: 700;
}
.ext-diag-empty {
  color: var(--el-text-color-placeholder);
}
.ext-diag-key {
  font-family: 'Courier New', monospace;
  font-weight: 700;
  color: var(--el-color-primary);
  background: var(--el-fill-color);
  padding: 0 4px;
  border-radius: 3px;
}
.ext-diag-hint {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px solid var(--el-border-color-lighter);
  color: var(--el-color-warning);
  line-height: 1.6;
}
</style>
