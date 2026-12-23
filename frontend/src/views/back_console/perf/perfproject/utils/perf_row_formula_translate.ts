/**
 * 动态行行公式（ROW，{row}/{rows}/{echo} 方言）"人话翻译"纯函数（2026-11-27 第四站）。
 *
 * 输入模板原文 + RowFormulaCtx，输出分段数组，UI 按段渲染 tag/彩色文本；
 * 不做语法校验（校验归 validateRowFormula + 远程真编译），畸形输入不抛错。
 *
 * 翻译口径：
 * - {row.值key[.attr]}                 → 值名（灰标签），带属性追加 目标值/底线值/挑战值
 * - {rows.值key.sum/avg/max/min}       → 值名·所有行之和/平均/最大/最小（蓝标签）
 * - {echo[.单元key].值key[.rows…]}     → 前排…标签，限定源带单元 key 原文
 * - 查无此值/未识别花括号               → 红标签（失效引用）
 * - 函数名                             → 蓝色中文名；运算符/数字 → 原样文本
 */
import type { RowFormulaCtx } from './perf_row_formula';

export type RowSegType = 'text' | 'var' | 'fn' | 'name' | 'bad';

export interface RowTranslateSegment {
  type: RowSegType;
  raw: string;
  label: string;
}

const FN_LABELS: Record<string, string> = {
  if: '条件取值',
  case_range: '区间映射',
  sum: '求和',
  avg: '平均',
  max: '取大',
  min: '取小',
  count: '计数',
};
const ATTR_LABELS: Record<string, string> = {
  targetval: '目标值',
  baseval: '底线值',
  stretchval: '挑战值',
};
const AGGR_LABELS: Record<string, string> = {
  sum: '之和', avg: '平均', max: '最大', min: '最小',
};

/**token：①任意花括号变量 ②函数名( ；其余走文本段*/
const TOKEN_RE = /(\{[^{}]+\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()/g;
const ROW_VAR_RE = /^\{row\.([a-z][a-z0-9_]*)(?:\.(targetval|baseval|stretchval))?}$/;
const ROWS_AGG_RE = /^\{rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;
const ECHO_RE = /^\{echo\.([a-z][a-z0-9_]*)}$/;
const ECHO_Q_RE = /^\{echo\.([a-z][a-z0-9_]*)\.([a-z][a-z0-9_]*)}$/;
const ECHO_ROWS_AGG_RE = /^\{echo\.rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;
const ECHO_QROWS_AGG_RE = /^\{echo\.([a-z][a-z0-9_]*)\.rows\.([a-z][a-z0-9_]*)\.(sum|avg|max|min)}$/;

/**翻译单个花括号变量（入参含花括号）*/
const translateVar = (token: string, nameByKey: Map<string, string>): RowTranslateSegment => {
  const row = ROW_VAR_RE.exec(token);
  if (row) {
    const name = nameByKey.get(row[1]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${row[1]}` }; }
    return row[2]
      ? { type: 'name', raw: token, label: `${name}·${ATTR_LABELS[row[2]] ?? row[2]}` }
      : { type: 'var', raw: token, label: name };
  }
  const rows = ROWS_AGG_RE.exec(token);
  if (rows) {
    const name = nameByKey.get(rows[1]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${rows[1]}` }; }
    return { type: 'name', raw: token, label: `${name}·所有行${AGGR_LABELS[rows[2]] ?? rows[2]}` };
  }
  const qra = ECHO_QROWS_AGG_RE.exec(token);
  if (qra) {
    const name = nameByKey.get(qra[2]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${qra[2]}` }; }
    return { type: 'name', raw: token, label: `前排·${qra[1]}单元·${name}·所有行${AGGR_LABELS[qra[3]] ?? qra[3]}` };
  }
  const ra = ECHO_ROWS_AGG_RE.exec(token);
  if (ra) {
    const name = nameByKey.get(ra[1]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${ra[1]}` }; }
    return { type: 'name', raw: token, label: `前排·${name}·所有行${AGGR_LABELS[ra[2]] ?? ra[2]}` };
  }
  const qv = ECHO_Q_RE.exec(token);
  if (qv) {
    if (qv[1] === 'rows') { return { type: 'bad', raw: token, label: '回显缺聚合函数' }; }
    const name = nameByKey.get(qv[2]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${qv[2]}` }; }
    return { type: 'name', raw: token, label: `前排·${qv[1]}单元·${name}·同行值` };
  }
  const ev = ECHO_RE.exec(token);
  if (ev) {
    const name = nameByKey.get(ev[1]);
    if (!name) { return { type: 'bad', raw: token, label: `失效值:${ev[1]}` }; }
    return { type: 'name', raw: token, label: `前排·${name}·同行值` };
  }
  return { type: 'bad', raw: token, label: token };
};

/**翻译模板原文 → 分段（畸形输入不抛错，未识别花括号原样标红）*/
export const translateRowFormula = (
  raw: string,
  ctx: RowFormulaCtx,
): RowTranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const nameByKey = new Map(ctx.values.map((v) => [v.valuekey, v.name]));
  const out: RowTranslateSegment[] = [];
  const pushText = (s: string) => {
    if (!s) { return; }
    const last = out[out.length - 1];
    if (last && last.type === 'text') { last.label += s; last.raw += s; }
    else { out.push({ type: 'text', raw: s, label: s }); }
  };

  let lastIndex = 0;
  let m: RegExpExecArray | null;
  TOKEN_RE.lastIndex = 0;
  while ((m = TOKEN_RE.exec(text)) !== null) {
    pushText(text.slice(lastIndex, m.index));
    lastIndex = TOKEN_RE.lastIndex;
    if (m[1]) {
      out.push(translateVar(m[1], nameByKey));
    } else if (m[2]) {
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[m[2]] ?? m[2]}(` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};
