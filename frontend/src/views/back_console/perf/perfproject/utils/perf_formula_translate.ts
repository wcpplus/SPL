/**
 * ENTER 公式"人话翻译"纯函数（分档树条件/资格回显专用，2026-11-27）。
 *
 * 输入公式原文 + 项目词典，输出分段数组，UI 按段渲染成 tag/彩色文本；
 * 不做语法校验（校验仍是 perfformula.validateFormula 的职责），只做"能翻则翻、
 * 翻不了原样显示"，所以任何畸形输入都不会抛错。
 *
 * 翻译口径（与 GradeExprEnv / PerfGradeFunctions 的变量宇宙一致）：
 * - {rank}/{roster_size}/{sheet.coef}        → 内置运行变量中文名
 * - {node.组key.total}                        → 组名·总分（组查不到=失效引用红段）
 * - {param.key}                              → 外部参数名
 * - has_event/event_count('事件码',…)         → 事件字典中文名；第二参标识 key→「标识:x」；
 *                                                has_event 第三参裸数字→「等级≥N」
 * - opt_value('指标key','值key')              → 指标名/值名
 * - 函数名                                    → 中文函数名（蓝色文本，括号保留）
 * - 运算符/数字/括号/引号串                    → 原样文本
 */

export type TranslateSegType = 'text' | 'var' | 'fn' | 'name' | 'bad';

export interface TranslateSegment {
  type: TranslateSegType;
  /**原文片段（hover 对照用）*/
  raw: string;
  /**显示文本*/
  label: string;
}

export interface TranslateDict {
  /**grpkey → 组中文名*/
  groupNames: Map<string, string>;
  /**事件码 → 事件中文名（loadKeyeventTypes 已含兜底）*/
  eventNames: Map<string, string>;
  /**indkey → 指标名 + 值槽 valuekey→值名*/
  indicators: Map<string, { name: string; values: Map<string, string> }>;
  /**全项目外部参数 key 集*/
  paramKeys: Set<string>;
}

/**函数中文名（ENTER 白名单 10 个，与 perfformula.ENTER_FUNCTIONS 同源）*/
const FN_LABELS: Record<string, string> = {
  if: '条件取值',
  case_range: '区间映射',
  sum: '求和',
  avg: '平均',
  max: '取大',
  min: '取小',
  count: '计数',
  has_event: '有命中事件',
  event_count: '事件次数',
  opt_value: '选项原值',
};

const BUILTIN_VAR_LABELS: Record<string, string> = {
  rank: '排名',
  roster_size: '分段人数',
};

/**token：①{变量} ②函数名( ③字符串字面量（单/双引号）；其余走文本段*/
const TOKEN_RE = /(\{[a-z][a-z0-9_.]*\})|([A-Za-z_][A-Za-z0-9_]*)(\s*\()|('(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*")/g;

interface FnFrame {
  /**函数名；GROUP_MARK=分组括号标记帧（不参与字符串参数语义，仅保栈配对）*/
  name: string;
  /**已消费的字符串参数序号（opt_value 靠它区分指标/值）*/
  args: number;
  /**opt_value 第一参的指标 key（第二参值名按它精确查，避免跨指标 valuekey 重名误匹配）*/
  indKey?: string;
}
/**分组括号标记帧名（裸 '(' 压栈，配对 ')' 弹出，不顶掉函数帧）*/
const GROUP_MARK = '__group__';

/**翻译单个 {变量}（入参不含花括号）*/
const translateVar = (path: string, dict: TranslateDict): TranslateSegment => {
  const raw = `{${path}}`;
  const seg = path.split('.');
  if (seg[0] === 'rank' || seg[0] === 'roster_size') {
    return seg.length === 1
      ? { type: 'var', raw, label: BUILTIN_VAR_LABELS[seg[0]] }
      : { type: 'bad', raw, label: raw };
  }
  if (seg[0] === 'sheet') {
    return seg.length === 2 && seg[1] === 'coef'
      ? { type: 'var', raw, label: '调节系数' }
      : { type: 'bad', raw, label: raw };
  }
  if (seg[0] === 'node') {
    if (seg.length === 3 && seg[2] === 'total') {
      const name = dict.groupNames.get(seg[1]);
      return name
        ? { type: 'var', raw, label: `${name}·总分` }
        : { type: 'bad', raw, label: `失效引用:${seg[1]}` };
    }
    return { type: 'bad', raw, label: raw };
  }
  if (seg[0] === 'param') {
    return seg.length === 2
      ? { type: 'var', raw, label: `外部参数:${seg[1]}` }
      : { type: 'bad', raw, label: raw };
  }
  //其余形态（grp./ind./val. 等 ENTER 不支持的坐标，校验器会拦）：原样标红
  return { type: 'bad', raw, label: raw };
};

/**去掉字符串字面量外层引号*/
const unquote = (lit: string): string => lit.slice(1, -1);

/**
 * has_event 第三参（最低等级）是裸数字，不进 token 正则。
 * 在等级语境下把文本里的整数序列包成「等级≥N」name 段，逗号/括号等仍走普通文本段。
 */
const pushEventLevelText = (s: string, pushText: (x: string) => void,
  pushSeg: (x: TranslateSegment) => void): void => {
  for (const part of s.split(/(\d+)/)) {
    if (!part) { continue; }
    if (/^\d+$/.test(part)) {
      pushSeg({ type: 'name', raw: part, label: `等级≥${part}` });
    } else {
      pushText(part);
    }
  }
};

/**
 * 翻译公式原文 → 分段（畸形输入不抛错，未识别部分原样进 text/bad 段）。
 * 栈帧两类：函数名( 压函数帧、文本段裸 '(' 压分组标记帧，')' 弹栈顶配对出栈，
 * 故分组括号不会顶掉函数帧；字符串参数语义取最近的函数帧（跳过分组标记）。
 */
export const translateEnterFormula = (raw: string, dict: TranslateDict): TranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const out: TranslateSegment[] = [];
  const stack: FnFrame[] = [];
  /**相邻 text 段合并，减少渲染碎片*/
  const pushText = (s: string) => {
    if (!s) { return; }
    const last = out[out.length - 1];
    if (last && last.type === 'text') { last.label += s; last.raw += s; }
    else { out.push({ type: 'text', raw: s, label: s }); }
  };
  const pushSeg = (s: TranslateSegment) => out.push(s);
  /**取最近的函数帧（跳过分组标记帧），无则 undefined*/
  const nearestFnFrame = (): FnFrame | undefined => {
    for (let i = stack.length - 1; i >= 0; i--) {
      if (stack[i].name !== GROUP_MARK) { return stack[i]; }
    }
    return undefined;
  };

  let lastIndex = 0;
  let m: RegExpExecArray | null;
  /**has_event 第三参（最低等级裸数字）语境：第二参标识翻后置真，帧闭括号弹栈时清掉*/
  let levelCtx = false;
  TOKEN_RE.lastIndex = 0;
  while ((m = TOKEN_RE.exec(text)) !== null) {
    //token 之前的文本：裸 '(' 压分组标记、')' 配对弹栈（字符串整体是 token，其内括号不进这里）
    const between = text.slice(lastIndex, m.index);
    //先按等级语境分流文本（弹栈会丢帧，分流必须在前），再维护括号栈
    if (levelCtx) { pushEventLevelText(between, pushText, pushSeg); }
    else { pushText(between); }
    for (const ch of between) {
      if (ch === '(') { stack.push({ name: GROUP_MARK, args: 0 }); }
      else if (ch === ')' && stack.length) { stack.pop(); levelCtx = false; }
    }
    lastIndex = TOKEN_RE.lastIndex;

    if (m[1]) {
      //①变量
      pushSeg(translateVar(m[1].slice(1, -1), dict));
    } else if (m[2]) {
      //②函数名(
      const fnName = m[2];
      stack.push({ name: fnName, args: 0 });
      pushSeg({ type: 'fn', raw: m[0], label: `${FN_LABELS[fnName] ?? fnName}(` });
    } else if (m[3] === undefined && m[4]) {
      //③字符串字面量（注意正则组 3 是函数括号，组 4 才是字符串）
      const lit = m[4];
      const val = unquote(lit);
      const frame = nearestFnFrame();
      if (frame && (frame.name === 'has_event' || frame.name === 'event_count')) {
        if (frame.args === 0) {
          //第一参=事件类型码（字典取名；查不到原样）
          frame.args++;
          const name = dict.eventNames.get(val);
          pushSeg(name ? { type: 'name', raw: lit, label: name } : { type: 'text', raw: lit, label: lit });
        } else if (frame.args === 1) {
          //第二参=事件标识 key（自由文本无字典），加语义前缀；has_event 还有第三参等级，进等级语境
          frame.args++;
          levelCtx = frame.name === 'has_event';
          pushSeg({ type: 'name', raw: lit, label: `标识:${val}` });
        } else {
          pushText(lit);
        }
      } else if (frame && frame.name === 'opt_value') {
        const idx = frame.args++;
        if (idx === 0) {
          const ind = dict.indicators.get(val);
          frame.indKey = val;
          pushSeg(ind
            ? { type: 'name', raw: lit, label: ind.name }
            : { type: 'bad', raw: lit, label: `失效指标:${val}` });
        } else if (idx === 1) {
          //按第一参指标 key 精确查值名（valuekey 是指标内短码，跨指标可重名）
          const found = dict.indicators.get(frame.indKey ?? '')?.values.get(val) ?? null;
          pushSeg(found
            ? { type: 'name', raw: lit, label: found }
            : { type: 'bad', raw: lit, label: `失效值:${val}` });
        } else {
          pushText(lit);
        }
      } else {
        //其他函数的字符串参数（if 里的字面量等）：原样
        pushText(lit);
      }
    }
  }
  //收尾文本（常见形态：has_event 第三参数字与闭括号都在最后一个字符串 token 之后）
  const tail = text.slice(lastIndex);
  if (levelCtx) { pushEventLevelText(tail, pushText, pushSeg); }
  else { pushText(tail); }
  return out;
};
