/**
 * P6-4 门户绩效化端点薄封装。
 * E1/E2（第一刀·员工视图）：SYS.login、零入参、服务端强制当前登录人；
 * E3/E4（第二刀·HR 视图）：PORTAL_HR 门控，进行中周期六档口径；
 * E5（第三刀·绩效视图）：PORTAL_PERF 门控，summary 组合 E1/E2/E3 内核，
 * perf-cycles 为 E4 同内核的换门控版本（供只持 PORTAL_PERF 的账号使用）。
 * 卡片自治加载、失败静默显空态，不拖垮门户主 summary。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type {
  MyPerfCycle,
  PageResult,
  PerfCycleQuery,
  PerfCycleRow,
  PerfStage,
  PerfSummary,
  PortalPerfTodo,
} from '../types/portal';

/** E1：员工绩效待办（待确认两态＋待评，含直达开窗条目） */
const perfTodos = async (): Promise<PortalPerfTodo> => {
  const resp = await farm2Request.submit('api/portal/me/perf-todos', RequestTypeEnum.post, null, {});
  return resp.data as PortalPerfTodo;
};

/** E2：我的非归档绩效周期（含五入口/公示布尔标志） */
const myPerfCycles = async (): Promise<MyPerfCycle[]> => {
  const resp = await farm2Request.submit('api/portal/me/perf-cycles', RequestTypeEnum.post, null, {});
  return (resp.data ?? []) as MyPerfCycle[];
};

/** E3：HR 绩效阶段分布六档（按周期数；恒六行，缺档为 0） */
const hrPerfStage = async (): Promise<PerfStage[]> => {
  const resp = await farm2Request.submit('api/portal/hr/perf-stage', RequestTypeEnum.post, null, {});
  return (resp.data ?? []) as PerfStage[];
};

/** E4：HR 进行中周期分页（环图下钻与"绩效考核"待办组共用） */
const hrPerfCycles = async (q: PerfCycleQuery): Promise<PageResult<PerfCycleRow>> => {
  const resp = await farm2Request.submit('api/portal/hr/perf-cycles', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<PerfCycleRow>;
};

/** E5：绩效视图驾驶舱汇总（KPI 七计数＋我的待办/周期＋阶段六档，一次装齐） */
const perfSummary = async (): Promise<PerfSummary> => {
  const resp = await farm2Request.submit('api/portal/perf/summary', RequestTypeEnum.post, null, {});
  return resp.data as PerfSummary;
};

/** E5 配套：PORTAL_PERF 门控版进行中周期分页（与 E4 同内核，环图下钻/周期列表卡使用） */
const perfCycles = async (q: PerfCycleQuery): Promise<PageResult<PerfCycleRow>> => {
  const resp = await farm2Request.submit('api/portal/perf/perf-cycles', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<PerfCycleRow>;
};

export default {
  perfTodos,
  myPerfCycles,
  hrPerfStage,
  hrPerfCycles,
  perfSummary,
  perfCycles,
};
