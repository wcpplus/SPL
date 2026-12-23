/**
 * 连线条件 Aviator 表达式静态形态校验（2026-11-27「公式构造」模式）。
 *
 * 口径刻意只查形态、不查变量/函数存在性——与后端发布闸 FlowPublishReview 对连线条件的
 * 处置同尺子：FlowConditionEvaluator.validateSyntax 只做 Aviator 语法编译，未定义变量与
 * 未注册函数都在运行期由求值器按"条件不成立"容错（真机探针确认：未注册函数编译期也不报错）。
 * 真语法错（残句、非法 token 等）归远程试编译端点，本闸负责零延迟拦括号/引号类形态错。
 */

/**长度上限（与后端 FlowNodeServiceImpl.CONDITION_EXPR_MAX_LEN 同值，两端各自声明防直连灌入编译缓存）*/
export const CONDITION_EXPR_MAX_LEN = 2048;

/**
 * 校验表达式，返回错误消息（null=通过）。
 * 扫描时跳过字符串、正则字面量与 ## 行注释内部，避免里面的括号/引号干扰配对计数。
 * 注：Aviator 表达式模式只支持 ## 行注释（真机验证块注释不支持），遇 ## 跳到行尾。
 */
export const validateConditionExpr = (raw: string): string | null => {
  const f = (raw ?? '').trim();
  if (!f) {
    return '公式构造表达式不能为空（无条件连线请清空表达式，或切回条件构建器）';
  }
  if (f.length > CONDITION_EXPR_MAX_LEN) {
    return `表达式长度不能超过 ${CONDITION_EXPR_MAX_LEN} 字符`;
  }

  let paren = 0;
  /**当前所在字符串的引号（' 或 "）；null=不在字符串内*/
  let stringQuote: string | null = null;
  /**是否在正则字面量内（构建器产物形如 title =~ /(?s).*文本/ 形式）*/
  let inRegex = false;

  for (let i = 0; i < f.length; i++) {
    const ch = f[i];
    //字符串/正则内：转义符吃掉下一字符，只认各自的闭合符
    if (stringQuote) {
      if (ch === '\\') { i++; continue; }
      if (ch === stringQuote) { stringQuote = null; }
      continue;
    }
    if (inRegex) {
      if (ch === '\\') { i++; continue; }
      if (ch === '/') { inRegex = false; }
      if (ch === '\n') { return '正则表达式未正确闭合（缺少 /）'; }
      continue;
    }
    //Aviator 行注释：## 到行尾，注释内引号/括号一律不参与计数（独立审查 L1）
    if (ch === '#' && f[i + 1] === '#') {
      const nl = f.indexOf('\n', i + 2);
      if (nl === -1) { break; }
      i = nl - 1;//循环 i++ 后落到换行符
      continue;
    }
    if (ch === '"' || ch === "'") {
      stringQuote = ch;
    } else if (ch === '/') {
      //除正则外本语言无除法场景：=~ 之后的 / 起正则（构建器唯一产出来源），裸 / 交给真编译报错
      const prev = f.slice(0, i).trimEnd().slice(-1);
      if (prev === '~') { inRegex = true; }
    } else if (ch === '(') {
      paren++;
    } else if (ch === ')') {
      paren--;
      if (paren < 0) { return '表达式括号不配对（多了右括号）'; }
    }
  }
  if (stringQuote) { return '表达式字符串未正确闭合（引号不配对）'; }
  if (inRegex) { return '正则表达式未正确闭合（缺少 /）'; }
  if (paren !== 0) { return '表达式括号不配对（多了左括号）'; }
  return null;
};
