/**
 * 门户四个列表弹窗的数据服务。
 * POST api/portal/hr/roster | /todos | /instances | /contracts（PORTAL_HR 门控）。
 * 入参/返回严格对齐 types/portal.ts。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type {
  ContractQuery,
  ContractRow,
  FlowInstanceQuery,
  FlowInstanceRow,
  HrTodoQuery,
  HrTodoRow,
  PageResult,
  RosterQuery,
  RosterRow,
} from '../types/portal';

const roster = async (q: RosterQuery): Promise<PageResult<RosterRow>> => {
  const resp = await farm2Request.submit('api/portal/hr/roster', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<RosterRow>;
};

const todos = async (q: HrTodoQuery): Promise<PageResult<HrTodoRow>> => {
  const resp = await farm2Request.submit('api/portal/hr/todos', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<HrTodoRow>;
};

const instances = async (q: FlowInstanceQuery): Promise<PageResult<FlowInstanceRow>> => {
  const resp = await farm2Request.submit('api/portal/hr/instances', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<FlowInstanceRow>;
};

const contracts = async (q: ContractQuery): Promise<PageResult<ContractRow>> => {
  const resp = await farm2Request.submit('api/portal/hr/contracts', RequestTypeEnum.post, null, q);
  return resp.data as PageResult<ContractRow>;
};

export default { roster, todos, instances, contracts };
