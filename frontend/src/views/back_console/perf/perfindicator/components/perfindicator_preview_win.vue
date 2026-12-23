<template>
  <!--指标填写预览（R23 F6b）：上半=最终评价表单原型（统一指标卡片 perf_row_form，值槽+紧凑录入窗），
      下半=指标定义信息（灰底卡：标识/值得分规则/公式/三级目标值占位）。
      纯前端沙盒，所有试填不落库；公式态标 P3、附件态标 P4，不做假求值器。-->
  <el-dialog v-model="isOpenWin" title="指标填写预览" width="780px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="pv-body">
      <!--========== 区一：最终评价表单样式原型 ==========-->
      <section class="pv-section">
        <div class="pv-section-head">
          <span class="pv-section-title">最终评价表单 · P4 样式原型</span>
          <span class="pv-section-sub">试填内容不会保存</span>
        </div>
        <!--指标项卡片统一件 perf_row_form：与评价表预览/录入测试数据/P4 真实评价表单同款（2026-11-04 统一卡片形态）-->
        <Perf_row_form :name="view.name || '未命名指标'" :indkey="view.indkey"
          :tip-html="view.content || ''"
          :values="view.values" :rows="[0]"
          :state-of="indSlotState"
          :model-of="(vk) => valVals[vk]"
          :options-of="(v) => (v as IndicatorValueForm).options || []"
          @value-input="(val, _ri, patch) => onInlineInput(val.valuekey, patch)"
          @slot-click="(val) => openSlot(val as IndicatorValueForm)" />
        <!--得分试算条：卡外辅助信息（得分由系统计算，不在最终表单录入行内展示）-->
        <div class="pv-scorebar">
          <span class="pv-score-label">指标得分（系统计算）</span>
          <template v-if="view.scoreformula">
            <span class="pv-score-pending">
              <el-icon><InfoFilled /></el-icon>系统按公式自动计算（P3 引擎生效）
            </span>
          </template>
          <template v-else-if="scoreMode === 'number'">
            <span v-if="primaryNumber && isOutOfRange(primaryNumber)" class="pv-score-empty">—</span>
            <span v-else-if="primaryNumber && valVals[primaryNumber.valuekey]?.num != null"
              class="pv-score-num">{{ valVals[primaryNumber.valuekey].num }}</span>
            <span v-else class="pv-score-empty">录入值即得分</span>
          </template>
          <template v-else-if="scoreMode === 'option'">
            <span v-if="pickedOption(primaryOption!)?.score != null" class="pv-score-num">
              {{ pickedOption(primaryOption!)?.score }}
            </span>
            <span v-else class="pv-score-empty">选中档位默认档分即得分（档分挂接时配置）</span>
          </template>
          <template v-else-if="scoreMode === 'none'">
            <span class="pv-score-pending">不计分指标（仅佐证留档）</span>
          </template>
          <template v-else>
            <span class="pv-score-err">多个数字/选项型值必须配置得分公式</span>
          </template>
        </div>
      </section>

      <!--========== 区二：指标定义信息（灰底卡，内分小节） ==========-->
      <section class="pv-section">
        <div class="pv-section-head">
          <span class="pv-section-title">指标定义信息</span>
        </div>
        <div class="pv-meta-card">
          <!--小节 1：基本信息-->
          <div class="pv-subsection">
            <div class="pv-sub-title">基本信息</div>
            <div class="pv-meta-grid">
              <div v-if="hasContent" class="pv-desc-item">
                <label>指标说明</label>
                <!--tiptap 富文本（管理员配置，同 perftarget_info_win 直接 v-html）-->
                <div class="pv-desc" v-html="view.content"></div>
              </div>
              <div class="pv-meta-item">
                <label>指标标识</label>
                <span class="pv-indkey">{{ view.indkey || '—' }}</span>
              </div>
              <div class="pv-meta-item pv-meta-item-full">
                <label>得分方式</label>
                <span class="pv-score-way">{{ scoreWayText }}</span>
              </div>
              <div v-if="view.scoreformula" class="pv-meta-item pv-meta-item-full">
                <label>得分公式</label>
                <code class="pv-formula">{{ view.scoreformula }}</code>
              </div>
            </div>
          </div>

          <!--小节 2：指标值定义-->
          <div class="pv-subsection">
            <div class="pv-sub-title">指标值定义（{{ view.values.length }}）</div>
            <div class="pv-vdefs">
              <div v-for="(val, idx) in view.values" :key="val.valuekey" class="pv-vdef">
                <div class="pv-vdef-head">
                  <span class="pv-vdef-idx">值{{ idx + 1 }}</span>
                  <span class="pv-vdef-name">{{ val.name }}</span>
                  <span class="pv-key">{{ val.valuekey }}</span>
                  <el-tag size="small" effect="plain">{{ formatValueType(val.valuetype) }}</el-tag>
                  <el-tag v-if="val.isrequired === '1'" size="small" type="danger" effect="plain">必填</el-tag>
                </div>
                <div class="pv-vdef-attrs">
                  <!--数字：精度/区间/单位-->
                  <template v-if="val.valuetype === '3'">
                    <span class="pv-attr">{{ (val.scale ?? 2) === 0 ? '整数' : (val.scale ?? 2) + ' 位小数' }}</span>
                    <span v-if="rangeText(val)" class="pv-attr">取值区间：{{ rangeText(val) }}</span>
                    <span v-if="val.unit" class="pv-attr">单位：{{ val.unit }}</span>
                  </template>
                  <!--选项：逐档档分-->
                  <template v-else-if="val.valuetype === '11'">
                    <span v-for="o in val.options || []" :key="o.value" class="pv-attr-pill">
                      {{ o.label }}<i v-if="o.score != null">{{ o.score }} 分</i>
                      <i v-else class="pv-attr-na">档分挂接时配置</i>
                    </span>
                  </template>
                  <!--文本族：字数上限-->
                  <template v-else-if="val.valuetype === '1' || val.valuetype === '2'">
                    <span v-if="val.validlen != null" class="pv-attr">最多 {{ val.validlen }} 字</span>
                  </template>
                  <!--日期-->
                  <template v-else-if="val.valuetype === '4'">
                    <span class="pv-attr">格式：年-月-日</span>
                  </template>
                  <!--附件：扩展名白名单-->
                  <template v-else-if="val.valuetype === '7'">
                    <span class="pv-attr">允许类型：{{ val.exnames || '跟随系统全局白名单' }}</span>
                  </template>
                </div>
              </div>
            </div>
          </div>

          <!--小节 3：三级目标值（P2 挂接层配置，占位只读）-->
          <div class="pv-subsection">
            <div class="pv-sub-title">三级目标值</div>
            <div class="pv-goal-row">
              <div class="pv-goal-item"><label>底线值</label><span>P2 挂接后按值配置</span></div>
              <div class="pv-goal-item"><label>目标值</label><span>P2 挂接后按值配置</span></div>
              <div class="pv-goal-item"><label>挑战值</label><span>P2 挂接后按值配置</span></div>
            </div>
          </div>
        </div>
      </section>
    </div>

    <!--单值紧凑录入窗-->
    <PerfindicatorPreviewValueWin ref="valueWinRef" sandbox @confirm="onSlotConfirm" />

    <template #footer>
      <el-button type="primary" @click="isOpenWin = false">关 闭</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标填写预览（F6a.1 建 / R23 重构值平权 / F6b 行式原型+值槽）：
//上半高保真复刻 P4 最终表单的一行一样貌（行内只显值槽，点槽位开紧凑录入窗），
//下半陈列指标定义信息。纯前端沙盒：数字试填越界提示、选项试选看默认档分，不落库。
import { computed, reactive, ref } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import { SCORABLE_TYPES } from '../utils/dictinarys';
import dictinarys from '../utils/dictinarys';
import type { IndicatorPreviewData, IndicatorValueForm } from '../utils/perfindicator';
import PerfindicatorPreviewValueWin from './perfindicator_preview_value_win.vue';
import Perf_row_form from '../../components/perf_row_form.vue';
import { slotStateOf } from '../../utils/perfslot';

const formatValueType = dictinarys.formatValueType;

const EMPTY: IndicatorPreviewData = {
  name: '', indkey: '', content: '', scoreformula: '', values: [],
};

const isOpenWin = ref(false);
const view = reactive<IndicatorPreviewData>({ ...EMPTY });
/**各值试填态：num 数字件 / opt 选中 option value / txt 文本件 */
const valVals = reactive<Record<string, { num: number | null; opt: string; txt: string }>>({});
const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();

type ValueLike = Pick<IndicatorValueForm, 'valuekey' | 'valuetype' | 'minval' | 'maxval'>;
type SlotVal = { num: number | null; opt: string; txt: string };

const rangeText = (val: ValueLike) => {
  const lo = val.minval != null ? String(val.minval) : '';
  const hi = val.maxval != null ? String(val.maxval) : '';
  if (!lo && !hi) return '';
  if (!lo) return `≤ ${hi}`;
  if (!hi) return `≥ ${lo}`;
  return `${lo} ~ ${hi}`;
};
const isOutOfRange = (val: ValueLike) => {
  const n = valVals[val.valuekey]?.num;
  if (n == null) return false;
  return (val.minval != null && n < val.minval) || (val.maxval != null && n > val.maxval);
};
const pickedOption = (val: IndicatorValueForm) =>
  (val.options || []).find((o) => o.value === valVals[val.valuekey]?.opt);

/**行块统一件槽态适配（R36：valVals 试填态 → slotStateOf 三态口径；
 * 已填/越界/摘要的判定不再本窗手抄，与评价表预览/测试录入同源）*/
const indSlotState = (valuekey: string, _ri: number) => {
  const val = view.values.find((x) => x.valuekey === valuekey);
  if (!val) { return { filled: false, err: false, text: '' }; }
  return slotStateOf(val, valVals[valuekey],
    (opt) => (val.options || []).find((o) => o.value === opt)?.label || '');
};

const openSlot = (val: IndicatorValueForm) => {
  const cur: SlotVal = valVals[val.valuekey] || { num: null, opt: '', txt: '' };
  valueWinRef.value?.openWin(val, { ...cur });
};
const onSlotConfirm = (valuekey: string, v: SlotVal) => {
  if (!valVals[valuekey]) valVals[valuekey] = { num: null, opt: '', txt: '' };
  valVals[valuekey].num = v.num;
  valVals[valuekey].opt = v.opt;
  valVals[valuekey].txt = v.txt;
};
/**行内直录回写（数字/日期/短文本/少选项；patch 合并，所见即所得）*/
const onInlineInput = (valuekey: string, patch: Partial<SlotVal>) => {
  const cur = valVals[valuekey] || { num: null, opt: '', txt: '' };
  valVals[valuekey] = { ...cur, ...patch };
};

/**得分四态（与后端校验同构）：number 单数字值 / option 单选项值 / none 无计分值 / multi 异常多值缺公式 */
const scorableValues = computed(() => view.values.filter((x) => SCORABLE_TYPES.includes(x.valuetype)));
const scoreMode = computed<'number' | 'option' | 'none' | 'multi'>(() => {
  if (view.scoreformula) return 'number';//有公式时得分段走公式分支，mode 值不被使用
  const s = scorableValues.value;
  if (s.length === 0) return 'none';
  if (s.length >= 2) return 'multi';
  return s[0].valuetype === '3' ? 'number' : 'option';
});
const primaryNumber = computed(() =>
  (!view.scoreformula && scorableValues.value.length === 1
    && scorableValues.value[0].valuetype === '3') ? scorableValues.value[0] : null);
const primaryOption = computed(() =>
  (!view.scoreformula && scorableValues.value.length === 1
    && scorableValues.value[0].valuetype === '11') ? scorableValues.value[0] : null);

/**富文本指标说明是否有实际内容（tiptap 空文档常是 <p></p>） */
const hasContent = computed(() => (view.content || '').replace(/<[^>]*>/g, '').trim().length > 0);

/**定义信息区的得分方式说明 */
const scoreWayText = computed(() => {
  if (view.scoreformula) return '按得分公式自动计算（P3 引擎生效）';
  if (scoreMode.value === 'number') return '录入即得分：唯一数字型值录入后直接作为指标得分';
  if (scoreMode.value === 'option') return '选档即得分：选中档位的默认档分作为指标得分（P2 挂接可覆盖）';
  if (scoreMode.value === 'none') return '不计分：仅作佐证留档，不产生指标得分';
  return '配置异常：存在多个数字/选项型值，必须配置得分公式';
});

const openWin = (data: IndicatorPreviewData) => {
  Object.assign(view, EMPTY, data);
  if (!view.values) view.values = [];
  Object.keys(valVals).forEach((k) => delete valVals[k]);
  view.values.forEach((val) => { valVals[val.valuekey] = { num: null, opt: '', txt: '' }; });
  isOpenWin.value = true;
};

defineExpose({ openWin });
</script>
<style scoped>
.pv-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/*统一区块骨架：区头 + 卡*/
.pv-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.pv-section-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 0 2px;
}

.pv-section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.pv-section-sub {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}

/*指标卡片样式全在统一件 perf_row_form（2026-11-04 起唯一卡片形态），本窗不再包白卡壳，避免卡中卡*/

/*得分试算条：白卡外的浅灰信息条，与白卡成组（得分不在最终表单录入行内展示）*/
.pv-scorebar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 2px;
  padding: 7px 12px;
  background-color: var(--el-fill-color-light);
  border-radius: 6px;
}

.pv-score-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pv-score-num {
  font-size: 16px;
  font-weight: 700;
  color: var(--el-color-primary);
}

.pv-score-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.pv-score-pending {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pv-score-err {
  font-size: 12px;
  color: var(--el-color-danger);
}

/*================================ 区二：定义信息灰底卡（内分小节） ================================*/
.pv-meta-card {
  display: flex;
  flex-direction: column;
  padding: 14px 16px;
  background-color: var(--el-fill-color-light);
  border-radius: 6px;
}

/*小节：标题带小色条，上下等距留白，相邻小节淡分隔线*/
.pv-subsection {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 0;
}

.pv-subsection:first-child {
  padding-top: 0;
}

.pv-subsection:last-child {
  padding-bottom: 0;
}

.pv-subsection + .pv-subsection {
  border-top: 1px solid var(--el-border-color-lighter);
}

.pv-sub-title {
  display: flex;
  align-items: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-secondary);
}

.pv-sub-title::before {
  content: '';
  display: inline-block;
  width: 3px;
  height: 11px;
  margin-right: 6px;
  background-color: var(--el-color-primary);
  border-radius: 2px;
}

.pv-meta-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px 18px;
}

.pv-meta-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  min-width: 0;
}

.pv-meta-item-full {
  grid-column: 1 / -1;
}

.pv-meta-item label {
  flex: none;
  color: var(--el-text-color-secondary);
}

.pv-indkey {
  font-family: Consolas, Monaco, monospace;
  color: var(--el-text-color-regular);
}

.pv-score-way {
  color: var(--el-text-color-regular);
}

/*指标说明：整行纵向白地块，普通字体，长文限高滚动并保留换行*/
.pv-desc-item {
  grid-column: 1 / -1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pv-desc-item label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pv-desc {
  padding: 8px 12px;
  max-height: 140px;
  overflow-y: auto;
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  word-break: break-word;
  background-color: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
}

/*tiptap 富文本元素（scoped 不穿透 v-html，用 :deep；按钮集：粗斜删/引用/标题/分隔线/列表/链接）*/
.pv-desc :deep(p) {
  margin: 4px 0;
}

.pv-desc :deep(h1) {
  margin: 8px 0 4px;
  font-size: 15px;
  font-weight: 600;
}

.pv-desc :deep(ul),
.pv-desc :deep(ol) {
  margin: 4px 0;
  padding-left: 22px;
}

.pv-desc :deep(blockquote) {
  margin: 6px 0;
  padding: 2px 10px;
  color: var(--el-text-color-secondary);
  border-left: 3px solid var(--el-border-color);
}

.pv-desc :deep(hr) {
  margin: 8px 0;
  border: none;
  border-top: 1px solid var(--el-border-color-lighter);
}

.pv-desc :deep(a) {
  color: var(--el-color-primary);
}

.pv-formula {
  font-family: Consolas, Monaco, monospace;
  font-size: 11px;
  color: var(--el-text-color-secondary);
  word-break: break-all;
}

/*各值定义明细*/
.pv-vdefs {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pv-vdef {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pv-vdef-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pv-vdef-idx {
  flex: none;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}

.pv-vdef-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.pv-key {
  font-family: Consolas, Monaco, monospace;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}

.pv-vdef-attrs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  padding-left: 30px;
}

.pv-attr {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}

.pv-attr-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 1px 8px;
  font-size: 11px;
  font-style: normal;
  color: var(--el-text-color-regular);
  background-color: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}

.pv-attr-pill i {
  font-style: normal;
  font-weight: 600;
  color: var(--el-color-primary);
}

.pv-attr-na {
  font-weight: 400 !important;
  color: var(--el-text-color-placeholder) !important;
}

/*三级目标值占位（定义信息卡末小节）*/
.pv-goal-row {
  display: flex;
  gap: 10px;
}

.pv-goal-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pv-goal-item label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pv-goal-item span {
  height: 32px;
  line-height: 32px;
  padding: 0 10px;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  background-color: #fff;
  border: 1px dashed var(--el-border-color);
  border-radius: 4px;
}
</style>
