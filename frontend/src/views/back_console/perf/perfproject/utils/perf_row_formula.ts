/**
 * 动态行自定义聚合行模板（ROW，{row}/{rows}/{echo} 方言）静态校验（2026-11-27 第四站）。
 *
 * 与后端 PerfGitemJsonUtils.checkRowExpr/checkRowExprStructure 同口径，
 * 只做配置期形态/存在性校验（Aviator 真编译归远程试编译端点）：
 * - 变量世界仅本指标数字型值：{row.值key[.targetval/.baseval/.stretchval]}、
 *   {rows.值key.sum/avg/max/min}、echo 四形态（简写/限定源 × 同行值/行间聚合）；
 * - 函数白名单=标量 7 个（事件函数禁用，与后端 ROW_EXPR_FUNCS 同源）；
 * - 边界闸复用 perfformula.checkVarBoundary（后端在 compileChecked 翻译器内强制执行，
 *   本地闸同尺子提前拦翻译层粘合问题）。
 * 2026-11-27 修复旧 validateRowTpl 四个 echo 正则结尾多写 } 致永不匹配的实 bug
 * （旧插入窗点插的 {echo.*} 必被本地闸误杀，后端本就支持）。
 */
import { checkVarBoundary } from './perfformula';
import type { GitemValueView } from './perfproject';

export interface RowFormulaCtx {
  /**本指标值定义（开窗鲜活数据；行公式变量只支持数字型值）*/
  values: GitemValueView[];
}

const MAX_LEN = 2048;
/**标量函数白名单（与后端 PerfGitemJsonUtils.ROW_EXPR_FUNCS 同源）*/
const FUNCTIONS = new Set(['sum', 'avg', 'max', 'min', 'count', 'if', 'case_range']);
/**行变量可挂三档属性（注意：行方言无 unit，与后端 ROW_VAR_PATTERN 同构）*/
const ROW_ATTRS = new Set(['targetval', 'baseval', 'stretchval']);
/**花括号变量提取*/
const BRACE_RE = /\{([^{}]*)\}/g;
const FN_ANY_RE = /([A-Za-z_][A-Za-z0-9_]*)\s*\(/g;
/*五个形态正则与后端 PerfGitemJsonUtils 五个 Pattern 逐字同构（旧版四个 echo 正则结尾误多 } 已修）*/
const ROW_VAR_RE = /^\{row\.([a-z][a-z0-9_]*)(?:\.(targetval|baseval|stretchval))?}$/;
const ROWS_AGG_RE = /^\{rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;
const ECHO_RE = /^\{echo\.([a-z][a-z0-9_]*)}$/;
const ECHO_Q_RE = /^\{echo\.([a-z][a-z0-9_]*)\.([a-z][a-z0-9_]*)}$/;
const ECHO_ROWS_AGG_RE = /^\{echo\.rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;
const ECHO_QROWS_AGG_RE = /^\{echo\.([a-z][a-z0-9_]*)\.rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;

const VARIABLE_HINT = '支持 {row.值key}、{rows.值key.sum/avg/max/min}、{echo.值key}、{echo.单元key.值key}、{echo.rows.值key.聚合}、{echo.单元key.rows.值key.聚合}';

/**校验行模板，返回错误消息（null=通过）*/
export const validateRowFormula = (raw: string, ctx: RowFormulaCtx): string | null => {
  const f = (raw ?? '').trim();
  if (!f) { return '自定义行聚合公式不能为空（如 {row.评分}*{row.权重}）'; }
  if (f.length > MAX_LEN) { return `行公式长度不能超过 ${MAX_LEN} 字符`; }

  //括号配对
  let depth = 0;
  for (const ch of f) {
    if (ch === '(') { depth++; }
    else if (ch === ')') { depth--; if (depth < 0) { return '行公式括号不配对（多了右括号）'; } }
  }
  if (depth !== 0) { return '行公式括号不配对（多了左括号）'; }

  //函数白名单（宽形态匹配含大写，大写函数名按未注册拒）
  FN_ANY_RE.lastIndex = 0;
  let fm: RegExpExecArray | null;
  while ((fm = FN_ANY_RE.exec(f)) !== null) {
    if (!FUNCTIONS.has(fm[1])) {
      return `行公式含未注册函数「${fm[1]}」（可用：${Array.from(FUNCTIONS).join('/')}）`;
    }
  }

  //花括号配对
  let brace = 0;
  for (const ch of f) {
    if (ch === '{') { brace++; }
    else if (ch === '}') { brace--; if (brace < 0) { return '行公式花括号不配对（多了右花括号）'; } }
  }
  if (brace !== 0) { return '行公式花括号不配对（少了右花括号）'; }

  //变量边界闸（后端 compileChecked 翻译器同尺强制，防去花括号翻译粘成新变量名）
  const boundaryErr = checkVarBoundary(f);
  if (boundaryErr) { return boundaryErr; }

  const numKeys = new Set(
    ctx.values.filter((v) => v.valuetype === '3').map((v) => v.valuekey),
  );
  if (numKeys.size === 0) {
    return '本指标没有数字型值，无法配置动态行公式（行变量只支持数字型值，请先在指标定义中添加数字值）';
  }

  //逐变量校验：顺序与后端 checkRowExprStructure 一致（rows → echo 四形态 → row）
  BRACE_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_RE.exec(f)) !== null) {
    const token = `{${bm[1]}}`;
    //①行间聚合 {rows.值key.聚合}
    const rm = ROWS_AGG_RE.exec(token);
    if (rm) {
      if (!numKeys.has(rm[1])) {
        return `行间聚合引用了本指标不存在的数字型值「${rm[1]}」（请用变量树点插，勿手敲 key）`;
      }
      continue;
    }
    //②echo 四形态（限定源行间聚合 → 简写行间聚合 → 限定源同行值 → 简写同行值）
    const qra = ECHO_QROWS_AGG_RE.exec(token);
    if (qra) {
      if (!numKeys.has(qra[2])) {
        return `回显源引用了本指标不存在的数字型值「${qra[2]}」（请用变量树点插）`;
      }
      continue;
    }
    const ra = ECHO_ROWS_AGG_RE.exec(token);
    if (ra) {
      if (!numKeys.has(ra[1])) {
        return `回显源引用了本指标不存在的数字型值「${ra[1]}」（请用变量树点插）`;
      }
      continue;
    }
    const qv = ECHO_Q_RE.exec(token);
    if (qv) {
      if (qv[1] === 'rows') {
        return '回显行间聚合形态应为 {echo.rows.值key.sum/avg/max/min}（缺聚合函数）';
      }
      if (!numKeys.has(qv[2])) {
        return `回显源引用了本指标不存在的数字型值「${qv[2]}」（请用变量树点插）`;
      }
      continue;
    }
    const ev = ECHO_RE.exec(token);
    if (ev) {
      if (!numKeys.has(ev[1])) {
        return `回显源引用了本指标不存在的数字型值「${ev[1]}」（请用变量树点插）`;
      }
      continue;
    }
    //③本行值 {row.值key[.属性]}
    const vm = ROW_VAR_RE.exec(token);
    if (!vm) {
      return `行公式含无法识别的变量 ${token}（${VARIABLE_HINT}）`;
    }
    if (!numKeys.has(vm[1])) {
      return `行公式引用了本指标不存在的数字型值「${vm[1]}」（请用变量树点插，或先在指标定义中添加数字值）`;
    }
    if (vm[2] && !ROW_ATTRS.has(vm[2])) {
      return `行变量属性只能是 targetval/baseval/stretchval: ${vm[2]}`;
    }
  }
  return null;
};

/*---------------- 三级目标值引用提取（挂接窗智能必填，与后端 PerfGitemJsonUtils 同口径） ----------------*/

/**行模板中的一个三级目标值引用（行方言恒引本指标值槽，无 indkey 维度）*/
export interface RowTargetAttrRef {
  valuekey: string;
  attr: 'targetval' | 'baseval' | 'stretchval';
}

/**
 * 提取动态行模板中全部三级目标值引用 {row.值key.targetval|baseval|stretchval}。
 * 裸 row 变量（无属性）/rows 聚合/echo 不返回；同坐标去重；畸形输入不抛错。
 */
export const extractRowTargetAttrRefs = (tpl: string | null | undefined): RowTargetAttrRef[] => {
  const f = (tpl ?? '').trim();
  if (!f) { return []; }
  const seen = new Set<string>();
  const refs: RowTargetAttrRef[] = [];
  BRACE_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_RE.exec(f)) !== null) {
    const m = ROW_VAR_RE.exec(bm[0]);
    //ROW_VAR_RE 属性组已限定三档，m[2] 非空即三级目标值（行方言无 unit）
    if (m && m[2] && ROW_ATTRS.has(m[2])) {
      const ref: RowTargetAttrRef = { valuekey: m[1], attr: m[2] as RowTargetAttrRef['attr'] };
      const dedupKey = `${ref.valuekey}.${ref.attr}`;
      if (!seen.has(dedupKey)) {
        seen.add(dedupKey);
        refs.push(ref);
      }
    }
  }
  return refs;
};
