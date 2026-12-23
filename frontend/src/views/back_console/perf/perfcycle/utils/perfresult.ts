import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type {
  CalibrationDynRow, CalibrationResultSnapshot, CalibrationScheme,
  CalibrationScoreRow, CalibrationSharedRow,
} from './perfcalibration';

/** 本人考核结果点码 126（R2c 随 SQL 种子授 ROLE-EMP） */

/**
 * 本人结果白名单视图（顶层键集合与后端单测钉死；无 objkey/coef/origrade）。
 * scheme/result/行结构与校准「结果依据」同源，直接复用校准类型。
 */
export interface MineResultView {
  cycleId: string;
  cycleName: string;
  cstate: string;
  beginDate?: string | null;
  endDate?: string | null;
  publishEnd?: string | null;
  appealEnd?: string | null;
  sheetId: string;
  objname: string;
  orgname?: string | null;
  sstate: string;
  exempttype?: string | null;
  inPublicList: boolean;
  noGrade: boolean;
  totalscore?: number | null;
  grade?: string | null;
  gradeName?: string | null;
  rankNo?: number | null;
  rosterSize?: number | null;
  resigned: boolean;
  expectedReason?: string | null;
  resultRev?: number | null;
  /** 当前结果是否由申诉办结重算而来（锚点版本 SOURCE=2） */
  appealAdjusted?: boolean;
  /** 申诉办结版本时刻 yyyyMMddHHmmss（appealAdjusted=true 时有值） */
  appealAdjustedTime?: string | null;
  scheme: CalibrationScheme;
  input: Record<string, unknown>;
  result: CalibrationResultSnapshot;
  scoreRows: CalibrationScoreRow[];
  sharedRows: CalibrationSharedRow[];
  dynRows: CalibrationDynRow[];
  fileMetas: Record<string, unknown>;
}

/**
 * 本人历次考核结果单点（GET /api/perfresult/history 的 points 元素，点码 149）。
 * 成绩为发布落库值而非实时重算；含已归档周期（archived=true）。
 */
export interface MineHistoryPoint {
  cycleId: string;
  cycleName: string;
  cstate: string;
  archived: boolean;
  beginDate?: string | null;
  endDate?: string | null;
  sheetId: string;
  totalscore: number | null;
  grade?: string | null;
  gradeName?: string | null;
  rankNo?: number | null;
  special: boolean;
}

/** 统一等次标尺单项（源自最新周期冻结字典，sort=1 为最高档） */
export interface MineGradeScaleItem {
  key: string;
  name: string;
  color?: string | null;
  sort: number;
}

/** 本人历次结果视图：成绩序列＋统一等次标尺（标尺为空=不定档，只画分数线） */
export interface MineHistoryView {
  points: MineHistoryPoint[];
  gradeScale: MineGradeScaleItem[];
}

const API = 'api/perfresult';
async function call<T>(url: string, type: RequestTypeEnum): Promise<T> {
  const response = await farm2Request.submit(url, type, null, null, 0);
  return response.data as T;
}

export const resultApi = {
  mine: (cycleId: string) =>
    call<MineResultView>(`${API}/mine?cycleId=${encodeURIComponent(cycleId)}`, RequestTypeEnum.get),
  /** 本人历次结果视图（无参，登录人由后端从安全上下文取；失败由调用方做故障隔离） */
  history: () => call<MineHistoryView>(`${API}/history`, RequestTypeEnum.get),
};
