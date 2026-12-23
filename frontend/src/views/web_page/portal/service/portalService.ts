/**
 * 门户聚合接口薄封装：/api/portal/{hr|me}/summary（F2 落地后走真实接口，区块组件零改动）。
 */
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { HrPortalSummary, MePortalSummary, TargetTreeNode } from '../types/portal';

const hrSummary = async (): Promise<HrPortalSummary> => {
  const resp = await farm2Request.submit('api/portal/hr/summary', RequestTypeEnum.post, null, {});
  return resp.data as HrPortalSummary;
};

const meSummary = async (): Promise<MePortalSummary> => {
  const resp = await farm2Request.submit('api/portal/me/summary', RequestTypeEnum.post, null, {});
  return resp.data as MePortalSummary;
};

/** HR 组织目标分解树（PORTAL_HR 门控，无入参；无目标时为空数组） */
const targetTree = async (): Promise<TargetTreeNode[]> => {
  const resp = await farm2Request.submit('api/portal/hr/target-tree', RequestTypeEnum.post, null, {});
  return (resp.data ?? []) as TargetTreeNode[];
};

export default { hrSummary, meSummary, targetTree };
