/**
 * 考勤查询共享类型与常量（与后端 hr_checkin_record / 契约 hrcheckinrecord.openapi.yaml 对齐）
 * <p>
 * 口径：一人一天一条。多班次打卡合并进同一行，状态只标注、不求和。
 */

/** 考勤日记录行（query 返回，大写键；渠道中文名后端已富化） */
export interface CheckinRow {
  ID: string;
  /** 来源渠道：WECOM / DINGTALK */
  SOURCE: string;
  /** 渠道中文名（后端富化） */
  SOURCENAME?: string;
  /** 第三方用户ID */
  EXUSERID: string;
  /** 第三方记录ID（钉钉 record_id，天级取当日首条；企微为空，仅作追溯） */
  EXRECORDID?: string;
  /** 本地员工登录名；未匹配员工填 NONE */
  USERKEY: string;
  /** 归属日期 yyyyMMdd */
  WORKDATE: string;
  /** 当日首次打卡时间 yyyyMMddHHmmss（可空） */
  CHECKINTIME?: string;
  /** 当日状态标签串，如：迟到,加班（逗号分隔，仅标注不求和） */
  DAYSTATUS?: string;
  /** 当日各次打卡 HH:mm，如：09:00,18:00（多班次合并） */
  PUNCHTIMES?: string;
  /** 当日打卡次数（展示用） */
  PUNCHCOUNT?: number;
  /** 打卡地点（当日去重合并） */
  LOCATION?: string;
  /** 打卡设备或 WiFi 名称（当日去重合并） */
  DEVICENAME?: string;
  /** 数据接收时间 yyyyMMddHHmmss */
  RECEIVETIME?: string;
  /** 第三方原始报文（当日流水 JSON 数组，参数 rawData.enable 可关） */
  RAWDATA?: string;
  CTIME?: string;
  /** 员工姓名（联查） */
  EMPNAME?: string;
  /** 员工登录名（联查） */
  EMPLOGINNAME?: string;
  /** 机构ID（联查） */
  ORGID?: string;
  /** 机构名（联查） */
  ORGNAME?: string;
}

/** 当日状态标签选项（与后端 DAYSTATUS 聚合标签一致；顺序即展示优先级） */
export const DAY_STATUS_OPTIONS = [
  { value: '旷工', label: '旷工', type: 'danger' },
  { value: '缺卡', label: '缺卡', type: 'danger' },
  { value: '迟到', label: '迟到', type: 'warning' },
  { value: '早退', label: '早退', type: 'warning' },
  { value: '外出', label: '外出', type: 'info' },
  { value: '请假', label: '请假', type: 'info' },
  { value: '出差', label: '出差', type: 'success' },
  { value: '加班', label: '加班', type: 'success' },
] as const;

/** 来源渠道选项（与后端 SOURCE 一致） */
export const SOURCE_OPTIONS = [
  { value: 'WECOM', label: '企业微信' },
  { value: 'DINGTALK', label: '钉钉' },
] as const;

/** 'NONE' 空值口径（与后端一致：未匹配到本地员工） */
export const NONE = 'NONE';

/** 单渠道同步摘要（/sync/state 返回的 CHANNELS 项） */
export interface SyncChannel {
  /** 渠道：WECOM / DINGTALK */
  SOURCE: string;
  /** 渠道中文名 */
  SOURCENAME: string;
  /** 渠道是否启用 */
  ENABLED: boolean;
  /** 机构数（同步范围含机构与人员时才返回） */
  ORGS?: number;
  /** 人员数（同步范围含机构与人员时才返回） */
  USERS?: number;
  /** 打卡流水条数（同步范围含考勤时才返回） */
  CHECKINS?: number;
  /** 跳过原因（渠道未启用） */
  SKIPPED?: string;
  /** 失败原因（单渠道隔离，不影响另一渠道） */
  ERROR?: string;
}

/**
 * 同步范围：
 * CHECKINS=仅考勤（页面「同步考勤」）/
 * ORGS_USERS=机构与人员（页面「同步人员」）/
 * ALL=机构+人员+打卡（每日定时任务）
 */
export type SyncScope = 'CHECKINS' | 'ORGS_USERS' | 'ALL';

/** 考勤同步状态（/sync 与 /sync/state 返回，大写键） */
export interface SyncState {
  /** 是否正在执行 */
  RUNNING: boolean;
  /** 触发方式：AUTO（定时）/ MANUAL（人工） */
  TRIGGER?: string;
  /** 操作者登录名（定时触发为 SYSTEM） */
  OPERATOR?: string;
  /** 开始时间 yyyyMMddHHmmss */
  STARTEDAT?: string;
  /** 结束时间 yyyyMMddHHmmss */
  FINISHEDAT?: string;
  /** 回溯天数 */
  WINDOWDAYS: number;
  /** 同步开关当前值（人工触发不受其限制） */
  SWITCHENABLED: boolean;
  /** 本轮同步范围：CHECKINS 仅考勤 / ORGS_USERS 机构与人员 / ALL 全量 */
  SCOPE?: SyncScope;
  /** 各渠道摘要 */
  CHANNELS: SyncChannel[];
}
