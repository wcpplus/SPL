<template>
  <!--分档树分支行（R41 v4：去容器层——树上只挂三种分支：分数区间/排序名额/条件筛选；
      同层只能是同一种（首条定型），跨类型组合靠分支内容嵌套下探）。
      el-tree 节点槽：行内控件+内容（定档/嵌套组）+右侧同层操作。-->
  <div class="gtn" :class="`gtn--${kind}`">
    <div class="gtn-row">
      <span class="gtn-badge" :class="kind">{{ kindName(kind) }}</span>

      <!--分数区间：[lo,hi)-->
      <template v-if="kind === 'score'">
        <span class="gtn-label">[</span>
        <el-input-number v-model="lo" size="small" :precision="2" :controls="false"
          placeholder="无界" class="gtn-num" @change="syncRange" />
        <span class="gtn-sep">~</span>
        <el-input-number v-model="hi" size="small" :precision="2" :controls="false"
          placeholder="无界" class="gtn-num" @change="syncRange" />
        <span class="gtn-label">)</span>
      </template>

      <!--排序名额：名额类型+值+资格开关-->
      <template v-else-if="kind === 'rank'">
        <el-select :model-value="branch.slot?.type" size="small" class="gtn-slot-type"
          @change="onSlotTypeChange">
          <el-option value="ratio" label="比例" />
          <el-option value="last" label="末位" />
          <el-option value="rest" label="兜底" />
        </el-select>
        <template v-if="branch.slot?.type === 'ratio'">
          <el-input-number v-model="ratioPct" size="small" :min="0.01" :max="100" :step="1"
            :precision="2" controls-position="right" class="gtn-num" @change="syncRatio" />
          <span class="gtn-sep">%上限</span>
        </template>
        <template v-else-if="branch.slot?.type === 'last'">
          <el-input-number v-model="slotN" size="small" :min="1" :step="1"
            controls-position="right" class="gtn-num" />
          <span class="gtn-sep">名</span>
        </template>
        <span v-else class="gtn-tip">承接剩余</span>
        <el-switch v-model="qualOn" size="small" inline-prompt active-text="资格" inactive-text="资格"
          class="gtn-qual-switch"
          title="名额资格：打开后写条件，不满足者跳过此名额向下流（高档禁入类）"
          @change="onQualToggle" />
      </template>

      <!--条件筛选：首匹配，完整编辑在卡内第二行-->
      <span v-else class="gtn-tip">按下方条件首匹配</span>

      <!--分支内容：定档同行融合 / 嵌套组标签 / 未挂=添加规则下拉
          常驻小叉：选没选等次都能一键清空内容回到"未挂等次"（与 操作▸清空内容 同走 clearContent）；
          不用 el-select 自带 clearable——空架子（未选等次）时它不出叉，退路会丢-->
      <template v-if="branch.node && branch.node.type === 'leaf'">
        <span class="gtn-sep">→</span>
        <el-select v-model="branch.node.gradeKey" size="small" class="gtn-grade" placeholder="选等次">
          <el-option v-for="g in grades" :key="g.key" :label="`${g.key} ${g.name}`" :value="g.key" />
        </el-select>
        <el-tooltip content="清空定档，回到未挂等次" placement="top" effect="light">
          <el-icon class="gtn-grade-clear" @click="emit('clearContent', branch)"><CircleClose /></el-icon>
        </el-tooltip>
      </template>
      <template v-else-if="branch.node">
        <span class="gtn-sep">→</span>
        <el-tag size="small" effect="plain" round :type="tagType(branch.node.type as string)">
          已挂·{{ groupName(branch.node.type as string) }}
        </el-tag>
      </template>
      <span v-if="!branch.node" class="gtn-tip gtn-tip--todo"
        title="点击直接挂定档（等同 操作▸定档·归档完结）"
        @click="emit('setContent', branch, 'leaf')">未挂等次</span>

      <!--右侧操作区：排序两图标 + 添加同层图标 + 操作下拉（内容/清空/删除）-->
      <span class="gtn-ops">
        <el-button link type="warning" size="small" title="删除本行"
          @click="emit('remove')"><el-icon><Delete /></el-icon></el-button>
        <!--＋改下拉：添加同层（原＋行为，任何时候可用）/ 添加子节点（挂嵌套规则组，
            已挂内容时灰显——一个分支只能挂一份内容，须先清空）-->
        <el-dropdown trigger="click" popper-class="gbranch-ops" @command="onAddCommand">
          <el-button link type="primary" size="small" title="添加同层或子节点">＋</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="sibling" style="font-weight: bold;">
                添加同层·{{ kindName(kind) }}
              </el-dropdown-item>
              <el-dropdown-item command="set-score" divided class="m-split"
                :disabled="!!branch.node"
                :title="branch.node ? '请先清空本行内容再挂子节点' : undefined">
                添加子节点·嵌套分数区间
              </el-dropdown-item>
              <el-dropdown-item command="set-rank" class="m-rank"
                :disabled="!!branch.node"
                :title="branch.node ? '请先清空本行内容再挂子节点' : undefined">
                添加子节点·嵌套排序名额
              </el-dropdown-item>
              <el-dropdown-item command="set-condition" class="m-cond"
                :disabled="!!branch.node"
                :title="branch.node ? '请先清空本行内容再挂子节点' : undefined">
                添加子节点·嵌套条件筛选
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button link size="small" title="上移" :disabled="first" @click="emit('move', -1)">↑</el-button>
        <el-button link size="small" title="下移" :disabled="last" @click="emit('move', 1)">↓</el-button>
        <el-dropdown trigger="click" popper-class="gbranch-ops"
          @command="(c: string) => onOpCommand(c)">
          <el-button link type="primary" size="small">操作 ▾</el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <template v-if="!branch.node">
                <el-dropdown-item command="set-leaf" class="m-leaf" style="font-weight: bold;">定档·归档完结</el-dropdown-item>
                <el-dropdown-item command="set-score" class="m-split">添加·嵌套分数区间</el-dropdown-item>
                <el-dropdown-item command="set-rank" class="m-rank">添加·嵌套排序名额</el-dropdown-item>
                <el-dropdown-item command="set-condition" class="m-cond">添加·嵌套条件筛选</el-dropdown-item>
              </template>
              <el-dropdown-item v-else command="clear">清空内容</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </span>

      <!--卡内第二行（flex-basis:100% 在同一张行卡内换行，橙/绿底统一包裹）：条件 / 名额资格。
          主表单只读=人话转义回显条，点击整条进编辑器弹窗；校验按钮就地出结果，保存闸在宿主-->
      <div v-if="kind === 'condition'" class="gtn-incard">
        <div class="gtn-expr-tools">
          <span class="gtn-label">条件（按分支序首匹配）</span>
          <el-button link type="primary" size="small" :loading="checking.expr"
            @click.stop="runValidate('expr')">校验</el-button>
        </div>
        <div class="gtn-formula" @click="openEditor('expr')">
          <template v-if="exprSegs.length">
            <span v-for="(s, i) in exprSegs" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
          </template>
          <span v-else class="gtn-formula-empty">点击配置条件表达式（变量 / 函数 / 事件点选录入）</span>
        </div>
        <span v-if="manualMsg.expr !== undefined"
          :class="manualMsg.expr ? 'gtn-err' : 'gtn-ok'">
          {{ manualMsg.expr || '✓ 校验通过' }}
        </span>
      </div>
      <div v-else-if="kind === 'rank' && qualOn" class="gtn-incard">
        <div class="gtn-expr-tools">
          <span class="gtn-label">名额资格（不满足者跳过此名额向下流，如高档禁入）</span>
          <el-button link type="primary" size="small" :loading="checking.qualExpr"
            @click.stop="runValidate('qualExpr')">校验</el-button>
          <el-button link size="small" @click="qualOn = false; onQualToggle(false)">收起</el-button>
        </div>
        <div class="gtn-formula" @click="openEditor('qualExpr')">
          <template v-if="qualSegs.length">
            <span v-for="(s, i) in qualSegs" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
          </template>
          <span v-else class="gtn-formula-empty">点击配置名额资格（如无重大失误处罚才入围高档）</span>
        </div>
        <span v-if="manualMsg.qualExpr !== undefined"
          :class="manualMsg.qualExpr ? 'gtn-err' : 'gtn-ok'">
          {{ manualMsg.qualExpr || '✓ 校验通过' }}
        </span>
      </div>
    </div>
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//分档树分支行 v4（去容器层）。unit=宿主 el-tree 单元（branch+所属组 owner）；
//结构操作 emit 宿主按 owner.children 定位；嵌套子组=branch.node（规则节点）的分支列表。
import { computed, reactive, ref, watch } from 'vue';
import { CircleClose, Delete } from '@element-plus/icons-vue';
import type { GradeBranch, GradeItem } from '../utils/perfproject';
import { validateFormula } from '../utils/perfformula';
import { translateEnterFormula, type TranslateDict, type TranslateSegType } from '../utils/perf_formula_translate';
import { checkEnterExpr } from '../utils/perf_expr_check';
import type { GradeKind as Kind, GradeContentType as ContentType, GradeTreeUnit as TreeUnit } from './grade-tree-types';


const props = defineProps<{
  unit: TreeUnit;
  grades: GradeItem[];
  first: boolean;
  last: boolean;
  /**人话翻译词典（宿主按 /design 快照构造，条件/资格回显共用）*/
  dict: TranslateDict;
}>();
const emit = defineEmits<{
  (e: 'setContent', branch: GradeBranch, type: ContentType): void;
  (e: 'clearContent', branch: GradeBranch): void;
  (e: 'addSibling', unit: TreeUnit): void;
  (e: 'move', delta: number): void;
  (e: 'remove'): void;
  /**请求宿主打开公式编辑器（branch+字段+标题），保存由宿主写回*/
  (e: 'openEditor', branch: GradeBranch, field: ExprField, title: string): void;
}>();

/**条件/资格在 branch 上的字段名*/
type ExprField = 'expr' | 'qualExpr';

const branch = computed(() => props.unit.branch);
const kind = computed<Kind>(() => props.unit.kind);
const kindName = (t?: string) => t === 'score' ? '分数区间' : t === 'rank' ? '排序名额' : '条件筛选';
const groupName = (t?: string) => t === 'score' ? '分数区间' : t === 'rank' ? '排序名额'
  : t === 'condition' ? '条件筛选' : '定档';
const tagType = (t: string): 'primary' | 'success' | 'warning' | 'info' =>
  t === 'score' ? 'primary' : t === 'rank' ? 'success' : t === 'condition' ? 'warning' : 'info';

/*---------------- 分数区间 ----------------*/
const lo = ref<number | null>(props.unit.branch.range?.[0] ?? null);
const hi = ref<number | null>(props.unit.branch.range?.[1] ?? null);
watch(() => props.unit.branch.range, (r) => {
  lo.value = r?.[0] ?? null;
  hi.value = r?.[1] ?? null;
}, { deep: true });
const syncRange = () => {
  props.unit.branch.range = [lo.value, hi.value];
};

/*---------------- 条件 / 名额资格（只读回显+手动校验，编辑在宿主公式编辑器弹窗） ----------------*/
const EMPTY_CTX = { childGroups: [], units: [], gitems: [], paramKeys: new Set<string>() };
const exprSegs = computed(() =>
  branch.value.expr ? translateEnterFormula(branch.value.expr, props.dict) : []);
const qualSegs = computed(() =>
  branch.value.qualExpr ? translateEnterFormula(branch.value.qualExpr, props.dict) : []);
const segClass = (t: TranslateSegType): string => `gtn-seg gtn-seg--${t}`;

/**手动校验结果：undefined=未校验；''=通过（显绿字）；非空=错误消息；公式一变就作废重校*/
const manualMsg = reactive<{ expr?: string; qualExpr?: string }>({});
/**远程试编译进行中（按钮 loading，防连点）*/
const checking = reactive<{ expr: boolean; qualExpr: boolean }>({ expr: false, qualExpr: false });
watch(() => [branch.value.expr, branch.value.qualExpr], () => {
  manualMsg.expr = undefined;
  manualMsg.qualExpr = undefined;
});
/**校验=前端静态形态闸（秒回）+后端 Aviator 真编译（与保存闸同尺子）*/
const runValidate = async (field: ExprField) => {
  const text = branch.value[field];
  if (!text || !text.trim()) {
    manualMsg[field] = '表达式为空，请先点击回显条进编辑器配置';
    return;
  }
  const staticErr = validateFormula(text, 'ENTER', EMPTY_CTX);
  if (staticErr) {
    manualMsg[field] = staticErr;
    return;
  }
  checking[field] = true;
  //快照：响应回来时公式若已被编辑器改动，旧结论作废，防旧结果挂到新公式旁边
  const snapshot = text;
  try {
    const r = await checkEnterExpr(text);
    if (branch.value[field] !== snapshot) { return; }
    manualMsg[field] = r.valid ? '' : (r.error || '表达式不合法');
  } catch (e) {
    if (branch.value[field] !== snapshot) { return; }
    manualMsg[field] = `校验请求失败：${(e as Error).message}`;
  } finally {
    if (branch.value[field] === snapshot) { checking[field] = false; }
  }
};
const openEditor = (field: ExprField) => {
  const title = field === 'expr' ? '条件表达式编辑器' : '名额资格表达式编辑器';
  emit('openEditor', branch.value, field, title);
};
const qualOn = ref(!!(props.unit.branch.qualExpr != null && props.unit.branch.qualExpr !== ''));
const onQualToggle = (on: boolean | string | number) => {
  if (!on) {
    branch.value.qualExpr = undefined;
  }
};
/**操作下拉分发*/
const onOpCommand = (c: string) => {
  if (c === 'clear') { emit('clearContent', branch.value); }
  else if (c === 'remove') { emit('remove'); }
  else if (c.startsWith('set-')) {
    emit('setContent', branch.value, c.slice(4) as ContentType);
  }
};
/**＋下拉分发：同层走 addSibling；子节点复用 setContent（与操作▸嵌套项同通道）*/
const onAddCommand = (c: string) => {
  if (c === 'sibling') { emit('addSibling', props.unit); }
  else if (c.startsWith('set-')) {
    emit('setContent', branch.value, c.slice(4) as ContentType);
  }
};

/*---------------- 名额 ----------------*/
const onSlotTypeChange = (t: 'ratio' | 'last' | 'rest') => {
  if (t === 'ratio') {
    branch.value.slot = { type: 'ratio', maxRatio: 0.1 };
    ratioPct.value = 10;
  } else if (t === 'last') {
    branch.value.slot = { type: 'last', n: 1 };
  } else {
    branch.value.slot = { type: 'rest' };
  }
};
const ratioPct = ref<number | null>(
  props.unit.branch.slot?.type === 'ratio' && props.unit.branch.slot.maxRatio != null
    ? Math.round(props.unit.branch.slot.maxRatio * 10000) / 100 : null);
const syncRatio = () => {
  if (branch.value.slot?.type === 'ratio') {
    branch.value.slot.maxRatio = ratioPct.value != null
      ? Math.round(ratioPct.value) / 100 : undefined;
  }
};
const slotN = ref<number | null>(props.unit.branch.slot?.n ?? null);
watch(slotN, (v) => {
  if (branch.value.slot?.type === 'last') { branch.value.slot.n = v ?? 1; }
});
</script>
<style scoped>
/*分支行卡：类型底色（分数=蓝9/排序=绿9/条件=橙9）*/
.gtn {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
}
.gtn-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 6px 10px;
}
.gtn--score .gtn-row { background: var(--el-color-primary-light-9); }
.gtn--rank .gtn-row { background: var(--el-color-success-light-9); }
.gtn--condition .gtn-row { background: var(--el-color-warning-light-9); }
.gtn-badge {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-regular);
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 0 6px;
}
.gtn-badge.score { color: var(--el-color-primary); border-color: var(--el-color-primary-light-5); }
.gtn-badge.rank { color: var(--el-color-success); border-color: var(--el-color-success-light-5); }
.gtn-badge.condition { color: var(--el-color-warning); border-color: var(--el-color-warning-light-5); }
.gtn-grade { width: 150px; }
/*定档常驻清除小叉（空架子/已选态都在；hover 转警戒红）*/
.gtn-grade-clear {
  flex: none;
  font-size: 16px;
  color: var(--el-text-color-placeholder);
  cursor: pointer;
}
.gtn-grade-clear:hover { color: var(--el-color-danger); }
.gtn-slot-type { width: 90px; }
.gtn-num { width: 100px; }
.gtn-label { font-size: 12px; color: var(--el-text-color-secondary); flex: none; }
.gtn-sep { font-size: 12px; color: var(--el-text-color-secondary); }
.gtn-tip { font-size: 12px; color: var(--el-text-color-placeholder); }
.gtn-qual-switch { margin-left: 2px; }
.gtn-tip--todo {
  color: var(--el-color-warning);
  margin-left: 4px;
  cursor: pointer;
}
.gtn-tip--todo:hover { text-decoration: underline; }
.gtn-ops {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  flex: none;
  gap: 2px;
}
/*排序（↓）与操作下拉之间拉开间距（操作下拉在 span 内）*/
.gtn-ops > .el-dropdown {
  margin-left: 10px;
}
.gtn-incard {
  flex-basis: 100%;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-top: 4px;
  border-top: 1px dashed var(--el-border-color-lighter);
}
.gtn-expr-tools { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.gtn-err { font-size: 12px; color: var(--el-color-danger); }
.gtn-ok { font-size: 12px; color: var(--el-color-success); }
/*只读公式回显条：白底圆角，hover 描主色边，整条可点进编辑器*/
.gtn-formula {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 3px 5px;
  min-height: 32px;
  padding: 5px 10px;
  line-height: 1.7;
  background: #fff;
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  cursor: pointer;
  word-break: break-all;
  transition: border-color .15s;
}
.gtn-formula:hover {
  border-color: var(--el-color-primary-light-5);
}
.gtn-formula-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
/*翻译分段：变量灰标签/翻译名蓝标签/函数蓝文本/失效红标签/运算符等宽原文*/
.gtn-seg { font-size: 12.5px; }
.gtn-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.gtn-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.gtn-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.gtn-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.gtn-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
<style>
.gbranch-ops .op-remove { color: var(--el-color-danger); }
/*添加规则四选菜单项按类型着色（弹层 teleport，非 scoped）*/
.gbranch-ops .m-split { color: var(--el-color-primary); }
.gbranch-ops .m-rank { color: var(--el-color-success); }
.gbranch-ops .m-cond { color: var(--el-color-warning); }
.gbranch-ops .m-leaf { color: var(--el-color-info); }
/*禁用态权重须高于上面的类型配色（同为两选择器时后加载的配色会盖掉 EP 自带禁用灰，
  真机实踩：已挂内容的节点＋菜单子节点项点不动却不显灰）*/
.gbranch-ops .el-dropdown-menu__item.is-disabled {
  color: var(--el-disabled-text-color);
  cursor: not-allowed;
}
</style>
