/**
 * 覆盖公式（SCORE，五段式）"人话翻译"纯函数（2026-11-27）。
 *
 * 输入公式原文 + ScoreFormulaCtx，输出分段数组，UI 按段渲染 tag/彩色文本；
 * 不做语法校验（校验归 validateScoreFormula + 远程真编译），畸形输入不抛错。
 *
 * 翻译口径：
 * - {grp.unit.item.指标key.值key}        → 指标名·值名（灰标签）
 * - 再挂 .targetval/.baseval/.stretchval → 追加 目标值/底线值/挑战值；.unit→计量单位
 * - 同组他指标同样翻译；查无此人/值槽      → 红标签（失效引用）
 * - 函数名                               → 蓝色中文名；运算符/数字 → 原样文本
 */
import type { ScoreFormulaCtx } from './perf_score_formula';

export type ScoreSegType = 'text' | 'var' | 'fn' | 'name' | 'bad';

export interface ScoreTranslateSegment {
  type: ScoreSegType;
  raw: string;
  label: string;
}

interface ScoreDictEntry {
  name: string;
  values: Map<string, string>;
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

/**token：①五段式 {grp.unit.item.…} ②函数名( ；其余走文本段*/
const TOKEN_RE = /(\{grp\.unit\.item\.[^{}]+\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()/g;

/**同组挂接转 indkey→指标名+值名映射（自身用鲜活 values 覆盖）*/
export const buildScoreDict = (ctx: ScoreFormulaCtx): Map<string, ScoreDictEntry> => {
  const map = new Map<string, ScoreDictEntry>();
  ctx.siblings.forEach((g) => {
    if (g.indkey !== ctx.ownIndkey) {
      map.set(g.indkey, {
        name: g.indname,
        values: new Map((g.values || []).map((v) => [v.valuekey, v.name])),
      });
    }
  });
  map.set(ctx.ownIndkey, {
    name: ctx.siblings.find((g) => g.indkey === ctx.ownIndkey)?.indname
      ?? ctx.ownIndName ?? ctx.ownIndkey,
    values: new Map(ctx.values.map((v) => [v.valuekey, v.name])),
  });
  return map;
};

/**翻译单个五段式变量（入参含花括号）*/
const translateVar = (token: string, dict: Map<string, ScoreDictEntry>): ScoreTranslateSegment => {
  const inner = token.slice(1, -1);
  const segs = inner.split('.');
  //grp.unit.item.INDKEY.VK[.attr] → 下标 3 起为业务段
  const indkey = segs[3];
  const valuekey = segs[4];
  const attr = segs[5];
  const entry = dict.get(indkey);
  if (!entry) { return { type: 'bad', raw: token, label: `失效指标:${indkey}` }; }
  const valueName = entry.values.get(valuekey);
  if (!valueName) { return { type: 'bad', raw: token, label: `失效值:${valuekey}` }; }
  const base = `${entry.name}·${valueName}`;
  if (attr) {
    const attrName = ATTR_LABELS[attr];
    return attrName
      ? { type: 'var', raw: token, label: `${base}·${attrName}` }
      : { type: 'bad', raw: token, label: `非法属性:${attr}` };
  }
  return { type: 'name', raw: token, label: base };
};

/*------------------------- 无词典轻量切分（算分留痕弹窗公式原文/实例化串） -------------------------*/
export type LiteSegType = 'text' | 'var' | 'fn' | 'missing';

export interface LiteSegment {
  type: LiteSegType;
  /**原文片段（fn 段悬停对照英文原函数名）*/
  raw: string;
  /**显示文本（fn=中文名(，其余与 raw 同）*/
  label: string;
}

/**轻量 token：①任意花括号变量（五段式/组坐标/行坐标通吃）②函数名( */
const LITE_TOKEN_RE = /(\{[^{}]+\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()/g;
/**与后端 PerfFormulaTracer.MISSING 同文（实例化串缺失坐标标记）*/
const LITE_MISSING = '〈未出分〉';

/**
 * 留痕弹窗轻量词法切分：花括号变量→var 胶囊；白名单函数→fn 蓝色中文名（悬停看原文）；
 * 实例化串的〈未出分〉→missing 橙色；运算符/数字/括号→text 原样。
 *
 * 词典 dict（坐标原文→中文名，由留痕成员表 token/name 构成）命中时变量胶囊显中文名、
 * 悬停看英文原坐标；查不到（如动态行 {row.x}，成员无坐标）保留原码安全降级。
 * 不判合法性，score/group/row 三类公式通用，畸形输入不抛错。
 */
export const tokenizeFormulaLite = (
  raw: string,
  dict?: Map<string, string>,
): LiteSegment[] => {
  const text = raw ?? '';
  if (!text) { return []; }
  const out: LiteSegment[] = [];
  /**普通文本内再切〈未出分〉（仅实例化串含），相邻 text 段顺手合并减碎片*/
  const pushText = (s: string) => {
    if (!s) { return; }
    let rest = s;
    while (rest.includes(LITE_MISSING)) {
      const idx = rest.indexOf(LITE_MISSING);
      if (idx > 0) { out.push({ type: 'text', raw: rest.slice(0, idx), label: rest.slice(0, idx) }); }
      out.push({ type: 'missing', raw: LITE_MISSING, label: LITE_MISSING });
      rest = rest.slice(idx + LITE_MISSING.length);
    }
    if (!rest) { return; }
    const last = out[out.length - 1];
    if (last && last.type === 'text') { last.raw += rest; last.label += rest; }
    else { out.push({ type: 'text', raw: rest, label: rest }); }
  };

  let lastIndex = 0;
  let m: RegExpExecArray | null;
  LITE_TOKEN_RE.lastIndex = 0;
  while ((m = LITE_TOKEN_RE.exec(text)) !== null) {
    pushText(text.slice(lastIndex, m.index));
    lastIndex = LITE_TOKEN_RE.lastIndex;
    if (m[1]) {
      const token = m[1];
      const name = dict?.get(token);
      out.push({ type: 'var', raw: token, label: name ?? token });
    } else if (m[2]) {
      const fnName = m[2];
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[fnName] ?? fnName}(` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};

/**翻译公式原文 → 分段（畸形输入不抛错，未识别花括号原样标红）*/
export const translateScoreFormula = (
  raw: string,
  ctx: ScoreFormulaCtx,
): ScoreTranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const dict = buildScoreDict(ctx);
  const out: ScoreTranslateSegment[] = [];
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
      out.push(translateVar(m[1], dict));
    } else if (m[2]) {
      const fnName = m[2];
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[fnName] ?? fnName}(` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};
