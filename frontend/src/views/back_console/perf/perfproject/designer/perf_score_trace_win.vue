<template>
  <!--R47 算分留痕弹窗：得分树点分数打开。嵌套在测试抽屉内，append-to-body 独立浮层。
      内容=最终分 + 公式原文/实例化对照 + 引擎算式 + 参与成员 + 处理步骤时间线 + 备注。-->
  <el-dialog v-model="visible" :title="title" width="680px" append-to-body
    class="pst-dialog" destroy-on-close>
    <div v-if="trace" class="pst-body">
      <!--头：机制+最终分-->
      <div class="pst-head">
        <span class="pst-mechanism">{{ trace.mechanismName || trace.mechanism }}</span>
        <span class="pst-final">
          最终分
          <b :class="{ 'is-null': trace.score == null }">
            {{ trace.score != null ? trace.score : '未出分' }}
          </b>
        </span>
      </div>

      <!--公式对照（公式类机制）：函数/变量轻量高亮，纯文本插值自动 HTML 转义-->
      <div v-if="trace.formula" class="pst-sec">
        <div class="pst-sec-title">公式原文</div>
        <pre class="pst-code"><template v-for="(seg, i) in formulaSegments" :key="i"><span
            :class="liteClass(seg.type)" :title="liteTitle(seg)">{{ seg.label }}</span></template></pre>
        <div class="pst-sec-title">实例化公式（占位符已替换为本次实际取值）</div>
        <pre class="pst-code pst-code--bound"><template v-for="(seg, i) in boundSegments" :key="i"><span
            :class="liteClass(seg.type)" :title="liteTitle(seg)">{{ seg.label }}</span></template></pre>
      </div>

      <!--非公式机制：原始公式（变量坐标/定义式）+ 代入值后的计算式对照-->
      <div v-if="trace.formulaTemplate" class="pst-sec">
        <div class="pst-sec-title">原始公式</div>
        <pre class="pst-code"><template v-for="(seg, i) in templateSegments" :key="i"><span
            :class="`pst-seg pst-seg--${seg.type}`" :title="seg.raw">{{ seg.label }}</span></template></pre>
      </div>
      <div v-if="trace.expression" class="pst-sec">
        <div class="pst-sec-title">计算式（代入本次实际取值）</div>
        <pre class="pst-code pst-code--bound">{{ trace.expression }}</pre>
      </div>

      <!--参与成员-->
      <div v-if="trace.members && trace.members.length" class="pst-sec">
        <div class="pst-sec-title">参与成员（{{ trace.members.length }}）</div>
        <el-table :data="trace.members" size="small" border class="pst-table">
          <el-table-column prop="name" label="名称" min-width="140" show-overflow-tooltip />
          <el-table-column label="变量" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="pst-token">{{ row.token || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="取值" width="100" align="right">
            <template #default="{ row }">
              <span v-if="row.missing" class="pst-missing">{{ MISSING }}</span>
              <b v-else>{{ row.value }}</b>
            </template>
          </el-table-column>
          <el-table-column label="权重" width="90" align="right">
            <template #default="{ row }">{{ row.weight != null ? row.weight + '%' : '—' }}</template>
          </el-table-column>
        </el-table>
      </div>

      <!--处理步骤时间线-->
      <div v-if="trace.steps && trace.steps.length" class="pst-sec">
        <div class="pst-sec-title">处理过程（{{ trace.steps.length }} 步）</div>
        <div class="pst-steps">
          <div v-for="(st, i) in trace.steps" :key="i" class="pst-step">
            <span class="pst-step-no">{{ i + 1 }}</span>
            <span class="pst-step-text" :class="'pst-act--' + st.act">{{ st.text }}</span>
            <span v-if="st.before != null || st.after != null" class="pst-step-vals">
              <i v-if="st.before != null">{{ st.before }}</i>
              <span v-if="st.before != null" class="pst-arrow">→</span>
              <b>{{ st.after }}</b>
            </span>
          </div>
        </div>
      </div>

      <!--备注（降级/缺失策略/执行失败）-->
      <div v-if="trace.notes && trace.notes.length" class="pst-sec">
        <div class="pst-sec-title">备注</div>
        <div v-for="(n, i) in trace.notes" :key="i" class="pst-note">· {{ n }}</div>
      </div>
    </div>

    <!--无留痕（pending/纯收集）：显式说明，不空白窗-->
    <div v-else class="pst-empty">
      <div class="pst-empty-main">{{ pendingText || '该节点本次未产生算分留痕' }}</div>
      <div class="pst-empty-sub">未出分节点不参与上层聚合；具体原因见得分树行内标记与卡面告警。</div>
    </div>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue';
import { translateGroupFormula, type GroupTranslateDict, type GroupTranslateSegment }
  from '../utils/perf_group_formula_translate';
import { tokenizeFormulaLite, type LiteSegType } from '../utils/perf_score_formula_translate';
import type { CalcTrace } from '../utils/perfproject';

const MISSING = '〈未出分〉';

const visible = ref(false);
const title = ref('');
const trace = ref<CalcTrace | null>(null);
const pendingText = ref('');

/**测试抽屉树节点调用：title=节点名，pendingText=无留痕时的兜底人话*/
const openWin = (opts: { title: string; trace?: CalcTrace | null; pendingText?: string }) => {
  title.value = `算分详情 · ${opts.title}`;
  trace.value = opts.trace ?? null;
  pendingText.value = opts.pendingText ?? '';
  visible.value = true;
};

/**
 * 坐标→中文名词典：留痕成员表自带 token（完整坐标）与 name（指标名·值名[·属性]）。
 * score_formula/组公式成员均有坐标；动态行成员无坐标，词典为空时变量保留原码。
 */
const tokenNameDict = computed<Map<string, string>>(() => {
  const dict = new Map<string, string>();
  for (const m of trace.value?.members || []) {
    if (m.token) { dict.set(m.token, m.name); }
  }
  return dict;
});

/**
 * 公式原文/实例化串高亮（三公式机制通用）：函数名蓝色中文名（悬停看英文原文）、
 * 花括号变量按成员词典显中文胶囊（悬停看英文坐标，查不到保留原码）、〈未出分〉橙色。
 */
const formulaSegments = computed(() =>
  tokenizeFormulaLite(trace.value?.formula || '', tokenNameDict.value));
const boundSegments = computed(() =>
  tokenizeFormulaLite(trace.value?.formulaBound || '', tokenNameDict.value));

/**段类型→弹窗既有 pst- 样式族（与"原始公式"分支同一视觉语言，零新增 CSS）*/
const liteClass = (t: LiteSegType): string => {
  if (t === 'fn') { return 'pst-seg--fn'; }
  if (t === 'var') { return 'pst-seg--var'; }
  if (t === 'missing') { return 'pst-missing'; }
  return '';
};

/**函数/变量段悬停显示英文原文（函数名/坐标），纯文本与缺失段不挂 title*/
const liteTitle = (seg: { type: LiteSegType; raw: string }): string | undefined =>
  seg.type === 'fn' || seg.type === 'var' ? seg.raw : undefined;

/**
 * 原始公式人话回显：复用公式编辑器同一翻译器。
 * 留痕 members 已带 {grp.x.total}/{ind.x} 与名称，权重坐标由翻译器按同一 key 自动命中；
 * 查不到的引用保留原编码并标红，悬停任何分段都可看原文。
 */
const templateSegments = computed<GroupTranslateSegment[]>(() => {
  const raw = trace.value?.formulaTemplate || '';
  if (!raw) { return []; }
  const dict: GroupTranslateDict = {
    refNames: new Map<string, string>(),
    refKinds: new Map<string, 'group' | 'unit'>(),
    indicators: new Map<string, { name: string; values: Map<string, string> }>(),
    paramKeys: new Set<string>(),
  };
  for (const member of trace.value?.members || []) {
    const token = member.token || '';
    const groupMatch = /^\{grp\.([a-z][a-z0-9_]*)\.total\}$/.exec(token);
    if (groupMatch) {
      dict.refNames.set(groupMatch[1], member.name);
      dict.refKinds.set(groupMatch[1], 'group');
      continue;
    }
    const indMatch = /^\{(?:ind|weight)\.([a-z][a-z0-9_]*)\}$/.exec(token);
    if (indMatch) {
      dict.indicators.set(indMatch[1], { name: member.name, values: new Map<string, string>() });
    }
  }
  return translateGroupFormula(raw, dict);
});

defineExpose({ openWin });
</script>
<style>
/*teleport 到 body：scoped 选不中，用非 scoped + pst- 唯一前缀（仓内纪律）*/
.pst-dialog .pst-body { display: flex; flex-direction: column; gap: 14px; }
.pst-head { display: flex; align-items: center; justify-content: space-between; }
.pst-mechanism {
  font-size: 12px; color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 4px; padding: 2px 10px;
}
.pst-final { font-size: 13px; color: var(--el-text-color-secondary); }
.pst-final b { font-size: 20px; color: var(--el-color-success-dark-2); margin-left: 6px; }
.pst-final b.is-null { font-size: 14px; color: var(--el-color-warning); font-weight: 600; }
.pst-sec-title {
  font-size: 12px; font-weight: 600; color: var(--el-text-color-secondary);
  margin: 8px 0 4px;
}
.pst-code {
  margin: 0 0 6px; padding: 8px 10px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  font-family: 'Consolas', 'Monaco', monospace;
  font-size: 13px; line-height: 1.7;
  white-space: pre-wrap; word-break: break-all;
}
.pst-code--bound { background: var(--el-color-success-light-9); }
/*原始公式变量回显与公式编辑器同一视觉语言：变量浅蓝、函数蓝色、失效引用红色*/
.pst-seg--var, .pst-seg--name {
  background: var(--el-color-primary-light-8); color: var(--el-color-primary);
  border-radius: 4px; padding: 1px 5px;
}
.pst-seg--fn { color: var(--el-color-primary); font-weight: 600; }
.pst-seg--bad {
  background: var(--el-color-danger-light-8); color: var(--el-color-danger);
  border-radius: 4px; padding: 1px 5px;
}
.pst-missing {
  color: var(--el-color-warning);
  font-weight: 700;
  font-family: 'Consolas', 'Monaco', monospace;
}
.pst-token {
  font-family: 'Consolas', 'Monaco', monospace;
  font-size: 12px; color: var(--el-text-color-secondary);
}
.pst-steps { display: flex; flex-direction: column; gap: 6px; }
.pst-step { display: flex; align-items: baseline; gap: 8px; font-size: 13px; line-height: 1.6; }
.pst-step-no {
  flex: none; width: 18px; height: 18px; line-height: 18px; text-align: center;
  border-radius: 50%; background: var(--el-fill-color);
  font-size: 11px; color: var(--el-text-color-secondary);
}
.pst-step-text { flex: 1; min-width: 0; }
.pst-step-vals {
  flex: none; font-size: 12px; color: var(--el-text-color-secondary);
  font-variant-numeric: tabular-nums;
}
.pst-step-vals b { color: var(--el-text-color-primary); }
.pst-arrow { margin: 0 4px; }
.pst-act--aggregate { color: var(--el-color-primary); }
.pst-act--coef { color: var(--el-color-primary); font-weight: 600; }
.pst-act--init { color: var(--el-text-color-secondary); }
.pst-act--round { color: var(--el-text-color-secondary); }
.pst-act--rule_add { color: var(--el-color-success); font-weight: 600; }
.pst-act--rule_setto { color: var(--el-color-warning); font-weight: 600; }
.pst-act--clamp_min, .pst-act--clamp_max { color: var(--el-color-danger); font-weight: 600; }
.pst-note { font-size: 12px; color: var(--el-text-color-secondary); line-height: 1.8; }
.pst-empty { padding: 30px 0; text-align: center; }
.pst-empty-main { font-size: 14px; color: var(--el-color-warning); margin-bottom: 8px; }
.pst-empty-sub { font-size: 12px; color: var(--el-text-color-placeholder); line-height: 1.7; }
</style>
