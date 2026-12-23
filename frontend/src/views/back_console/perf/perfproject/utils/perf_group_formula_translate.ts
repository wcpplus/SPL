/**
 * 组公式"人话翻译"纯函数（2026-11-27 公式编辑器推广，CHILD/ITEM 两场景）。
 *
 * 输入公式原文 + 由 FormulaCtx 构造的词典，输出分段数组，UI 按段渲染成 tag/彩色文本；
 * 不做语法校验（校验仍是 perfformula.validateFormula + 后端试编译的职责），
 * 只做"能翻则翻、翻不了原样标红"，任何畸形输入都不抛错。
 *
 * 与 ENTER 翻译器（perf_formula_translate.ts）的差异：组公式没有事件/opt_value
 * 这类字符串参数语义，不需要函数栈帧，token 只分 {变量} 与 函数名( 两种。
 *
 * 翻译口径（与 PerfFormulaUtils.checkToken 穷举形态一致）：
 * - {grp.子组key.total|maxscore|initscore|weight}  → 组名·合计/上限分/起始分/权重
 * - {grp.单元key.total|weight}（评价组直接下级）     → 单元名·合计/权重
 * - {ind.指标key}                                   → 指标名（票内得分）
 * - {weight.指标key}                                → 指标名·权重
 * - {val.指标key.值key}                             → 指标名·值名
 * - {param.key} / {sheet.coef}                      → 参数 / 调节系数
 * - 函数名                                          → 蓝色中文名
 * - 查无此人的坐标                                  → 红标签（失效引用）
 */
import type { FormulaCtx } from './perfformula';

export type GroupSegType = 'text' | 'var' | 'fn' | 'name' | 'bad';

export interface GroupTranslateSegment {
  type: GroupSegType;
  /**原文片段（hover 对照用）*/
  raw: string;
  /**显示文本*/
  label: string;
}

export interface GroupTranslateDict {
  /**本组 grpkey（自引坐标标红用，可空=不判自引）*/
  selfGrpkey?: string;
  /**grp 坐标第二段 key（子组 grpkey + 单元 unitkey 合集）→ 中文名*/
  refNames: Map<string, string>;
  /**grp 坐标第二段 key → 归属类别（子组可取四叶；单元仅 total/weight，越界标红）*/
  refKinds: Map<string, 'group' | 'unit'>;
  /**indkey → 指标中文名 + 值槽 valuekey→值名*/
  indicators: Map<string, { name: string; values: Map<string, string> }>;
  /**项目参数声明 key 集（未声明的 param 坐标标红）*/
  paramKeys: Set<string>;
}

/**组公式标量函数白名单中文名（与 perfformula.FUNCTIONS 同源 7 个）*/
const FN_LABELS: Record<string, string> = {
  if: '条件取值',
  case_range: '区间映射',
  sum: '求和',
  avg: '平均',
  max: '取大',
  min: '取小',
  count: '计数',
};

/**grp 坐标内置量中文名（与后端 GROUP_BUILTINS 同源；单元只合法 total/weight，形态校验归校验器）*/
const GRP_LEAF_LABELS: Record<string, string> = {
  total: '合计',
  maxscore: '上限分',
  initscore: '起始分',
  weight: '权重',
};

/**token：①{变量} ②函数名( ；字符串字面量与其余字符走文本段*/
const TOKEN_RE = /(\{[a-z][a-z0-9_.]*\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()/g;

/**从校验上下文构造翻译词典（子组/单元/挂接指标/参数，全是组件现成入参，不新增接口）*/
export const buildGroupTranslateDict = (ctx: FormulaCtx): GroupTranslateDict => {
  const refNames = new Map<string, string>();
  const refKinds = new Map<string, 'group' | 'unit'>();
  ctx.childGroups.forEach((g) => {
    refNames.set(g.grpkey, g.name);
    refKinds.set(g.grpkey, 'group');
  });
  ctx.units.forEach((u) => {
    refNames.set(u.unitkey, u.name);
    refKinds.set(u.unitkey, 'unit');
  });
  const indicators = new Map<string, { name: string; values: Map<string, string> }>();
  ctx.gitems.forEach((gi) => {
    const values = new Map<string, string>();
    (gi.values || []).forEach((v) => values.set(v.valuekey, v.name));
    indicators.set(gi.indkey, { name: gi.indname, values });
  });
  return {
    selfGrpkey: ctx.self?.grpkey,
    refNames,
    refKinds,
    indicators,
    paramKeys: ctx.paramKeys,
  };
};

/**翻译单个 {变量}（入参不含花括号）*/
const translateVar = (path: string, dict: GroupTranslateDict): GroupTranslateSegment => {
  const raw = `{${path}}`;
  const seg = path.split('.');
  const bad = (label: string): GroupTranslateSegment => ({ type: 'bad', raw, label });

  if (seg[0] === 'sheet') {
    return seg.length === 2 && seg[1] === 'coef'
      ? { type: 'var', raw, label: '调节系数' }
      : bad(raw);
  }
  if (seg[0] === 'param') {
    if (seg.length !== 2) { return bad(raw); }
    return dict.paramKeys.has(seg[1])
      ? { type: 'var', raw, label: `外部参数:${seg[1]}` }
      : bad(`失效参数:${seg[1]}`);
  }
  if (seg[0] === 'grp') {
    if (seg.length !== 3) { return bad(raw); }
    const [, key, leaf] = seg;
    if (dict.selfGrpkey && key === dict.selfGrpkey) {
      return bad('自引本组');
    }
    const ownerName = dict.refNames.get(key);
    if (!ownerName) { return bad(`失效引用:${key}`); }
    const leafName = GRP_LEAF_LABELS[leaf];
    if (!leafName) { return bad(raw); }
    //单元坐标仅 total/weight 合法（与 checkChildToken/validateFormula 同口径），越界叶子标红而不是给正常标签
    if (dict.refKinds.get(key) === 'unit' && leaf !== 'total' && leaf !== 'weight') {
      return bad(`单元仅支持合计/权重:${leaf}`);
    }
    return { type: 'var', raw, label: `${ownerName}·${leafName}` };
  }
  if (seg[0] === 'ind') {
    if (seg.length !== 2) { return bad(raw); }
    const ind = dict.indicators.get(seg[1]);
    return ind
      ? { type: 'name', raw, label: `${ind.name}·票内得分` }
      : bad(`失效指标:${seg[1]}`);
  }
  if (seg[0] === 'weight') {
    if (seg.length !== 2) { return bad(raw); }
    const ind = dict.indicators.get(seg[1]);
    return ind
      ? { type: 'name', raw, label: `${ind.name}·权重` }
      : bad(`失效指标:${seg[1]}`);
  }
  if (seg[0] === 'val') {
    if (seg.length !== 3) { return bad(raw); }
    const ind = dict.indicators.get(seg[1]);
    if (!ind) { return bad(`失效指标:${seg[1]}`); }
    const valueName = ind.values.get(seg[2]);
    return valueName
      ? { type: 'name', raw, label: `${ind.name}·${valueName}` }
      : bad(`失效值:${seg[2]}`);
  }
  //ENTER 专属坐标（node/rank/roster_size）或其他形态：组公式不支持，标红交校验器给说法
  return bad(raw);
};

/**翻译公式原文 → 分段（畸形输入不抛错，未识别部分原样进 text/bad 段）*/
export const translateGroupFormula = (
  raw: string,
  dict: GroupTranslateDict,
): GroupTranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const out: GroupTranslateSegment[] = [];
  /**相邻 text 段合并，减少渲染碎片*/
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
      //①变量（去花括号）
      out.push(translateVar(m[1].slice(1, -1), dict));
    } else if (m[2]) {
      //②函数名(
      const fnName = m[2];
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[fnName] ?? fnName}(` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};
