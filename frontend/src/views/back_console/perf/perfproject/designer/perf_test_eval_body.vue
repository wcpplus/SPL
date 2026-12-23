<template>
  <!--评价组测试录入体（R38 自 perfgroup_preview_win 测试弹窗抽出，可内嵌）：**一卡=一样本**
      （评价单元+评价人+数据全在卡内），「＋新增样本」加卡、「删除样本」删卡，
      R52 开窗按偏好自动给无票的可人工评价单元铺骨架草稿（7 型不参与手工补卡、幂等，存入才落库）；
      7 型数据提取单元另走自动「系统采集」卡（开窗恒出、不受偏好影响、禁手工建删）：
      卡内调 /perftdata/extract 模拟取数+缺采诊断，值槽恒可编辑（取数自动填入、可手工覆盖）；
      skip 结局只由后端按零行+跳过策略自动判定（无手工标记入口，与生产同尺），
      存票 raterKey=NONE（与生产系统票同款），跳过单元写组级 skippedUnitIds。
      一次存入=该被评人本组样本整体覆盖（删卡即删样本）。值槽按卡内单元 ratablejson
      可评宇宙过滤，动态行指标可加行，「存入测试数据」写 perf_tdata_group。
      单组模式（宿主 perf_test_entry_win 单 tab）与聚合组 tab 模式同体；本组件=P4/P5 真实评价表单母体。-->
  <div class="gte">
    <!--被评人兜底输入（人卡入口时锁定不显示，名字由宿主进标题）-->
    <div v-if="!personLocked" class="gt-head-card">
      <div class="gt-head-row">
        <span class="gt-head-label">被评人</span>
        <el-input v-model="testPersonInput" maxlength="64" class="gt-head-person"
          placeholder="任意标签名（套内自动建档，不限真人）" />
      </div>
    </div>
    <!--R51 只读引用：被引组对同一被评人的已有数据，填表参考；只读、不进本组保存与算分-->
    <div v-if="refPanels.length" class="gt-ref-zone">
      <div class="gt-ref-zone-title">
        只读引用
        <span class="gt-ref-zone-sub">（他组对该被评人的已有数据，仅供填表参考，不计入本组）</span>
      </div>
      <div v-for="rp in refPanels" :key="rp.view.groupId" class="gt-ref-card">
        <div class="gt-ref-card-head" @click="rp.expanded = !rp.expanded">
          <el-icon class="gt-ref-caret" :class="{ 'is-open': rp.expanded }"><ArrowRight /></el-icon>
          <span class="gt-ref-name">{{ rp.view.name }}</span>
          <el-tag size="small" type="info" effect="plain">
            {{ REF_GROUP_TYPE_NAME[rp.view.grouptype] || '分组' }}
          </el-tag>
        </div>
        <div v-show="rp.expanded" class="gt-ref-body">
          <div v-if="!personLocked" class="gt-ref-state">确定被评人后展示其在被引组的数据</div>
          <div v-else-if="rp.loading" class="gt-ref-state">加载中…</div>
          <div v-else-if="rp.failed" class="gt-ref-state">加载失败，关闭窗口重开可重试</div>
          <!--引用组：引用分摘要-->
          <template v-else-if="rp.view.grouptype === '3'">
            <div v-if="Object.keys(rp.refScores).length" class="gt-ref-scores">
              <div v-for="(vals, pk) in rp.refScores" :key="pk" class="gt-ref-score-line">
                <span class="gt-ref-score-name" :title="refLineName(rp.view, pk)">
                  {{ refLineName(rp.view, pk) }}
                </span>
                <span class="gt-ref-vals">
                  <span v-for="(v, vi) in (vals || [])" :key="vi" class="gt-ref-val"
                    :title="`${refLineName(rp.view, pk)}：${v}`">{{ v }}</span>
                  <span v-if="!(vals || []).length" class="gt-ref-val gt-ref-val--empty">—</span>
                </span>
              </div>
            </div>
            <div v-else class="gt-ref-state">该被评人在此引用组暂无引用分</div>
          </template>
          <!--聚合组：无直接数据-->
          <div v-else-if="rp.view.grouptype === '1'" class="gt-ref-state">
            聚合组无直接数据，其结果由子组汇总产生
          </div>
          <!--评价组：逐样本票（单元·评价人 + 逐指标已填值）-->
          <template v-else>
            <div v-if="rp.tickets.length" class="gt-ref-tickets">
              <div v-for="(t, ti) in rp.tickets" :key="ti" class="gt-ref-ticket">
                <div class="gt-ref-ticket-head">
                  <span class="gt-ref-ticket-unit" :title="refUnitName(rp.view, t.unitId)">
                    {{ refUnitName(rp.view, t.unitId) }}
                  </span>
                  <span class="gt-ref-ticket-rater">
                    <template v-if="t.raterKey">评价人：{{ t.raterKey }}</template>
                    <template v-else>匿名评价</template>
                  </span>
                </div>
                <div v-for="it in t.items" :key="it.gitemId" class="gt-ref-item">
                  <div class="gt-ref-item-name" :title="refItemName(rp.view, it.gitemId)">
                    {{ refItemName(rp.view, it.gitemId) }}
                  </div>
                  <div class="gt-ref-item-body">
                    <div v-for="(row, ri) in it.rows" :key="ri" class="gt-ref-row">
                      <span v-if="refDynamicItem(rp.view, it.gitemId)" class="gt-ref-row-no">
                        第 {{ ri + 1 }} 行
                      </span>
                      <span v-for="(raw, vk) in (row.values || {})" :key="vk" class="gt-ref-val"
                        :title="`${refValueName(rp.view, it.gitemId, vk)}：${refValueText(rp.view, it.gitemId, vk, raw)}`">
                        <i v-if="refMultiSlot(rp.view, it.gitemId)" class="gt-ref-val-key">
                          {{ refValueName(rp.view, it.gitemId, vk) }}
                        </i>
                        <span class="gt-ref-val-text">
                          {{ refValueText(rp.view, it.gitemId, vk, raw) }}
                        </span>
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
            <div v-else class="gt-ref-state">该被评人在此组暂无测试样本</div>
          </template>
        </div>
      </div>
    </div>
    <!--样本卡列表：每张卡自带单元+评价人+该单元可评值槽-->
    <div class="gt-cards">
      <div v-for="(c, ci) in testCards" :key="c.key"
        :ref="(el) => setCardEl(c.key, el as HTMLElement | null)"
        :class="['gt-card', { 'gt-card--flash': flashKeys.includes(c.key) }]">
        <div class="gt-card-head">
          <span class="gt-card-tag">样本 {{ ci + 1 }}</span>
          <!--身份只读：单元/评价人在建卡小窗一次定死，要改请删卡重建（2026-11-04 拍板）-->
          <span class="gt-head-unitname" :title="cardUnit(c)?.name">{{ cardUnit(c)?.name || '未知单元' }}</span>
          <span v-if="c.raterKey.trim()" class="gt-head-rater-text">评价人：{{ c.raterKey.trim() }}</span>
          <span v-else-if="cardAnonymous(c)" class="gt-head-rater-text gt-head-rater-text--anon">匿名评价</span>
          <el-button link type="danger" size="small" class="gt-card-del"
            @click="removeCard(ci)">删除样本</el-button>
        </div>
        <div v-if="cardAnonymous(c)" class="gt-head-note">
          <i class="gt-note-ico">ⓘ</i>该单元为匿名评价，评价人不参与聚合（引擎不按评价人聚合）
        </div>
        <div class="gt-card-body">
          <!--R36 行块统一件（card 形态：每指标一张子卡、值竖排，2026-11-04 拍板）：
              动态行/单元宇宙过滤值/卡内行状态全由 props 喂入，样式随组件走-->
          <Perf_row_form v-for="g in cardVisibleGitems(c)" :key="g.id"
            :name="g.indname" :indkey="g.indkey" :tip-html="indContent(g.indid)"
            :view-only="unitViewOnly(cardUnit(c), g)"
            :values="cardVisibleValues(c, g)" :order-values="g.values" :rows="c.rows[g.id] || []"
            :dynamic="g.dynamicadd === '1'" empty-text="（该单元不评此指标）"
            :placeholder-of="slotPlaceholderOf"
            :model-of="(vk, ri) => c.rows[g.id]?.[ri]?.[vk]"
            :options-of="(v) => toValueForm(g, v as GitemValueView).options ?? []"
            :echo-groups="cardEchoGroups(c, g)" :echo-text-of="cardEchoText(c, g)"
            :lock-rows="gitemRowLock(c, g)"
            :state-of="(vk, ri) => cardSlotState(c, g, vk, ri)"
            @value-input="(val, ri, patch) => onInlineInput(c, g, ri, val.valuekey, patch)"
            @slot-click="(val, ri) => openTestSlot(c, g, ri, val as GitemValueView)"
            @add-row="addCardRow(c, g.id)"
            @remove-row="(ri) => removeCardRow(c, g.id, ri)"
            @move-row="(from, to) => moveCardRow(c, g.id, from, to)">
            <template #name-tail>
              <el-tag v-if="g.dynamicadd === '1'" size="small" type="info" effect="plain">动态行</el-tag>
            </template>
          </Perf_row_form>
          <el-empty v-if="cardVisibleGitems(c).length === 0" description="该单元没有可评指标（或组内尚未挂接指标）"
            :image-size="60" class="gp-empty" />
        </div>
      </div>
      <!--7 型系统提取卡：开窗自动生成、不可手工建删；值从数据池实时取（不落库），存入才写系统票（raterKey=NONE）-->
      <div v-for="ec in extractCards" :key="ec.key" class="gt-card gt-card--extract">
        <div class="gt-card-head">
          <span class="gt-card-tag gt-card-tag--sys">系统采集</span>
          <span class="gt-head-unitname" :title="ec.unit.name">{{ ec.unit.name }}</span>
          <span class="gt-head-rater-text">数据提取 · 系统出票（无评价人）</span>
        </div>
        <div class="gt-ext-toolbar">
          <el-radio-group :model-value="ec.range.key" size="small"
            @change="(k: RangeKey) => onCardRangeKey(ec, k)">
            <el-radio-button v-for="o in RANGE_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</el-radio-button>
          </el-radio-group>
          <el-date-picker v-if="ec.range.key === 'custom'"
            :model-value="[ec.range.begin, ec.range.end]"
            type="daterange" value-format="YYYYMMDD" size="small" range-separator="至"
            start-placeholder="起" end-placeholder="止"
            @update:model-value="(v: [string, string] | null) => onCardCustomRange(ec, v)" />
          <el-button type="primary" size="small" :loading="ec.loading"
            @click="runExtractCard(ec)">从数据池取数</el-button>
          <el-tooltip placement="top" effect="light">
            <template #content>
              <div>取数与生产运行期同一套口径（聚合/缺采/默认值）。</div>
              <div>结果仅在测试窗内，点底部「存入测试数据」才落库为系统票。</div>
              <div>机构主体在试算花名册无 orgid，会按缺采收口。</div>
            </template>
            <el-icon class="gt-ext-info"><InfoFilled /></el-icon>
          </el-tooltip>
        </div>
        <el-alert v-if="ec.skipped" type="warning" :closable="false" show-icon class="gt-ext-skip-alert"
          title="取数结果：数据池零行且空值策略为「跳过」，本单元自动跳过；存入后运算将整体跳过本单元（不产出系统票，权重按引擎规则重分摊）。数据恢复后重新点取数可自动解除" />
        <div v-for="g in extractManagedGitems(ec)" :key="g.id" class="gt-ext-card">
          <div class="gt-ext-card-head">
            <span class="gt-ext-card-name">{{ g.indname || g.indkey || g.id }}</span>
            <el-tag v-if="extractItemState(ec, g) === 'collected'" size="small" type="success" effect="plain">已采</el-tag>
            <el-tag v-else-if="extractItemState(ec, g) === 'blocked'" size="small" type="danger" effect="plain">缺采</el-tag>
            <el-tag v-else-if="extractItemState(ec, g) === 'skipped'" size="small" type="warning" effect="plain">跳过</el-tag>
            <el-tag v-else size="small" type="info" effect="plain">待取数</el-tag>
            <el-popover v-if="extractDiagList(ec, g).length" placement="top" :width="340" trigger="hover">
              <template #reference>
                <el-icon class="gt-ext-diag-icon"
                  :class="{ 'is-zero': extractDiagList(ec, g).some((d) => d.poolRowCount === 0) }">
                  <InfoFilled />
                </el-icon>
              </template>
              <div class="gt-ext-diag">
                <div class="gt-ext-diag-range">
                  数据池查询键 SUBJECTKEY：<code class="gt-ext-diag-key">{{ personLocked || testPersonInput || '—' }}</code>
                </div>
                <div class="gt-ext-diag-range">区间：{{ ec.range.begin }} ~ {{ ec.range.end }}</div>
                <div v-for="v in extractManagedDefs(ec, g)" :key="v.valuekey" class="gt-ext-diag-row">
                  <div class="gt-ext-diag-slot">{{ v.name }}（{{ v.valuekey }}）</div>
                  <template v-if="extractSlotDiag(ec, g, v.valuekey)">
                    <div>注册行：{{ extractSlotDiag(ec, g, v.valuekey)!.regNames.join('、') || '未配置（取不到数的常见原因）' }}</div>
                    <div>主体类型：{{ extractSlotDiag(ec, g, v.valuekey)!.subjectTypes.join('、') || '—' }}</div>
                    <div>
                      SUBJECTKEY：<code class="gt-ext-diag-key">{{ extractSubjectKeyText(extractSlotDiag(ec, g, v.valuekey)!) }}</code>
                    </div>
                    <div>聚合方式：{{ POOL_AGGR_NAME[extractSlotDiag(ec, g, v.valuekey)!.aggr] || extractSlotDiag(ec, g, v.valuekey)!.aggr }}</div>
                    <div>
                      池内匹配行数：
                      <span :class="{ 'gt-ext-diag-zero': extractSlotDiag(ec, g, v.valuekey)!.poolRowCount === 0 }">
                        {{ extractSlotDiag(ec, g, v.valuekey)!.poolRowCount }}
                      </span>
                    </div>
                    <div>零行策略：{{ MISSING_TEXT[extractSlotDiag(ec, g, v.valuekey)!.missing] || extractSlotDiag(ec, g, v.valuekey)!.missing }}</div>
                  </template>
                  <div v-else class="gt-ext-diag-empty">取数后显示诊断</div>
                </div>
                <div class="gt-ext-diag-hint">人类型按登录名匹配池行，SUBJECTKEY 须与数据池推送的 subjectKey 完全一致；填中文标签会取不到数。</div>
              </div>
            </el-popover>
          </div>
          <div v-for="v in extractManagedDefs(ec, g)" :key="v.valuekey" class="gt-ext-slot">
            <div class="gt-ext-slot-label">
              {{ v.name }} <span class="gt-ext-slot-key">{{ v.valuekey }}</span>
              <el-tag v-if="extractSlotMeta(ec, g, v.valuekey)?.defaultValue" size="small" type="info" effect="plain">默认值</el-tag>
              <span v-else-if="(extractSlotMeta(ec, g, v.valuekey)?.srcCount ?? 0) > 0" class="gt-ext-slot-count">
                池行 {{ extractSlotMeta(ec, g, v.valuekey)?.srcCount }}
              </span>
            </div>
            <div class="gt-ext-slot-entry">
              <!--值槽恒可编辑：取数自动填入、可随时手工覆盖（跳过态禁用，跳过单元不产票）-->
              <el-input-number v-if="v.valuetype === '3'"
                :model-value="extractSlotRaw(ec, g, v.valuekey)?.num ?? null" size="small"
                :controls="false" :disabled="ec.skipped" placeholder="取数自动填入"
                @update:model-value="(n: number | null) => onExtractManualEdit(ec, g, v, { num: n })" />
              <el-select v-else-if="v.valuetype === '11'"
                :model-value="extractSlotRaw(ec, g, v.valuekey)?.opt ?? ''" size="small"
                :disabled="ec.skipped" placeholder="取数自动填入，可手工选" clearable
                @update:model-value="(o: string) => onExtractManualEdit(ec, g, v, { opt: o })">
                <el-option v-for="opt in parseOptions(v.options)" :key="opt.value"
                  :value="opt.value" :label="opt.label" />
              </el-select>
              <el-input v-else
                :model-value="extractSlotRaw(ec, g, v.valuekey)?.txt ?? ''" size="small"
                :disabled="ec.skipped" placeholder="取数自动填入"
                @update:model-value="(t: string) => onExtractManualEdit(ec, g, v, { txt: t })" />
            </div>
          </div>
        </div>
        <el-empty v-if="extractManagedGitems(ec).length === 0" :image-size="60" class="gp-empty"
          description="该提取单元未接管任何指标值（请在单元的提取规则中勾选接管）" />
      </div>
      <div v-if="testCards.length === 0 && extractCards.length === 0" class="gt-cards-empty">
        该被评人在本组还没有样本，点下方「＋ 新增样本」创建
      </div>
      <div v-if="manualAddUnits.length > 0" class="gt-card-add" @click="openAddDialog">＋ 新增样本</div>
      <div v-else class="gt-card-note">
        本组评价单元均为系统自动提取，取数卡已在上方自动生成，无需手工新增
      </div>
    </div>
    <div class="gt-footer-note">
      指标汇总到评价人：{{ aggrLabel }}
      <br />带 <span class="gt-req">*</span> 的为必填项，真实评价时未填无法提交（测试数据可强行存入）；
      计分值未填满的样本，运算时将按「异常样本」整个丢弃；删卡后存入=删除该样本
    </div>
    <div class="gte-save">
      <el-button type="success" :loading="testSaving" @click="saveTestTickets">存入测试数据</el-button>
    </div>
    <PerfindicatorPreviewValueWin ref="testValueWinRef" sandbox @confirm="onTestSlotConfirm" />

    <!--新建样本：先定身份（评价单元+评价人），提交后只录数据；身份只读、改请删卡重建-->
    <el-dialog v-model="addWinOpen" title="新增样本" width="460px" append-to-body
      :close-on-click-modal="false" class="gt-add-dialog">
      <el-form label-width="84px" @submit.prevent>
        <el-form-item label="评价单元" required>
          <el-select v-model="addUnitId" placeholder="选择评价单元" class="gt-add-unit"
            @change="onAddUnitChange">
            <el-option v-for="u in addUnitOptions" :key="u.id" :value="u.id"
              :label="u.disabled ? `${u.name}（已建卡）` : u.name" :disabled="u.disabled" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="addUnit && !cardAnonUnit(addUnit)" label="评价人" required>
          <el-input v-model="addRater" maxlength="64" placeholder="评价人登录名或任意标识（如 lisi）" />
        </el-form-item>
        <el-form-item v-if="addUnit && cardAnonUnit(addUnit)" label="评价人">
          <span class="gt-add-anon">该单元为匿名评价，无需填写评价人</span>
        </el-form-item>
        <div v-if="multiRaterUnit(addUnit)" class="gt-add-hint">
          该单元可有多位评价人（岗位/职务/360评价组），如还需其他评价人的票，请再次新增并填写不同评价人
        </div>
      </el-form>
      <template #footer>
        <el-button @click="addWinOpen = false">取消</el-button>
        <el-button type="primary" @click="confirmAddCard">创建并录入</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
//--------------------------------------------------------------------------------------------------
//评价组测试录入体（R38 抽体）：宿主 perf_test_entry_win 装进弹窗（单组=无 tab；聚合组=每评价组一 tab）。
//全部逻辑自 perfgroup_preview_win 测试模式原样迁出（R29 样本卡/R32 不自动建卡/R36 行块统一件口径不变）。
import { ref, reactive, computed, nextTick, h, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { ArrowRight, InfoFilled } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import {
  CHILD_AGGR_NAME, POOL_AGGR_NAME, parseExtractEvalRef,
  type GitemNode, type GitemValueView, type UnitNode, type RefGroupView,
} from '../utils/perfproject';
import {
  RANGE_OPTIONS, MISSING_TEXT, defaultRange, applyRangeKey, fetchExtract,
  type RangeKey, type ExtractRange, type SlotMeta, type SlotDiag,
} from '../utils/perfExtract';
import Perf_row_form from '../../components/perf_row_form.vue';
import { slotStateOf, slotPlaceholderOf, parseOptions, toValueForm, type SlotVal } from '../../utils/perfslot';
import PerfindicatorPreviewValueWin
  from '../../perfindicator/components/perfindicator_preview_value_win.vue';
import { tdataAutoFillPref } from '../../utils/perftestpref';

const emit = defineEmits<{ saved: [] }>();

/**宿主 init 入参（原 openTestWin 签名同构；script setup 禁 export，局部类型经 defineExpose 结构化对外）*/
interface EvalEntryInit {
  name: string;
  items: GitemNode[];
  aggr: string;
  units: UnitNode[];
  ctx: { tdataId: string; groupId: string };
  personCtx?: {
    person: string; tickets: unknown[]; focus?: string;
    /**组级 DATAJSON.skippedUnitIds（7 型 skip 结局模拟的回显源）*/
    skippedUnitIds?: string[];
  };
  /**R51：只读引用视图（被引组同被评人数据在录入体顶部只读挂载）*/
  refViews?: RefGroupView[];
}

const testSaving = ref(false);
const testGitems = ref<GitemNode[]>([]);
const testUnits = ref<UnitNode[]>([]);
const testCtx = reactive({ tdataId: '', groupId: '' });
const itemagg = ref('weighted_sum');
const aggrLabel = computed(() => CHILD_AGGR_NAME[itemagg.value] || itemagg.value);
/**R21 人主导形态：从人卡点被评人进入——被评人锁定（名字进宿主标题）；空=兜底入口手填*/
const personLocked = ref('');
const testPersonInput = ref('');

/*-------------- R51 只读引用：被引组同被评人数据（只看不改，不进保存/算分） --------------*/
type RefTicketItem = { gitemId: string; rows: Array<{ dynId?: string; values?: Record<string, unknown> }> };
type RefPanel = {
  view: RefGroupView;
  loading: boolean;
  failed: boolean;
  expanded: boolean;
  /**评价组：该被评人在被引组的样本票（空值行已剔除）*/
  tickets: Array<{ unitId: string; raterKey: string; items: RefTicketItem[] }>;
  /**引用组：该被评人的引用分（prokey→分数行）*/
  refScores: Record<string, number[]>;
};
const refPanels = ref<RefPanel[]>([]);
const REF_GROUP_TYPE_NAME: Record<string, string> = { '1': '聚合组', '2': '环评组', '3': '引用组', '4': '共评组' };

/**拉取一个被引组的 groupdata 并按锁定被评人过滤；失败只标记本块，不阻塞录入*/
const loadRefPanel = async (rp: RefPanel): Promise<void> => {
  const person = personLocked.value;
  if (!person) { rp.loading = false; return; }
  try {
    const resp = await farm2Request.submit(
      `api/perftdata/${testCtx.tdataId}/groupdata/${rp.view.groupId}`,
      RequestTypeEnum.get, undefined) as { data?: Record<string, unknown> };
    const gd = resp.data || {};
    if (rp.view.grouptype === '3') {
      const all = (gd.refScores as Record<string, Record<string, number[]>>) || {};
      rp.refScores = all[person] || {};
    } else {
      const all = (gd.tickets as Array<Record<string, unknown>>) || [];
      rp.tickets = all
        .filter((t) => String(t.objkey || '') === person)
        .map((t) => ({
          unitId: String(t.unitId || ''),
          raterKey: String(t.raterKey || ''),
          items: (((t.items as RefTicketItem[]) || []).map((it) => ({
            gitemId: it.gitemId,
            rows: (it.rows || []).filter((r) => r.values && Object.keys(r.values).length > 0),
          }))).filter((it) => it.rows.length > 0),
        }))
        .filter((t) => t.items.length > 0);
    }
  } catch {
    rp.failed = true;
  } finally {
    rp.loading = false;
  }
};

/**被引组票值人话化：数字带单位/选项显档名/文本直显；值宇宙缺失落原值兜底*/
const refValueText = (view: RefGroupView, gitemId: string, valuekey: string, raw: unknown): string => {
  if (raw === null || raw === undefined || raw === '') { return ''; }
  const g = view.gitems.find((x) => x.id === gitemId);
  const v = g?.values.find((x) => x.valuekey === valuekey);
  if (!v) { return String(raw); }
  if (v.valuetype === '3') { return v.unit ? `${raw} ${v.unit}` : String(raw); }
  if (v.valuetype === '11') {
    return parseOptions(v.options).find((o) => o.value === String(raw))?.label ?? String(raw);
  }
  return String(raw);
};
const refUnitName = (view: RefGroupView, unitId: string): string =>
  view.units.find((u) => u.id === unitId)?.name || unitId;
const refItemName = (view: RefGroupView, gitemId: string): string =>
  view.gitems.find((g) => g.id === gitemId)?.indname || gitemId;
const refLineName = (view: RefGroupView, prokey: string): string =>
  view.refLines?.find((l) => l.prokey === prokey)?.name || prokey;
/**值槽中文名（值宇宙缺失落原始键，保证 title 永远有内容）*/
const refValueName = (view: RefGroupView, gitemId: string, valuekey: string): string =>
  view.gitems.find((g) => g.id === gitemId)?.values.find((v) => v.valuekey === valuekey)?.name || valuekey;
/**多值槽指标（>1 时药丸内补槽名前缀，单值槽保持简洁）*/
const refMultiSlot = (view: RefGroupView, gitemId: string): boolean =>
  (view.gitems.find((g) => g.id === gitemId)?.values.length || 0) > 1;
/**动态加行指标（多行时逐行带行号）*/
const refDynamicItem = (view: RefGroupView, gitemId: string): boolean =>
  view.gitems.find((g) => g.id === gitemId)?.dynamicadd === '1';

/**R29 样本卡：一卡=一样本（单元+评价人+四层草稿 rows）；origin=预填原票（保存按人整体覆盖无需逐票diff）*/
type TestCard = {
  key: string;
  objkey: string;
  unitId: string;
  raterKey: string;
  rows: Record<string, Array<Record<string, SlotVal>>>;
};
const testCards = ref<TestCard[]>([]);
const testCardSeq = ref(0);

/*-------------- 7 型系统提取卡（开窗自动出卡；生产系统票 raterKey=NONE 的试算同款） --------------*/
/**系统票评价人键（与生产 ExtractionResolver 落库口径一致，抽屉票签据此显"系统采集"）*/
const SYSTEM_RATER_KEY = 'NONE';
/**一卡=一个 7 型单元：接管槽+三槽草稿+取数范围/状态/诊断；值槽恒可编辑，skipped 只由取数自动判定*/
type ExtractCard = {
  key: string;
  unit: UnitNode;
  /**gitemId → 接管值槽集（EVALREF v3 解包）*/
  managed: Record<string, Set<string>>;
  /**与手工卡同构的三槽草稿（系统取数只产静态单行；只渲染/保存接管槽）*/
  rows: Record<string, Array<Record<string, SlotVal>>>;
  range: ExtractRange;
  loading: boolean;
  itemState: Record<string, 'collected' | 'blocked' | 'skipped'>;
  slotMeta: Record<string, Record<string, SlotMeta>>;
  diag: Record<string, Record<string, SlotDiag>>;
  /**整单元跳过（存组级 skippedUnitIds；引擎跳过本单元并重分摊权重，只由取数自动判定）*/
  skipped: boolean;
};
const extractCards = ref<ExtractCard[]>([]);
let extractCardSeq = 0;
/**可手工建卡单元（7 型唯一入口=自动出卡，禁手工造卡）*/
const manualAddUnits = computed(() => testUnits.value.filter((u) => u.evaltype !== '7'));
const isExtractUnitId = (unitId: string): boolean =>
  testUnits.value.some((u) => u.id === unitId && u.evaltype === '7');
/**提取卡上渲染的挂接=EVALREF 实际接管且组内存在的指标*/
const extractManagedGitems = (ec: ExtractCard): GitemNode[] =>
  testGitems.value.filter((g) => (ec.managed[g.id]?.size ?? 0) > 0);
const extractManagedDefs = (ec: ExtractCard, g: GitemNode): GitemValueView[] =>
  g.values.filter((v) => ec.managed[g.id]?.has(v.valuekey));
const extractItemState = (ec: ExtractCard, g: GitemNode): '' | 'collected' | 'blocked' | 'skipped' =>
  ec.itemState[g.id] || '';
const extractSlotMeta = (ec: ExtractCard, g: GitemNode, vk: string): SlotMeta | undefined =>
  ec.slotMeta[g.id]?.[vk];
const extractSlotDiag = (ec: ExtractCard, g: GitemNode, vk: string): SlotDiag | undefined =>
  ec.diag[g.id]?.[vk];
const extractDiagList = (ec: ExtractCard, g: GitemNode): SlotDiag[] =>
  extractManagedDefs(ec, g).map((v) => extractSlotDiag(ec, g, v.valuekey)).filter(Boolean) as SlotDiag[];
/**实际查询键（SUBJECTKEY）：多注册行顿号连接*/
const extractSubjectKeyText = (diag: SlotDiag): string =>
  (diag.subjectKeys ?? []).join('、') || '—';
const extractSlotRaw = (ec: ExtractCard, g: GitemNode, vk: string): SlotVal | undefined =>
  ec.rows[g.id]?.[0]?.[vk];
/**值槽手工填写/覆盖写草稿（值槽恒可编辑；取数自动填入后也可直接改，随测试数据落库）*/
const onExtractManualEdit = (ec: ExtractCard, g: GitemNode, v: GitemValueView,
  patch: Partial<SlotVal>): void => {
  ec.rows[g.id] ||= [{}];
  ec.rows[g.id][0] ||= {};
  const cur = ec.rows[g.id][0][v.valuekey] || { num: null, opt: '', txt: '' };
  ec.rows[g.id][0][v.valuekey] = { ...cur, ...patch };
};
const onCardRangeKey = (ec: ExtractCard, key: RangeKey): void => applyRangeKey(ec.range, key);
/**el-date-picker value-format=YYYYMMDD 时回传字符串数组*/
const onCardCustomRange = (ec: ExtractCard, dates: [string, string] | null): void => {
  if (!dates || dates.length !== 2 || !dates[0] || !dates[1]) { return; }
  ec.range.begin = dates[0];
  ec.range.end = dates[1];
};
/**调试算取数端点（不落库），结果写提取卡草稿与状态标记。
 *  skip 结局只由后端按"零行+skip 策略"自动判定（与生产同尺），不提供手工标记入口*/
const runExtractCard = async (ec: ExtractCard): Promise<void> => {
  const person = (personLocked.value || testPersonInput.value).trim();
  if (!person) { notice.byError('请先填写被评人（任意标签名）'); return; }
  if (!ec.range.begin || !ec.range.end) { notice.byError('请先选择取数日期范围'); return; }
  ec.loading = true;
  try {
    const data = await fetchExtract(ec.unit.id, person, ec.range);
    ec.itemState = {};
    ec.slotMeta = {};
    ec.diag = {};
    if (data.skipped) {
      //整单元 skip（零行+skip 策略）：后端自动判定，前端只同步状态；存入后写 skippedUnitIds
      ec.skipped = true;
      for (const gid of Object.keys(ec.managed)) {
        ec.itemState[gid] = 'skipped';
        ec.rows[gid] = [{}];
      }
      notice.byError('取数结果：数据池零行且空值策略为「跳过」，本单元自动跳过；存入后运算将整体跳过本单元');
      return;
    }
    ec.skipped = false;
    for (const item of data.items || []) {
      if (!ec.managed[item.gitemId]) { continue; }
      ec.itemState[item.gitemId] = item.state === 'blocked' ? 'blocked' : 'collected';
      ec.slotMeta[item.gitemId] = {};
      if (item.diagnostics) { ec.diag[item.gitemId] = item.diagnostics; }
      const g = testGitems.value.find((x) => x.id === item.gitemId);
      if (item.state === 'blocked') {
        //缺采：清掉接管槽旧草稿，避免展示陈旧数据
        for (const vk of ec.managed[item.gitemId]) { delete ec.rows[item.gitemId][0][vk]; }
        continue;
      }
      ec.rows[item.gitemId] ||= [{}];
      ec.rows[item.gitemId][0] ||= {};
      for (const [vk, slot] of Object.entries(item.slots)) {
        if (!ec.managed[item.gitemId].has(vk)) { continue; }
        const def = g?.values.find((v) => v.valuekey === vk);
        const sv = def ? toSlotVal(slot.value, def) : undefined;
        if (sv) { ec.rows[item.gitemId][0][vk] = sv; }
        ec.slotMeta[item.gitemId][vk] = { srcCount: slot.srcCount, defaultValue: slot.defaultValue };
      }
    }
    notice.bySuccess('取数完成，确认无误后点「存入测试数据」');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    ec.loading = false;
  }
};
/**开窗构建提取卡：每 7 型单元一张（不受 R52 偏好影响），已存系统票/跳过标记回显*/
const buildExtractCards = (savedSkipped: Set<string>): void => {
  extractCards.value = testUnits.value.filter((u) => u.evaltype === '7').map((u) => {
    const parsed = parseExtractEvalRef(u.evalref);
    const managed: Record<string, Set<string>> = {};
    const rows: Record<string, Array<Record<string, SlotVal>>> = {};
    for (const g of testGitems.value) {
      const vkeys = Object.keys(parsed.items[g.id] || {});
      if (vkeys.length === 0) { continue; }
      managed[g.id] = new Set(vkeys);
      rows[g.id] = [{}];
    }
    const ec: ExtractCard = {
      key: 'ec' + (++extractCardSeq), unit: u, managed, rows,
      range: defaultRange(), loading: false,
      itemState: {}, slotMeta: {}, diag: {},
      skipped: savedSkipped.has(u.id),
    };
    //已存系统票（raterKey=NONE）按接管槽回显（cardFromTicket 给全量行，这里只取接管挂接）
    const saved = originTickets.value.find((t) => t.unitId === u.id);
    if (saved) {
      const full = cardFromTicket(saved);
      for (const gid of Object.keys(managed)) {
        if (full.rows[gid]) { ec.rows[gid] = full.rows[gid]; }
        const hasVal = [...managed[gid]].some((vk) => ec.rows[gid]?.[0]?.[vk]);
        if (hasVal) { ec.itemState[gid] = 'collected'; }
      }
    }
    if (ec.skipped) {
      for (const gid of Object.keys(managed)) { ec.itemState[gid] = 'skipped'; }
    }
    return ec;
  });
};
/**该被评人已存票（回显回落源；窗内卡草稿优先于它，见 cardEchoText）*/
type OriginTicket = {
  objkey: string; unitId: string; raterKey?: string;
  items?: Array<{ gitemId: string; rows?: Array<{ dynId?: string; values?: Record<string, unknown> }> }>;
};
/**全量已存票（同单元多评价人时多张；建卡预填按 unit+rater 精确匹配）*/
const originTickets = ref<OriginTicket[]>([]);
/**回显文本查找用：unitId→票（同单元多张时取首张，与既有回显口径一致）*/
const originByUnit = computed<Map<string, OriginTicket>>(() => {
  const m = new Map<string, OriginTicket>();
  for (const t of originTickets.value) { m.set(t.unitId, t); }
  return m;
});
const testValueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();
/**当前开槽定位（confirm 按 cardKey 回写）*/
const testPending = ref<{ cardKey: string; gitemId: string; rowIdx: number }>(
  { cardKey: '', gitemId: '', rowIdx: -1 });

const removeCard = (idx: number) => { testCards.value.splice(idx, 1); };

/*-------------- 新建样本小窗（2026-11-04：先定身份再录数据，卡头只读） --------------*/
const addWinOpen = ref(false);
const addUnitId = ref('');
const addRater = ref('');
/**卡 DOM 引用（新卡落位滚动+高亮用）*/
const cardEls = new Map<string, HTMLElement>();
const setCardEl = (key: string, el: HTMLElement | null) => {
  if (el) { cardEls.set(key, el); } else { cardEls.delete(key); }
};
/**短暂高亮的卡 key*/
const flashKeys = ref<string[]>([]);
const focusCard = (key: string) => {
  nextTick(() => {
    cardEls.get(key)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  });
  flashKeys.value = flashKeys.value.filter((k) => k !== key).concat(key);
  window.setTimeout(() => {
    flashKeys.value = flashKeys.value.filter((k) => k !== key);
  }, 1400);
};
/**单元是否匿名评价（匿名=无需评价人名）*/
const cardAnonUnit = (u: UnitNode | undefined): boolean => u?.anonymous === '1';
/**单元是否可多评价人（3/4/6 天然多人；5 指定人>1 也多人；7 数据提取为系统票不可手工造卡；
 *  与设计窗 multiRater 同口径）*/
const multiRaterUnit = (u: UnitNode | undefined): boolean => {
  if (!u) { return false; }
  if (u.evaltype === '5') {
    try {
      return (JSON.parse(u.evalref || '{}').users || []).length !== 1;
    } catch { return true; }
  }
  return ['3', '4', '6'].includes(u.evaltype);
};
/**单实例单元（本人/直属上级/单人指定）每被评人只该一张卡：已建卡则置灰。
 *  7 型数据提取不参与手工建卡（唯一入口=开窗自动生成的系统提取卡），下拉直接不出*/
const addUnitOptions = computed(() => {
  //单实例单元：已有卡 或 有已存票（含本会话删卡未存入的情形）都置灰，防重建被旧票身份覆盖
  const used = new Set(testCards.value.map((c) => c.unitId));
  const savedSingle = new Set(originTickets.value
    .filter((t) => {
      const u = testUnits.value.find((x) => x.id === t.unitId);
      return !!u && u.evaltype !== '7' && !multiRaterUnit(u);
    })
    .map((t) => t.unitId));
  return manualAddUnits.value.map((u) => ({
    id: u.id,
    name: u.name,
    disabled: !multiRaterUnit(u) && (used.has(u.id) || savedSingle.has(u.id)),
  }));
});
const addUnit = computed(() => testUnits.value.find((u) => u.id === addUnitId.value));
/**选单元后评价人给方便默认值（本人/直属上级试算常用，可改）；匿名清空*/
const onAddUnitChange = () => {
  const u = addUnit.value;
  if (!u || cardAnonUnit(u)) { addRater.value = ''; return; }
  if (u.evaltype === '1') { addRater.value = '本人'; }
  else if (u.evaltype === '2') { addRater.value = '直属上级'; }
};

/*-------------- R52 开窗自动补齐（偏好开关在被评人表单；只铺窗内草稿，存入才落库） --------------*/
/**已占用单元=窗内卡 ∪ 已存票（含本会话删卡未存入：不"复活"用户意图删除的票，与 addUnitOptions 同口径）*/
const usedUnitIds = computed<Set<string>>(() => {
  const ids = new Set(testCards.value.map((c) => c.unitId));
  for (const t of originTickets.value) { ids.add(t.unitId); }
  return ids;
});
/**可补齐单元：7 型数据提取=系统出票不建人工样本；其余单元无卡无票才可补（一单元最多一卡，幂等）*/
const fillableUnits = computed(() => testUnits.value
  .filter((u) => u.evaltype !== '7' && !usedUnitIds.value.has(u.id)));
/**补齐骨架的默认评价人标识（沙箱自由文本，可在卡内存入前手工调整；匿名单元免评价人返回空串）*/
const defaultRaterKey = (u: UnitNode): string => {
  if (cardAnonUnit(u)) { return ''; }
  if (u.evaltype === '1') { return '本人'; }
  if (u.evaltype === '2') { return '直属上级'; }
  if (u.evaltype === '5') {
    try {
      const users = (JSON.parse(u.evalref || '{}').users as string[]) || [];
      if (users[0]) { return users[0]; }
    } catch { /* 坏 JSON 落兜底文案 */ }
    return '指定评价人1';
  }
  if (u.evaltype === '3') { return '上级岗位评价人1'; }
  if (u.evaltype === '4') { return '上级职务评价人1'; }
  if (u.evaltype === '6') { return '360评价人1'; }
  return '评价人1';
};
const openAddDialog = () => {
  addUnitId.value = '';
  addRater.value = '';
  addWinOpen.value = true;
};
/**建卡：同单元+评价人已有已存票→带回填；否则空白草稿（锁行镜像）；建成滚到新卡*/
const confirmAddCard = () => {
  const u = addUnit.value;
  if (!u) { notice.byError('请选择评价单元'); return; }
  const rater = addRater.value.trim();
  if (!cardAnonUnit(u) && !rater) { notice.byError('请填写评价人'); return; }
  const dup = testCards.value.some((c) => c.unitId === u.id
    && (multiRaterUnit(u) ? c.raterKey.trim() === rater : true));
  if (dup) { notice.byError('该单元的样本已存在（同一张卡内直接录入即可）'); return; }
  //单实例单元按单元匹配已存票（历史数据 raterKey 可能为空）；多人单元按 unit+评价人精确匹配
  const saved = multiRaterUnit(u)
    ? originTickets.value.find((t) => t.unitId === u.id && (t.raterKey || '').trim() === rater)
    : originTickets.value.find((t) => t.unitId === u.id);
  const nc: TestCard = saved
    ? cardFromTicket(saved)
    : {
      key: 'c' + (++testCardSeq.value),
      objkey: personLocked.value || testPersonInput.value,
      unitId: u.id,
      raterKey: rater,
      rows: rowsForUnit(u),
    };
  testCards.value.push(nc);
  addWinOpen.value = false;
  focusCard(nc.key);
};

/**R52 开窗静默补齐：偏好开启时，为每个无卡无票的可人工评价单元铺一张空白骨架卡（7 型跳过）。
 *  只生成窗内草稿、不弹通知不抢滚动，落库仍由「存入测试数据」显式触发；
 *  fillableUnits 已排除占用单元，重复开窗/重入 init 幂等不重铺*/
const fillMissingUnitCards = () => {
  if (!tdataAutoFillPref.get()) { return; }
  const person = (personLocked.value || testPersonInput.value).trim();
  if (!person) { return; }
  for (const u of fillableUnits.value) {
    testCards.value.push({
      key: 'c' + (++testCardSeq.value),
      objkey: personLocked.value || testPersonInput.value,
      unitId: u.id,
      raterKey: defaultRaterKey(u),
      rows: rowsForUnit(u),
    });
  }
};

/*-------------- P4-echo：前排回显源/锁行/回显文本 --------------*/
/**单元配置的回显源（同组位次在前；按位次升序）*/
const echoSourceUnits = (u: UnitNode | undefined): UnitNode[] => {
  if (!u || !u.showunits) { return []; }
  let keys: string[] = [];
  try { keys = JSON.parse(u.showunits) as string[]; } catch { keys = []; }
  return testUnits.value
    .filter((x) => keys.includes(x.unitkey))
    .sort((a, b) => a.sortcode - b.sortcode);
};
/**单元是否锁行（SHOWROWLOCK=1 且配了回显源）*/
const cardLockRows = (c: TestCard): boolean => {
  const u = cardUnit(c);
  return !!u && u.showrowlock === '1' && echoSourceUnits(u).length > 0;
};
/**某挂接配置的回显字段集（SHOWVALUEJSON {gid:{values:[]}}）*/
const echoValueKeys = (u: UnitNode, gitemId: string): Set<string> => {
  if (!u.showvaluejson) { return new Set(); }
  try {
    const parsed = JSON.parse(u.showvaluejson) as Record<string, { values?: string[] }>;
    return new Set(parsed[gitemId]?.values || []);
  } catch { return new Set(); }
};
/**表格/行内回显列组：每源一组，字段=【当前单元】配置的回显字段（一套配置对所有源生效）*/
const cardEchoGroups = (c: TestCard, g: GitemNode): Array<{ unitName: string; values: GitemValueView[] }> => {
  const fields = echoValueKeys(cardUnit(c)!, g.id);
  return echoSourceUnits(cardUnit(c)).map((su) => ({
    unitName: su.name,
    values: g.values.filter((v) => fields.has(v.valuekey)),
  })).filter((grp) => grp.values.length > 0);
};
/**回显原始值格式化（11 显档名、3 带单位）*/
const formatEchoRaw = (raw: unknown, def: GitemValueView | undefined): string => {
  if (raw === undefined || raw === null || raw === '') { return ''; }
  if (def?.valuetype === '11') {
    return parseOptions(def.options).find((o) => o.value === String(raw))?.label || String(raw);
  }
  if (def?.valuetype === '3' && def.unit) { return `${raw} ${def.unit}`; }
  return String(raw);
};
/**回显格文本（2026-11-04 活草稿优先，免"先存入才联动"）：
 *  先取窗内源单元样本卡第 ri 行草稿（SlotVal 三槽），取不到再回落已存票；按行序对齐*/
const cardEchoText = (c: TestCard, g: GitemNode) =>
  (unitName: string, vk: string, ri: number): string => {
    const su = testUnits.value.find((u) => u.name === unitName);
    if (!su) { return ''; }
    const def = g.values.find((v) => v.valuekey === vk);
    //①窗内源卡草稿（同单元多评价人取首张，与已存票 Map 首票口径一致）
    const draft = testCards.value.find((x) => x.unitId === su.id)?.rows[g.id]?.[ri]?.[vk];
    if (draft) {
      const raw = def?.valuetype === '3' ? draft.num
        : def?.valuetype === '11' ? (draft.opt || null)
          : (draft.txt || null);
      const text = formatEchoRaw(raw, def);
      if (text) { return text; }
    }
    //①-b 源单元为 7 型提取卡时，读系统提取卡窗内草稿（取数后未存入也能实时镜像）
    const extDraft = extractCards.value.find((x) => x.unit.id === su.id)?.rows[g.id]?.[ri]?.[vk];
    if (extDraft) {
      const raw = def?.valuetype === '3' ? extDraft.num
        : def?.valuetype === '11' ? (extDraft.opt || null)
          : (extDraft.txt || null);
      const text = formatEchoRaw(raw, def);
      if (text) { return text; }
    }
    //②回落已存票
    const t = originTickets.value.find((x) => x.unitId === su.id);
    const item = t?.items?.find((it) => it.gitemId === g.id);
    return formatEchoRaw(item?.rows?.[ri]?.values?.[vk], def);
  };
/**锁行单元初始化草稿：动态指标按最近源票行数建行（全空，行由前排镜像、不可增删）；静态单行*/
const rowsForUnit = (u: UnitNode | undefined): Record<string, Array<Record<string, SlotVal>>> => {
  const rows: Record<string, Array<Record<string, SlotVal>>> = {};
  const lock = !!u && u.showrowlock === '1' && echoSourceUnits(u).length > 0;
  for (const g of testGitems.value) {
    //镜像行：卡级锁行，或只看不填动态挂接（无本单元值槽，行数跟随回显源、禁增删）
    const mirror = lock
      || (!!u && g.dynamicadd === '1' && unitViewOnly(u, g) && echoValueKeys(u, g.id).size > 0);
    if (g.dynamicadd === '1' && mirror) {
      const srcs = echoSourceUnits(u!);
      let n = 0;
      for (const su of srcs) {
        const t = originByUnit.value.get(su.id);
        const cnt = t?.items?.find((it) => it.gitemId === g.id)?.rows?.length || 0;
        if (cnt > n) { n = cnt; }
      }
      rows[g.id] = Array.from({ length: n }, () => ({}));
    } else {
      rows[g.id] = [{}];
    }
  }
  return rows;
};
const addCardRow = (c: TestCard, gitemId: string) => {
  (c.rows[gitemId] ||= []).push({});
};
const removeCardRow = (c: TestCard, gitemId: string, idx: number) => {
  c.rows[gitemId]?.splice(idx, 1);
  if (!c.rows[gitemId]) { c.rows[gitemId] = []; }
};
const moveCardRow = (c: TestCard, gitemId: string, fromIdx: number, toIdx: number) => {
  const rows = c.rows[gitemId];
  if (!rows || fromIdx < 0 || toIdx < 0 || fromIdx >= rows.length || toIdx >= rows.length) { return; }
  rows.splice(toIdx, 0, rows.splice(fromIdx, 1)[0]);
};

/*-------------- 卡级可评宇宙（按卡内单元求值；无配置=全可评） --------------*/
const cardUnit = (c: TestCard): UnitNode | undefined => testUnits.value.find((u) => u.id === c.unitId);
const cardAnonymous = (c: TestCard): boolean => cardUnit(c)?.anonymous === '1';
const cardUniverse = (c: TestCard): Map<string, Set<string>> => {
  const u = cardUnit(c);
  if (!u || !u.ratablejson || !u.ratablejson.trim().startsWith('{')) { return new Map(); }
  try {
    const parsed = JSON.parse(u.ratablejson) as Record<string, { values?: string[] }>;
    const map = new Map<string, Set<string>>();
    for (const gid of Object.keys(parsed)) {
      map.set(gid, new Set(parsed[gid]?.values || []));
    }
    return map;
  } catch { return new Map(); }
};
/**宇宙外挂接显隐（三态）：无配置=全可评显；非空白名单=显；空集=只看不填——
 *  配了回显字段时仍展示纯回显行（2026-11-04 三态拍板），否则整行隐藏*/
const cardVisibleGitems = (c: TestCard): GitemNode[] => testGitems.value.filter((g) => {
  const uni = cardUniverse(c).get(g.id);
  if (!uni || uni.size > 0) { return true; }
  const u = cardUnit(c);
  return !!u && echoValueKeys(u, g.id).size > 0;
});
/**单元对某挂接是否只看不填（RATABLEJSON 含该键且 values 空数组）*/
const unitViewOnly = (u: UnitNode | undefined, g: GitemNode): boolean => {
  if (!u || !u.ratablejson || !u.ratablejson.trim().startsWith('{')) { return false; }
  try {
    const parsed = JSON.parse(u.ratablejson) as Record<string, { values?: string[] }>;
    return Object.prototype.hasOwnProperty.call(parsed, g.id)
      && (parsed[g.id]?.values?.length ?? 0) === 0;
  } catch { return false; }
};
/**逐挂接锁行：卡级锁行（SHOWROWLOCK）或 只看不填动态挂接（行由回显源镜像、禁增删）*/
const gitemRowLock = (c: TestCard, g: GitemNode): boolean => {
  const u = cardUnit(c);
  return cardLockRows(c)
    || (g.dynamicadd === '1' && unitViewOnly(u, g) && !!u && echoValueKeys(u, g.id).size > 0);
};

/*-------------- 锁行动态行实时镜像（2026-11-04：窗内前排加行即时长出，免删卡/免先存入） --------------*/
/**某锁行挂接期望行数=各回显源行最大值（无下限：源删光到 0 行时锁行卡也应 0 行，严格跟随）。
 *  优先级：窗内有源卡时实时草稿说了算（前排删行即时收缩，不被旧已存票撑大）；
 *  窗内无该源卡（卡被删/未建）才回落已存票快照。*/
const expectedLockedRows = (c: TestCard, g: GitemNode): number => {
  let n = 0;
  for (const su of echoSourceUnits(cardUnit(c))) {
    const liveCards = testCards.value.filter((x) => x.unitId === su.id);
    const liveExtCards = extractCards.value.filter((x) => x.unit.id === su.id);
    if (liveCards.length > 0 || liveExtCards.length > 0) {
      for (const sc of liveCards) {
        n = Math.max(n, sc.rows[g.id]?.length || 0);
      }
      //7 型提取卡作为回显源时，其窗内草稿行数同样参与锁行镜像
      for (const ec of liveExtCards) {
        n = Math.max(n, ec.rows[g.id]?.length || 0);
      }
    } else {
      for (const t of originTickets.value.filter((x) => x.unitId === su.id)) {
        n = Math.max(n, t.items?.find((it) => it.gitemId === g.id)?.rows?.length || 0);
      }
    }
  }
  return n;
};
/**对齐全部卡的锁行挂接行数：少则补空行，多则严格收缩到目标。
 *  锁行单元不拥有动态行（行随前排源存亡），故含值尾行同样裁剪；
 *  被裁的已填值汇总一次提示。幂等：对齐后再触发无裁剪，提示只在源删行瞬间出现一次*/
const mirrorLockedRows = () => {
  let trimmedWithValue = 0;
  for (const c of testCards.value) {
    for (const g of testGitems.value) {
      if (g.dynamicadd !== '1' || !gitemRowLock(c, g)) { continue; }
      const target = expectedLockedRows(c, g);
      const arr = (c.rows[g.id] ||= []);
      while (arr.length < target) { arr.push({}); }
      while (arr.length > target) {
        const tail = arr[arr.length - 1];
        if (tail && Object.keys(tail).length > 0) { trimmedWithValue++; }
        arr.pop();
      }
    }
  }
  if (trimmedWithValue > 0) {
    notice.byInfo(`前排删除了动态行，已同步移除锁行单元中 ${trimmedWithValue} 行已填数据`);
  }
};
//深侦听卡列表：前排窗内加行/删行/建卡即刻镜像（mirror 幂等，不会反馈循环）
watch(testCards, mirrorLockedRows, { deep: true });
const cardVisibleValues = (c: TestCard, g: GitemNode): GitemValueView[] => {
  const uni = cardUniverse(c).get(g.id);
  if (!uni) { return g.values; }
  return g.values.filter((v) => uni.has(v.valuekey));
};

/**测试卡槽态（R36：卡内行试填态 → slotStateOf 三态口径，喂统一件 stateOf）*/
const cardSlotState = (c: TestCard, g: GitemNode, valuekey: string, rowIdx: number) => {
  const v = cardVisibleValues(c, g).find((x) => x.valuekey === valuekey);
  if (!v) { return { filled: false, err: false, text: '' }; }
  return slotStateOf(v, c.rows[g.id]?.[rowIdx]?.[valuekey],
    (opt) => parseOptions(v.options).find((o) => o.value === opt)?.label || '');
};

const openTestSlot = (c: TestCard, g: GitemNode, rowIdx: number, v: GitemValueView) => {
  const cur = c.rows[g.id]?.[rowIdx]?.[v.valuekey] || { num: null, opt: '', txt: '' };
  testPending.value = { cardKey: c.key, gitemId: g.id, rowIdx };
  testValueWinRef.value?.openWin(toValueForm(g, v), { ...cur });
};
const onTestSlotConfirm = (_valuekey: string, v: SlotVal) => {
  const { cardKey, gitemId, rowIdx } = testPending.value;
  const c = testCards.value.find((x) => x.key === cardKey);
  if (!c) { return; }
  if (!c.rows[gitemId]) { c.rows[gitemId] = [{}]; }
  if (!c.rows[gitemId][rowIdx]) { c.rows[gitemId][rowIdx] = {}; }
  c.rows[gitemId][rowIdx][_valuekey] = { num: v.num, opt: v.opt, txt: v.txt };
};
/**行内直录回写（数字/日期/短文本/少选项；patch 合并入卡草稿，所见即所得）*/
const onInlineInput = (c: TestCard, g: GitemNode, rowIdx: number, valuekey: string,
  patch: Partial<SlotVal>) => {
  if (!c.rows[g.id]) { c.rows[g.id] = [{}]; }
  if (!c.rows[g.id][rowIdx]) { c.rows[g.id][rowIdx] = {}; }
  const cur = c.rows[g.id][rowIdx][valuekey] || { num: null, opt: '', txt: '' };
  c.rows[g.id][rowIdx][valuekey] = { ...cur, ...patch };
};

/**7 型提取卡未填槽收集（跳过态整卡不参与）：required=true 只收 isrequired 必填，
 *  false 只收计分槽（3/11）；标签带单元名，与共评体 collectGaps 同尺*/
const collectExtractGaps = (gaps: string[], required: boolean): void => {
  for (const ec of extractCards.value) {
    if (ec.skipped) { continue; }
    for (const g of extractManagedGitems(ec)) {
      for (const v of extractManagedDefs(ec, g)) {
        const cur = ec.rows[g.id]?.[0]?.[v.valuekey];
        const empty = v.valuetype === '3' ? cur?.num == null
          : v.valuetype === '11' ? !cur?.opt
            : !(cur?.txt && cur.txt.trim());
        if (!empty) { continue; }
        if (required) {
          if (v.isrequired !== '1' || v.valuetype === '7') { continue; }
        } else if (v.valuetype !== '3' && v.valuetype !== '11') { continue; }
        gaps.push(`${ec.unit.name}·${g.indname}·${v.name}`);
      }
    }
  }
};

/**残票预检（逐卡标注；可评宇宙内计分值未填满→整票丢弃）：返回未填槽描述供确认框列出
 *  挂账（F3 真表单母体接通时）：GitemValueView 补 isassist 后，佐证值应与引擎 scorableValueKeys
 *  同口径排除，当前测试卡按 3/11 全计（旧逻辑延续，仅提示文案、可强存）*/
const testResidualGaps = (): string[] => {
  const gaps: string[] = [];
  testCards.value.forEach((c, ci) => {
    for (const g of cardVisibleGitems(c)) {
      c.rows[g.id]?.forEach((row, ri) => {
        for (const v of cardVisibleValues(c, g)) {
          const scorable = v.valuetype === '3' || v.valuetype === '11';
          if (scorable && !cardSlotState(c, g, v.valuekey, ri).filled) {
            gaps.push(`样本${ci + 1}·${g.indname}${g.dynamicadd === '1' ? `（行${ri + 1}）` : ''}·${v.name}`);
          }
        }
      });
    }
  });
  collectExtractGaps(gaps, false);
  return gaps;
};

/**必填未填检查（P4 真实表单提交口径的前置演练；isrequired=1 的全部本人可填值）：
 *  数字=num 为空；选项=opt 空；文本/日期/长文本=txt 空白；附件型 P4 才开放，测试期不检查。
 *  仅提醒不硬拦——测试卡允许造异常数据（强存后由引擎残票/真实表单提交校验兜底）。*/
const testRequiredGaps = (): string[] => {
  const gaps: string[] = [];
  testCards.value.forEach((c, ci) => {
    for (const g of cardVisibleGitems(c)) {
      c.rows[g.id]?.forEach((row, ri) => {
        for (const v of cardVisibleValues(c, g)) {
          if (v.isrequired !== '1' || v.valuetype === '7') { continue; }
          const cur = row[v.valuekey];
          const empty = v.valuetype === '3' ? cur?.num == null
            : v.valuetype === '11' ? !cur?.opt
              : !(cur?.txt && cur.txt.trim());
          if (empty) {
            gaps.push(`样本${ci + 1}·${g.indname}${g.dynamicadd === '1' ? `（行${ri + 1}）` : ''}·${v.name}`);
          }
        }
      });
    }
  });
  collectExtractGaps(gaps, true);
  return gaps;
};

/**SlotVal→DATAJSON 原始值（数字=数值、选项=opt_value、文本日期=字符串；空槽跳过）*/
const rawValue = (cur: SlotVal | undefined, v: GitemValueView): string | number | null => {
  if (!cur) { return null; }
  if (v.valuetype === '3') { return cur.num; }
  if (v.valuetype === '11') { return cur.opt || null; }
  return cur.txt || null;
};

/**原始值→SlotVal 回填（按值类型分槽：数字/选项/文本日期）*/
const toSlotVal = (raw: unknown, v: GitemValueView): SlotVal | undefined => {
  if (raw === null || raw === undefined) { return undefined; }
  if (v.valuetype === '3') {
    const n = Number(raw);
    return { num: Number.isFinite(n) ? n : null, opt: '', txt: '' };
  }
  if (v.valuetype === '11') {
    return { num: null, opt: String(raw), txt: '' };
  }
  return { num: null, opt: '', txt: String(raw) };
};

/**原票（RawTicket+objkey 形状）→样本卡（表头+四层草稿）*/
const cardFromTicket = (origin: {
  objkey: string; unitId: string; raterKey?: string;
  items?: Array<{ gitemId: string; rows?: Array<{ dynId?: string; values?: Record<string, unknown> }> }>;
}): TestCard => {
  const rows: Record<string, Array<Record<string, SlotVal>>> = {};
  for (const g of testGitems.value) { rows[g.id] = [{}]; }
  const byGitem = new Map((origin.items || []).map((it) => [it.gitemId, it]));
  for (const g of testGitems.value) {
    const it = byGitem.get(g.id);
    if (!it || !it.rows || it.rows.length === 0) { continue; }
    const drafted: Array<Record<string, SlotVal>> = it.rows.map((row) => {
      const draft: Record<string, SlotVal> = {};
      const vals = row.values || {};
      for (const v of g.values) {
        const sv = toSlotVal(vals[v.valuekey], v);
        if (sv) { draft[v.valuekey] = sv; }
      }
      return draft;
    });
    rows[g.id] = g.dynamicadd === '1' ? drafted : [drafted[0] || {}];
  }
  return {
    key: 'c' + (++testCardSeq.value),
    objkey: origin.objkey,
    unitId: origin.unitId,
    raterKey: origin.raterKey || '',
    rows,
  };
};

/**存入测试数据（R29 按人整体覆盖）：卡列表=该被评人在本组的最终样本集——
 * 读现有 groupdata→剔除本人全部旧票→并入卡组装票→PUT；删卡即删样本。
 * 校验：每卡必选单元；窗内 (单元×评价人) 不得重复；残票逐卡确认。存完 emit saved（关窗由宿主定）。*/
const saveTestTickets = async (): Promise<boolean> => {
  const person = (personLocked.value || testPersonInput.value).trim();
  if (!person) { notice.byError('请先填写被评人（任意标签名）'); return false; }
  for (let i = 0; i < testCards.value.length; i++) {
    if (!testCards.value[i].unitId) {
      notice.byError(`样本 ${i + 1} 还没有选择评价单元`);
      return false;
    }
  }
  const seen = new Set<string>();
  for (let i = 0; i < testCards.value.length; i++) {
    const c = testCards.value[i];
    const k = `${c.unitId}|${c.raterKey.trim()}`;
    if (seen.has(k)) {
      notice.byError(`样本 ${i + 1} 与前面的样本重复（同单元同评价人）`);
      return false;
    }
    seen.add(k);
  }
  //7 型系统票先组装（跳过态不产票；只落接管槽非空值，raterKey 恒 NONE 与生产系统票同款）
  const extractTickets = extractCards.value
    .filter((ec) => !ec.skipped)
    .map((ec) => {
      const items = extractManagedGitems(ec).map((g) => {
        const values: Record<string, string | number> = {};
        for (const v of extractManagedDefs(ec, g)) {
          const raw = rawValue(ec.rows[g.id]?.[0]?.[v.valuekey], v);
          if (raw !== null && raw !== '') { values[v.valuekey] = raw; }
        }
        return { gitemId: g.id, indkey: g.indkey || '', rows: [{ dynId: 'NONE', values }] };
      }).filter((it) => Object.keys(it.rows[0].values).length > 0);
      return {
        objkey: person,
        groupId: testCtx.groupId,
        unitId: ec.unit.id,
        raterKey: SYSTEM_RATER_KEY,
        items,
      };
    }).filter((t) => t.items.length > 0);
  const hasSkipMark = extractCards.value.some((ec) => ec.skipped);
  let clearConfirmed = false;
  if (testCards.value.length === 0 && extractTickets.length === 0 && !hasSkipMark) {
    try {
      await ElMessageBox.confirm(
        `当前没有任何样本卡，存入将清空「${person}」在本组的全部测试数据。继续吗？`,
        '清空确认', { type: 'warning', confirmButtonText: '清空并存入' });
      clearConfirmed = true;
    } catch { return false; }
  }
  //必填未填（真实评价无法提交）+残票（运算丢弃）合并一次确认；测试卡允许强存造数
  const requiredGaps = testRequiredGaps();
  const residualGaps = testResidualGaps().filter((x) => !requiredGaps.includes(x));
  if (requiredGaps.length > 0 || residualGaps.length > 0) {
    const lines: string[] = [];
    if (requiredGaps.length > 0) {
      lines.push(`以下必填项未填，真实评价时无法提交（测试数据可强行存入）：${requiredGaps.slice(0, 6).join('、')}`
        + `${requiredGaps.length > 6 ? ` 等 ${requiredGaps.length} 处` : ''}`);
    }
    if (residualGaps.length > 0) {
      lines.push(`以下计分值未填，存入后运算时对应样本会按「异常样本」整个丢弃：${residualGaps.slice(0, 6).join('、')}`
        + `${residualGaps.length > 6 ? ` 等 ${residualGaps.length} 处` : ''}`);
    }
    try {
      await ElMessageBox.confirm(
        h('div', lines.map((t, i) => h('p', { style: `margin:${i === 0 ? '0 0 8px' : '0'}` }, t))),
        '存在未填项', { type: 'warning', confirmButtonText: '仍要存入' });
    } catch { return false; }
  }
  //先取现有票（存入是按人整体覆盖）：卡列表缺失的本人已存样本=本次会被删除，明示二次确认
  let body: { tickets?: Array<Record<string, unknown>>; skippedUnitIds?: string[] };
  try {
    const cur = await farm2Request.submit(
      `api/perftdata/${testCtx.tdataId}/groupdata/${testCtx.groupId}`,
      RequestTypeEnum.get, undefined) as
      { data?: { tickets?: Array<Record<string, unknown>>; skippedUnitIds?: string[] } };
    body = cur.data || { tickets: [], skippedUnitIds: [] };
  } catch (msg) {
    notice.byError((msg as Error).message);
    return false;
  }
  //本人手工卡+系统票构成"在场"键集；不在键集的本人已存票=本次会被删除（含改走跳过的提取单元）
  const presentKeys = new Set<string>([
    ...testCards.value.map((c) => `${c.unitId}|${c.raterKey.trim()}`),
    ...extractTickets.map((t) => `${t.unitId}|${t.raterKey}`),
  ]);
  //全空场景已在上方"清空确认"覆盖，不再重复弹删除清单；其余场景逐票明示将被删除的旧票
  if (!clearConfirmed) {
    const removed = (body.tickets || []).filter((t) => String(t.objkey || '') === person
      && !presentKeys.has(`${String(t.unitId || '')}|${String(t.raterKey || '').trim()}`));
    if (removed.length > 0) {
      const names = removed.map((t) => {
        const un = testUnits.value.find((u) => u.id === String(t.unitId || ''))?.name
          || String(t.unitId || '未知单元');
        const rk = String(t.raterKey || '').trim();
        if (rk === SYSTEM_RATER_KEY) { return `${un}（系统采集）`; }
        return rk ? `${un}（评价人：${rk}）` : un;
      });
      try {
        await ElMessageBox.confirm(
          `以下已有样本不在当前卡列表中，存入后会被删除：${names.slice(0, 8).join('、')}`
          + `${names.length > 8 ? ` 等 ${names.length} 个` : ''}。确认删除并以当前卡列表为准存入吗？`,
          '将删除已有样本', { type: 'warning', confirmButtonText: '确认覆盖' });
      } catch { return false; }
    }
  }
  //组装票（形状=RawTicket+objkey；值只收宇宙内非空）
  const tickets = testCards.value.map((c) => ({
    objkey: person,
    groupId: testCtx.groupId,
    unitId: c.unitId,
    raterKey: c.raterKey.trim(),
    items: cardVisibleGitems(c).map((g) => ({
      gitemId: g.id,
      indkey: g.indkey || '',
      rows: (c.rows[g.id] || []).map((row, ri) => {
        const values: Record<string, string | number> = {};
        for (const v of cardVisibleValues(c, g)) {
          const raw = rawValue(row[v.valuekey], v);
          if (raw !== null && raw !== '') { values[v.valuekey] = raw; }
        }
        return { dynId: g.dynamicadd === '1' ? `d${ri + 1}` : 'NONE', values };
      }),
    })),
  }));
  testSaving.value = true;
  try {
    //body 已在上方删除兜底确认前取过一次（整体覆盖：保留他人票+本人卡列表）
    const others = (body.tickets || []).filter((t) => String(t.objkey || '') !== person);
    //skippedUnitIds 为组级字段：当前窗 7 型单元的跳过态全量重写，非本窗单元的历史标记保留
    const extractUnitIds = new Set(extractCards.value.map((ec) => ec.unit.id));
    const preservedSkipped = (body.skippedUnitIds || []).filter((id) => !extractUnitIds.has(id));
    const nextSkipped = [
      ...preservedSkipped,
      ...extractCards.value.filter((ec) => ec.skipped).map((ec) => ec.unit.id),
    ];
    await farm2Request.submit(`api/perftdata/${testCtx.tdataId}/groupdata/${testCtx.groupId}`,
      RequestTypeEnum.put, undefined,
      {
        dataJson: JSON.stringify({
          ...body,
          tickets: [...others, ...tickets, ...extractTickets],
          skippedUnitIds: nextSkipped,
        }),
      });
    //回显事实源同步为本批最新（同会话新建后排卡即时看到前排刚存值；按人整组替换）
    originTickets.value = [
      ...originTickets.value.filter((t) => t.objkey !== person),
      ...([...tickets, ...extractTickets] as OriginTicket[]),
    ];
    const skipText = hasSkipMark
      ? `，自动跳过 ${nextSkipped.length - preservedSkipped.length} 个单元` : '';
    notice.bySuccess(`已存入 ${tickets.length} 个手工样本、${extractTickets.length} 张系统票${skipText}`);
    emit('saved');
    return true;
  } catch (msg) {
    notice.byError((msg as Error).message);
    return false;
  } finally {
    testSaving.value = false;
  }
};

/**
 * 宿主调入口（原 openTestWin 参数原样）：personCtx.person 锁人；tickets=该人本组全部票各成一张卡。
 * focus 参数仅签名兼容（R32 起不驱动建卡；R52 起改由本地偏好决定开窗是否自动铺骨架草稿）。
 */
const init = (p: EvalEntryInit) => {
  testGitems.value = [...p.items].sort((a, b) => a.sortcode - b.sortcode);
  testUnits.value = [...p.units].sort((a, b) => a.sortcode - b.sortcode);
  loadIndContents(p.items);//指标说明补拉（卡头问号气泡用，不阻塞开窗）
  testCtx.tdataId = p.ctx.tdataId;
  testCtx.groupId = p.ctx.groupId;
  itemagg.value = p.aggr || 'weighted_sum';
  personLocked.value = p.personCtx?.person || '';
  testPersonInput.value = '';
  const rawTickets = (p.personCtx?.tickets || []) as Array<Record<string, unknown>>;
  originTickets.value = rawTickets.map((t) => ({
    objkey: String(t.objkey || ''),
    unitId: String(t.unitId || ''),
    raterKey: String(t.raterKey || ''),
    items: (t.items || []) as OriginTicket['items'],
  }));
  //7 型系统票不进手工样本卡（唯一入口=下方自动提取卡）；originTickets 仍保留全量供回显回落
  testCards.value = originTickets.value
    .filter((t) => !isExtractUnitId(t.unitId))
    .map((t) => cardFromTicket(t));
  //7 型提取卡：开窗自动出卡（不受 R52 偏好影响），已存系统票/skippedUnitIds 回显
  buildExtractCards(new Set(p.personCtx?.skippedUnitIds || []));
  //R52：偏好开启时，为无票的人工单元自动铺空白骨架卡（仅草稿；7 型数据提取跳过）
  fillMissingUnitCards();
  mirrorLockedRows();//开窗即对齐一次（含自动铺入卡的锁行镜像，rowsForUnit 已镜像已存票，此处统一兜底）
  //R51：只读引用分区（默认展开；无锁定被评人时不加载，显等待提示）
  refPanels.value = (p.refViews || []).map((view) => ({
    view, loading: !!personLocked.value, failed: false, expanded: true, tickets: [], refScores: {},
  }));
  for (const rp of refPanels.value) { void loadRefPanel(rp); }
};
defineExpose({ init, saveGroup: saveTestTickets });

/*--------------------------------- 指标说明（content 不在 /design 快照，按 indid 补拉） ---------------------------------*/
/**indid→指标说明富文本；开窗批量补拉一次（reactive Map：补拉到达后问号自动出现）*/
const indContentMap = reactive(new Map<string, string>());
const indContent = (indid: string): string => indContentMap.get(indid) || '';
const loadIndContents = async (items: GitemNode[]): Promise<void> => {
  const indids = [...new Set(items.map((g) => g.indid).filter(Boolean))]
    .filter((id) => !indContentMap.has(id));
  await Promise.all(indids.map(async (id) => {
    try {
      const resp = await farm2Request.submit('api/perfindicator/' + id,
        RequestTypeEnum.get, undefined) as { data?: { content?: string | null } };
      //未拉到也置空串占位，避免重复请求
      indContentMap.set(id, resp.data?.content || '');
    } catch {
      indContentMap.set(id, '');
    }
  }));
};
</script>
<style scoped>
/*R38：样式随体迁出（原预览窗测试模式样式原样；类名不变=e2e 锚点）*/
.gt-head-card {
  background: #fff;
  border: 1px solid var(--el-color-success-light-7);
  border-left: 3px solid var(--el-color-success);
  border-radius: 10px;
  padding: 14px 18px;
  margin-bottom: 12px;
}
.gt-head-row { display: flex; align-items: center; flex-wrap: wrap; gap: 10px 14px; }
.gt-head-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
  margin-right: -4px;
}
.gt-head-person { width: 220px; }
/*R51 只读引用分区：灰底虚线容器与可编辑样本卡明确区分*/
.gt-ref-zone {
  background: var(--el-fill-color-light);
  border: 1px dashed var(--el-border-color);
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 14px;
}
.gt-ref-zone-title { font-size: 13px; font-weight: 600; color: var(--el-text-color-regular); }
.gt-ref-zone-sub { font-size: 12px; font-weight: 400; color: var(--el-text-color-secondary); }
.gt-ref-card {
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  margin-top: 8px;
}
.gt-ref-card-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  cursor: pointer;
}
.gt-ref-caret {
  transition: transform 0.2s;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.gt-ref-caret.is-open { transform: rotate(90deg); }
.gt-ref-name { font-size: 13px; font-weight: 600; color: var(--el-text-color-primary); }
.gt-ref-body { padding: 0 12px 10px; }
.gt-ref-state { font-size: 12.5px; color: var(--el-text-color-secondary); padding: 4px 0; }
/*样本票：白中白浅底卡，票头底条标识身份*/
.gt-ref-tickets { display: flex; flex-direction: column; gap: 8px; padding-top: 4px; }
.gt-ref-ticket {
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  overflow: hidden;
}
.gt-ref-ticket-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 10px;
  background: var(--el-fill-color);
  font-size: 12.5px;
}
.gt-ref-ticket-unit {
  font-weight: 600;
  color: var(--el-text-color-primary);
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gt-ref-ticket-rater { color: var(--el-text-color-secondary); }
/*指标：名一行、值体缩进一行，指标间细分隔*/
.gt-ref-item { padding: 7px 10px; font-size: 13px; }
.gt-ref-item + .gt-ref-item { border-top: 1px solid var(--el-border-color-lighter); }
.gt-ref-item-name {
  color: var(--el-text-color-regular);
  font-weight: 600;
  margin-bottom: 4px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gt-ref-item-body { padding-left: 2px; }
.gt-ref-row { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; padding: 2px 0; }
.gt-ref-row-no {
  flex: none;
  font-size: 11.5px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
  border-radius: 4px;
  padding: 0 6px;
  line-height: 20px;
}
.gt-ref-vals { display: flex; flex-wrap: wrap; gap: 6px; }
/*值药丸：槽名弱化在前、值突出在后；title 悬停看"槽名：完整值"*/
.gt-ref-val {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 6px;
  padding: 1px 8px;
  line-height: 20px;
  color: var(--el-text-color-primary);
  cursor: default;
}
.gt-ref-val-key {
  font-style: normal;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.gt-ref-val-text { font-variant-numeric: tabular-nums; }
.gt-ref-val--empty {
  background: var(--el-fill-color);
  border-color: var(--el-border-color-lighter);
  color: var(--el-text-color-placeholder);
}
/*引用组分数行：与指标行同网格（名固定列 + 值药丸）*/
.gt-ref-scores { padding-top: 4px; }
.gt-ref-score-line { display: flex; align-items: flex-start; gap: 8px; font-size: 13px; padding: 4px 0; }
.gt-ref-score-name {
  flex: none;
  min-width: 120px;
  max-width: 200px;
  padding-top: 2px;
  font-weight: 600;
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/*卡头只读身份条（2026-11-04：建卡时定死，改请删卡重建）*/
.gt-head-unitname {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gt-head-rater-text {
  font-size: 12.5px;
  color: var(--el-text-color-secondary);
}
.gt-head-rater-text--anon {
  color: var(--el-color-info);
}
/*新建样本小窗*/
.gt-add-unit { width: 100%; }
.gt-add-anon {
  font-size: 12.5px;
  color: var(--el-text-color-secondary);
}
.gt-add-hint {
  margin: -4px 0 0 84px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}
.gt-head-note {
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-color-success-dark-2);
  background: var(--el-color-success-light-9);
  border-radius: 6px;
  padding: 5px 10px;
  display: flex;
  align-items: center;
  gap: 6px;
}
.gt-note-ico { font-style: normal; color: var(--el-color-success); }
/*R29 样本卡：一卡=一样本*/
.gt-cards {
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow-y: auto;
  padding: 2px;
}
.gt-card {
  border: 1px solid var(--el-color-success-light-6);
  border-radius: 10px;
  padding: 10px 14px 12px;
  background-color: #fff;
}
/*跳卡落位短暂高亮（1.4s 内两次蓝光脉冲，与脚本 setTimeout 同步）*/
.gt-card--flash {
  animation: gt-card-flash 0.7s ease-in-out 2;
}
@keyframes gt-card-flash {
  0%, 100% {
    box-shadow: 0 0 0 0 rgba(64, 158, 255, 0);
    border-color: var(--el-color-success-light-6);
  }
  50% {
    box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.35);
    border-color: var(--el-color-primary-light-5);
  }
}
.gt-card-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 10px;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--el-color-success-light-7);
}
.gt-card-tag {
  flex: none;
  font-size: 12px;
  font-weight: 700;
  color: #fff;
  background: var(--el-color-success);
  border-radius: 6px;
  padding: 2px 10px;
}
.gt-card-del { margin-left: auto; }
.gt-card-body { padding: 10px 0 0 20px; }
.gt-card-add {
  text-align: center;
  font-size: 13px;
  color: var(--el-color-success);
  background: #f7faf7;
  border: 1px dashed var(--el-color-success-light-5);
  border-radius: 8px;
  padding: 8px 0;
  cursor: pointer;
  user-select: none;
}
.gt-card-add:hover { background: var(--el-color-success-light-9); }
.gt-cards-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  text-align: center;
  padding: 4px 0;
}
.gt-footer-note {
  margin-top: 12px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
}
.gt-req {
  color: var(--el-color-danger);
  font-style: normal;
}
.gte-save {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
  margin-top: 10px;
}
/*空态跨两列居中（grid 两列布局下不跨列会挤在第一格）*/
.gp-empty { margin: 8px 0; }
/*7 型系统提取卡：蓝色左边条与手工样本卡（绿）区分，卡头标签改"系统采集"*/
.gt-card--extract {
  border: 1px solid var(--el-color-primary-light-5);
  border-left: 3px solid var(--el-color-primary);
}
.gt-card-tag--sys {
  background: var(--el-color-primary);
}
.gt-card-note {
  text-align: center;
  font-size: 12.5px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  padding: 8px 12px;
  user-select: none;
}
.gt-ext-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  margin: 8px 0;
  background: var(--el-fill-color-light);
  border-radius: 8px;
}
.gt-ext-info {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 16px;
  margin-left: auto;
}
.gt-ext-skip-alert { margin: 0 0 8px; }
.gt-ext-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 8px;
}
.gt-ext-card:last-child { margin-bottom: 0; }
.gt-ext-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.gt-ext-card-name { font-weight: 600; }
.gt-ext-slot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.gt-ext-slot-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--el-text-color-regular);
}
.gt-ext-slot-key {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}
.gt-ext-slot-count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.gt-ext-slot-entry {
  min-width: 220px;
  text-align: right;
}
.gt-ext-diag-icon {
  margin-left: auto;
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 15px;
}
.gt-ext-diag-icon.is-zero { color: var(--el-color-danger); }
.gt-ext-diag {
  font-size: 12px;
  line-height: 1.8;
  color: var(--el-text-color-regular);
}
.gt-ext-diag-range {
  font-weight: 600;
  margin-bottom: 6px;
  padding-bottom: 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.gt-ext-diag-row { padding: 4px 0; }
.gt-ext-diag-row + .gt-ext-diag-row { border-top: 1px dashed var(--el-border-color-lighter); }
.gt-ext-diag-slot { font-weight: 600; margin-bottom: 2px; }
.gt-ext-diag-zero { color: var(--el-color-danger); font-weight: 700; }
.gt-ext-diag-empty { color: var(--el-text-color-placeholder); }
.gt-ext-diag-key {
  font-family: 'Courier New', monospace;
  font-weight: 700;
  color: var(--el-color-primary);
  background: var(--el-fill-color);
  padding: 0 4px;
  border-radius: 3px;
}
.gt-ext-diag-hint {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px solid var(--el-border-color-lighter);
  color: var(--el-color-warning);
  line-height: 1.6;
}
</style>
