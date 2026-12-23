/**
 * 结果工作台纯逻辑层（P5-R3c 零行为重构第一步）。
 *
 * 从 perfcalibration_edit_win.vue 抽出的无响应式依赖纯函数与类型：
 * 草稿装配（buildDrafts）、任务卡收尾排序、锁行镜像计算、提交报文装配、预览指纹。
 * 校准窗与将来的申诉处理窗共用同一套任务/行模型，差异（接口、系数、状态判定）留在各自外壳。
 */
import type {
  CalibrationDynAdd,
  CalibrationGitem,
  CalibrationPreview,
  CalibrationRequest,
  CalibrationSheetView,
  CalibrationUnit,
  CalibrationValueDef,
  RawValues,
} from '../perfcycle/utils/perfcalibration';
import { genRowKey } from '../perfetask/utils/perfetask';

export type ChannelKind = 'score' | 'shared' | 'dyn';

export interface Channel {
  /** 跨指标稳定的任务键；同一评价任务下的指标据此归到左侧同一张卡片。 */
  taskKey: string;
  kind: ChannelKind;
  label: string;
  templateId: string;
  readOnly: boolean;
  unitId?: string;
}

export interface DraftRow {
  key: string;
  dynId: string;
  rowKey?: string;
  sortcode: number;
  /** 与原评价表单一致：dynitem 行值兜底，当前任务 score/shared 值优先。 */
  values: RawValues;
  /** 当前任务自己的 score/shared 行 ID；新增行或未关联行定义时为空。 */
  rowId: string;
}

export interface ItemDraft {
  gitem: CalibrationGitem;
  channel: Channel;
  /** 只装当前任务的行，绝不合并其他评价人的 DYNID。 */
  rows: DraftRow[];
  /**
   * 共填通道可写值槽白名单：null=全可评（宇宙缺省），Set=仅集合内可写。
   * 评分任务恒为 null；共填任务严格对齐评价期 RATABLEJSON 三态。
   */
  writableValueKeys: Set<string> | null;
  /** 共填通道只读展示槽（SHOWVALUEJSON 命中且不可写）；评分任务恒空集。 */
  showOnlyValueKeys: Set<string>;
}

export interface TaskDraft {
  key: string;
  groupId: string;
  groupName: string;
  /** 评价组设计排序号，缺省沉底；同组再比单元排序号 */
  groupSort: number;
  /** 评分任务有评价单元；共填/未关联动态行任务无单元 */
  unitId?: string;
  unitName?: string;
  unitSort: number;
  /** 同组同单元多张卡（匿名多评价人）时的区分后缀，如“匿名通道2” */
  disambig?: string;
  kind: ChannelKind;
  /** 最终卡片标题，buildDrafts 收尾时按“组名 · 单元名”统一生成 */
  title: string;
  readOnly: boolean;
  /** 共填通道是否组内第一通道（动态行增删权属其所有，对齐评价期 canManageDyn） */
  firstChannel?: boolean;
  /** 共填通道宇宙 gitemId→可写 vkey 集；null=整通道全可评三态 */
  channelUniverse?: Record<string, string[]> | null;
  /** 共填通道只读展示槽 gitemId→vkey 集 */
  channelShowValues?: Record<string, string[]>;
  items: ItemDraft[];
}

export interface EchoGroup {
  /** 回显源单元名；公共组件以此作为灰文来源标识并原样回传给 echoTextOf/echo-value 插槽 */
  unitName: string;
  evaltype?: string | null;
  values: CalibrationValueDef[];
}

/** 排序号缺省时沉底，保证缺号数据也有稳定顺序 */
export const SORT_FALLBACK = Number.MAX_SAFE_INTEGER;
export const KIND_RANK: Record<ChannelKind, number> = { score: 0, shared: 1, dyn: 2 };

export function buildDrafts(data: CalibrationSheetView): TaskDraft[] {
  const result: TaskDraft[] = [];
  const taskByKey = new Map<string, TaskDraft>();
  const itemByKey = new Map<string, ItemDraft>();
  const gitemByKey = new Map((data.scheme.gitems ?? []).map((gitem) =>
    [`${gitem.groupId}|${gitem.indkey}`, gitem]));
  const groupMeta = new Map((data.scheme.groups ?? []).map((group) => [group.id, group]));
  const unitMeta = new Map((data.scheme.units ?? []).map((unit) => [unit.id, unit]));
  const dynById = new Map(data.dynRows.map((row) => [row.id, row]));
  const referencedDynIds = new Set<string>();

  const ensureTask = (key: string, groupId: string, kind: ChannelKind,
    extra: { unitId?: string; unitName?: string; disambig?: string; readOnly: boolean }): TaskDraft => {
    let task = taskByKey.get(key);
    if (!task) {
      const group = groupMeta.get(groupId);
      const unit = extra.unitId ? unitMeta.get(extra.unitId) : undefined;
      task = {
        key, groupId,
        groupName: group?.name || groupId,
        groupSort: group?.sortcode ?? SORT_FALLBACK,
        unitId: extra.unitId,
        unitName: extra.unitName,
        unitSort: unit?.sortcode ?? SORT_FALLBACK,
        disambig: extra.disambig,
        kind, title: '', readOnly: extra.readOnly, items: [],
      };
      taskByKey.set(key, task);
      result.push(task);
    }
    return task;
  };
  const ensureItem = (task: TaskDraft, gitem: ItemDraft['gitem'], channel: Channel,
    slotScope: { writableValueKeys: Set<string> | null; showOnlyValueKeys: Set<string> } = {
      writableValueKeys: null, showOnlyValueKeys: new Set<string>(),
    }): ItemDraft => {
    const key = `${task.key}|${gitem.id}`;
    let item = itemByKey.get(key);
    if (!item) {
      item = { gitem, channel, rows: [],
        writableValueKeys: slotScope.writableValueKeys,
        showOnlyValueKeys: slotScope.showOnlyValueKeys };
      itemByKey.set(key, item);
      task.items.push(item);
    }
    return item;
  };
  const appendRow = (item: ItemDraft, dynId: string, values: RawValues, rowId: string) => {
    let row = item.rows.find((candidate) => candidate.dynId === dynId);
    if (!row) {
      row = { key: `${item.channel.taskKey}|${dynId}`, dynId, rowId, values: {},
        sortcode: (item.rows.length + 1) * 10 };
      item.rows.push(row);
    }
    row.values = { ...row.values, ...values };
    row.rowId = rowId;
    if (dynId !== 'NONE') {
      row.sortcode = dynById.get(dynId)?.sortcode ?? row.sortcode;
      referencedDynIds.add(dynId);
    }
  };

  for (const score of data.scoreRows) {
    const gitem = gitemByKey.get(`${score.groupId}|${score.indkey}`);
    if (!gitem) { continue; }
    const taskKey = `${score.groupId}|${score.channelKey}`;
    const disambig = score.channelKey.includes('|ANON_')
      ? `匿名通道${score.channelKey.split('|ANON_')[1]}` : '';
    const task = ensureTask(taskKey, score.groupId, 'score', {
      unitId: score.unitId, unitName: score.unitName || score.unitId,
      disambig: disambig || undefined, readOnly: score.readOnly,
    });
    const item = ensureItem(task, gitem, {
      taskKey, kind: 'score', templateId: score.id, readOnly: score.readOnly,
      unitId: score.unitId, label: score.unitName || score.unitId,
    });
    const dynValues = gitem.dynamicadd === '1' ? dynById.get(score.dynId)?.values ?? {} : {};
    appendRow(item, score.dynId, { ...dynValues, ...score.values }, score.id);
  }
  // 共评组：以后端 sharedChannels 为骨架，一评价人一卡，字段可写/只读展示/不渲染三态
  // 严格对齐评价期共填窗（RATABLEJSON 宇宙＋SHOWVALUEJSON 展示槽），不做任何兜底扩展。
  const sharedRowIndex = new Map(data.sharedRows.map((r) =>
    [`${r.groupId}|${r.indkey}|${r.dynId}`, r]));
  const gitemsByGroup = new Map<string, CalibrationGitem[]>();
  for (const gitem of data.scheme.gitems ?? []) {
    const list = gitemsByGroup.get(gitem.groupId) ?? [];
    list.push(gitem);
    gitemsByGroup.set(gitem.groupId, list);
  }
  for (const channel of data.sharedChannels ?? []) {
    const groupItems = gitemsByGroup.get(channel.groupId) ?? [];
    if (!groupItems.length) { continue; }
    const taskKey = `${channel.groupId}|SHARED|${channel.unitId}`;
    const task = ensureTask(taskKey, channel.groupId, 'shared', {
      unitId: channel.unitId, unitName: channel.unitName, readOnly: false,
    });
    task.firstChannel = channel.firstChannel;
    task.channelUniverse = channel.universe ?? null;
    task.channelShowValues = channel.showValues ?? {};
    for (const gitem of groupItems) {
      //宇宙三态：通道未配=null 全可评；挂接缺键=该挂接全可评；有集=白名单；空集=只读
      const uni = channel.universe ?? null;
      const writableSet: Set<string> | null = uni == null ? null
        : Object.prototype.hasOwnProperty.call(uni, gitem.id) ? new Set(uni[gitem.id]) : null;
      const allDefs = gitem.values ?? [];
      const writableDefs = writableSet == null
        ? allDefs : allDefs.filter((d) => writableSet.has(d.valuekey));
      const showSet = new Set(channel.showValues?.[gitem.id] ?? []);
      const showOnlyDefs = allDefs.filter((d) =>
        !writableDefs.includes(d) && showSet.has(d.valuekey));
      //可写与只读展示都没有=评价期不渲染该挂接，工作台同尺不建 item
      if (!writableDefs.length && !showOnlyDefs.length) { continue; }
      const item = ensureItem(task, gitem, {
        taskKey, kind: 'shared', templateId: '', readOnly: false,
        label: channel.unitName, unitId: channel.unitId,
      }, {
        writableValueKeys: writableSet == null ? null : new Set(writableDefs.map((d) => d.valuekey)),
        showOnlyValueKeys: new Set(showOnlyDefs.map((d) => d.valuekey)),
      });
      //动态行按组级注册表逐行建；静态指标恒 NONE 单行，对齐评价期 buildSharedDrafts
      const dynIds = gitem.dynamicadd === '1'
        ? data.dynRows.filter((d) => d.groupId === gitem.groupId && d.indkey === gitem.indkey)
          .sort((a, b) => (a.sortcode ?? 0) - (b.sortcode ?? 0)).map((d) => d.id)
        : ['NONE'];
      for (const dynId of dynIds) {
        const shared = sharedRowIndex.get(`${gitem.groupId}|${gitem.indkey}|${dynId}`);
        const dynValues = gitem.dynamicadd === '1' ? dynById.get(dynId)?.values ?? {} : {};
        appendRow(item, dynId, shared ? { ...dynValues, ...shared.values } : dynValues,
          shared?.id ?? '');
      }
      //第一通道动态指标零行：补本地空行，对齐评价期"打开即有一行可填"，其他通道保持空
      if (gitem.dynamicadd === '1' && channel.firstChannel && !dynIds.length) {
        const rowKey = genRowKey();
        item.rows.push({ key: `${taskKey}|${rowKey}`, dynId: '', rowKey,
          sortcode: 10, values: {}, rowId: '' });
      }
    }
    //整通道在本考核表无任何可展示挂接：撤卡，与"不配置就不展示"拍板口径一致
    if (!task.items.length) {
      taskByKey.delete(taskKey);
      const idx = result.indexOf(task);
      if (idx >= 0) { result.splice(idx, 1); }
    }
  }

  // 行定义尚未关联任何人工票时单独提供只读入口；正常自评/主管行不会进入这里。
  // 口径差异（审查 L4 确认保留）：实时评价里草稿态(rowstate=1)行仅属主可见，但本窗是管理员结果纠错面，
  // 有意展示含草稿态在内的全部孤立行，让管理员看到完整输入事实；该任务恒只读，不会外泄到具体评价人。
  for (const dyn of data.dynRows) {
    if (referencedDynIds.has(dyn.id)) { continue; }
    const gitem = gitemByKey.get(`${dyn.groupId}|${dyn.indkey}`);
    if (!gitem) { continue; }
    const taskKey = `${dyn.groupId}|DYN`;
    const task = ensureTask(taskKey, dyn.groupId, 'dyn', { readOnly: true });
    const item = ensureItem(task, gitem, {
      taskKey, kind: 'dyn', templateId: '', readOnly: true, label: '未关联人工票的动态行',
    });
    appendRow(item, dyn.id, { ...dyn.values }, '');
  }
  for (const task of result) {
    for (const item of task.items) {
      item.rows.sort((a, b) => a.sortcode - b.sortcode || a.key.localeCompare(b.key));
    }
  }
  finalizeTaskTitlesAndOrder(result);
  return result;
}

/**
 * 收尾统一处理任务卡片：
 * 标题按“评价组名 · 评价单元名”生成（评分卡与共填通道卡同尺，共填一评价人一卡）；
 * 未关联人工票的孤立动态行用固定后缀。同组同单元出现多张卡（匿名单元多评价人）时
 * 追加“匿名通道N”后缀防重名。最后按设计器排序号排：组排序→单元排序→类型（评分/共填/动态行）→key 兜底。
 */
export function finalizeTaskTitlesAndOrder(tasks: TaskDraft[]) {
  const nameKeyCount = new Map<string, number>();
  for (const task of tasks) {
    const nameKey = `${task.groupId}|${task.unitId ?? ''}`;
    nameKeyCount.set(nameKey, (nameKeyCount.get(nameKey) ?? 0) + 1);
  }
  for (const task of tasks) {
    const parts = [task.groupName];
    if (task.kind === 'dyn') {
      parts.push('未关联人工票的动态行');
    } else {
      //共填通道卡与评分卡同尺：组名 · 评价单元名（一评价人一卡）
      parts.push(task.unitName || task.unitId || '');
      const nameKey = `${task.groupId}|${task.unitId ?? ''}`;
      if ((nameKeyCount.get(nameKey) ?? 0) > 1) {
        // 正常数据这里是匿名通道号；缺标记时退回通道键，至少保证两张卡标题不重复
        parts.push(task.disambig || task.key.slice(task.groupId.length + 1));
      }
    }
    task.title = parts.filter(Boolean).join(' · ');
  }
  tasks.sort((a, b) =>
    (a.groupSort - b.groupSort)
    || a.groupName.localeCompare(b.groupName)
    || (a.unitSort - b.unitSort)
    || (KIND_RANK[a.kind] - KIND_RANK[b.kind])
    || a.key.localeCompare(b.key));
}

/**
 * 本单元被哪些锁行镜像单元回显引用（showRowLock + showUnits 含本单元 unitkey，限同评价组）。
 * 锁行镜像的行结构是本单元行的镜像，本单元调序时镜像行必须同步换位，
 * 否则行号对齐会让镜像单元的评分与前排权重/工作内容错位（评分跟错工作）。
 */
export function mirrorUnitsOf(units: CalibrationUnit[], item: ItemDraft): CalibrationUnit[] {
  const unit = units.find((candidate) => candidate.id === item.channel.unitId);
  const unitKey: string | null | undefined = unit?.unitkey;
  if (!unit || !unitKey) { return []; }
  return units.filter((candidate) =>
    candidate.id !== unit.id
    && candidate.groupId === item.gitem.groupId
    && candidate.showRowLock
    && candidate.showUnits?.includes(unitKey));
}

/** 定位某镜像单元下同一挂接指标的评分项 */
export function mirrorItemOf(tasks: TaskDraft[], item: ItemDraft, mirrorUnitId: string): ItemDraft | undefined {
  return sourceItemOf(tasks, item, (candidate) =>
    candidate.channel.kind === 'score' && candidate.channel.unitId === mirrorUnitId);
}

function sourceItemOf(tasks: TaskDraft[], item: ItemDraft,
  predicate: (candidate: ItemDraft) => boolean): ItemDraft | undefined {
  for (const task of tasks) {
    const source = task.items.find((candidate) => candidate.gitem.id === item.gitem.id && predicate(candidate));
    if (source) { return source; }
  }
  return undefined;
}

/** 提交报文装配的全部组件状态，由外壳/工作台在调用时收口传入。 */
export interface PayloadSource {
  view: CalibrationSheetView;
  tasks: TaskDraft[];
  reason: string;
  coef: number;
  deletedDynIds: Set<string>;
  dirtyDynIds: Set<string>;
  dirtyDynTaskById: Map<string, string>;
  dirtyValueIds: Set<string>;
}

export function buildPayload(src: PayloadSource): CalibrationRequest {
  const { view: current, tasks, reason, coef, deletedDynIds, dirtyDynIds, dirtyDynTaskById, dirtyValueIds } = src;
  const body: CalibrationRequest = {
    sheetId: current.sheet.id, resultRev: current.resultRev, reason: reason.trim(), coef,
    scoreChanges: [], sharedChanges: [], dynOps: { added: [], updated: [], deletedIds: [...deletedDynIds] },
    expectedInputTimes: {},
  };
  const originalScore = new Map(current.scoreRows.map((r) => [r.id, r]));
  const originalShared = new Map(current.sharedRows.map((r) => [r.id, r]));
  const originalDyn = new Map(current.dynRows.map((r) => [r.id, r]));
  //共填同一 shared row 可能被多个通道卡渲染（重叠格），按 row id 去重防重复入报文
  const emittedShared = new Set<string>();
  for (const id of deletedDynIds) {
    const time = originalDyn.get(id)?.etime;
    if (time) { body.expectedInputTimes[id] = time; }
  }
  for (const task of tasks) {
    for (const item of task.items) {
      for (const row of item.rows) {
        if (row.rowKey) {
          const add: CalibrationDynAdd = {
            rowKey: row.rowKey, groupId: item.gitem.groupId, indkey: item.gitem.indkey,
            values: row.values, sortcode: row.sortcode, channelValues: [], sharedValue: {},
          };
          if (item.channel.kind === 'score') {
            add.channelValues.push({ templateId: item.channel.templateId, values: row.values });
          } else if (item.channel.kind === 'shared') {
            //共填后端是整行替换（非槽级合并），必须发完整值：通道白名单只管 UI 三态，
            //裁剪会把其他通道的已填槽丢掉（真机 INCOMPLETE_SHARED 回归根因）
            add.sharedValue = row.values;
          }
          body.dynOps.added.push(add);
          continue;
        }
        if (!deletedDynIds.has(row.dynId) && dirtyDynIds.has(row.dynId)
          && dirtyDynTaskById.get(row.dynId) === task.key) {
          body.dynOps.updated.push({ dynId: row.dynId, values: row.values, sortcode: row.sortcode });
          const time = originalDyn.get(row.dynId)?.etime;
          if (time) { body.expectedInputTimes[row.dynId] = time; }
        }
        if (!row.rowId || !dirtyValueIds.has(row.rowId)
          || (row.dynId && deletedDynIds.has(row.dynId))) { continue; }
        if (item.channel.kind === 'score') {
          body.scoreChanges.push({ id: row.rowId, values: row.values });
          const time = originalScore.get(row.rowId)?.etime;
          if (time) { body.expectedInputTimes[row.rowId] = time; }
        } else if (item.channel.kind === 'shared') {
          if (emittedShared.has(row.rowId)) { continue; }
          emittedShared.add(row.rowId);
          //后端共填是整行替换语义，必须发完整行（含其他通道当前值）；
          //通道白名单仅用于 UI 可写/只读/不渲染，不能用于报文裁剪，否则他人已填槽被清空触发完整性报错
          body.sharedChanges.push({ id: row.rowId, values: row.values });
          const time = originalShared.get(row.rowId)?.etime;
          if (time) { body.expectedInputTimes[row.rowId] = time; }
        }
      }
    }
  }
  return body;
}

/** 预览指纹：原因不参与一致性判定，其余报文逐字段比较。 */
export function fingerprint(body: CalibrationRequest): string {
  return JSON.stringify({ ...body, reason: '' });
}

/**
 * 工作台网络适配器：校准宿主注入 /perfcalibration 的 preview/submit 与上传地址；
 * 申诉宿主（R3c 功能笔）注入 /perfappeal 同构接口。公共组件禁止直接 import 任何业务 API 单例。
 */
export interface WorkbenchApiAdapter {
  preview: (body: CalibrationRequest) => Promise<CalibrationPreview>;
  submit: (body: CalibrationRequest) => Promise<unknown>;
  /** 附件型指标（valuetype=7）上传端点，由宿主按业务线注入 */
  uploadUrl: string;
}

// genRowKey 由使用方直接从 ../perfetask/utils/perfetask 导入，本模块不做二次转出。
