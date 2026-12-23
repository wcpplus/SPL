/**
 * 指标库得分公式（LIB，五段式）静态校验（2026-11-27 旧 formula_insert_win 退役站）。
 *
 * 指标库阶段没有项目/分组上下文，指标尚未挂接，故与 SCORE（挂接覆盖公式）的关键差异：
 * - 跨指标引用（第四段≠本 INDKEY）一律放行——将来挂到哪个组、邻居是谁现在不知道，
 *   存在性由挂接后的保存闸/发布闸 E5 负责（后端 validateScoreSemantics 同口径跳过）；
 * - 空公式合法（单计分值录入即得分/纯佐证指标不计分），多计分值必填由抽屉保存口拦；
 * - 不做远程试编译：编译检查端点挂在项目控制器下且需项目编辑权限，指标库管理员不一定具备；
 *   Aviator 真编译本就由指标库保存接口在事务内兜底，防护不降级，只推迟报错时机。
 *
 * 口径对齐后端 PerfIndicatorServiceImpl.validateScoreSemantics，并吸收
 * PerfFormulaUtils.checkIndicatorFormula 的函数白名单严闸（发布 E5 同口径；
 * 后端保存口未做函数白名单，前端偏严属保护性拦截，拼错函数名配置期即红）。
 */
import {
  checkScoreBareGrpNamespace, checkScoreValueRef, checkVarBoundary, SCORABLE_TYPES,
} from './perfformula';

/**LIB 上下文值槽（结构兼容指标表单 IndicatorValueForm，取公式校验所需四字段）*/
export interface LibFormulaValue {
  valuekey: string;
  name: string;
  /**3数字/11选项单选/1文本/2长文本/4日期/7附件*/
  valuetype: string;
  /**1佐证值（仅数字/选项型生效），佐证槽禁止被得分公式引用*/
  isassist?: string;
}

export interface LibFormulaCtx {
  /**当前指标 INDKEY（本指标判定锚，大小写不敏感口径同后端 equalsIgnoreCase）*/
  ownIndkey: string;
  /**当前指标中文名（翻译回显用，缺省回退 INDKEY）*/
  ownIndName?: string;
  /**本指标值定义（开窗鲜活数据，含未保存的新值）*/
  values: LibFormulaValue[];
}

const MAX_LEN = 2048;
/**标量函数白名单（与后端 PerfFormulaUtils.FUNCTIONS 同源；事件函数禁用于得分公式）*/
const FUNCTIONS = new Set(['sum', 'avg', 'max', 'min', 'count', 'if', 'case_range']);
/**所有花括号变量*/
const BRACE_RE = /\{([^{}]*)\}/g;
/**五段式坐标：{grp.unit.item.INDKEY.VALUEKEY[.attr]}（捕获指标之后的业务段）*/
const FIVE_SEG_RE = /^\{grp\.unit\.item\.([^{}]+)\}$/;
const FN_ANY_RE = /([A-Za-z_][A-Za-z0-9_]*)\s*\(/g;

/**
 * 校验指标库得分公式，返回错误消息（null=通过）。
 * 空串返回 null——空公式四态判定在抽屉保存口（多计分值必填），本闸只管非空公式。
 */
export const validateLibFormula = (raw: string, ctx: LibFormulaCtx): string | null => {
  const f = (raw ?? '').trim();
  if (!f) { return null; }
  if (f.length > MAX_LEN) { return `公式长度不能超过 ${MAX_LEN} 字符`; }

  //括号配对
  let depth = 0;
  for (const ch of f) {
    if (ch === '(') { depth++; }
    else if (ch === ')') { depth--; if (depth < 0) { return '公式括号不配对（多了右括号）'; } }
  }
  if (depth !== 0) { return '公式括号不配对（多了左括号）'; }

  //函数白名单（宽形态匹配含大写，大写函数名按未注册拒；后端发布闸 E5 同源，保存口偏松前端先拦）
  FN_ANY_RE.lastIndex = 0;
  let fm: RegExpExecArray | null;
  while ((fm = FN_ANY_RE.exec(f)) !== null) {
    if (!FUNCTIONS.has(fm[1])) {
      return `公式包含不支持的函数「${fm[1]}」：指标得分公式仅可使用 ${Array.from(FUNCTIONS).join('、')}（事件判定请在分档树条件中配置）`;
    }
  }

  //花括号配对 + 每个变量须为小写坐标形态
  let brace = 0;
  for (const ch of f) {
    if (ch === '{') { brace++; }
    else if (ch === '}') { brace--; if (brace < 0) { return '公式花括号不配对（多了右花括号）'; } }
  }
  if (brace !== 0) { return '公式花括号不配对（少了右花括号）'; }

  //变量边界闸（与全场景同口径，防去花括号翻译粘成新变量名）
  const boundaryErr = checkVarBoundary(f);
  if (boundaryErr) { return boundaryErr; }
  const bareNamespaceErr = checkScoreBareGrpNamespace(f);
  if (bareNamespaceErr) { return bareNamespaceErr; }

  //非空公式：本指标一个非佐证计分值都没有=不计分指标，后端保存口必拒
  const ownScorable = ctx.values.some(
    (v) => SCORABLE_TYPES.has(v.valuetype) && v.isassist !== '1');
  if (!ownScorable) {
    return '仅文本/日期/附件型值（或仅佐证值）的指标为不计分指标，不能配置得分公式';
  }

  const byKey = new Map(ctx.values.map((v) => [v.valuekey.toLowerCase(), v]));
  //逐变量校验：五段式走完整语义闸；其他命名空间（{sheet.coef}/{param.xxx}/{grp.unit.total} 等）
  //后端保存口不扫描，编译期亦不拦未定义变量，同口径放行，形态已由上方通用闸保证
  BRACE_RE.lastIndex = 0;
  let bm: RegExpExecArray | null;
  while ((bm = BRACE_RE.exec(f)) !== null) {
    const token = bm[0];
    const m = FIVE_SEG_RE.exec(token);
    if (!m) { continue; }
    const segs = m[1].split('.');
    if (segs.length < 2 || segs.length > 3) {
      return `公式参数须为五段式 {grp.unit.item.指标key.值key}（可再挂.targetval等属性）: ${token}`;
    }
    const [indkey, valuekey, attr] = segs;
    //跨指标引用：指标库阶段无挂接上下文，放行（后端同口径；挂接后由组内保存闸/发布闸校存在性）
    if (indkey.toLowerCase() !== ctx.ownIndkey.toLowerCase()) { continue; }
    const target = byKey.get(valuekey.toLowerCase());
    if (!target) {
      return `公式引用了当前指标不存在的值:${valuekey}（请用变量树点选）`;
    }
    const valueRefError = checkScoreValueRef(target, attr);
    if (valueRefError) { return valueRefError; }
  }
  return null;
};
