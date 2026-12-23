import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/** 正式发布四闸只读视图；发布时服务端仍会在周期锁内重查。 */
export interface PublishGateView {
  cycleId: string;
  cstate: string;
  publishEnd: string | null;
  appealEnd: string | null;
  publishExpired: boolean;
  appealExpired: boolean;
  openAppealCount: number;
  pendingCount: number;
  assignedCount: number;
  handlingCount: number;
  appealGateOpen: boolean;
  timeAndAppealReady: boolean;
  resultComplete: boolean;
  completenessErrors: string[];
  readyToPublish: boolean;
  laterPublished: boolean;
  items: Array<{
    appealId: string;
    objname: string;
    astate: string;
    astateName: string;
    ctime: string;
    stayText: string;
  }>;
}

async function call<T>(url: string, type: RequestTypeEnum, body?: unknown): Promise<T> {
  const response = await farm2Request.submit(url, type, null, body, 0);
  return response.data as T;
}

export const publishApi = {
  gate: (cycleId: string) => call<PublishGateView>(
    `api/perfcycle/${encodeURIComponent(cycleId)}/publish-gate`, RequestTypeEnum.get),
  publish: (cycleId: string) => call<{ id: string }>(
    `api/perfcycle/${encodeURIComponent(cycleId)}/publish`, RequestTypeEnum.post),
  /** 独立强制口：只跳过双期限；原因由后端再次校验并写审计。 */
  forcePublish: (cycleId: string, reason: string) => call<{ id: string }>(
    `api/perfcycle/${encodeURIComponent(cycleId)}/force-publish`, RequestTypeEnum.post, { reason }),
};
