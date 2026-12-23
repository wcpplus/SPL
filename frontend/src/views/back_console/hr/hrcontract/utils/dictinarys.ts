/**
 * 合同台账格式化（字典翻译后端已做，这里只管状态 tag/日期/空值口径）
 */
import { EXPIRE_STATUS_OPTIONS, NONE } from './hrcontract';

/** yyyyMMdd → yyyy-MM-dd；NONE/空返回占位 */
const formatDay = (day?: string | null, noneText = '—'): string => {
  if (!day || day === NONE) {
    return noneText;
  }
  if (day.length === 8) {
    return day.slice(0, 4) + '-' + day.slice(4, 6) + '-' + day.slice(6, 8);
  }
  return day;
};

/** 状态档 → {label, type}（表格 tag 与筛选回显共用） */
const expireStatusTag = (code?: string | null): { label: string; type: string } => {
  const hit = EXPIRE_STATUS_OPTIONS.find(o => o.value === code);
  return hit ? { label: hit.label, type: hit.type } : { label: '—', type: 'info' };
};

/** 剩余天数展示（null=—） */
const formatDaysLeft = (days?: number | null): string => {
  return days === null || days === undefined ? '—' : String(days);
};

/** 今天 yyyyMMdd（表单默认值用） */
const today = (): string => {
  const d = new Date();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}${m}${day}`;
};

export default { formatDay, expireStatusTag, formatDaysLeft, today };
