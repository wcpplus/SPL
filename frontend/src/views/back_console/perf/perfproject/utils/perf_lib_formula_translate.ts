/**
 * 指标库得分公式（LIB）"人话翻译"纯函数（2026-11-27）。
 *
 * 输入公式原文 + LibFormulaCtx，输出分段数组，UI 按段渲染 tag/彩色文本；
 * 不做语法校验（校验归 validateLibFormula），畸形输入不抛错。
 *
 * 翻译口径（与 SCORE 翻译器的关键差异=跨指标引用中性灰显不标红）：
 * - {grp.unit.item.本指标.值key}        → 值中文名（蓝标签）；查无此值/佐证槽 → 红标签（保存口必拦）
 * - {grp.unit.item.他指标.值key}        → 中性灰标签「跨指标 indkey·valuekey」，不标红
 * - 再挂 .targetval/.baseval/.stretchval → 追加中文名；.unit→计量单位；非法属性 → 红标签
 * - {grp.unit.total}/{sheet.coef}/{param.xxx} 等其他花括号 → 内置词典灰标签，词典外原样灰显
 * - 函数名                              → 蓝色中文名；运算符/数字 → 原样文本
 */
import type { LibFormulaCtx } from './perf_lib_formula';

export type LibSegType = 'text' | 'var' | 'fn' | 'name' | 'bad';

export interface LibTranslateSegment {
  type: LibSegType;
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
  unit: '计量单位',
};

/**内置参数小词典（旧插入窗 PARAM_GROUP 三叶 + 常见形态）*/
const BUILTIN_LABELS: Record<string, string> = {
  'grp.unit.total': '单元合计',
  'sheet.coef': '考核表调节系数',
};

/**token：①任意花括号变量 ②函数名( ；其余走文本段*/
const TOKEN_RE = /(\{[^{}]+\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()/g;
const FIVE_SEG_RE = /^\{grp\.unit\.item\.([^{}]+)\}$/;

/**翻译单个花括号变量（入参含花括号）*/
const translateVar = (token: string, ctx: LibFormulaCtx): LibTranslateSegment => {
  const five = FIVE_SEG_RE.exec(token);
  if (!five) {
    //非五段式：内置词典命中显中文名，否则原样灰显（与校验器同口径，不做语义裁判）
    const inner = token.slice(1, -1);
    if (inner === 'param' || inner.startsWith('param.')) {
      const key = inner.slice('param.'.length);
      return { type: 'var', raw: token, label: key ? `外部参数·${key}` : '外部参数' };
    }
    const builtin = BUILTIN_LABELS[inner];
    return builtin
      ? { type: 'var', raw: token, label: builtin }
      : { type: 'var', raw: token, label: inner };
  }
  const segs = five[1].split('.');
  if (segs.length < 2 || segs.length > 3) {
    return { type: 'bad', raw: token, label: '非法坐标形态' };
  }
  const [indkey, valuekey, attr] = segs;
  if (attr && !ATTR_LABELS[attr]) {
    return { type: 'bad', raw: token, label: `非法属性:${attr}` };
  }
  const attrText = attr ? `·${ATTR_LABELS[attr]}` : '';
  //跨指标引用：中性灰显（指标库阶段无挂接上下文，不做存在性裁判）
  if (indkey.toLowerCase() !== ctx.ownIndkey.toLowerCase()) {
    return { type: 'var', raw: token, label: `跨指标 ${indkey}·${valuekey}${attrText}` };
  }
  const value = ctx.values.find(
    (v) => v.valuekey.toLowerCase() === valuekey.toLowerCase());
  if (!value) {
    return { type: 'bad', raw: token, label: `失效值:${valuekey}` };
  }
  if (value.isassist === '1') {
    return { type: 'bad', raw: token, label: `佐证值不可引用:${value.name}` };
  }
  return { type: 'name', raw: token, label: `${value.name}${attrText}` };
};

/**翻译公式原文 → 分段（畸形输入不抛错，未识别花括号灰显不炸）*/
export const translateLibFormula = (
  raw: string,
  ctx: LibFormulaCtx,
): LibTranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const out: LibTranslateSegment[] = [];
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
      out.push(translateVar(m[1], ctx));
    } else if (m[2]) {
      const fnName = m[2];
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[fnName] ?? fnName}(` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};
