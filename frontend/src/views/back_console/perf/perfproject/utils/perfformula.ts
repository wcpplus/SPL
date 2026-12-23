/**
 * 组级 FORMULA 静态校验（F5，与后端 PerfFormulaUtils 同口径，E5）。
 * P2 只做静态校验，求值归 P3。变量形态（§3.2-B，单花括号全小写）：
 * - CHILD（第③步 下级汇总）：{grp.直接子组grpkey.total|maxscore|initscore} /
 *   {grp.单元unitkey.total}（评价组直接下级=单元，取单元分）
 * - ITEM（第①步 指标→票「指标汇总到评价人」）：{ind.指标indkey}=该挂接指标项在本票
 *   （当前评价人）内的得分（指标级 SCOREFORMULA/档分归约产出）——不跨评价人，
 *   单元维度坐标（grp.*）在票级废止（2026-10-29 澄清）
 * - ENTER（P3-F5 分档树条件/名额资格，§11.3）：{node.组grpkey.total}（**任意组节点含根
 *   g001/引用组，取钳制后组分**；存在性勾稽归 F4 Validator）/ {rank}=R0 全局排名 /
 *   {roster_size}=|R0| / {param.key} / {sheet.coef}；函数=全集含事件
 *   has_event/event_count/opt_value（后端引擎 F4 注册，本层只做形态校验）
 * - {param.key}（须声明）/ {sheet.coef}（免声明）
 *
 * R44 纯收集拦截：CHILD 公式引用结构上永不出分的直接子组（ctx.nonScorableChildKeys，
 * 与后端 PerfFormulaUtils 同口径）即报错；变量树同步灰化禁插。
 *
 * R45 权重变量：CHILD 支持 {grp.子组key.weight}/{grp.单元key.weight}（内置量增 weight）；
 * ITEM 支持 {weight.指标key}（仅票内公式，限本组挂接）。权重百分制，公式内自行 /100。
 *
 * F7-S2 原始值变量：ITEM 增 {val.指标key.值key}——挂接指标在本票/共填表的塌缩原始值
 * （数字=录入/动态行塌缩值，单选=选项档分），限本组挂接的值型 3/11（1/2/4/7 静态硬拦），
 * 佐证槽可引用；缺值槽运行环境无此键，引用缺失按缺数语义 pending（N20，不拿 0 顶替）。
 */
import type { GitemNode, GroupNode, UnitNode } from './perfproject';

/**LIB=指标库得分公式（无项目上下文，纯前端静态闸，真编译由指标库保存口后端兜底）*/
export type FormulaScope = 'CHILD' | 'ITEM' | 'ENTER' | 'SCORE' | 'ROW' | 'LIB';

export interface FormulaCtx {
  /**本组（自引判定用，可空=不校验自引）*/
  self?: GroupNode | null;
  /**直接子组（CHILD 场景）*/
  childGroups: GroupNode[];
  /**本组单元（ITEM 场景）*/
  units: UnitNode[];
  /**本组挂接（ITEM 场景）*/
  gitems: GitemNode[];
  /**项目参数声明 key 集*/
  paramKeys: Set<string>;
  /**结构上永不出分的直接子组 grpkey 集（纯收集组；CHILD 场景引用即报错，与后端同口径）*/
  nonScorableChildKeys?: Set<string>;
}

/**可计分值类型（与后端 PerfValueType.SCORABLE 同源：3 数字 / 11 选项单选；F7-S2 val 坐标同口径）*/
export const SCORABLE_TYPES = new Set(['3', '11']);

/**得分公式变量树统一说明：非计分值不占树节点（避免“看得到却不能选”）*/
export const SCORE_VALUE_SCOPE_NOTE = '仅数字/选项单选型值可参与得分公式；文本/长文本/日期/附件仅留痕，已隐藏';

/**得分公式中数字型值可挂的第六段属性（与后端 PerfValueType.NUMBER_VALUE_ATTRS 同源）*/
const SCORE_NUMBER_ATTRS = new Set(['targetval', 'baseval', 'stretchval', 'unit']);

/**得分公式值槽的最小结构（LIB/SCORE 两场景共用类型闸）*/
export interface ScoreValueRefLike {
  valuekey: string;
  name?: string;
  valuetype: string;
  isassist?: string | null;
}

/**
 * 检查得分公式中的一个值槽能否参与计算，返回错误（null=合法）。
 * attr=null 表示裸值：只允许数字/选项单选（选项在引擎中投影为档分）；
 * 带 attr 时仍只允许数字型值挂目标值/单位属性。与后端 PerfFormulaUtils.checkScoreValueRef 同口径。
 */
export const checkScoreValueRef = (v: ScoreValueRefLike, attr?: string): string | null => {
  if (v.isassist === '1') {
    return `「${v.name || v.valuekey}」已标记为佐证值（仅留痕、不参与得分），不能被得分公式引用: ${v.valuekey}`;
  }
  if (attr) {
    if (!SCORE_NUMBER_ATTRS.has(attr)) {
      return `公式参数属性只能是 targetval/baseval/stretchval/unit: ${attr}`;
    }
    if (v.valuetype !== '3') {
      return `目标值/单位属性只能挂数字型值: ${v.valuekey}`;
    }
    return null;
  }
  if (!SCORABLE_TYPES.has(v.valuetype)) {
    return `值槽「${v.name || v.valuekey}」为非数值型，不能参与得分公式；仅数字/选项单选型值可被直接引用（文本/长文本/日期/附件仅留痕）: ${v.valuekey}`;
  }
  return null;
};

/**
 * 得分公式只允许花括号坐标；花括号外裸写 grp 属性链（含 grp['unit']...）会绕过值槽检查，
 * Aviator 却可能编译通过，因此配置期直接拒绝。引号字符串与 {} 内合法坐标跳过。
 */
export const checkScoreBareGrpNamespace = (f: string): string | null => {
  let quote = '';
  for (let i = 0; i < f.length; i++) {
    const c = f[i];
    if (quote) {
      if (c === '\\') { i++; }
      else if (c === quote) { quote = ''; }
      continue;
    }
    if (c === "'" || c === '"') { quote = c; continue; }
    if (c === '{') {
      const close = f.indexOf('}', i + 1);
      if (close > i) { i = close; }
      continue;
    }
    if ((c === 'g' || c === 'G') && f.slice(i, i + 3).toLowerCase() === 'grp') {
      const before = i > 0 ? f[i - 1] : '';
      const after = f[i + 3] ?? '';
      const ident = (ch: string) => !!ch && /[\p{L}\p{N}_]/u.test(ch);
      if (!ident(before) && !ident(after)) {
        return '不支持花括号外的 grp 坐标；指标参数必须写成 {grp.unit.item.指标key.值key}（可再挂目标值等属性）';
      }
    }
  }
  return null;
};

/**组是否含计分挂接（与引擎 hasScorableItem 同口径：数字/单选且非佐证）*/
export const groupHasScorableItem = (
  groupId: string,
  gitems: GitemNode[],
): boolean => gitems.some((gi) => gi.groupid === groupId
  && (gi.values || []).some((v) => SCORABLE_TYPES.has(v.valuetype) && v.isassist !== '1'));

/**
 * 计算 self 直接子组中「结构上永不出分」的 grpkey 集（与后端
 * PerfFormulaUtils.collectNonScorableChildren 同口径）：
 * 子树含评价组且全树无计分挂接=纯收集；空聚合子树/引用组分支不判定。
 */
export const computeNonScorableChildKeys = (
  self: GroupNode,
  groups: GroupNode[],
  gitems: GitemNode[],
): Set<string> => {
  const childrenOf = (parentId: string): GroupNode[] =>
    groups.filter((x) => x.parentid === parentId);
  const containsEvalGroup = (node: GroupNode): boolean => {
    if (node.grouptype === '2') { return true; }
    return childrenOf(node.id)
      .filter((c) => c.grouptype !== '3')
      .some(containsEvalGroup);
  };
  const subtreeHasScorable = (node: GroupNode): boolean => {
    if (groupHasScorableItem(node.id, gitems)) { return true; }
    return childrenOf(node.id)
      .filter((c) => c.grouptype !== '3')
      .some(subtreeHasScorable);
  };
  const out = new Set<string>();
  childrenOf(self.id).forEach((c) => {
    if (c.grouptype === '3') { return; }
    if (containsEvalGroup(c) && !subtreeHasScorable(c)) {
      out.add(c.grpkey);
    }
  });
  return out;
};

const MAX_LEN = 2048;
/**R45：子组内置量增 weight（百分制配置权重，公式内自行 /100）*/
const GROUP_BUILTINS = new Set(['total', 'maxscore', 'initscore', 'weight']);
/**组公式标量函数白名单（P3-F1 收紧：trimmean/median/count_ratio 是 UNITAGGR 集合策略从不进公式；
 * 与后端 PerfFormulaUtils.FUNCTIONS 同源，清单单测互锁；事件函数随 F4 按作用域加入）*/
const FUNCTIONS = new Set([
  'sum', 'avg', 'max', 'min', 'count', 'if', 'case_range',
]);
/**ENTER（分档树条件/名额资格）附加函数：事件/选项三件（§4.5 全集；F4 起后端引擎已注册，
 *  保存闸 PerfGradeUtils 同做名称+元数静态校验，与本层同源）*/
const ENTER_FUNCTIONS = new Set([...FUNCTIONS, 'has_event', 'event_count', 'opt_value']);
/**opt_value 反向写法（字符串字面量在左）：Aviator 对非 String 左操作数静默返不相等，前后端双拦*/
const REVERSE_OPT_VALUE_RE = /(['"])(?:\\.|(?!\1).)*\1\s*(?:==|!=)\s*opt_value\s*\(/;
/**ENTER 三自定义函数的参数个数区间（与后端 PerfGradeFunctions.arityRange 同源）*/
const ENTER_ARITY: Record<string, [number, number]> = {
  has_event: [1, 3],
  event_count: [1, 2],
  opt_value: [2, 2],
};
const VAR_RE = /\{([a-z][a-z0-9_.]*)}/g;

/**校验公式，返回错误消息（null=通过）*/
export const validateFormula = (raw: string, scope: FormulaScope, ctx: FormulaCtx): string | null => {
  const f = (raw ?? '').trim();
  if (!f) {
    return scope === 'CHILD' ? '下级汇总选了「公式」，公式表达式必填'
      : scope === 'ITEM' ? '指标汇总选了「公式」，公式表达式必填'
        : '分档树条件表达式必填（条件分池/名额资格）';
  }
  if (f.length > MAX_LEN) { return `公式长度不能超过 ${MAX_LEN} 字符`; }
  //括号配对
  let depth = 0;
  for (const ch of f) {
    if (ch === '(') { depth++; }
    else if (ch === ')') { depth--; if (depth < 0) { return '公式括号不配对（多了右括号）'; } }
  }
  if (depth !== 0) { return '公式括号不配对（多了左括号）'; }
  //ENTER：opt_value 反向写法拦（'x'==opt_value(...) 会被静默判假）
  if (scope === 'ENTER' && REVERSE_OPT_VALUE_RE.test(f)) {
    return "opt_value() 必须写在比较运算符左侧（正确：opt_value('指标','值')!='值'）";
  }
  //函数白名单（宽形态匹配含大写——大写函数名按未注册拒，防 FN 正则只认小写而静默放行；审查修复 L3）
  const fnSet = scope === 'ENTER' ? ENTER_FUNCTIONS : FUNCTIONS;
  const FN_ANY_RE = /([A-Za-z_][A-Za-z0-9_]*)\s*\(/g;
  FN_ANY_RE.lastIndex = 0;
  let fm: RegExpExecArray | null;
  while ((fm = FN_ANY_RE.exec(f)) !== null) {
    if (!fnSet.has(fm[1])) {
      return `公式含未注册函数「${fm[1]}」（树条件可用：sum/avg/max/min/count/if/case_range/has_event/event_count/opt_value）`;
    }
    //ENTER 三自定义函数元数（compile 不校函数元数，与后端保存闸同源）
    const arity = scope === 'ENTER' ? ENTER_ARITY[fm[1]] : undefined;
    if (arity) {
      const openParen = fm.index + fm[0].lastIndexOf('(');
      const argc = countTopLevelArgs(f, openParen);
      if (argc < arity[0] || argc > arity[1]) {
        return `函数 ${fm[1]} 参数个数非法（${arity[0] === arity[1] ? `须 ${arity[0]} 个` : `须 ${arity[0]}~${arity[1]} 个`}），实际 ${argc} 个`;
      }
    }
  }
  //结构兜底（审查修复 L3）：花括号配对 + 每个 {} 内容须为小写坐标形态——
  //VAR_RE 只认小写完整形态，手敲 {FOO}/{a b}/未闭合 {grp.x 会静默入库、P3 求值必炸
  let brace = 0;
  for (const ch of f) {
    if (ch === '{') { brace++; }
    else if (ch === '}') { brace--; if (brace < 0) { return '公式花括号不配对（多了右花括号）'; } }
  }
  if (brace !== 0) { return '公式花括号不配对（少了右花括号）'; }
  const BRACE_INNER_RE = /\{([^{}]*)\}/g;
  BRACE_INNER_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_INNER_RE.exec(f)) !== null) {
    if (!/^[a-z][a-z0-9_.]*$/.test(bm[1])) {
      return `公式含无法识别的变量结构 {${bm[1]}}（变量须小写字母开头，仅小写/数字/下划线/点）`;
    }
  }
  //变量边界闸（与后端 PerfFormulaTranslator.validateVarBoundary 同口径）：
  //{x} 相邻字符不能是标识符字符或另一个 {，否则后端去花括号后会粘成新变量名静默取 nil
  const boundaryErr = checkVarBoundary(f);
  if (boundaryErr) { return boundaryErr; }
  //变量引用
  const childKeys = new Set(ctx.childGroups.map((g) => g.grpkey));
  const unitKeys = new Set(ctx.units.map((u) => u.unitkey));
  const indMap = new Map<string, GitemNode>();
  ctx.gitems.forEach((g) => indMap.set(g.indkey, g));
  VAR_RE.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = VAR_RE.exec(f)) !== null) {
    const err = checkToken(m[1], scope, ctx, childKeys, unitKeys, indMap);
    if (err) { return err; }
  }
  return null;
};

const checkToken = (
  path: string, scope: FormulaScope, ctx: FormulaCtx,
  childKeys: Set<string>, unitKeys: Set<string>,
  indMap: Map<string, GitemNode>,
): string | null => {
  const seg = path.split('.');
  //ENTER（分档树条件/名额资格，§11.3）：node/rank/roster_size 三类专属坐标；
  //sheet/param 走下方通用分支（ENTER 的 param 只做形态校验，声明勾稽归 F4）
  if (scope === 'ENTER' && seg[0] !== 'sheet' && seg[0] !== 'param') {
    if (seg[0] === 'rank' || seg[0] === 'roster_size') {
      return seg.length === 1 ? null
        : `树条件变量非法（{${seg[0]}} 不带后缀）：{${path}}`;
    }
    if (seg[0] === 'node') {
      if (seg.length !== 3 || seg[2] !== 'total') {
        return `树条件变量非法（node 仅支持 {node.组grpkey.total}——任意组节点含根 g001/引用组的钳制后组分）：{${path}}`;
      }
      return null;//组存在性勾稽归 F4 Validator（保存闸只做形态）
    }
    if (seg[0] === 'grp' || seg[0] === 'ind') {
      return `树条件不支持 {${seg[0]}.*}（那是组汇总/指标汇总公式的坐标）；树条件用 {node.组key.total} 取任意组分：{${path}}`;
    }
    return `树条件变量非法（仅支持 node.组key.total / {rank} / {roster_size} / {param.key} / {sheet.coef}）：{${path}}`;
  }
  if (seg[0] === 'sheet') {
    return seg.length === 2 && seg[1] === 'coef'
      ? null : `公式变量非法（sheet 下仅支持 coef）：{${path}}`;
  }
  if (seg[0] === 'param') {
    if (seg.length !== 2) { return '公式变量非法（param 仅支持 {param.key}）'; }
    //ENTER（树条件）无组上下文：声明勾稽归 F4 Validator，这里只做形态
    if ((scope as FormulaScope) === 'ENTER') { return null; }
    return ctx.paramKeys.has(seg[1]) ? null
      : `公式引用了未声明的参数「${seg[1]}」，请先在外部参数中声明（若已在基本信息卡添加，请先保存该卡）`;
  }
  //指标项权重（第①步 票内，R45）：weight.indkey，仅 ITEM 场景，限本组挂接
  if (seg[0] === 'weight') {
    if (scope !== 'ITEM') {
      return `公式变量非法（weight. 仅「指标汇总到评价人」公式可用，下级权重请用 {grp.下级key.weight}）：{${path}}`;
    }
    if (seg.length !== 2) {
      return `公式变量非法（weight 仅支持 {weight.指标key}）：{${path}}`;
    }
    return indMap.has(seg[1]) ? null
      : `公式引用权重的指标「${seg[1]}」未挂接到本组（权重变量只能引用本组挂接指标）`;
  }
  //指标项得分（第①步 票内）：ind.indkey，仅 ITEM 场景
  if (seg[0] === 'ind') {
    if (scope !== 'ITEM') {
      return `公式变量非法（ind. 仅「指标汇总到评价人」公式可用）：{${path}}`;
    }
    if (seg.length !== 2) {
      return `公式变量非法（ind 仅支持 {ind.指标key}）：{${path}}`;
    }
    return indMap.has(seg[1])
      ? null : `公式引用的指标「${seg[1]}」未挂接到本组（指标汇总公式只能引用本组挂接指标的本票得分）`;
  }
  //原始值槽（F7-S2 票内公式）：val.indkey.valuekey，仅 ITEM 场景，限本组挂接的数字/选项型值
  if (seg[0] === 'val') {
    if (scope !== 'ITEM') {
      return `公式变量非法（val. 仅「指标汇总到评价人」公式可用，下级汇总请用 {grp.下级key.total}）：{${path}}`;
    }
    if (seg.length !== 3) {
      return `公式变量非法（val 仅支持 {val.指标key.值key}）：{${path}}`;
    }
    const g = indMap.get(seg[1]);
    if (!g) {
      return `公式引用原始值的指标「${seg[1]}」未挂接到本组（原始值变量只能引用本组挂接指标）`;
    }
    const v = (g.values || []).find((x) => x.valuekey === seg[2]);
    if (!v) {
      return `指标「${seg[1]}」不存在值槽「${seg[2]}」（请用变量树点插，勿手敲 key）`;
    }
    if (!SCORABLE_TYPES.has(v.valuetype)) {
      return `值槽「${v.name}」为非数值型（文本/日期/附件不能参与数值公式），仅数字/选项单选型值可被 val 引用`;
    }
    return null;
  }
  //组坐标：grp.xxx...（仅 CHILD——票级公式不跨评价人，组/单元维度属第③步）
  if (seg[0] !== 'grp' || seg.length < 3) {
    return `公式变量非法（仅支持 ${scope === 'ITEM' ? 'ind./weight./val./param./sheet.' : 'grp./param./sheet.'} 开头的坐标）：{${path}}`;
  }
  if (scope === 'ITEM') {
    return `指标汇总公式不支持组级坐标 {grp.*}——那是「单元/子组汇总到评价组」公式的变量；本公式按每个评价人票内各指标项得分合成，请用 {ind.指标key}：{${path}}`;
  }
  const key = seg[1];
  if (ctx.self && key === ctx.self.grpkey) {
    return `公式不能引用本组「${key}」（无自环；本组汇总用默认聚合表达）`;
  }
  //聚合组/根组：直接子组取三内置量
  if (childKeys.has(key)) {
    //纯收集子组（结构上永不出分）：配置期硬拦，避免保存成功却运行期整条公式无分
    if (ctx.nonScorableChildKeys?.has(key)) {
      const child = ctx.childGroups.find((g) => g.grpkey === key);
      return `公式引用的子组「${child ? child.name : key}（${key}）」为纯收集组（无计分指标，结构上永不出分），不能在公式中引用，请移除该变量`;
    }
    if (seg.length !== 3 || !GROUP_BUILTINS.has(seg[2])) {
      return `下级分组仅可取 total/maxscore/initscore/weight：{grp.${key}.total}`;
    }
    return null;
  }
  //评价组：直接下级=评分单元，取单元合计/权重（R45）
  if (unitKeys.has(key)) {
    if (seg.length !== 3 || (seg[2] !== 'total' && seg[2] !== 'weight')) {
      return `评分单元在下级汇总中仅可取 .total/.weight（要按指标合成票分请用「指标汇总公式」{ind.指标key}）：{grp.${key}.total}`;
    }
    return null;
  }
  return `公式只能引用直接下级（子组/本组评分单元/引用组的被引项目），「${key}」不在直接下级中（跨层引用请拆分组结构表达）`;
};

/**位置 pos 是否落在单/双引号字符串内（与后端 PerfFormulaTranslator.insideQuoted 同口径）*/
const insideQuoted = (s: string, pos: number): boolean => {
  let quote: string | null = null;
  for (let i = 0; i < pos && i < s.length; i++) {
    const c = s[i];
    if (c === '\\' && quote) { i++; continue; }
    if (c === "'" || c === '"') {
      quote = quote === c ? null : (quote ?? c);
    }
  }
  return quote !== null;
};

/**变量边界检查：{x} 的紧前/紧后不得是标识符字符（全 Unicode 字母数字，含中文/全角）或另一个 {；引号内跳过。
 * 与后端 PerfFormulaTranslator.validateVarBoundary（Character.isLetterOrDigit）同口径，返回错误消息（null=通过）。
 * SCORE 五段式公式共用翻译入口，同样受此闸保护，故导出供覆盖公式校验器复用。*/
export const checkVarBoundary = (f: string): string | null => {
  const isIdent = (c: string) => /[\p{L}\p{N}_]/u.test(c);
  const re = /\{[a-z][a-z0-9_.]*\}/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(f)) !== null) {
    if (insideQuoted(f, m.index)) { continue; }
    if (m.index > 0 && isIdent(f[m.index - 1])) {
      return `变量 ${m[0]} 与前面的字符直接相连，缺少运算符或空格（变量只能与运算符、空格、括号、逗号相邻）`;
    }
    const after = re.lastIndex;
    if (after < f.length) {
      const c = f[after];
      if (isIdent(c) || c === '{') {
        return `变量 ${m[0]} 与后面的字符直接相连，缺少运算符或空格（正确示例：${m[0]} >= 3）`;
      }
    }
  }
  return null;
};

/**数函数调用括号内顶层参数个数（跳引号/嵌套括号；openParen='('下标；空参=0）。
 * 与后端 PerfGradeUtils.topLevelArgs 同源*/
const countTopLevelArgs = (expr: string, openParen: number): number => {
  let depth = 0;
  let commas = 0;
  for (let i = openParen; i < expr.length; i++) {
    const c = expr[i];
    if (c === "'" || c === '"') {
      const quote = c;
      i++;
      while (i < expr.length) {
        if (expr[i] === '\\') { i++; }
        else if (expr[i] === quote) { break; }
        i++;
      }
    } else if (c === '(') {
      depth++;
    } else if (c === ')') {
      depth--;
      if (depth === 0) {
        //空参判定（has_event() 之类）：括号间只有空白返回 0；与后端 PerfGradeUtils.topLevelArgs 同修
        return (commas === 0 && expr.slice(openParen + 1, i).trim() === '')
          ? 0 : commas + 1;
      }
    } else if (c === ',' && depth === 1) {
      commas++;
    }
  }
  return commas + 1;//括号未闭合（编译层会拦）
};

/**从全项目组的 PARAMJSON 串汇总项目参数声明 key（与后端 collectParamKeys 同口径，损坏跳过）*/
export const collectParamKeys = (paramJsonList: (string | null | undefined)[]): Set<string> => {
  const keys = new Set<string>();
  for (const raw of paramJsonList) {
    if (!raw || !raw.trim().startsWith('[')) { continue; }
    try {
      const arr = JSON.parse(raw) as { key?: string }[];
      arr.forEach((o) => { if (o && o.key) { keys.add(o.key); } });
    } catch {
      //保存期 normalize 会拦，汇总跳过
    }
  }
  return keys;
};

/**引用参数前端轻校验（E12 同口径；返回错误，null=通过）*/
export const validateParams = (list: ParamDeclLike[], otherKeys: Set<string>): string | null => {
  const seen = new Set<string>();
  for (const p of list) {
    const prokey = (p.prokey ?? '').trim();
    if (!prokey) { return '存在未选择引用项目的参数'; }
    if (!/^[a-z][a-z0-9_]{1,63}$/.test(prokey)) {
      return `被引项目 PROKEY 非法（小写规则 2~64 位）：${prokey}`;
    }
    if (seen.has(prokey)) { return `同一项目不能重复引用为参数：${prokey}`; }
    if (otherKeys.has(prokey)) {
      return `项目「${prokey}」已被本项目其他评价组引用为参数（项目级命名空间不可重名）`;
    }
    seen.add(prokey);
    if (!p.refprojectid) { return `参数「${prokey}」缺少被引项目 ID`; }
    if (!['avg', 'sum', 'last', 'max', 'min'].includes(p.instaggr)) {
      return `参数「${prokey}」实例聚合非法（avg/sum/last/max/min；等次型参数在等次规则窗配置）`;
    }
    if (!['zero', 'block'].includes(p.missingpolicy)) {
      return `参数「${prokey}」实例缺失策略非法（zero/block）`;
    }
  }
  return null;
};

export interface ParamDeclLike {
  prokey: string;
  refprojectid: string;
  instaggr: string;
  missingpolicy: string;
}
