/**
 * 流程中心：实例状态/留痕动作的中文与标签色 + 14 位时间格式化
 */

/**实例 STATE 中文 */
const instanceStateName = (state: string): string => {
  const map: { [key: string]: string } = {
    "1": "运行中",
    "2": "已完成",
    "4": "已取消",
    "5": "异常",
  };
  return map[state] || "未知";
};

/**实例 STATE 标签类型（el-tag type；完成态中性灰，结果内容以详情模板文本为准） */
const instanceStateType = (state: string): "" | "success" | "info" | "warning" | "danger" => {
  const map: { [key: string]: "" | "success" | "info" | "warning" | "danger" } = {
    "1": "warning",
    "2": "info",
    "4": "info",
    "5": "danger",
  };
  return map[state] || "info";
};

/**留痕 ACTION 中文 */
const recordActionName = (action: string): string => {
  const map: { [key: string]: string } = {
    START: "发起",
    SUBMIT: "办理提交",
    TRANSFER: "转交",
    COMPLETE: "办结",
    AUTO: "自动执行",
    ERROR: "异常",
    CANCEL: "停止",
    APPEND: "追加指派",
    TIMER: "定时触发",
  };
  return map[action] || action;
};

/**留痕 ACTION 时间线圆点颜色 */
const recordActionColor = (action: string): string => {
  const map: { [key: string]: string } = {
    START: "#409eff",
    SUBMIT: "#67c23a",
    TRANSFER: "#e6a23c",
    COMPLETE: "#909399",
    AUTO: "#909399",
    ERROR: "#f56c6c",
    CANCEL: "#f56c6c",
    APPEND: "#e6a23c",
    TIMER: "#13a4b4",
  };
  return map[action] || "#909399";
};

/**任务 DECISION 展示（TRANSFER=转交；其余为流程按钮 value，语义由各流程定义决定，原样展示） */
const decisionName = (decision: string | null): string => {
  if (!decision) return "—";
  return decision === "TRANSFER" ? "转交" : decision;
};

/**
 * 14 位时间（yyyyMMddHHmmss）→ yyyy-MM-dd HH:mm:ss；非 14 位原样返回
 */
const formatTime14 = (time: string): string => {
  if (!time || time.length !== 14) return time || "";
  return (
    time.substring(0, 4) +
    "-" +
    time.substring(4, 6) +
    "-" +
    time.substring(6, 8) +
    " " +
    time.substring(8, 10) +
    ":" +
    time.substring(10, 12) +
    ":" +
    time.substring(12, 14)
  );
};

export default {
  instanceStateName,
  instanceStateType,
  recordActionName,
  recordActionColor,
  decisionName,
  formatTime14,
};
