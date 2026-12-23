/**
 * 共评组运行时共填（F7-S3 刀7）前端类型、端点与纯函数。
 * 契约：docs/2-开发指南/api-contract/farm2-perf/perfshared.openapi.yaml
 *
 * 数据双通道（与环评评分窗 ticket+scheme 同构）：
 *  - GET /api/perfshared/{id}/view|admin-view：合并当前值/痕迹/附件/宇宙/动态行注册表/状态；
 *  - GET /api/perfetask/{id}/scheme|admin/{id}/scheme：指标结构面（值槽类型/选项/动态/佐证），
 *    该端点不挑组型（仅写端点拒 4 型），员工 087/管理员 093 点码可达，故零后端改动复用。
 *
 * 共评语义（N19/N20/N21）：全组共填一张 perf_shared_score 当前值表，本通道只写宇宙内值槽，
 * SHOWVALUEJSON 配置的槽位只读展示同张表的合并当前值；动态行注册表全通道共享，仅第一位单元可增删。
 */
import type { SlotVal } from '../../utils/perfslot';
import {
  STATIC_DYN, fmtDateTime14, genRowKey, slotValToRaw, toSlotVal,
  type AttachmentView, type EtaskRow, type SchemeGitem, type SchemeValue, type SchemeView,
} from './perfetask';

/** 共评四端点路径（etaskId 只走路径，请求体不重复携带） */
export const SHARED_API = {
  view: (id: string) => `api/perfshared/${id}/view`,
  adminView: (id: string) => `api/perfshared/${id}/admin-view`,
  save: (id: string) => `api/perfshared/${id}/save`,
  submit: (id: string) => `api/perfshared/${id}/submit`,
} as const;

/** 共评行判定（刀6 富化 FILLMODE 为准；GROUPTYPE=4 同义兜底） */
export function isSharedEtask(row: EtaskRow): boolean {
  return row.FILLMODE === 'shared' || row.GROUPTYPE === '4';
}

/** 评价类叶组标签语义：eval=环评（2）、shared=共评（4）；组注销等异常数据返 null 由宿主显占位 */
export type GroupTypeKind = 'eval' | 'shared';

export function groupTypeKind(row: EtaskRow): GroupTypeKind | null {
  if (isSharedEtask(row)) {
    return 'shared';
  }
  if (row.GROUPTYPE === '2') {
    return 'eval';
  }
  return null;
}

/*--------------------------------- 共填视图（GET 响应，实体 JSON 小驼峰） ---------------------------------*/

/** 值槽级最后修改痕迹（MODJSON 单条） */
export interface SharedModMark {
  unitId: string;
  loginname: string;
  name?: string | null;
  /** yyyyMMddHHmmss */
  time: string;
  /** F7-S4 槽级来源：manual 人工（旧数据无此字段时读取侧兜底人工）/ system 系统提取 */
  source?: 'manual' | 'system' | string;
  /** 系统槽的来源数据池行 ID（仅 source=system） */
  srcIds?: string[] | null;
}

/** F7-S4：槽是否系统提取来源（无 source 字段的历史痕迹兜底为人工） */
export const isSystemMark = (mark: SharedModMark | undefined | null): boolean =>
  mark?.source === 'system';

/** 单条共评行视图（perf_shared_score） */
export interface SharedRowView {
  /** 共评行 ID（附件归属锚） */
  id: string;
  /** 静态=NONE，动态=perf_dynitem.ID */
  dynId: string;
  /** valuekey→当前值（附件槽=文件 ID 字符串数组） */
  values: Record<string, unknown>;
  /** 1=该行定格 */
  frozen: string;
  /** valuekey→最后修改痕迹，无记录的槽不出键 */
  mod?: Record<string, SharedModMark> | null;
  /** valuekey→附件元数据清单，无附件行为 null */
  fileMetas?: Record<string, AttachmentView[]> | null;
}

export interface SharedItemView {
  gitemId: string;
  indkey: string;
  rows: SharedRowView[];
}

/** 动态行注册表视图（perf_dynitem 组级共享正式行） */
export interface SharedDynRowView {
  id: string;
  indkey: string;
  sortcode?: number | null;
  /** 共评模式恒空，业务值在共评行 */
  valuesjson?: string | null;
}

/** GET view/admin-view 响应 data */
export interface SharedView {
  etaskId: string;
  cycleId: string;
  sheetId: string;
  /** 被评人登录名（后端富化）：人物横幅取头像用，不参与任何写闸 */
  objkey?: string | null;
  groupId: string;
  /** 当前评价人通道（单元）ID */
  unitId: string;
  unitName?: string | null;
  /** 1待评/2已交/4已关 */
  tstate: string;
  /** 1待开/2已开/3已关，无窗行为 null */
  wstate?: string | null;
  submittime?: string | null;
  /** 重开特许标记 1=关窗后仍可交票 */
  reopenflag?: string | null;
  /** 本组共评行任一定格即为 true */
  frozen: boolean;
  /** 非待评态只读（2/4 历史回看，N16） */
  readonly: boolean;
  /** 当前通道是否可增删动态行（仅组内 SORTCODE 第一位单元） */
  canManageDyn: boolean;
  /**
   * 本通道填写宇宙 gitemId→可写 valuekey 集（三态）：
   * 整体 null/缺 gitemId 键=该挂接全值可评；空数组=只看不填；非空=白名单。
   */
  universe?: Record<string, string[]> | null;
  /** 只读展示槽 gitemId→只读 valuekey 集（SHOWVALUEJSON） */
  showValues?: Record<string, string[]> | null;
  /** 有共评行的挂接才出项（无行挂接靠 scheme.gitems 补结构） */
  items: SharedItemView[];
  /** 动态行注册表（全通道可见） */
  dynRows: SharedDynRowView[];
}

/*--------------------------------- 写入载荷（POST save/submit） ---------------------------------*/

export interface SharedSaveRow {
  /** 静态恒 NONE；已存动态行=真实 ID；新建行留空走 rowKey */
  dynId?: string | null;
  /** 新建动态行客户端临时键，须被 dynOps.added 与本行同时引用 */
  rowKey?: string | null;
  /** valuekey→原始值；显式 null/空白/空数组=清槽（只放本通道可写槽，越权服务端 fail-closed） */
  values: Record<string, string | number | string[] | null>;
}

export interface SharedSaveItem {
  gitemId: string;
  indkey: string;
  rows: SharedSaveRow[];
}

export interface SharedDynOps {
  /** 新增动态行 rowKey 列表（服务端出生即正式行） */
  added?: string[] | null;
  /** 待删动态行真实 ID 列表（级联删共评当前值+整销附件） */
  deletedIds?: string[] | null;
}

export interface SharedSaveDto {
  items: SharedSaveItem[];
  /** 无增删时传 null；非第一位单元传非空被服务端硬拒 */
  dynOps?: SharedDynOps | null;
}

/*--------------------------------- 宇宙三态纯函数 ---------------------------------*/

/**
 * 本通道对某挂接的可写槽集合：
 * undefined=全可评（universe 整体 null 或缺 gitemId 键）；空 Set=只看不填；非空=白名单。
 */
export function writableSlotSet(view: SharedView, gitemId: string): Set<string> | undefined {
  const universe = view.universe;
  if (!universe || !Object.prototype.hasOwnProperty.call(universe, gitemId)) {
    return undefined;
  }
  return new Set(universe[gitemId] ?? []);
}

/** 值槽是否可写（三态归一两问） */
export function isWritableSlot(view: SharedView, gitemId: string, valuekey: string): boolean {
  const allowed = writableSlotSet(view, gitemId);
  return allowed === undefined || allowed.has(valuekey);
}

/**
 * 只读展示槽：在 SHOWVALUEJSON 内且不在本通道可写范围。
 * 可写与展示重叠时可写优先、不重复灰显（同试算共评录入体口径）。
 */
export function isShowOnlySlot(view: SharedView, gitemId: string, valuekey: string): boolean {
  if (isWritableSlot(view, gitemId, valuekey)) {
    return false;
  }
  const keys = view.showValues?.[gitemId];
  return !!keys && keys.includes(valuekey);
}

/**
 * 本通道对某挂接是否有任何槽位权限（与试算体 channelGitemVisible 同构）：
 * 宇宙缺键=全可评（保留）；可写白名单非空=保留；空集（只看不填）仅当存在只读展示槽才保留；
 * 两者皆无=无槽位权限，整卡隐藏，避免出现"（本通道对此指标无槽位权限）"空卡。
 */
export function channelGitemVisible(view: SharedView, gitem: SchemeGitem): boolean {
  const writable = writableSlotSet(view, gitem.gitemId);
  if (writable === undefined) {
    return true; //缺键=全可评
  }
  if (writable.size > 0) {
    return true;
  }
  return gitem.values.some((v) => isShowOnlySlot(view, gitem.gitemId, v.valuekey));
}

/*--------------------------------- 窗内草稿模型与装配 ---------------------------------*/

/** 单挂接窗内草稿：行载体 + 平行 dynId/rowKey（静态恒长 1；动态随注册表+本地新增） */
export interface SharedGitemDraft {
  gitem: SchemeGitem;
  /** 每行 valuekey→三槽值（合并当前值播种，可写槽编辑它、展示槽只读回显走 view） */
  rows: Array<Record<string, SlotVal>>;
  /** 与 rows 平行：静态 'NONE'；已存动态行=真实 dynitem ID；本地新增行='' */
  dynIds: string[];
  /** 与 rows 平行：客户端临时行键（仅新增行在保存时被引用） */
  rowKeys: string[];
}

/** 共评行值 raw → 三槽草稿（复用环评同尺 toSlotVal；空值不占槽） */
function seedRow(slot: Record<string, SlotVal>, values: Record<string, unknown>, g: SchemeGitem): void {
  for (const def of g.values) {
    const sv = toSlotVal(values[def.valuekey], def.valuetype);
    if (sv) {
      slot[def.valuekey] = sv;
    }
  }
}

/**
 * 视图×结构面 → 窗内草稿。
 * 静态指标恒一行 NONE；动态指标以注册表（view.dynRows，位次序）为准建行，
 * 共评当前值按 dynId 对齐播种；零行时第一位评价人（canManageDyn，行增删权属其所有）
 * 自动补一条本地空行，与环评窗"打开即有一行可填"对齐；其他通道无权建行，零行保持空数组。
 * 空本地行在保存时由 buildSharedSaveDto 过滤不落库，N20 零行不卡提交语义不变。
 */
export function buildSharedDrafts(scheme: SchemeView, view: SharedView): SharedGitemDraft[] {
  //F7-S4：先过滤本通道无任何槽位权限（不可写也不可读）的挂接，避免渲染"无槽位权限"空卡
  return scheme.gitems.filter((g) => channelGitemVisible(view, g)).map((g) => {
    const item = view.items.find((it) => it.gitemId === g.gitemId);
    if (g.dynamicadd !== '1') {
      const rows: Array<Record<string, SlotVal>> = [{}];
      const staticRow = item?.rows.find((r) => r.dynId === STATIC_DYN) ?? item?.rows[0];
      if (staticRow) {
        seedRow(rows[0], staticRow.values, g);
      }
      return { gitem: g, rows, dynIds: [STATIC_DYN], rowKeys: [genRowKey()] };
    }
    const registry = view.dynRows
      .filter((d) => d.indkey === g.indkey)
      .slice()
      .sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0));
    const rows: Array<Record<string, SlotVal>> = [];
    const dynIds: string[] = [];
    const rowKeys: string[] = [];
    for (const reg of registry) {
      const slot: Record<string, SlotVal> = {};
      const sharedRow = item?.rows.find((r) => r.dynId === reg.id);
      if (sharedRow) {
        seedRow(slot, sharedRow.values, g);
      }
      rows.push(slot);
      dynIds.push(reg.id);
      rowKeys.push(genRowKey());
    }
    //第一位评价人且注册表零行：补一条本地空行（dynId=''），对齐环评开窗即有一行
    if (view.canManageDyn && rows.length === 0) {
      rows.push({});
      dynIds.push('');
      rowKeys.push(genRowKey());
    }
    return { gitem: g, rows, dynIds, rowKeys };
  });
}

/**
 * 组装共填保存/提交载荷。
 *  - 只放本通道可写槽（宇宙白名单过滤，越权槽根本不出请求）；空槽显式给 null=清槽，
 *    服务端 diff 无变化自动空转（N1）；
 *  - 全空的本地新增行不落库（同环评窗纪律，免注册表空行垃圾），其 rowKey 不进 dynOps.added；
 *  - 静态指标恒发 NONE 单行；动态已存行带真实 dynId，新增行带 rowKey；
 *  - 会话内删除的已存动态行 ID 进 deletedIds。
 */
export function buildSharedSaveDto(
  view: SharedView,
  drafts: SharedGitemDraft[],
  deletedDynIds: string[],
): SharedSaveDto {
  const items: SharedSaveItem[] = [];
  const added: string[] = [];
  for (const d of drafts) {
    const allowed = writableSlotSet(view, d.gitem.gitemId);
    const defs = d.gitem.values.filter((v) => allowed === undefined || allowed.has(v.valuekey));
    if (defs.length === 0) {
      continue; //本通道对该挂接只看不填，不发项
    }
    const rows: SharedSaveRow[] = [];
    d.dynIds.forEach((dynId, ri) => {
      const values: Record<string, string | number | string[] | null> = {};
      let hasValue = false;
      for (const def of defs) {
        const raw = slotValToRaw(d.rows[ri]?.[def.valuekey], def.valuetype);
        values[def.valuekey] = raw;
        if (raw !== null && raw !== undefined) {
          hasValue = true;
        }
      }
      if (!dynId && !hasValue) {
        return; //全空本地新增行不落库
      }
      if (dynId) {
        rows.push({ dynId, values });
      } else {
        rows.push({ rowKey: d.rowKeys[ri], values });
        added.push(d.rowKeys[ri]);
      }
    });
    if (rows.length > 0) {
      items.push({ gitemId: d.gitem.gitemId, indkey: d.gitem.indkey || '', rows });
    }
  }
  const hasOps = added.length > 0 || deletedDynIds.length > 0;
  return {
    items,
    dynOps: hasOps ? { added: added.length ? added : null, deletedIds: deletedDynIds.length ? deletedDynIds : null } : null,
  };
}

/*--------------------------------- 展示辅助 ---------------------------------*/

/** 最后修改痕迹人话：姓名（兜底登录名）+ 可读时间；无痕迹返 '' */
export function modMarkText(mark: SharedModMark | undefined | null): string {
  if (!mark) {
    return '';
  }
  const who = mark.name || mark.loginname;
  const time = fmtDateTime14(mark.time);
  return time ? `${who} · ${time}` : who;
}

/** 共填提交本地必填口径（与服务端 N20 一把尺）：本通道可写、非佐证、数字(3)/单选(11)才必填 */
export function isSharedRequiredSlot(view: SharedView, gitemId: string, def: SchemeValue): boolean {
  if (def.assist || (def.valuetype !== '3' && def.valuetype !== '11')) {
    return false;
  }
  return isWritableSlot(view, gitemId, def.valuekey);
}
