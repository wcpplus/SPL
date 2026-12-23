//--------------------------------------------------------------------------------------------------
//测试数据录入页签拼装（R38 一站式/F7-S2 共评收口）：
//perf_test_card（测试抽屉）与 perf_grade_test_card（等次规则内的等次测试卡）共用同一份
//「宿主组子树 → 录入窗页签清单」构造逻辑，杜绝新组型接入时两处复制漏改
//（F7 共评组、R51 只读引用都曾只改测试抽屉、漏了等次卡）。
//本文件只拼页签配置与预填数据，不含任何保存逻辑——保存仍在各录入体（eval/shared/ref）内。
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { GitemNode, GroupNode, RefGroupView, UnitNode } from './perfproject';
import type { TdataEvent } from './perfTdata';

/**事件记录页的固定伪组 id（人级页不挂分组；壳子按此 id 去重，永远只出一页）*/
export const EVENT_TAB_ID = '__event__';

/**一页=一组的录入配置（kind 决定录入窗壳子装哪个体；params 原样转体 init）*/
export interface EntryTab {
  kind: 'eval' | 'ref' | 'shared' | 'event';
  groupId: string;
  name: string;
  params: {
    /**eval（原 openTestWin 参数）*/
    items?: GitemNode[];
    aggr?: string;
    units?: UnitNode[];
    ctx: { tdataId: string; groupId: string };
    personCtx?: { person: string; tickets: unknown[]; focus?: string;
      /**环评体：组级 skippedUnitIds（7 型 skip 结局模拟的回显源）*/
      skippedUnitIds?: string[];
      /**F7-S2 共评体：该组全部合成票（体内部按人拆分，保留他人票）*/
      sharedTickets?: unknown[];
      /**event 体：该被评人现有事件（人档案 events 原样）*/
      events?: TdataEvent[] };
    /**R51：只读引用视图（评价组 REFGROUPS 解析结果，录入体顶部只读挂载）*/
    refViews?: RefGroupView[];
    /**ref（原 openRefWin 参数）*/
    refLines?: { prokey: string; name: string; instaggr: string }[];
    edit?: { objkey: string; lines: Record<string, number[]> };
  };
}

/**方案结构快照（页签拼装只依赖这四样）*/
export interface SchemeData {
  groups: GroupNode[];
  units: UnitNode[];
  gitems: GitemNode[];
  refLinesMap: Record<string, { prokey: string; name: string; instaggr: string }[]>;
}

type Ticket = { objkey: string; unitId: string; raterKey?: string; items?: unknown[] };

/**treecode 前缀求宿主组子树组 id 集（含宿主自身；无 treecode 的组只按自身 id 匹配）*/
export function groupsInSubtree(hostGroup: GroupNode, groups: GroupNode[]): string[] {
  const prefix = hostGroup.treecode || hostGroup.id;
  return groups
    .filter((g) => (g.treecode ? g.treecode.startsWith(prefix) : g.id === hostGroup.id))
    .map((g) => g.id);
}

/**R51：解析评价组的只读引用（REFGROUPS grpkey 数组→被引组视图；断链/坏 JSON 容错跳过；一层不递归）*/
export function buildRefViews(g: GroupNode, scheme: SchemeData): RefGroupView[] {
  let keys: string[] = [];
  try { keys = g.refgroups ? (JSON.parse(g.refgroups) as string[]) : []; } catch { keys = []; }
  const views: RefGroupView[] = [];
  for (const k of keys) {
    const ref = scheme.groups.find((x) => x.grpkey === k);
    if (!ref) { continue; }
    views.push({
      groupId: ref.id, grpkey: ref.grpkey, name: ref.name, grouptype: ref.grouptype,
      units: scheme.units.filter((u) => u.groupid === ref.id),
      gitems: scheme.gitems.filter((x) => x.groupid === ref.id),
      refLines: scheme.refLinesMap[ref.id] || [],
    });
  }
  return views;
}

/**事件记录页工厂（人级特殊页，固定沉底；壳子单组/批量两模式共用这一个构造口）*/
export function makeEventTab(tdataId: string, person: string, events: TdataEvent[]): EntryTab {
  return {
    kind: 'event', groupId: EVENT_TAB_ID, name: '事件记录',
    params: {
      ctx: { tdataId, groupId: '' },
      personCtx: { person, tickets: [], events },
    },
  };
}

/**
 * 一站式批量录入页签：宿主组（聚合组/根组）子树内环评(2)/共评(4)/引用(3)叶组各一页，
 * 逐组拉 groupdata 预填本人评价票/共评合成票/引用分（单组拉取失败按空数据继续，录入体自会空态引导），
 * 末尾固定附一页人级「事件记录」。无叶组返回空数组（事件页也不附），由调用方弹各自的提示语。
 */
export async function buildBatchEntryTabs(
  hostGroup: GroupNode,
  tdataId: string,
  person: string,
  scheme: SchemeData,
  events: TdataEvent[] = [],
): Promise<EntryTab[]> {
  const subtree = new Set(groupsInSubtree(hostGroup, scheme.groups));
  const leaves = scheme.groups.filter((g) =>
    subtree.has(g.id) && (g.grouptype === '2' || g.grouptype === '3' || g.grouptype === '4'));
  if (leaves.length === 0) { return []; }
  //逐叶组拉 groupdata（本人现有票/引用分/共评票预填；失败按空组数据继续）
  const datas = await Promise.all(leaves.map((g) =>
    farm2Request.submit(`api/perftdata/${tdataId}/groupdata/${g.id}`, RequestTypeEnum.get, undefined)
      .catch(() => ({ data: {} as Record<string, unknown> }))
      .then((r) => (r as { data?: Record<string, unknown> }).data || {})));
  const tabs: EntryTab[] = leaves.map((g, i) => {
    const gd = datas[i];
    const ctx = { tdataId, groupId: g.id };
    if (g.grouptype === '4') {
      //F7-S2 共评组 tab：合成票按人编辑（体内部保留他人票）
      const sharedTickets = (gd.sharedTickets as Ticket[]) || [];
      return {
        kind: 'shared' as const, groupId: g.id, name: g.name,
        params: {
          items: scheme.gitems.filter((x) => x.groupid === g.id),
          units: scheme.units.filter((u) => u.groupid === g.id),
          ctx,
          personCtx: { person, tickets: [], sharedTickets },
        },
      };
    }
    if (g.grouptype === '2') {
      const tickets = ((gd.tickets as Ticket[]) || []).filter((t) => t.objkey === person);
      const groupUnits = scheme.units.filter((u) => u.groupid === g.id);
      return {
        kind: 'eval' as const, groupId: g.id, name: g.name,
        params: {
          items: scheme.gitems.filter((x) => x.groupid === g.id),
          //P4-F0：票内汇总已下沉单元，标签取首个单元口径（算分以引擎装配为准）
          aggr: groupUnits[0]?.itemagg || 'weighted_sum',
          units: groupUnits,
          ctx,
          //7 型 skip 模拟：组级 skippedUnitIds 随 tab 透传给环评体回显
          personCtx: {
            person, tickets: tickets as unknown[],
            skippedUnitIds: ((gd.skippedUnitIds as string[]) || []),
          },
          //R51：每个评价组 tab 带各自的只读引用
          refViews: buildRefViews(g, scheme),
        },
      };
    }
    const refLines = scheme.refLinesMap[g.id] || [];
    return {
      kind: 'ref' as const, groupId: g.id, name: g.name,
      params: {
        refLines,
        ctx,
        //edit 恒带=锁人（无引用行时体显空态引导，人名仍锁定）
        edit: {
          objkey: person,
          lines: ((gd.refScores as Record<string, Record<string, number[]>>) || {})[person] || {},
        },
      },
    };
  });
  //人级事件记录页固定沉底（不挂分组；测试抽屉与等次卡所有入口同构）
  tabs.push(makeEventTab(tdataId, person, events));
  return tabs;
}
