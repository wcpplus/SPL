/**
 * 挂接覆盖公式（SCORE，五段式）静态校验（2026-11-27 公式编辑器推广第三站）。
 *
 * 与后端 PerfFormulaUtils.checkIndicatorFormula/checkGitemFormula 同口径，
 * 只做配置期形态/存在性校验（Aviator 真编译归远程试编译端点）：
 * - 仅五段式坐标 {grp.unit.item.指标key.值key[.属性]}，禁 param/sheet/事件等其他命名空间；
 * - 本指标引用：值槽必须存在，属性限 targetval/baseval/stretchval/unit 且仅数字型值可挂；
 * - 跨指标引用：指标必须在同组挂接清单内、值槽必须在该指标值定义内；
 * - 函数白名单=标量 7 个（事件函数禁用，与后端 FUNCTIONS 同源）；
 * - 变量边界闸复用 perfformula.checkVarBoundary（翻译层粘合问题全场景共防）。
 */
import {
  checkScoreBareGrpNamespace, checkScoreValueRef, checkVarBoundary, SCORABLE_TYPES,
} from './perfformula';
import type { GitemNode, GitemValueView } from './perfproject';

export interface ScoreFormulaCtx {
  /**当前编辑挂接的指标 INDKEY（本指标判定锚）*/
  ownIndkey: string;
  /**当前指标中文名（新建态同组清单尚无本指标时翻译回显用）*/
  ownIndName?: string;
  /**本指标值定义（开窗鲜活数据）*/
  values: GitemValueView[];
  /**同组全部挂接（含自身时按 ownIndkey 去重），跨指标引用存在性上下文*/
  siblings: GitemNode[];
}

const MAX_LEN = 2048;
/**标量函数白名单（与后端 PerfFormulaUtils.FUNCTIONS 同源；事件函数禁用于得分公式）*/
const FUNCTIONS = new Set(['sum', 'avg', 'max', 'min', 'count', 'if', 'case_range']);
/**花括号变量提取*/
const BRACE_RE = /\{([^{}]*)\}/g;
/**五段式坐标：{grp.unit.item.INDKEY.VALUEKEY[.attr]}（捕获指标之后的部分）*/
const FIVE_SEG_RE = /^\{grp\.unit\.item\.([^{}]+)\}$/;
const FN_ANY_RE = /([A-Za-z_][A-Za-z0-9_]*)\s*\(/g;

/**同组挂接转 indkey→值清单（自身用开窗鲜活 values 覆盖，防 /design 快照滞后）*/
const buildValuesByIndkey = (ctx: ScoreFormulaCtx): Map<string, GitemValueView[]> => {
  const map = new Map<string, GitemValueView[]>();
  ctx.siblings.forEach((g) => {
    if (g.indkey !== ctx.ownIndkey) { map.set(g.indkey, g.values || []); }
  });
  map.set(ctx.ownIndkey, ctx.values);
  return map;
};

/**校验覆盖公式，返回错误消息（null=通过）*/
export const validateScoreFormula = (raw: string, ctx: ScoreFormulaCtx): string | null => {
  const f = (raw ?? '').trim();
  if (!f) { return '覆盖公式不能为空（不需要覆盖请用"清除覆盖"回退指标库公式）'; }
  if (f.length > MAX_LEN) { return `公式长度不能超过 ${MAX_LEN} 字符`; }

  //括号配对
  let depth = 0;
  for (const ch of f) {
    if (ch === '(') { depth++; }
    else if (ch === ')') { depth--; if (depth < 0) { return '公式括号不配对（多了右括号）'; } }
  }
  if (depth !== 0) { return '公式括号不配对（多了左括号）'; }

  //函数白名单（宽形态匹配含大写，大写函数名按未注册拒）
  FN_ANY_RE.lastIndex = 0;
  let fm: RegExpExecArray | null;
  while ((fm = FN_ANY_RE.exec(f)) !== null) {
    if (!FUNCTIONS.has(fm[1])) {
      return `公式包含不支持的函数「${fm[1]}」：指标得分公式仅可使用 ${Array.from(FUNCTIONS).join('、')}（事件判定请在分档树条件中配置）`;
    }
  }

  //花括号配对
  let brace = 0;
  for (const ch of f) {
    if (ch === '{') { brace++; }
    else if (ch === '}') { brace--; if (brace < 0) { return '公式花括号不配对（多了右花括号）'; } }
  }
  if (brace !== 0) { return '公式花括号不配对（少了右花括号）'; }

  //变量边界闸（与 ENTER/组公式同口径，防去花括号翻译粘成新变量名）
  const boundaryErr = checkVarBoundary(f);
  if (boundaryErr) { return boundaryErr; }
  const bareNamespaceErr = checkScoreBareGrpNamespace(f);
  if (bareNamespaceErr) { return bareNamespaceErr; }

  const valuesByIndkey = buildValuesByIndkey(ctx);
  const ownScorable = ctx.values.some(
    (v) => SCORABLE_TYPES.has(v.valuetype) && v.isassist !== '1');
  if (!ownScorable) {
    return '仅文本/日期/附件型值（或仅佐证值）的指标为不计分指标，不能配置得分公式';
  }

  //逐变量校验五段式形态与存在性
  BRACE_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_RE.exec(f)) !== null) {
    const token = bm[0];
    const m = FIVE_SEG_RE.exec(token);
    if (!m) {
      return `公式参数须为五段式 {grp.unit.item.指标key.值key}（可再挂.targetval等属性）: ${token}`;
    }
    const segs = m[1].split('.');
    if (segs.length < 2 || segs.length > 3) {
      return `公式参数须为五段式 {grp.unit.item.指标key.值key}（可再挂.targetval等属性）: ${token}`;
    }
    const [indkey, valuekey, attr] = segs;
    const valueList = valuesByIndkey.get(indkey);
    if (!valueList) {
      return `覆盖公式引用了本组不存在的指标「${indkey}」`;
    }
    const target = valueList.find((v) => v.valuekey === valuekey);
    if (!target) {
      return `指标「${indkey}」不存在值槽「${valuekey}」（请用变量树点插，勿手敲 key）`;
    }
    const valueRefError = checkScoreValueRef(target, attr);
    if (valueRefError) { return valueRefError; }
  }
  return null;
};

/**得分公式中的一个三级目标值引用（与后端 PerfFormulaUtils.TargetAttrRef 同构）*/
export interface ScoreTargetAttrRef {
  indkey: string;
  valuekey: string;
  /**只含三档目标值，单位 unit 不在内*/
  attr: 'targetval' | 'baseval' | 'stretchval';
}

/**三级目标值三档（单位 unit 不参与必填）*/
const TARGET_ATTRS = new Set(['targetval', 'baseval', 'stretchval']);

/**
 * 提取得分公式中全部三级目标值引用
 * {@code {grp.unit.item.指标key.值key.targetval|baseval|stretchval}}。
 * 裸值坐标（无属性）与 .unit 不返回；同坐标去重。
 * 与后端 {@code PerfFormulaUtils.extractTargetAttrRefs} 同口径，供挂接编辑窗智能必填/默认展开。
 */
export const extractScoreTargetAttrRefs = (formula: string | null | undefined): ScoreTargetAttrRef[] => {
  const f = (formula ?? '').trim();
  if (!f) { return []; }
  const seen = new Set<string>();
  const refs: ScoreTargetAttrRef[] = [];
  BRACE_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_RE.exec(f)) !== null) {
    const m = FIVE_SEG_RE.exec(bm[0]);
    if (!m) { continue; }
    const segs = m[1].split('.');
    if (segs.length === 3 && TARGET_ATTRS.has(segs[2])) {
      const ref: ScoreTargetAttrRef = {
        indkey: segs[0],
        valuekey: segs[1],
        attr: segs[2] as ScoreTargetAttrRef['attr'],
      };
      const dedupKey = `${ref.indkey}.${ref.valuekey}.${ref.attr}`;
      if (!seen.has(dedupKey)) {
        seen.add(dedupKey);
        refs.push(ref);
      }
    }
  }
  return refs;
};
