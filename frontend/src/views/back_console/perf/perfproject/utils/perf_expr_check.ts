/**
 * 表达式远程试编译（2026-11-27，配合公式编辑器"校验"按钮）。
 *
 * 前端静态校验（perfformula.validateFormula）只查形态：括号配对/函数白名单/元数/
 * 变量坐标形态，发现不了缺运算符、裸中文这类 Aviator 语法错。本工具调后端真编译
 * （与保存闸同一把尺子）补齐这块。
 *
 * 后端约定：编译失败也返回 HTTP 200 + {valid:false,error:中文原因}，
 * 只有网络/权限等通道问题才 reject（交给调用方 catch 或全局处理）。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { FormulaScope } from './perfformula';

export interface ExprCheckResult {
  valid: boolean;
  /**valid=false 时的中文原因*/
  error?: string;
}

/**
 * 通用试编译：
 * - ENTER（分档树条件/名额资格）无项目结构上下文，groupId 不传；
 * - CHILD/ITEM（组公式）必传 groupId，后端按组查库装配上下文后校验；
 * - SCORE（挂接覆盖公式）必传 groupId+indkey，后端按同组挂接装配值定义上下文；
 * - ROW（动态行行模板）必传 groupId+indkey，expr 放 tpl 原文（不含 aggrfunc JSON 壳）。
 */
export const checkExpr = async (
  expr: string,
  scope: FormulaScope,
  groupId?: string,
  indkey?: string,
): Promise<ExprCheckResult> => {
  const body: Record<string, string> = { expr, scope };
  if (groupId) { body.groupId = groupId; }
  if (indkey) { body.indkey = indkey; }
  const resp = await farm2Request.submit(
    'api/perfproject/expr/compile-check',
    RequestTypeEnum.post,
    undefined,
    body,
  ) as DataResponse;
  const data = resp.data as ExprCheckResult | undefined;
  if (!data || typeof data.valid !== 'boolean') {
    return { valid: false, error: '校验接口返回数据异常，请联系管理员' };
  }
  return data;
};

/**ENTER（分档树条件/名额资格）表达式试编译；组公式请用 checkExpr*/
export const checkEnterExpr = (expr: string): Promise<ExprCheckResult> =>
  checkExpr(expr, 'ENTER');
