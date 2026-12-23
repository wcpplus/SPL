/**
 * 连线条件 Aviator 表达式"人话翻译"纯函数（2026-11-27「公式构造」模式）。
 *
 * 输入表达式原文 + 开窗载入的变量元数据，输出分段数组供 UI 渲染标签/彩色文本；
 * 不做语法校验（校验归 validateConditionExpr + 远程真编译），畸形输入不抛错。
 *
 * 翻译口径：
 * - 变量（裸标识符，含点号路径，如 sys.starterKey/FLOW_X.days）→ 变量中文名蓝标签；
 *   varMap 查不到=可能已失效，红标签软提示（不硬拦，发布期对连线条件也不查变量存在性）；
 *   变量分组尚未载入（varMap 为空）时降级原样文本，避免"先红后蓝"闪烁误读
 * - 函数名(（is_null + FlowFunctions 8 个有中文名，其余原样显函数色）→ 蓝色函数名
 * - ## 行注释、字符串/正则（含尾部 flag 字母）/运算符/数字/关键字（true/false/nil）→ 原样文本
 */
import type { FlowVarMeta } from './flowedge_expr_vartree';

/**实际只产出四种段：text/fn/name/bad（无 var，独立审查 N1 收窄）*/
export type FlowSegType = 'text' | 'fn' | 'name' | 'bad';

export interface FlowTranslateSegment {
  type: FlowSegType;
  raw: string;
  label: string;
}

const FN_LABELS: Record<string, string> = {
  is_null: '判空',
  dateNow: '当前时间',
  dateAdd: '时间加减',
  dateFmt: '时间格式化',
  daysBetween: '相差天数',
  concat: '拼接',
  substr: '截取',
  len: '长度',
  numFmt: '数字格式化',
};
const KEYWORDS = new Set(['true', 'false', 'nil']);

/**
 * token：①函数名(（必须带括号，排在变量前识别）②## 行注释（整段到行尾，不切词不标红）
 * ③字符串/正则字面量（正则尾部允许 [gims]* flag 字母整体吞掉，避免 flag 被误切失效变量——
 * Aviator 本身不支持 flag，真编译会拦，这里只保回显不误导）④点号变量/裸标识符。
 * 用词边界（word boundary，正则里的反斜杠 b 写法）防数字串里夹字母时误切变量（不用后行断言，兼容 Safari 16 前版本）。
 */
const TOKEN_RE = /\b([A-Za-z_]\w*)(\s*\()|(##[^\n]*|'(?:[^'\\\n]|\\.)*'|"(?:[^"\\\n]|\\.)*"|\/(?:[^\/\\\n]|\\.)+\/[gims]*|\b[A-Za-z_]\w*(?:\.\w+)*)/g;

/**翻译表达式原文 → 分段（畸形输入不抛错，未识别残留走文本段）*/
export const translateConditionExpr = (
  raw: string,
  varMap: Map<string, FlowVarMeta>,
): FlowTranslateSegment[] => {
  const text = raw ?? '';
  if (!text.trim()) { return []; }
  const out: FlowTranslateSegment[] = [];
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
      //函数调用：注册函数给中文名，未注册函数原样显函数色（编译期不拦未注册函数）
      const name = m[1];
      out.push({ type: 'fn', raw: m[0], label: `${FN_LABELS[name] ?? name}(` });
      continue;
    }
    const token = m[3];
    //注释/字符串/正则/关键字一律原样文本
    if (token.startsWith('##') || token.startsWith('"') || token.startsWith("'")
      || token.startsWith('/') || KEYWORDS.has(token)) {
      pushText(token);
      continue;
    }
    const meta = varMap.get(token);
    if (meta) {
      out.push({ type: 'name', raw: token, label: meta.label });
    } else if (varMap.size === 0) {
      //变量分组还没载入：不做失效判定，原样文本待响应式到达后自动重译（独立审查 N3）
      pushText(token);
    } else {
      out.push({ type: 'bad', raw: token, label: `失效变量:${token}` });
    }
  }
  pushText(text.slice(lastIndex));
  return out;
};
