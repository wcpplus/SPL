/**
 * 考勤查询格式化（字典翻译后端已做，这里只管日期时间、状态标签与空值口径）
 */
import { DAY_STATUS_OPTIONS, NONE } from './hrcheckinrecord';

/** yyyyMMdd → yyyy-MM-dd；空返回占位 */
const formatDay = (day?: string | null, noneText = '—'): string => {
  if (!day) {
    return noneText;
  }
  if (day.length === 8) {
    return day.slice(0, 4) + '-' + day.slice(4, 6) + '-' + day.slice(6, 8);
  }
  return day;
};

/** yyyyMMddHHmmss → yyyy-MM-dd HH:mm:ss；空返回占位 */
const formatDateTime = (value?: string | null, noneText = '—'): string => {
  if (!value) {
    return noneText;
  }
  if (value.length === 14) {
    return formatDay(value.slice(0, 8), noneText) + ' ' + value.slice(8, 10) + ':'
      + value.slice(10, 12) + ':' + value.slice(12, 14);
  }
  return value;
};

/**
 * 当日状态标签串 → tag 列表（表格/详情 tag 用）
 * <p>
 * 后端按固定顺序聚合为逗号串（如"迟到,加班"），这里按常量表补 type；
 * 未知标签回落 info，保证历史脏数据也能展示。
 */
const dayStatusTags = (status?: string | null): { label: string; type: string }[] => {
  if (!status) {
    return [];
  }
  return status.split(',')
    .map(s => s.trim())
    .filter(s => s.length > 0)
    .map((label) => {
      const hit = DAY_STATUS_OPTIONS.find(o => o.value === label);
      return { label, type: hit ? hit.type : 'info' };
    });
};

/** 未匹配到本地员工的占位展示（NONE → 未匹配员工） */
const formatUser = (userkey?: string | null): string => {
  if (!userkey || userkey === NONE) {
    return '未匹配员工';
  }
  return userkey;
};

export default { formatDay, formatDateTime, dayStatusTags, formatUser };
