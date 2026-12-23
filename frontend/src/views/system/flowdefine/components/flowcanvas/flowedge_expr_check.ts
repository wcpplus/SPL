/**
 * 连线条件表达式远程试编译（2026-11-27，配合「公式构造」模式校验按钮）。
 *
 * 后端 POST /api/flownode/expr/compile-check：与流程发布闸同一沙箱实例只编译不执行，
 * 只查语法、不查变量/函数存在性（发布期同口径，失效变量运行时按"条件不成立"容错）。
 * 编译失败也回 HTTP 200 + {valid:false,error:中文}，只有网络/权限等通道问题才 reject。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';

export interface FlowExprCheckResult {
  valid: boolean;
  /**valid=false 时的中文原因*/
  error?: string;
}

/**连线条件试编译：纯语法校验，无需 defineid/画布节点*/
export const checkConditionExpr = async (expr: string): Promise<FlowExprCheckResult> => {
  const resp = await farm2Request.submit(
    'api/flownode/expr/compile-check',
    RequestTypeEnum.post,
    undefined,
    { expr },
  ) as DataResponse;
  const data = resp.data as FlowExprCheckResult | undefined;
  if (!data || typeof data.valid !== 'boolean') {
    return { valid: false, error: '校验接口返回数据异常，请联系管理员' };
  }
  return data;
};
