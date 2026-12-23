import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/** P6-3 小驼峰正式 DTO；契约=docs/2-开发指南/api-contract/farm2-perf/perfanalysis.openapi.yaml。 */
export interface AnalysisOverview {
  cycleId: string;
  cycleName: string;
  projectId: string;
  projectName: string;
  beginDate: string;
  endDate: string;
  publishTime: string;
  noGrade: boolean;
  participantCount: number;
  scoreCount: number;
  specialCount: number;
  gradedCount: number | null;
  averageScore: number | null;
  previousCycleId: string | null;
  previousCycleName: string | null;
  previousParticipantCount: number | null;
  participantDelta: number | null;
  previousAverageScore: number | null;
  averageScoreDelta: number | null;
  calibrationParticipantCount: number | null;
  changeCount: number | null;
  upCount: number | null;
  downCount: number | null;
  enterGradeCount: number | null;
  exitGradeCount: number | null;
  unchangedCount: number | null;
}

export interface AnalysisGrade {
  key: string;
  name: string;
  sort: number;
}

export interface AnalysisCell {
  gradeKey: string;
  count: number;
  denominator: number;
  /** 0~100；分母为零时为 null。 */
  percentage: number | null;
}

export interface AnalysisDistributionRow {
  segmentKey: string;
  segmentName: string | null;
  participantCount: number;
  gradedCount: number;
  ungradedCount: number;
  cells: AnalysisCell[];
}

export interface AnalysisSegment {
  key: string;
  name: string;
}

export interface AnalysisDistribution {
  cycleId: string;
  noGrade: boolean;
  segmentKey: string | null;
  segments: AnalysisSegment[];
  /** 以下为全场状态，不随段筛选改变。 */
  specialCount: number;
  ungroupedCount: number;
  grades: AnalysisGrade[];
  rows: AnalysisDistributionRow[];
  totals: AnalysisDistributionRow | null;
}

export interface DistributionDrillQuery {
  drillType: 'DISTRIBUTION';
  segmentKey?: string;
  gradeKeys?: string[];
  page: number;
  pageSize: number;
}

export type AnalysisAdjustmentScope = 'FULL' | 'CALIBRATION' | 'APPEAL';
export type AnalysisMoveDirection = 'UP' | 'DOWN' | 'ENTER_GRADE' | 'EXIT_GRADE' | 'UNCHANGED';

export interface AnalysisAdjustmentGrade {
  key: string | null;
  name: string;
  ungraded: boolean;
}

export interface AnalysisAdjustmentCell {
  to: AnalysisAdjustmentGrade;
  count: number;
  percentage: number | null;
  direction: AnalysisMoveDirection;
}

export interface AnalysisAdjustmentRow {
  from: AnalysisAdjustmentGrade;
  totalCount: number;
  cells: AnalysisAdjustmentCell[];
}

export interface AnalysisAdjustmentView {
  scope: AnalysisAdjustmentScope;
  participantCount: number;
  changeCount: number;
  upCount: number;
  downCount: number;
  enterGradeCount: number;
  exitGradeCount: number;
  unchangedCount: number;
  columns: AnalysisAdjustmentGrade[];
  rows: AnalysisAdjustmentRow[];
}

export interface AnalysisAdjustment {
  cycleId: string;
  noGrade: boolean;
  participantCount: number;
  specialCount: number;
  full: AnalysisAdjustmentView;
  calibration: AnalysisAdjustmentView;
  appeal: AnalysisAdjustmentView;
}

export interface CalibrationDrillQuery {
  drillType: 'CALIBRATION';
  scope: AnalysisAdjustmentScope;
  direction?: AnalysisMoveDirection;
  fromGrade?: string;
  toGrade?: string;
  fromUngraded?: boolean;
  toUngraded?: boolean;
  page: number;
  pageSize: number;
}

export interface TrendDrillQuery {
  drillType: 'TREND';
  targetCycleId: string;
  page: number;
  pageSize: number;
}

export type AnalysisDrillQuery = DistributionDrillQuery | CalibrationDrillQuery | TrendDrillQuery;
export type DistributionPersonQuery = Omit<DistributionDrillQuery, 'page' | 'pageSize'>;
export type AdjustmentPersonQuery = Omit<CalibrationDrillQuery, 'page' | 'pageSize'>;
export type TrendPersonQuery = Omit<TrendDrillQuery, 'page' | 'pageSize'>;
export type AnalysisPersonQuery = DistributionPersonQuery | AdjustmentPersonQuery | TrendPersonQuery;

export interface AnalysisTrendGrade {
  key: string;
  name: string;
  sort: number;
}

export interface AnalysisTrendGradeValue extends AnalysisTrendGrade {
  count: number;
  percentage: number | null;
  /** 同 key 在本周期的冻结名称与最新周期名称不一致=true，按 key 仍是同一维度，只提示不阻断 */
  renamed: boolean;
}

export interface AnalysisTrendCycle {
  cycleId: string;
  cycleName: string;
  beginDate: string;
  endDate: string;
  publishTime: string;
  current: boolean;
  noGrade: boolean;
  participantCount: number;
  gradedCount: number | null;
  scoreCount: number;
  specialCount: number;
  averageScore: number | null;
  participantDelta: number | null;
  averageScoreDelta: number | null;
  grades: AnalysisTrendGradeValue[];
}

export interface AnalysisTrend {
  cycleId: string;
  projectId: string;
  projectName: string;
  comparable: boolean;
  structureMessage: string;
  structureGrades: AnalysisTrendGrade[];
  cycles: AnalysisTrendCycle[];
}

export interface AnalysisResultPoint {
  totalScore: number | null;
  grade: string | null;
  gradeName: string | null;
  rankNo: number | null;
  rosterSize: number | null;
  segmentKey: string | null;
  segmentName: string | null;
}

export interface AnalysisPerson {
  sheetId: string;
  name: string;
  orgId: string;
  orgName: string;
  postId: string | null;
  postName: string | null;
  totalScore: number | null;
  grade: string | null;
  gradeName: string | null;
  special: boolean;
  rankNo: number | null;
  rosterSize: number | null;
  segmentKey: string | null;
  segmentName: string | null;
  baseline?: AnalysisResultPoint | null;
  afterCalibration?: AnalysisResultPoint | null;
  finalResult?: AnalysisResultPoint | null;
  calibrationImpactType?: number | null;
  appealImpactType?: number | null;
  adjustmentDirection?: AnalysisMoveDirection | null;
}

export interface AnalysisDrillResult {
  records: AnalysisPerson[];
  total: number;
  page: number;
  pageSize: number;
  cycleId?: string | null;
  cycleName?: string | null;
  beginDate?: string | null;
  endDate?: string | null;
  publishTime?: string | null;
}

/** 用户详情「绩效考核」tab：单方案分组（点/标尺与本人结果窗同构，复用其类型） */
export interface PersonHistoryGroup {
  projectId: string | null;
  projectName: string;
  points: import('./perfresult').MineHistoryPoint[];
  gradeScale: import('./perfresult').MineGradeScaleItem[];
}
export interface PersonHistoryView {
  targetName: string | null;
  groups: PersonHistoryGroup[];
}

const API = 'api/perfanal';
async function call<T>(url: string, type: RequestTypeEnum, body?: unknown): Promise<T> {
  const response = await farm2Request.submit(url, type, null, body, 0);
  return response.data as T;
}

export const perfcycleAnalysisApi = {
  overview(cycleId: string) {
    return call<AnalysisOverview>(`${API}/cycle/${encodeURIComponent(cycleId)}/overview`, RequestTypeEnum.get);
  },
  distribution(cycleId: string, segmentKey?: string) {
    const params = new URLSearchParams();
    if (segmentKey) params.set('segmentKey', segmentKey);
    const query = params.toString();
    return call<AnalysisDistribution>(
      `${API}/cycle/${encodeURIComponent(cycleId)}/distribution${query ? `?${query}` : ''}`, RequestTypeEnum.get);
  },
  distributionPeople(cycleId: string, query: DistributionDrillQuery) {
    return call<AnalysisDrillResult>(
      `${API}/cycle/${encodeURIComponent(cycleId)}/drill/query`, RequestTypeEnum.post, query);
  },
  adjustment(cycleId: string) {
    return call<AnalysisAdjustment>(`${API}/cycle/${encodeURIComponent(cycleId)}/calibration`, RequestTypeEnum.get);
  },
  adjustmentPeople(cycleId: string, query: CalibrationDrillQuery) {
    return call<AnalysisDrillResult>(
      `${API}/cycle/${encodeURIComponent(cycleId)}/drill/query`, RequestTypeEnum.post, query);
  },
  trend(cycleId: string) {
    return call<AnalysisTrend>(`${API}/cycle/${encodeURIComponent(cycleId)}/trend`, RequestTypeEnum.get);
  },
  trendPeople(cycleId: string, query: TrendDrillQuery) {
    return call<AnalysisDrillResult>(
      `${API}/cycle/${encodeURIComponent(cycleId)}/drill/query`, RequestTypeEnum.post, query);
  },
  /** 人员历次结果（按方案分组）；本人零门槛，他人由后端按 perfAnalysis.view 硬闸 */
  personHistory(loginname: string) {
    return call<PersonHistoryView>(
      `${API}/person/history?loginname=${encodeURIComponent(loginname)}`, RequestTypeEnum.get);
  },
  /** 按考核表查他人完整结果（钻取人员明细姓名链接，须 perfAnalysis.view），与 perfresult/mine 同构 */
  sheetResult(sheetId: string) {
    return call<import('../utils/perfresult').MineResultView>(
      `${API}/sheet/result?sheetId=${encodeURIComponent(sheetId)}`, RequestTypeEnum.get);
  },
  /** 按考核表查该人员同方案历次走势（他人结果窗折线图，与 perfresult/history 同构，须 147） */
  sheetHistory(sheetId: string) {
    return call<import('../utils/perfresult').MineHistoryView>(
      `${API}/sheet/history?sheetId=${encodeURIComponent(sheetId)}`, RequestTypeEnum.get);
  },
};

export function fmtAnalysisScore(value: number | null | undefined): string {
  return value == null || !Number.isFinite(Number(value)) ? '—' : Number(value).toFixed(1);
}

export function fmtAnalysisPercent(value: number | null | undefined): string {
  return value == null || !Number.isFinite(Number(value)) ? '—' : `${Number(value).toFixed(1)}%`;
}

export function fmtAnalysisDelta(value: number | null | undefined, unit = ''): string {
  if (value == null || !Number.isFinite(Number(value))) return '—';
  const numeric = Number(value);
  const text = Number.isInteger(numeric) ? String(Math.abs(numeric)) : Math.abs(numeric).toFixed(1);
  return numeric === 0 ? `0${unit}` : `${numeric > 0 ? '+' : '−'}${text}${unit}`;
}

export function fmtAnalysisTime(value: string | null | undefined): string {
  if (!value || value.length !== 14) return value || '—';
  return `${value.slice(0, 4)}-${value.slice(4, 6)}-${value.slice(6, 8)} `
    + `${value.slice(8, 10)}:${value.slice(10, 12)}:${value.slice(12, 14)}`;
}
