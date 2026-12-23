/**
 * v0.4.3 L：批量自动创建本地账号（前端类型定义）
 * <p>
 * 对应后端 {@code WecomAutoCreateRequestDto} / {@code WecomAutoCreateResultDto}。
 * 用途：外部用户管理页多选 + 一点击自动创建本地账号。
 *
 * <p><b>状态语义</b>：
 * <ul>
 *     <li>{@code CREATED} —— 成功创建 LOCAL_USER + 写回 outer.loginname</li>
 *     <li>{@code SKIPPED} —— 跳过（不计入 failed），原因：已绑账密 / EXNAME 为空</li>
 *     <li>不在 results 中、仅出现在 errors 列表中 —— 真实失败（计入 failed）</li>
 * </ul>
 */

/** v0.4.3 L：入参 */
export interface WecomAutoCreateRequestDto {
  /** LOCAL_OUTER 主键 ID 列表（来自前端的 multipleSelection） */
  outerIds: string[];
}

/** v0.4.3 L：单条处理明细 */
export interface WecomAutoCreateItem {
  /** LOCAL_OUTER 主键 */
  outerId: string;
  /** 外部姓名（用于显示） */
  exname?: string;
  /** 生成的 LOCAL_USER.LOGINNAME（SKIPPED 时可能为 null） */
  loginname?: string;
  /** LOCAL_USER 主键（SKIPPED 时为 null） */
  userId?: string;
  /** 机构是否成功绑定（false 表示 LOCAL_ORG 未同步） */
  orgBound: boolean;
  /** 绑定的 LOCAL_ORG.ID（orgBound=false 时为 null） */
  orgId?: string;
  /** 状态：CREATED / SKIPPED */
  status: 'CREATED' | 'SKIPPED';
  /** 人类可读的附加说明（如 "已绑定，跳过"） */
  message?: string;
}

/** v0.4.3 L：失败明细 */
export interface WecomAutoCreateErrorItem {
  outerId: string;
  exname?: string;
  /** 失败原因（异常 message） */
  reason: string;
}

/** v0.4.3 L：响应 */
export interface WecomAutoCreateResultDto {
  /** 总条数（=outerIds.size()） */
  total: number;
  /** 成功数（status=CREATED） */
  success: number;
  /** 跳过数（status=SKIPPED，不算错） */
  skipped: number;
  /** 失败数（errors.size()） */
  failed: number;
  /** 每条处理明细（含成功 + 跳过） */
  results: WecomAutoCreateItem[];
  /** 失败明细（每条对应一个异常） */
  errors: WecomAutoCreateErrorItem[];
}
