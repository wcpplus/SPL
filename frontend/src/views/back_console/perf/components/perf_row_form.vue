<template>
  <!--指标项卡片（唯一形态，2026-11-04 拍板统一，原 row 行式分支已废除）：
      卡头=指标名+技术 key+name-tail 后缀插槽+状态标签；卡内每值一竖行
      （值名左、前排回显灰文+本人值槽右）；动态指标在一级卡内平铺多行（第 N 行分隔条）。
      宿主：指标库预览/评价表预览/测试录入/P4 真实评价表单。e2e 锚点 gp-slot 族不变。-->
  <section class="gp-card">
    <header class="gp-card__head">
      <span class="gp-card__name" :title="name">{{ name }}</span>
      <span v-if="indkey" class="gp-card__key">{{ indkey }}</span>
      <!--后缀位：权重/动态行等宿主自管标签（动态行交互由 dynamic prop 控制，标签本身宿主给）-->
      <slot name="name-tail" />
      <!--指标说明（富文本）：有实质内容才显问号（防空 <p></p>/纯空白撑出无意义 icon），点击气泡展示-->
      <el-popover v-if="hasTipText(tipHtml)" placement="bottom-start" :width="420" trigger="click"
        popper-class="gp-tip-pop">
        <div class="gp-tip-body" v-html="tipHtml"></div>
        <template #reference>
          <el-icon class="gp-card__tip"><QuestionFilled /></el-icon>
        </template>
      </el-popover>
      <span class="gp-card__tags">
        <el-tag v-if="viewOnly" size="small" type="info" effect="plain">只看不填</el-tag>
      </span>
    </header>
    <div class="gp-card__body">
      <!--动态指标零行空态（行循环内部的 emptyText 在零行时随循环一起不渲染，需在循环外补位）；
          不传 dynamicEmptyText 的宿主零影响，共评组后续通道无加行权时用它解释空白原因-->
      <div v-if="dynamic && cardRowIdxs.length === 0 && dynamicEmptyText"
        class="gp-card__none gp-card__none--dynamic">{{ dynamicEmptyText }}</div>
      <template v-for="ri in cardRowIdxs" :key="ri">
        <div v-if="dynamic" class="gp-card__rowseg">
          <!--行分隔条：第 2 行起显「第 N 行」+线；右侧上下移/删行。移动只抛索引事件，行数据仍归宿主-->
          <div class="gp-card__rowbar" :class="{ 'gp-card__rowbar--first': ri === 0 }">
            <template v-if="ri > 0">
              <span class="gp-card__rownum">第 {{ ri + 1 }} 行</span>
              <span class="gp-card__rowline"></span>
            </template>
            <span class="gp-card__rowactions">
              <el-button link size="small" title="上移" :disabled="rowDisabled(ri) || lockRows || ri === 0"
                @click="emit('moveRow', ri, ri - 1)">↑</el-button>
              <el-button link size="small" title="下移"
                :disabled="rowDisabled(ri) || lockRows || ri === cardRowIdxs.length - 1"
                @click="emit('moveRow', ri, ri + 1)">↓</el-button>
              <el-button v-if="!lockRows && !rowDisabled(ri)" link type="danger" size="small"
                @click="emit('removeRow', ri)">删行</el-button>
            </span>
          </div>
          <div v-for="(line, li) in cardLines" :key="line.def.valuekey"
            class="gp-card__line" :class="{ 'is-zebra': li % 2 === 1 }">
            <div class="gp-card__label">
              <i v-if="line.own && !rowDisabled(ri) && line.def.isrequired === '1'" class="gp-required">*</i>
              <span class="gp-card__vname"
                :title="line.def.inputtip ? `${line.def.name}：${line.def.inputtip}` : line.def.name">{{ line.def.name }}</span>
              <span class="gp-card__vkey">{{ line.def.valuekey }}</span>
            </div>
            <div class="gp-card__entry">
              <!--先只读看前排，再在右侧录入本人值-->
              <span class="gp-card__echos">
                <template v-for="un in line.echoes" :key="un">
                  <span v-if="$slots['echo-value'] || echoTextOf(un, line.def.valuekey, ri)"
                    class="gp-card__echo">
                    <i class="gp-card__echosrc">{{ un }}</i>
                    <i v-if="isSystemSrc(un)" class="gp-card__sys-badge">系统采集</i>
                    <!--宿主可接管回显值渲染（如只读附件槽渲染可点文件链接），默认文本-->
                    <slot name="echo-value" :src="un" :valuekey="line.def.valuekey" :row-idx="ri"
                      :text="echoTextOf(un, line.def.valuekey, ri)">
                      <span class="gp-card__echoval">{{ echoTextOf(un, line.def.valuekey, ri) }}</span>
                    </slot>
                  </span>
                </template>
              </span>
              <!--本人录入区：控件与字段错误同容器，错误左缘恒对齐首个控件-->
              <div class="gp-card__owner">
                <!--行内直录：数字/日期/短文本/少选项（2026-11-04）；其余类型点槽弹窗-->
                <template v-if="line.own && inlineKind(line.def) === 'num'">
                  <el-input-number :model-value="inlineVal(line.def, ri).num"
                    :precision="numScaleOf(line.def)" :step="numStepOf(line.def)"
                    controls-position="right" placeholder="数值" :disabled="rowDisabled(ri)"
                    class="gp-inline gp-inline--num" :class="{ 'gp-inline--err': st(line.def, ri).err }"
                    @update:model-value="emit('valueInput', line.def, ri, { num: $event ?? null })" />
                  <span v-if="line.def.unit" class="gp-inline-unit">{{ line.def.unit }}</span>
                </template>
                <el-date-picker v-else-if="line.own && inlineKind(line.def) === 'date'"
                  :model-value="inlineVal(line.def, ri).txt || null" type="date"
                  value-format="YYYY-MM-DD" placeholder="选择日期" class="gp-inline gp-inline--date"
                  :disabled="rowDisabled(ri)"
                  @update:model-value="emit('valueInput', line.def, ri, { txt: String($event || '') })" />
                <el-input v-else-if="line.own && inlineKind(line.def) === 'text'"
                  :model-value="inlineVal(line.def, ri).txt" :maxlength="line.def.validlen ?? 256"
                  clearable placeholder="填写文本" class="gp-inline gp-inline--text"
                  :disabled="rowDisabled(ri)"
                  @update:model-value="emit('valueInput', line.def, ri, { txt: String($event || '') })" />
                <template v-else-if="line.own && inlineKind(line.def) === 'opts'">
                  <el-radio-group :model-value="inlineVal(line.def, ri).opt" class="gp-inline gp-inline--opts"
                    :disabled="rowDisabled(ri)"
                    @update:model-value="emit('valueInput', line.def, ri, { opt: String($event || '') })">
                    <el-radio v-for="o in inlineOptions(line.def)" :key="o.value" :value="o.value"
                      size="small" border>
                      {{ o.label }}<i v-if="o.score != null" class="gp-inline-score">{{ o.score }}分</i>
                    </el-radio>
                  </el-radio-group>
                  <el-button v-if="inlineVal(line.def, ri).opt && !rowDisabled(ri)" link size="small" class="gp-inline-clear"
                    @click="emit('valueInput', line.def, ri, { opt: '' })">清除</el-button>
                </template>
                <!--长文本/附件/多选项=点槽开紧凑录入窗（F3-3 起附件 7 同此通道）；
                    disabled 时按钮置禁用样式；F3-3 只读查看例外：附件槽仍可点开只读附件窗（预览/下载），
                    长文本/多选项等录入控件保持禁用-->
                <button v-else-if="line.own" type="button" class="gp-slot"
                  :class="{ 'gp-slot-filled': st(line.def, ri).filled, 'gp-slot-err': st(line.def, ri).err,
                    'gp-slot-disabled': rowDisabled(ri) && line.def.valuetype !== '7' }"
                  :disabled="rowDisabled(ri) && line.def.valuetype !== '7'"
                  @click="emit('slotClick', line.def, ri)">
                  <span class="gp-slot-text">{{ st(line.def, ri).text
                    || (rowDisabled(ri) ? '—' : (placeholderOf ? placeholderOf(line.def) : '点击填写')) }}</span>
                </button>
                <!--字段详情：行内直录类型才有（弹窗槽类型的详情已在紧凑录入窗内）-->
                <el-popover v-if="line.own && hasDetail(line.def)" placement="top" :width="300"
                  trigger="click" popper-class="gp-field-pop">
                  <div class="gp-field-detail">
                    <div class="gp-field-detail__head">
                      <span>{{ detailDisplayName(line.def) }}</span>
                      <el-tag size="small" :type="line.def.isrequired === '1' ? 'danger' : 'info'" effect="plain">
                        {{ line.def.assist ? '佐证·不计分' : (line.def.isrequired === '1' ? '必填' : '选填') }}
                      </el-tag>
                    </div>
                    <ul class="gp-field-detail__list">
                      <li>类型：{{ valueTypeName(line.def.valuetype) }}</li>
                      <li v-if="line.def.valuetype === '3'">取值区间：{{ numRangeText(line.def) }}</li>
                      <li v-if="line.def.valuetype === '3' && line.def.unit">单位：{{ line.def.unit }}</li>
                      <li v-if="line.def.valuetype === '3'">小数位数：{{ line.def.scale ?? 2 }}</li>
                      <li v-if="line.def.valuetype === '1' || line.def.valuetype === '2'">
                        字数上限：{{ line.def.validlen ?? (line.def.valuetype === '2' ? 2000 : 256) }}
                      </li>
                      <li v-if="line.def.valuetype === '11'">选项：{{ optionSummary(line.def) }}</li>
                      <li v-if="line.def.inputtip">填写提示：{{ line.def.inputtip }}</li>
                      <li class="gp-field-detail__key">字段标识：{{ line.def.valuekey }}</li>
                    </ul>
                  </div>
                  <template #reference>
                    <el-icon class="gp-field-info"><InfoFilled /></el-icon>
                  </template>
                </el-popover>
                <div v-if="line.own && errTextOf(line.def.valuekey, ri)" class="gp-card__err">
                  {{ errTextOf(line.def.valuekey, ri) }}
                </div>
                <i v-if="line.own && systemSlotOf(line.def.valuekey, ri)" class="gp-card__sys-badge">系统采集</i>
                <div v-if="line.own && modTextOf(line.def.valuekey, ri)" class="gp-card__mod">
                  {{ modTextOf(line.def.valuekey, ri) }}
                </div>
              </div>
            </div>
          </div>
          <div v-if="cardLines.length === 0 && emptyText" class="gp-card__none">{{ emptyText }}</div>
        </div>
        <template v-else>
          <div v-for="(line, li) in cardLines" :key="line.def.valuekey"
            class="gp-card__line" :class="{ 'is-zebra': li % 2 === 1 }">
            <div class="gp-card__label">
              <i v-if="line.own && !disabled && line.def.isrequired === '1'" class="gp-required">*</i>
              <span class="gp-card__vname"
                :title="line.def.inputtip ? `${line.def.name}：${line.def.inputtip}` : line.def.name">{{ line.def.name }}</span>
              <span class="gp-card__vkey">{{ line.def.valuekey }}</span>
            </div>
            <div class="gp-card__entry">
              <!--先只读看前排，再在右侧录入本人值（静态/动态顺序一致）-->
              <span class="gp-card__echos">
                <template v-for="un in line.echoes" :key="un">
                  <span v-if="$slots['echo-value'] || echoTextOf(un, line.def.valuekey, 0)"
                    class="gp-card__echo">
                    <i class="gp-card__echosrc">{{ un }}</i>
                    <i v-if="isSystemSrc(un)" class="gp-card__sys-badge">系统采集</i>
                    <slot name="echo-value" :src="un" :valuekey="line.def.valuekey" :row-idx="0"
                      :text="echoTextOf(un, line.def.valuekey, 0)">
                      <span class="gp-card__echoval">{{ echoTextOf(un, line.def.valuekey, 0) }}</span>
                    </slot>
                  </span>
                </template>
              </span>
              <!--本人录入区：控件与字段错误同容器，错误左缘恒对齐首个控件-->
              <div class="gp-card__owner">
                <!--行内直录：数字/日期/短文本/少选项（静态行 ri=0）；其余类型点槽弹窗-->
                <template v-if="line.own && inlineKind(line.def) === 'num'">
                  <el-input-number :model-value="inlineVal(line.def, 0).num"
                    :precision="numScaleOf(line.def)" :step="numStepOf(line.def)"
                    controls-position="right" placeholder="数值" :disabled="disabled"
                    class="gp-inline gp-inline--num" :class="{ 'gp-inline--err': st(line.def, 0).err }"
                    @update:model-value="emit('valueInput', line.def, 0, { num: $event ?? null })" />
                  <span v-if="line.def.unit" class="gp-inline-unit">{{ line.def.unit }}</span>
                </template>
                <el-date-picker v-else-if="line.own && inlineKind(line.def) === 'date'"
                  :model-value="inlineVal(line.def, 0).txt || null" type="date"
                  value-format="YYYY-MM-DD" placeholder="选择日期" class="gp-inline gp-inline--date"
                  :disabled="disabled"
                  @update:model-value="emit('valueInput', line.def, 0, { txt: String($event || '') })" />
                <el-input v-else-if="line.own && inlineKind(line.def) === 'text'"
                  :model-value="inlineVal(line.def, 0).txt" :maxlength="line.def.validlen ?? 256"
                  clearable placeholder="填写文本" class="gp-inline gp-inline--text"
                  :disabled="disabled"
                  @update:model-value="emit('valueInput', line.def, 0, { txt: String($event || '') })" />
                <template v-else-if="line.own && inlineKind(line.def) === 'opts'">
                  <el-radio-group :model-value="inlineVal(line.def, 0).opt" class="gp-inline gp-inline--opts"
                    :disabled="disabled"
                    @update:model-value="emit('valueInput', line.def, 0, { opt: String($event || '') })">
                    <el-radio v-for="o in inlineOptions(line.def)" :key="o.value" :value="o.value"
                      size="small" border>
                      {{ o.label }}<i v-if="o.score != null" class="gp-inline-score">{{ o.score }}分</i>
                    </el-radio>
                  </el-radio-group>
                  <el-button v-if="inlineVal(line.def, 0).opt && !disabled" link size="small" class="gp-inline-clear"
                    @click="emit('valueInput', line.def, 0, { opt: '' })">清除</el-button>
                </template>
                <!--长文本/附件/多选项=点槽开紧凑录入窗（F3-3 起附件 7 同此通道）；
                    disabled 时按钮置禁用样式；F3-3 只读查看例外：附件槽仍可点开只读附件窗（预览/下载）-->
                <button v-else-if="line.own" type="button" class="gp-slot"
                  :class="{ 'gp-slot-filled': st(line.def, 0).filled, 'gp-slot-err': st(line.def, 0).err,
                    'gp-slot-disabled': disabled && line.def.valuetype !== '7' }"
                  :disabled="disabled && line.def.valuetype !== '7'"
                  @click="emit('slotClick', line.def, 0)">
                  <span class="gp-slot-text">{{ st(line.def, 0).text
                    || (placeholderOf ? placeholderOf(line.def) : '点击填写') }}</span>
                </button>
                <!--字段详情：行内直录类型才有（弹窗槽类型的详情已在紧凑录入窗内）-->
                <el-popover v-if="line.own && hasDetail(line.def)" placement="top" :width="300"
                  trigger="click" popper-class="gp-field-pop">
                  <div class="gp-field-detail">
                    <div class="gp-field-detail__head">
                      <span>{{ detailDisplayName(line.def) }}</span>
                      <el-tag size="small" :type="line.def.isrequired === '1' ? 'danger' : 'info'" effect="plain">
                        {{ line.def.assist ? '佐证·不计分' : (line.def.isrequired === '1' ? '必填' : '选填') }}
                      </el-tag>
                    </div>
                    <ul class="gp-field-detail__list">
                      <li>类型：{{ valueTypeName(line.def.valuetype) }}</li>
                      <li v-if="line.def.valuetype === '3'">取值区间：{{ numRangeText(line.def) }}</li>
                      <li v-if="line.def.valuetype === '3' && line.def.unit">单位：{{ line.def.unit }}</li>
                      <li v-if="line.def.valuetype === '3'">小数位数：{{ line.def.scale ?? 2 }}</li>
                      <li v-if="line.def.valuetype === '1' || line.def.valuetype === '2'">
                        字数上限：{{ line.def.validlen ?? (line.def.valuetype === '2' ? 2000 : 256) }}
                      </li>
                      <li v-if="line.def.valuetype === '11'">选项：{{ optionSummary(line.def) }}</li>
                      <li v-if="line.def.inputtip">填写提示：{{ line.def.inputtip }}</li>
                      <li class="gp-field-detail__key">字段标识：{{ line.def.valuekey }}</li>
                    </ul>
                  </div>
                  <template #reference>
                    <el-icon class="gp-field-info"><InfoFilled /></el-icon>
                  </template>
                </el-popover>
                <div v-if="line.own && errTextOf(line.def.valuekey, 0)" class="gp-card__err">
                  {{ errTextOf(line.def.valuekey, 0) }}
                </div>
                <i v-if="line.own && systemSlotOf(line.def.valuekey, 0)" class="gp-card__sys-badge">系统采集</i>
                <div v-if="line.own && modTextOf(line.def.valuekey, 0)" class="gp-card__mod">
                  {{ modTextOf(line.def.valuekey, 0) }}
                </div>
              </div>
            </div>
          </div>
          <div v-if="cardLines.length === 0 && emptyText" class="gp-card__none">{{ emptyText }}</div>
        </template>
      </template>
      <el-button v-if="dynamic && !lockRows && !disabled" class="gp-card__add"
        @click="emit('addRow')">＋ 加行</el-button>
    </div>
  </section>
</template>
<script setup lang="ts">
import { computed } from 'vue';
import { InfoFilled, QuestionFilled } from '@element-plus/icons-vue';
import { orderPerfRowLines } from '../utils/perf_row_order';
//------------------------------------------------------------------------------------
//指标项卡片（2026-11-04 起唯一形态，原 row 行式分支已废除统一）：数据与试填态全在宿主，
//本组件只管渲染——props 传值定义数组+行数载体+状态读取函数 stateOf(valuekey,rowIdx)→{filled,err,text}，
//事件抛 slotClick/addRow/removeRow/moveRow（宿主各自接单值紧凑录入窗与行增删调序）。
//gp-slot 族类名=e2e 选择器锚点，改类名=全量 e2e 返工。
//（值定义最小面 RowValueDef 由宿主结构化兼容传入——指标库 IndicatorValueForm / 组快照 GitemValueView）

interface RowValueDef {
  valuekey: string;
  name: string;
  valuetype: string;
  isrequired?: string | null;
  /**佐证值（详情 popover 标注"佐证·不计分"；旧宿主结构化兼容可不传）*/
  assist?: boolean;
  /**数字型：小数位（0=整数；缺省按 2）/区间/单位*/
  scale?: number | null;
  minval?: number | null;
  maxval?: number | null;
  unit?: string | null;
  /**选项型清单：结构化数组（新宿主）或 JSON 串（GitemValueView 旧宿主），组件内归一化*/
  options?: InlineOption[] | string | null;
  /**文本型字数上限*/
  validlen?: number | null;
  /**管理员填写提示（行内直录时挂值名 title，弹窗时显示在控件下方）*/
  inputtip?: string | null;
  /**F3-3 附件型（7）扩展名白名单（逗号分隔，空=跟随系统全局白名单）*/
  exnames?: string | null;
}

interface RowSlotState {
  filled: boolean;
  err: boolean;
  text: string;
}

/**行内直录草稿（与 perfslot.SlotVal 同构，组件内不引宿主类型）*/
interface InlineVal {
  num: number | null;
  opt: string;
  txt: string;
}
interface InlineOption {
  value: string;
  label: string;
  score?: number | null;
}

/**回显源列组（P4-echo）：源单元名+该源带回的字段定义；灰态文本由 echoTextOf 提供*/
interface EchoGroup {
  unitName: string;
  values: RowValueDef[];
  /**F6-5：源单元评价人型，'7'=数据提取（回显来源处挂"系统采集"徽章；其他宿主可不传）*/
  evaltype?: string | null;
}

const props = withDefaults(defineProps<{
  /**指标名（卡头标题）*/
  name: string;
  /**卡头展示的技术指标 key（可空）*/
  indkey?: string;
  /**指标说明（tiptap 富文本 HTML；非空时卡头显问号气泡）*/
  tipHtml?: string;
  /**只看不填（卡头挂标签；卡内仅回显行、无本人值槽）*/
  viewOnly?: boolean;
  /**只读锁定（2026-11-08 F3-2b）：有本人值槽但全部控件禁用、无红星、禁行增删；与 viewOnly 区别=字段还在、布局不变*/
  disabled?: boolean;
  /**本卡片本人可填值定义（宿主已按单元可评宇宙过滤；纯回显字段经 echoGroups 并入）*/
  values: RowValueDef[];
  /**该指标完整值定义（仅提供后台配置顺序；不过滤、不显示额外字段；不传=沿用原合并顺序）*/
  orderValues?: RowValueDef[];
  /**行数载体（静态恒长度 1；动态行=宿主增删数组元素，组件只用长度与序号）*/
  rows: unknown[];
  /**动态行（卡头标签/行分隔条删行/＋加行）*/
  dynamic?: boolean;
  /**无可见字段时的占位文案（如"（无值定义）/（该单元不评此指标）"）*/
  emptyText?: string;
  /**动态指标零行时的占位文案（共评组后续通道无加行权场景；不传=零行不额外渲染）*/
  dynamicEmptyText?: string;
  /**槽三态读取（宿主用 perfslot.slotStateOf 组装，本组件不碰数据）*/
  stateOf: (valuekey: string, rowIdx: number) => RowSlotState;
  /**行内直录草稿读取（不传=全部类型回落点槽弹窗；2026-11-04 数字/日期/短文本/少选项直录）*/
  modelOf?: (valuekey: string, rowIdx: number) => InlineVal | undefined;
  /**选项型清单（宿主归一：组快照 options JSON 串→parseOptions；指标库为数组）*/
  optionsOf?: (val: RowValueDef) => InlineOption[];
  /**类型化占位文案（不传=通用「点击填写」）*/
  placeholderOf?: (val: RowValueDef) => string;
  /**回显源列组（P4-echo，按单元位次升序；空=无回显）*/
  echoGroups?: EchoGroup[];
  /**回显格文本：源单元名+值key+行号→灰态展示文本（''=缺值，card 形态整源省略）*/
  echoTextOf?: (unitName: string, valuekey: string, rowIdx: number) => string;
  /**锁行（P4-echo）：动态指标禁增删调序，仅回显源带出的行*/
  lockRows?: boolean;
  /**字段级错误（宿主本地预检）：值key+行号→人话错误文案，''=无错；不传=本组件不渲染错误行（旧宿主零影响）*/
  errorOf?: (valuekey: string, rowIdx: number) => string;
  /**值槽级辅助灰文（F7 共填：最后修改人·时间）：值key+行号→文案，''=不渲染；不传=旧宿主零影响*/
  modOf?: (valuekey: string, rowIdx: number) => string;
  /**F7-S4：当前值槽是否系统采集（true 挂"系统采集"徽章）；不传=恒 false，旧宿主零影响*/
  systemSlotOf?: (valuekey: string, rowIdx: number) => boolean;
}>(), {
  indkey: '',
  tipHtml: '',
  viewOnly: false,
  disabled: false,
  orderValues: undefined,
  dynamic: false,
  emptyText: '',
  dynamicEmptyText: '',
  placeholderOf: undefined,
  echoGroups: () => [],
  echoTextOf: undefined,
  lockRows: false,
  modelOf: undefined,
  optionsOf: undefined,
  errorOf: undefined,
  modOf: undefined,
  systemSlotOf: undefined,
});

const emit = defineEmits<{
  (e: 'slotClick', val: RowValueDef, rowIdx: number): void;
  (e: 'valueInput', val: RowValueDef, rowIdx: number, patch: Partial<InlineVal>): void;
  (e: 'addRow'): void;
  (e: 'removeRow', rowIdx: number): void;
  (e: 'moveRow', fromIdx: number, toIdx: number): void;
}>();

/**槽态读取（带空态兜底；渲染期每个槽读 2~3 次，纯函数无代价）*/
const st = (val: RowValueDef, rowIdx: number): RowSlotState =>
  props.stateOf(val.valuekey, rowIdx) || { filled: false, err: false, text: '' };

/**某行是否禁用：随整卡 disabled（行级只读回调随整行回显方案一并移除，无宿主传参）*/
const rowDisabled = (_rowIdx: number): boolean => props.disabled;

/**回显文本兜底（宿主未传回调时全空）*/
const echoTextOf = (unitName: string, valuekey: string, rowIdx: number): string =>
  props.echoTextOf ? (props.echoTextOf(unitName, valuekey, rowIdx) || '') : '';

/**F6-5：7 型数据提取源单元名集合（回显值挂"系统采集"徽章；其他宿主不传 evaltype 时集合恒空）*/
const systemSrcNames = computed(
  () => new Set(props.echoGroups.filter((g) => g.evaltype === '7').map((g) => g.unitName)));
const isSystemSrc = (unitName: string): boolean => systemSrcNames.value.has(unitName);

/**字段错误兜底（宿主未传 errorOf 时全空，旧宿主零影响）*/
const errTextOf = (valuekey: string, rowIdx: number): string =>
  props.errorOf ? (props.errorOf(valuekey, rowIdx) || '') : '';

/**值槽辅助灰文兜底（F7 共填最后修改痕迹；宿主未传 modOf 时全空，旧宿主零影响）*/
const modTextOf = (valuekey: string, rowIdx: number): string =>
  props.modOf ? (props.modOf(valuekey, rowIdx) || '') : '';

/**F7-S4：当前值槽是否系统采集（共评 7 型写入的槽挂"系统采集"徽章；宿主未传回调时恒 false，旧宿主零影响）*/
const systemSlotOf = (valuekey: string, rowIdx: number): boolean =>
  props.systemSlotOf ? !!props.systemSlotOf(valuekey, rowIdx) : false;

/*-------------- 字段详情 popover（行内直录类型；点槽弹窗类型自带详情，不重复入口） --------------*/

const VALUE_TYPE_NAME: Record<string, string> = {
  '3': '数字', '11': '单选', '1': '文本', '2': '长文本', '4': '日期', '7': '附件',
};
const valueTypeName = (t: string): string => VALUE_TYPE_NAME[t] || t;
/**字段详情标题：去掉结尾"评价"后缀（仅 popover 展示层处理，配置名/行内标签/校验文案仍用原名）*/
const detailDisplayName = (def: RowValueDef): string =>
  def.name.endsWith('评价') ? def.name.slice(0, -2) : def.name;
const numRangeText = (def: RowValueDef): string => {
  if (def.minval != null && def.maxval != null) {
    return `${def.minval} ~ ${def.maxval}`;
  }
  if (def.maxval != null) {
    return `≤ ${def.maxval}`;
  }
  if (def.minval != null) {
    return `≥ ${def.minval}`;
  }
  return '不限';
};
/**options 归一：结构化数组直用，JSON 串（旧宿主 GitemValueView）解析，非法返空*/
const normalizedOptions = (def: RowValueDef): InlineOption[] => {
  if (!def.options) {
    return [];
  }
  if (Array.isArray(def.options)) {
    return def.options;
  }
  try {
    const parsed = JSON.parse(def.options);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
};
const optionSummary = (def: RowValueDef): string =>
  normalizedOptions(def).map((o) =>
    o.score != null ? `${o.label}（${o.score} 分）` : o.label).join('、') || '无选项';
/**有扩展信息才显信息 icon（必填靠红星表达、类型/字段标识是通用元信息，均不作为渲染理由）*/
const hasDetail = (def: RowValueDef): boolean => {
  //长文本（2）2026-11-10 用户拍板：无论是否配置辅助信息都显 icon——
  //popover 内至少展示类型/必填（选填）/字数上限（默认 2000）/字段标识，内容不会空；四宿主统一生效
  if (def.valuetype === '2') {
    return true;
  }
  if (def.valuetype === '11' && normalizedOptions(def).length > INLINE_OPTION_MAX) {
    return false; //多选项点槽弹窗，详情已在紧凑录入窗
  }
  const hasTip = !!def.inputtip && def.inputtip.trim().length > 0;
  //F3-3 附件型：有填写提示或白名单配置时显详情（白名单在详情 popover 内可见）
  const hasExnames = def.valuetype === '7' && !!def.exnames && def.exnames.trim().length > 0;
  return !!(hasTip || hasExnames || def.minval != null || def.maxval != null
    || (def.valuetype === '11' && normalizedOptions(def).length)
    || def.validlen != null);
};

/**富文本是否有实质内容：剥标签/&nbsp; 后仍有文字，或含图片；防 <p></p>/纯空白撑出无意义 icon*/
const hasTipText = (html?: string | null): boolean => {
  if (!html || !html.trim()) {
    return false;
  }
  if (/<img[\s>]/i.test(html)) {
    return true;
  }
  return html.replace(/<[^>]*>/g, '').replace(/&nbsp;/g, '').trim().length > 0;
};

/*-------------- 行内直录（2026-11-04：数字/日期/短文本/少选项；其余点槽弹窗） --------------*/
/**选项行内直录上限：超过则回落弹窗（避免卡被大量单选项撑爆）*/
const INLINE_OPTION_MAX = 6;
/**行内直录控件类型（modelOf 未传=全部弹窗；11 选项还要看选项数）*/
const inlineKind = (def: RowValueDef): 'num' | 'date' | 'text' | 'opts' | null => {
  if (!props.modelOf) { return null; }
  if (def.valuetype === '3') { return 'num'; }
  if (def.valuetype === '4') { return 'date'; }
  if (def.valuetype === '1') { return 'text'; }
  if (def.valuetype === '11') {
    const n = props.optionsOf ? props.optionsOf(def).length : 0;
    return n > 0 && n <= INLINE_OPTION_MAX ? 'opts' : null;
  }
  return null;//2 长文本/7 附件/未知=弹窗
};
/**行内当前草稿（未填给空壳，控件 v-model 直接可用）*/
const inlineVal = (def: RowValueDef, ri: number): InlineVal =>
  props.modelOf?.(def.valuekey, ri) || { num: null, opt: '', txt: '' };
const inlineOptions = (def: RowValueDef): InlineOption[] =>
  props.optionsOf ? props.optionsOf(def) : [];
/**数字有效小数位/步进（与紧凑录入窗同口径，未配按 2 位）*/
const numScaleOf = (def: RowValueDef) => (def.scale == null ? 2 : def.scale);
const numStepOf = (def: RowValueDef) => {
  const s = numScaleOf(def);
  return s === 0 ? 1 : Number(Math.pow(10, -s).toFixed(6));
};

/*-------------- 按值 key 归并（本人字段优先；回显源并集），每值一竖行 --------------*/
interface CardLine {
  def: RowValueDef;
  /**本单元可填（false=纯回显行，无值槽）*/
  own: boolean;
  /**该值的回显源（源单元名；缺值在模板侧按 echoTextOf 空串过滤）*/
  echoes: string[];
}
/**行序号：动态=行数组长度（可 0 行等加行）；静态恒单行*/
const cardRowIdxs = computed<number[]>(() =>
  props.dynamic ? props.rows.map((_, i) => i) : [0]);
const cardLines = computed<CardLine[]>(() => {
  const map = new Map<string, CardLine>();
  for (const v of props.values) {
    map.set(v.valuekey, { def: v, own: true, echoes: [] });
  }
  for (const eg of props.echoGroups) {
    for (const v of eg.values) {
      let line = map.get(v.valuekey);
      if (!line) {
        line = { def: v, own: false, echoes: [] };
        map.set(v.valuekey, line);
      }
      if (!line.echoes.includes(eg.unitName)) { line.echoes.push(eg.unitName); }
    }
  }
  return orderPerfRowLines([...map.values()], props.orderValues, (line) => line.def.valuekey);
});
</script>
<!--气泡 teleport 到 body：富文本/字段详情样式必须非 scoped 才能命中-->
<style>
.gp-tip-pop.el-popover {
  max-width: 420px;
  padding: 12px 14px;
}
/*字段详情 popover 内容（el-popover teleport 到 body，scoped 选不中）*/
.gp-field-pop.el-popover {
  padding: 12px 14px;
}
.gp-field-detail__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-weight: 600;
  margin-bottom: 8px;
}
.gp-field-detail__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
}
.gp-field-detail__key {
  color: var(--el-text-color-placeholder);
  font-family: Consolas, Monaco, monospace;
}
.gp-tip-body {
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  max-height: 320px;
  overflow-y: auto;
}
.gp-tip-body :first-child { margin-top: 0; }
.gp-tip-body :last-child { margin-bottom: 0; }
.gp-tip-body p { margin: 0 0 6px; }
.gp-tip-body ul,
.gp-tip-body ol { margin: 4px 0; padding-left: 20px; }
</style>
<style scoped>
.gp-required {
  margin-right: 2px;
  color: var(--el-color-danger);
  font-style: normal;
}

/*值槽：未填=橙底醒目引导；已填=浅蓝底摘要；越界=红（card 形态在 .gp-card__entry 内展宽全展示）*/
.gp-slot {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  min-width: 96px;
  max-width: 240px;
  padding: 0 8px;
  font-size: 13px;
  line-height: 26px;
  cursor: pointer;
  border-radius: 4px;
  transition: border-color .15s, background-color .15s, color .15s;
}

.gp-slot-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/*未填值槽：橙色底醒目引导录入（2026-11-04 拍板；填写后转蓝底 .gp-slot-filled，越界红底）*/
.gp-slot:not(.gp-slot-filled):not(.gp-slot-disabled) {
  color: var(--el-color-warning-dark-2);
  background-color: var(--el-color-warning-light-9);
  border: 1px solid var(--el-color-warning-light-7);
  border-radius: 4px;
}

.gp-slot:not(.gp-slot-filled):not(.gp-slot-disabled):hover {
  color: var(--el-color-warning);
  border-color: var(--el-color-warning-light-5);
  background-color: var(--el-color-warning-light-8);
}

.gp-slot-filled {
  color: var(--el-text-color-primary);
  background-color: var(--el-color-primary-light-9);
  border: 1px solid transparent;
}

.gp-slot-filled:hover {
  border-color: var(--el-color-primary-light-5);
}

.gp-slot-err,
.gp-slot-err:hover {
  color: var(--el-color-danger);
  background-color: var(--el-color-danger-light-9);
  border-color: var(--el-color-danger-light-5);
}

.gp-slot-disabled {
  color: var(--el-text-color-placeholder);
  cursor: not-allowed;
  background-color: var(--el-fill-color-light);
  border: 1px dashed var(--el-border-color);
}

/*-------------------- 指标卡片竖排（2026-11-04 起唯一形态） --------------------*/
.gp-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: #fff;
  margin-bottom: 10px;
  overflow: hidden;
}
.gp-card__head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: var(--el-fill-color-lighter);
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.gp-card__name {
  font-weight: 600;
  font-size: 13.5px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gp-card__key {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.gp-card__tip {
  flex: none;
  color: var(--el-text-color-placeholder);
  font-size: 15px;
  cursor: help;
}
.gp-card__tip:hover {
  color: var(--el-color-primary);
}
.gp-card__tags {
  margin-left: auto;
  display: inline-flex;
  gap: 6px;
}
.gp-card__body {
  padding: 6px 12px 8px;
}
/*动态指标：卡内平铺多块，不用卡中卡；每块以「第 N 行——删行」分隔条断开*/
.gp-card__rowseg {
  padding: 0;
}
.gp-card__rowseg + .gp-card__rowseg {
  margin-top: 2px;
}
.gp-card__rowbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 8px 0 2px;
}
.gp-card__rowbar--first {
  margin: 0 0 2px;
}
.gp-card__rowactions {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.gp-card__rowactions .el-button + .el-button {
  margin-left: 0;
}
.gp-card__rownum {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.gp-card__rowline {
  flex: 1;
  height: 1px;
  background: var(--el-border-color-light);
}
/*值竖排行：值名左、录入区右；偶数序行斑马纹引导横读；顶对齐容纳多行大文本*/
.gp-card__line {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 5px 10px;
  border-radius: 6px;
  min-height: 34px;
}
.gp-card__line.is-zebra {
  background: var(--el-fill-color-lighter);
}
.gp-card__label {
  flex: none;
  width: 190px;
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  padding-top: 5px;
}
/*本人录入区：与回显区并列占满剩余宽度；内部控件横排、错误独占整行，
  错误左缘恒等于本区首个控件左缘（不会被回显区/flex 间距顶偏）*/
.gp-card__owner {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 18px;
}
.gp-card__err {
  flex-basis: 100%;
  font-size: 12px;
  line-height: 1.4;
  color: var(--el-color-danger);
  padding-left: 2px;
}
/*值槽辅助灰文（F7 共填：最后修改人·时间）；与错误行同容器独占一行，不抢眼*/
.gp-card__mod {
  flex-basis: 100%;
  font-size: 11.5px;
  line-height: 1.4;
  color: var(--el-text-color-placeholder);
  padding-left: 2px;
}
/*字段详情入口 icon：与控件同行，灰阶不抢眼，点击出 popover（禁用态仍可点）*/
.gp-field-info {
  color: var(--el-text-color-placeholder);
  font-size: 15px;
  cursor: pointer;
  flex: none;
}
.gp-field-info:hover {
  color: var(--el-color-primary);
}
.gp-card__vname {
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gp-card__vkey {
  flex: none;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
}
.gp-card__entry {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px 18px;
  flex-wrap: wrap;
}
/*card 形态值槽：宽度随内容区伸展，大文本整段换行全展示（不省略，2026-11-04 拍板）*/
.gp-card__entry .gp-slot {
  flex: 1 1 200px;
  min-width: 200px;
  max-width: 100%;
  height: auto;
  min-height: 30px;
  padding-top: 3px;
  padding-bottom: 3px;
  line-height: 1.5;
  white-space: normal;
}
.gp-card__entry .gp-slot .gp-slot-text {
  white-space: normal;
  overflow: visible;
  text-overflow: clip;
}
/*行内直录控件（数字/日期/短文本/少选项；2026-11-04）*/
.gp-inline {
  flex: none;
}
.gp-inline--num {
  width: 190px;
}
.gp-inline--date {
  width: 180px;
}
.gp-inline--text {
  flex: 1 1 220px;
  min-width: 200px;
  max-width: 420px;
}
/*单选组必须允许收缩（.gp-inline 默认 flex:none 会让组宽=内容总宽，内部换行永不触发，
  选项直接冲出卡片被 overflow:hidden 截断）；min-width:0 是 flex 子项可收缩到内容宽以下的关键*/
.gp-inline--opts {
  flex: 1 1 auto;
  min-width: 0;
  max-width: 100%;
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px 6px;
}
/*管理员自配选项文字可能很长：允许单个边框选项内部文字换行（EP 默认 nowrap 会撑破卡片），
  高度随内容走、保留小尺寸最小高，圆点与文字垂直居中；
  margin-right 清零——EP 边框单选自带 10px 右距，与 flex gap 叠加会让选项间距偏大，统一由 gap 接管*/
.gp-inline--opts :deep(.el-radio.is-bordered) {
  height: auto;
  min-height: 24px;
  padding-top: 2px;
  padding-bottom: 2px;
  margin-right: 0;
  white-space: normal;
}
.gp-inline--opts :deep(.el-radio__label) {
  white-space: normal;
}
.gp-inline-score {
  font-style: normal;
  margin-left: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-primary);
}
.gp-inline-unit {
  flex: none;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.gp-inline-clear {
  flex: none;
  padding: 0;
  height: auto;
  font-size: 12px;
}
/*数字越界：输入框红边（与弹窗越界提示同色）*/
.gp-inline--err :deep(.el-input__wrapper),
.gp-inline--err :deep(.el-input-number) {
  box-shadow: 0 0 0 1px var(--el-color-danger-light-5) inset;
}
/*少选项卡片在录入区可占满整行宽度换行*/
.gp-card__entry:has(.gp-inline--opts) {
  align-items: flex-start;
}

/*前排回显：源名灰小字 + 回显值，排在本人值槽左侧；缺值源不渲染。
  align-self+padding-top 与标签区（.gp-card__label padding-top:5px）顶部对齐——
  纯只读槽无录入控件时 entry 会塌缩贴顶，不强制对齐会显得回显值偏上*/
.gp-card__echos {
  flex: 0 1 auto;
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  min-width: 0;
  align-self: flex-start;
  padding-top: 5px;
}
.gp-card__echo {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  max-width: 100%;
  /*baseline 对 inline-flex 内的组件元素（el-link 等）不可靠，统一垂直居中，
    源名/文本/附件链接视觉对齐；文本行高与字号接近，居中与基线观感一致*/
  line-height: 1.6;
}
.gp-card__echosrc {
  font-style: normal;
  color: var(--el-text-color-placeholder);
}
/*F6-5 系统采集徽章：与来源名同基线的小号蓝灰标，区别于真人前排回显*/
.gp-card__sys-badge {
  font-style: normal;
  font-size: 11px;
  line-height: 1;
  padding: 2px 5px;
  border-radius: 4px;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  white-space: nowrap;
}
.gp-card__echoval {
  color: var(--el-text-color-regular);
  word-break: break-word;
}
/*加行：整行宽的浅蓝虚边按钮（与「＋新增样本」同语言，加行用主蓝；醒目引导）*/
.gp-card__add {
  display: block;
  width: 100%;
  height: 32px;
  margin: 4px 0 0;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border: 1px dashed var(--el-color-primary-light-5);
  border-radius: 8px;
}
.gp-card__add:hover,
.gp-card__add:focus {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-8);
  border-color: var(--el-color-primary-light-5);
}
.gp-card__none {
  padding: 6px 10px;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
}
.gp-card__none--dynamic {
  padding: 14px 10px;
}
@media (max-width: 639px) {
  /*窄屏：值名在上、值槽在下，移动端可读*/
  .gp-card__line {
    flex-direction: column;
    align-items: stretch;
    gap: 3px;
  }
  .gp-card__label {
    width: auto;
  }
  .gp-card__entry {
    padding-left: 10px;
  }
}
</style>
