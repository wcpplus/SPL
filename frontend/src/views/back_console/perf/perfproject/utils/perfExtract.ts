//--------------------------------------------------------------------------------------------------
//试算模拟取数公共件（F7-S4 共评体首发；环评体 7 型自动提取卡接入后两体共用）：
//只放与组件状态无关的纯逻辑——日期范围、类型定义、零行策略人话、/perftdata/extract 调用；
//各录入体自己的响应式状态（草稿/状态标记/诊断缓存）仍留在各自体内，杜绝两处复制漏改。
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

export type RangeKey = 'week' | 'month' | 'year' | 'all' | 'custom';

export interface ExtractRange {
  key: RangeKey;
  /**yyyyMMdd*/
  begin: string;
  end: string;
}

/**槽元数据（池行数/默认值标记）*/
export interface SlotMeta {
  srcCount: number;
  defaultValue: boolean;
}

/**取数诊断（对齐后端 PerfTdataExtractResult.SlotDiag），取不到数时据此定位原因*/
export interface SlotDiag {
  regNames: string[];
  regKeys: string[];
  subjectTypes: string[];
  subjectKeys: string[];
  aggr: string;
  missing: string;
  poolRowCount: number;
}

/**取数回包单挂接形状（仅声明前端用到的字段）*/
export interface ExtractRespItem {
  gitemId: string;
  indkey: string;
  state: 'collected' | 'blocked';
  slots: Record<string, { value: unknown; srcCount: number; defaultValue: boolean }>;
  diagnostics?: Record<string, SlotDiag>;
}

/**api/perftdata/extract 回包 data 形状*/
export interface ExtractRespData {
  unitId?: string;
  /**整单元 skip（零行+跳过策略；共评 7 型定义层已禁，环评试算可能出现）*/
  skipped?: boolean;
  items?: ExtractRespItem[];
}

export const RANGE_OPTIONS: { value: RangeKey; label: string }[] = [
  { value: 'week', label: '近一周' },
  { value: 'month', label: '近一月' },
  { value: 'year', label: '近一年' },
  { value: 'all', label: '所有' },
  { value: 'custom', label: '自定义' },
];

/**零行策略人话（试算诊断用，短文案）*/
export const MISSING_TEXT: Record<string, string> = {
  block: '拦住（缺采）',
  defval: '给默认值',
  skip: '跳过（不计分）',
};

/**yyyyMMdd 格式化（原生 Date，避免给试算体引 dayjs）*/
export function fmtYmd(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}${m}${day}`;
}

/**默认范围=近一月（与共评体首发口径一致）*/
export function defaultRange(): ExtractRange {
  return { key: 'month', begin: fmtYmd(new Date(Date.now() - 30 * 86400_000)), end: fmtYmd(new Date()) };
}

/**快捷枚举换算日期边界（custom 只改 key 不动边界，日期由日期选择器回填）*/
export function applyRangeKey(range: ExtractRange, key: RangeKey): void {
  range.key = key;
  if (key === 'custom') {
    return;
  }
  const today = new Date();
  range.end = fmtYmd(today);
  const days = key === 'week' ? 7 : key === 'month' ? 30 : key === 'year' ? 365 : 0;
  range.begin = key === 'all' ? '19000101' : fmtYmd(new Date(Date.now() - days * 86400_000));
}

/**调试算取数端点（不落库）：与生产运行期共用 ExtractionValueCollector 口径，结果只回传不写库*/
export async function fetchExtract(
  unitId: string,
  objkey: string,
  range: ExtractRange,
): Promise<ExtractRespData> {
  const resp = await farm2Request.submit('api/perftdata/extract', RequestTypeEnum.post, undefined, {
    unitId,
    objkey,
    beginDate: range.begin,
    endDate: range.end,
  }) as { data?: ExtractRespData };
  return resp.data || {};
}
