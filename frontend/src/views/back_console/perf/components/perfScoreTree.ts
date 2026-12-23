/**
 * 得分树公共拼树逻辑（2026-11-22 质量增强：试算测试抽屉 perf_test_card 与
 * 校准预览/结果依据 perfcalibration 共用，R2 本人结果依据继续复用）。
 *
 * 树形状=分数卷积路径：聚合组挂子组、评价组挂单元、单元挂样本、样本挂指标项；
 * 共评组（grouptype=4）无单元层，指标项直挂组节点（引擎明细 unitId=NONE）。
 * 两侧引擎输出（trycalc 的 PersonResult、校准的 EngineResult）字段同构，
 * 方案结构经 ScoreTreeStructure 归一化后入参，本文件不依赖任何一侧的页面类型。
 */
import { CHILD_AGGR_NAME, formatUnitAggr, type CalcTrace } from '../perfproject/utils/perfproject';

/*--------------------------------- 类型 ---------------------------------*/

export type DrillNodeKind = 'group' | 'unit' | 'sample' | 'item';

export interface DrillNode {
  key: string;
  label: string;
  kind: DrillNodeKind;
  score: number | null;
  /** 本节点算分留痕（无留痕=未出分/纯收集，弹窗走 pendingText 兜底） */
  trace?: CalcTrace | null;
  /** 单元行/纯收集组：pending 原因（弹窗兜底文案用） */
  pending: string | null;
  voterCount?: number;
  /** 组行：类型签（聚合/评价/引用）+全称 tooltip/公式汇总标注 */
  typeNote?: string;
  typeFull?: string;
  /** 本层合成上一层的聚合方式（CHILDAGGR/UNITAGGR/ITEMAGG 中文名） */
  aggrNote?: string;
  /** 权重签（上层=按权重合计时才显，如"权重 40%"） */
  weightNote?: string | null;
  children: DrillNode[];
}

/** 归一化方案结构：组/单元/挂接指标的拼树最小字段集 */
export interface ScoreTreeStructure {
  groups: Array<{
    id: string;
    grpkey: string;
    /** 父组 id；根组为 null */
    parentId: string | null;
    treecode?: string | null;
    name: string;
    grouptype: string;
    childaggr?: string | null;
    weight?: number | null;
  }>;
  units: Array<{
    id: string;
    unitkey?: string | null;
    name: string;
    unitaggr?: string | null;
    itemagg?: string | null;
    weight?: number | null;
  }>;
  gitems: Array<{ id: string; indname: string; weight?: number | null }>;
}

/** 归一化引擎输出（trycalc PersonResult 与校准 EngineResult 均兼容；字段全部可选，内部兜底） */
export interface ScoreTreeOutput {
  groupTotals?: Record<string, { raw?: number | null; score?: number | null }> | null;
  unitScores?: Record<string, {
    score?: number | null; voterCount?: number; pendingReason?: string | null;
  }> | null;
  itemScores?: Array<{
    gitemId?: string | null; groupId?: string | null; unitId?: string | null;
    seq?: number; dynId?: string | null; score?: number | null;
  }> | null;
  ticketScores?: Array<{
    unitId?: string | null; seq?: number; raterKey?: string | null; score?: number | null;
  }> | null;
  vetoFlags?: Array<{
    gitemId?: string | null; scopeGrpkey?: string | null; triggerDesc?: string | null;
    reviewOnly?: boolean; op?: string | null;
    actionValue?: number | null; actionValueRaw?: number | null;
  }> | null;
  traces?: CalcTrace[] | null;
}

/*--------------------------------- 常量 ---------------------------------*/

export const PENDING_NAME: Record<string, string> = {
  NO_VOTE: '无有效样本', NO_SCORABLE: '无计分指标（仅收集留档）',
  MIN_RATER: '评价人数不足', COUNT_RATIO_NO_MAXSCORE: '达标率组缺满分基准',
  BLOCKED_PARAM: '引用参数阻塞', BLOCKED_REF: '引用分缺失',
  FORMULA_CHILD_MISSING: '公式引用的子组未出分', TOTAL_NULL: '总分未出（原因见明细）',
  FORMULA_CHILD_NON_SCORABLE: '公式引用了纯收集组（永不出分，请改公式）',
  FORMULA_RUNTIME_ERROR: '公式执行失败（除零/引用缺失等，见明细）',
  INCOMPLETE_SHARED: '共评必需值槽未填齐（待完善，不拿 0 凑分）',
};

/** 原因码→人话中文统一入口：码表命中给中文；空值给空串（由调用方补场景默认文案）；
 *  未知码（后端新增而前端码表未收录）给中文兜底，任何情况下都不把英文机器码抛给用户。 */
export function pendingText(reason?: string | null): string {
  if (!reason) return '';
  return PENDING_NAME[reason] ?? '暂不能出分';
}

export const GROUP_TYPE_NOTE: Record<string, string> = {
  '1': '聚合', '2': '环评', '3': '引用', '4': '共评',
};
export const GROUP_TYPE_FULL: Record<string, string> = {
  '1': '聚合组', '2': '环评组', '3': '引用组', '4': '共评组',
};

export const CIRCLED = ['①', '②', '③', '④', '⑤', '⑥', '⑦', '⑧', '⑨', '⑩'];
export const circled = (n: number): string => CIRCLED[n - 1] || String(n);
/** 带符号分数文案：+5 / −3 / 0 */
export const signed = (v: number): string => (v > 0 ? `+${v}` : v < 0 ? `−${Math.abs(v)}` : '0');

/*--------------------------------- 拼树 ---------------------------------*/

/**
 * 得分树（el-tree 数据）：组按 treecode 排序后依 parentId 嵌套（父先建），
 * 评价组下挂单元——哪层断（未出分）一眼可见；样本分/指标项分挂在各自样本下。
 */
export function buildDrillTree(output: ScoreTreeOutput, structure: ScoreTreeStructure): DrillNode[] {
  const groupTotals = output.groupTotals ?? {};
  const unitScores = output.unitScores ?? {};
  const itemScores = output.itemScores ?? [];
  const ticketScores = output.ticketScores ?? [];

  const indName = (gitemId?: string | null): string =>
    structure.gitems.find((g) => g.id === gitemId)?.indname || gitemId || '—';

  // 留痕按节点身份建索引（组=groupId；单元=unitId；票/指标再带 seq/gitemId）
  const traceGroup = new Map<string, CalcTrace>();
  const traceUnit = new Map<string, CalcTrace>();
  const traceTicket = new Map<string, CalcTrace>();
  const traceItem = new Map<string, CalcTrace>();
  for (const t of output.traces ?? []) {
    if (t.stage === 'group' && t.groupId) { traceGroup.set(t.groupId, t); }
    else if (t.stage === 'unit' && t.unitId) { traceUnit.set(t.unitId, t); }
    else if (t.stage === 'ticket' && t.unitId && t.seq != null) {
      traceTicket.set(`${t.unitId}|${t.seq}`, t);
    } else if (t.stage === 'item' && t.unitId && t.seq != null && t.gitemId) {
      traceItem.set(`${t.unitId}|${t.seq}|${t.gitemId}`, t);
    }
  }

  const gs = structure.groups
    .filter((g) => g.grpkey && groupTotals[g.grpkey] != null)
    .sort((a, b) => (a.treecode || a.id).localeCompare(b.treecode || b.id));
  const nodeById = new Map<string, DrillNode>();
  const roots: DrillNode[] = [];
  for (const g of gs) {
    const t = groupTotals[g.grpkey];
    const node: DrillNode = {
      key: 'g' + g.id,
      label: g.name,
      kind: 'group',
      score: t.score != null ? t.score : (t.raw ?? null),
      trace: traceGroup.get(g.id) ?? null,
      pending: null,
      children: [],
    };
    node.aggrNote = (g.childaggr ? CHILD_AGGR_NAME[g.childaggr] : undefined)
      || g.childaggr || undefined;
    node.weightNote = g.childaggr === 'weighted_sum' && g.weight != null ? `权重 ${g.weight}%` : null;
    node.typeNote = GROUP_TYPE_NOTE[g.grouptype] || g.grouptype;
    node.typeFull = GROUP_TYPE_FULL[g.grouptype] || g.grouptype;
    nodeById.set(g.id, node);
    const parent = g.parentId ? nodeById.get(g.parentId) : undefined;
    (parent ? parent.children : roots).push(node);

    // 共评组：无单元层，指标项行直挂组节点（共评明细 unitId=NONE）
    if (g.grouptype === '4') {
      itemScores.filter((d) => d.unitId === 'NONE' && d.groupId === g.id).forEach((d, si) => {
        const gi = structure.gitems.find((x) => x.id === d.gitemId);
        node.children.push({
          key: `is${g.id}-${si}`,
          label: indName(d.gitemId) + (d.dynId && d.dynId !== 'NONE' ? ' ·' + d.dynId : ''),
          kind: 'item',
          score: d.score ?? null,
          trace: traceItem.get(`NONE|0|${d.gitemId}`) ?? null,
          pending: null,
          weightNote: g.childaggr !== 'weighted_sum' ? null
            : (gi?.weight != null ? `权重 ${gi.weight}%` : null),
          children: [],
        });
      });
      continue;
    }
    if (g.grouptype !== '2') { continue; }
    const pref = g.grpkey + '.';
    for (const [k, u] of Object.entries(unitScores)) {
      if (!k.startsWith(pref)) { continue; }
      const uk = k.slice(pref.length);
      const unitDef = structure.units.find((x) => x.unitkey === uk);
      const uid = unitDef?.id || uk;
      const unitNode: DrillNode = {
        key: 'u' + k,
        label: unitDef?.name || uk,
        kind: 'unit',
        score: u.score ?? null,
        trace: traceUnit.get(uid) ?? null,
        pending: u.pendingReason ?? null,
        voterCount: u.voterCount,
        aggrNote: formatUnitAggr(unitDef?.unitaggr),
        weightNote: g.childaggr === 'weighted_sum' && unitDef?.weight != null
          ? `权重 ${unitDef.weight}%` : null,
        children: [],
      };
      // 样本行（每票一分）；指标项按 seq 挂回各自样本，无归属的指标项直挂单元
      const unitItems = itemScores.filter((s) => s.unitId === uid);
      const ticketRows = ticketScores.filter((t) => t.unitId === uid);
      const ticketSeqs = new Set(ticketRows.filter((t) => t.seq != null).map((t) => t.seq));
      ticketRows.forEach((t, ti) => {
        const sampleNode: DrillNode = {
          key: `t${uid}-${t.seq != null ? t.seq : ti}`,
          label: `样本 ${ti + 1}` + (t.raterKey ? ` ·${t.raterKey}` : ''),
          kind: 'sample',
          score: t.score ?? null,
          trace: t.seq != null ? traceTicket.get(`${uid}|${t.seq}`) ?? null : null,
          pending: null,
          aggrNote: (unitDef?.itemagg && CHILD_AGGR_NAME[unitDef.itemagg])
            || unitDef?.itemagg || CHILD_AGGR_NAME.weighted_sum,
          children: [],
        };
        unitItems.filter((s) => t.seq != null && s.seq === t.seq).forEach((s, si) => {
          const gi = structure.gitems.find((x) => x.id === s.gitemId);
          sampleNode.children.push({
            key: `i${uid}-${t.seq}-${si}`,
            label: indName(s.gitemId) + (s.dynId && s.dynId !== 'NONE' ? ' ·' + s.dynId : ''),
            kind: 'item',
            score: s.score ?? null,
            trace: t.seq != null ? traceItem.get(`${uid}|${t.seq}|${s.gitemId}`) ?? null : null,
            pending: null,
            weightNote: unitDef?.itemagg !== 'weighted_sum' ? null
              : (gi?.weight != null ? `权重 ${gi.weight}%` : null),
            children: [],
          });
        });
        unitNode.children.push(sampleNode);
      });
      unitItems.filter((s) => s.seq == null || !ticketSeqs.has(s.seq)).forEach((s, si) => {
        const gi = structure.gitems.find((x) => x.id === s.gitemId);
        unitNode.children.push({
          key: `i${uid}-o-${si}`,
          label: indName(s.gitemId) + (s.dynId && s.dynId !== 'NONE' ? ' ·' + s.dynId : ''),
          kind: 'item',
          score: s.score ?? null,
          trace: s.seq != null ? traceItem.get(`${uid}|${s.seq}|${s.gitemId}`) ?? null : null,
          pending: null,
          weightNote: unitDef?.itemagg !== 'weighted_sum' ? null
            : (gi?.weight != null ? `权重 ${gi.weight}%` : null),
          children: [],
        });
      });
      node.children.push(unitNode);
    }
    // 纯收集评价组：全部单元均"无计分指标"→组行挂同样的良性标记
    if (g.grouptype === '2' && node.children.length > 0
        && node.children.every((ch) => ch.kind === 'unit' && ch.pending === 'NO_SCORABLE')) {
      node.pending = 'NO_SCORABLE';
    }
  }
  return roots;
}

/*--------------------------- 定稿账本（否决/加减分） ---------------------------*/

export interface VetoLedgerSection {
  grpkey: string;
  groupName: string;
  raw: number | string;
  score: number | string;
  steps: Array<{
    flag: NonNullable<ScoreTreeOutput['vetoFlags']>[number];
    actText: string;
    actClass: string;
    clipped: boolean;
  }>;
}

/** 实际执行的规则按作用组聚合：组头原分→定稿分，组内编号步骤 */
export function buildVetoLedger(output: ScoreTreeOutput, structure: ScoreTreeStructure): VetoLedgerSection[] {
  const flags = output.vetoFlags ?? [];
  const groups: Array<{ grpkey: string; steps: typeof flags }> = [];
  const idx = new Map<string, number>();
  for (const f of flags) {
    if (f.reviewOnly || !f.op || !f.scopeGrpkey) { continue; }
    let gi = idx.get(f.scopeGrpkey);
    if (gi === undefined) {
      gi = groups.length;
      idx.set(f.scopeGrpkey, gi);
      groups.push({ grpkey: f.scopeGrpkey, steps: [] });
    }
    groups[gi].steps.push(f);
  }
  const groupTotals = output.groupTotals ?? {};
  return groups.map((g) => {
    const t = groupTotals[g.grpkey];
    return {
      grpkey: g.grpkey,
      groupName: structure.groups.find((x) => x.grpkey === g.grpkey)?.name || g.grpkey,
      raw: t?.raw ?? '—',
      score: t?.score ?? '—',
      steps: g.steps.map((f) => {
        let actText: string;
        let actClass: string;
        let clipped = false;
        if (f.op === 'setto') {
          const zero = (f.actionValue ?? 0) === 0;
          actText = zero ? '置 0' : `置为 ${f.actionValue}`;
          actClass = zero ? 'is-veto' : 'is-setto';
        } else {
          const v = f.actionValue ?? 0;
          actText = v >= 0 ? `+${v}` : `−${Math.abs(v)}`;
          actClass = v >= 0 ? 'is-plus' : 'is-minus';
          // 组级封顶截断：规则原值与生效值不一致（如配 +10、加分上限 5 → 生效 +5）
          clipped = f.actionValueRaw != null && Math.abs(f.actionValueRaw) > Math.abs(v);
        }
        return { flag: f, actText, actClass, clipped };
      }),
    };
  });
}

/** 转人工审议规则（只打标不自动执行） */
export const vetoReviewFlags = (output: ScoreTreeOutput) =>
  (output.vetoFlags ?? []).filter((f) => f.reviewOnly);

/** 命中但组未出分=未实际执行（op 空） */
export const vetoPendingFlags = (output: ScoreTreeOutput) =>
  (output.vetoFlags ?? []).filter((f) => !f.reviewOnly && !f.op);

/*--------------------------------- 结构归一化工厂 ---------------------------------*/

/**
 * 设计器方案（GroupNode/UnitNode/GitemNode，parentid 小写、根组='NONE'）→ 归一化结构。
 * 结构化参数鸭子类型，不反向 import 页面类型以避免循环依赖。
 */
export function structureFromDesign(
  groups: Array<{
    id: string; grpkey: string; parentid: string; treecode: string; name: string;
    grouptype: string; childaggr: string; weight: number | null;
  }>,
  units: Array<{
    id: string; unitkey: string; name: string;
    unitaggr: string; itemagg: string; weight: number | null;
  }>,
  gitems: Array<{ id: string; indname: string; weight: number | null }>,
): ScoreTreeStructure {
  return {
    groups: groups.map((g) => ({
      id: g.id, grpkey: g.grpkey,
      parentId: g.parentid && g.parentid !== 'NONE' ? g.parentid : null,
      treecode: g.treecode, name: g.name, grouptype: g.grouptype,
      childaggr: g.childaggr, weight: g.weight,
    })),
    units: units.map((u) => ({
      id: u.id, unitkey: u.unitkey, name: u.name,
      unitaggr: u.unitaggr, itemagg: u.itemagg, weight: u.weight,
    })),
    gitems: gitems.map((gi) => ({ id: gi.id, indname: gi.indname, weight: gi.weight })),
  };
}

/**
 * 校准方案快照（CalibrationScheme，parentId 驼峰、根组='NONE'/null）→ 归一化结构。
 */
export function structureFromCalibration(scheme: {
  groups: Array<{
    id: string; grpkey?: string | null; parentId?: string | null; treecode?: string | null;
    name: string; grouptype: string; childaggr?: string | null; weight?: number | null;
  }>;
  units: Array<{
    id: string; unitkey?: string | null; name: string;
    unitaggr?: string | null; itemagg?: string | null; weight?: number | null;
  }>;
  gitems: Array<{ id: string; indname: string; weight?: number | null }>;
}): ScoreTreeStructure {
  return {
    groups: scheme.groups.map((g) => ({
      id: g.id, grpkey: g.grpkey ?? '',
      parentId: g.parentId && g.parentId !== 'NONE' ? g.parentId : null,
      treecode: g.treecode, name: g.name, grouptype: g.grouptype,
      childaggr: g.childaggr, weight: g.weight,
    })),
    units: scheme.units.map((u) => ({
      id: u.id, unitkey: u.unitkey, name: u.name,
      unitaggr: u.unitaggr, itemagg: u.itemagg, weight: u.weight,
    })),
    gitems: scheme.gitems.map((gi) => ({ id: gi.id, indname: gi.indname, weight: gi.weight })),
  };
}

/*--------------------------------- 树展开辅助 ---------------------------------*/

export const collectNodeKeys = (nodes: DrillNode[]): string[] =>
  nodes.flatMap((n) => [n.key, ...collectNodeKeys(n.children)]);

export type TreeRef = { store?: { nodesMap: Record<string, { expanded: boolean }> } };

/** el-tree 无 expandAll API：按 node-key 批量翻 store 节点 expanded */
export function setTreeExpand(treeRef: TreeRef | null | undefined, nodes: DrillNode[], expanded: boolean) {
  const nodesMap = treeRef?.store?.nodesMap;
  if (!nodesMap) { return; }
  for (const k of collectNodeKeys(nodes)) {
    const n = nodesMap[k];
    if (n) { n.expanded = expanded; }
  }
}
