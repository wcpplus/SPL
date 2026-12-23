/**
 * 分档树 ENTER 语境（条件筛选 expr / 排序名额资格 qualExpr）插入变量树工厂。
 *
 * 背景：这两个表达式的后端求值宇宙（GradeExprEnv + PerfGradeFunctions + perfformula
 * ENTER 白名单）本来就支持一整套变量/函数，但旧 UI 只有 4 个写死的追加按钮，
 * 组得分/外部参数/函数模板/选项原值都得手敲。本工厂用开窗时已拉取的 /design 快照
 * 造一棵与公式变量树面板（formula_tree_panel）同构的树，弹窗组件本体零改动复用。
 *
 * 六组（空组整组不显示）：
 * 1. 函数模板：标量 7 函数 + ENTER 三专属（has_event/event_count/opt_value）
 * 2. 运行变量：{rank} / {roster_size} / {sheet.coef}
 * 3. 各组总分：{node.任意组grpkey.total}（根组置顶；引用组同列，引擎支持）
 * 4. 事件判定：字典 PERF_KEYEVENT_TYPE 动态取名，NONE 不参与条件不列；每类四叶
 *    （大类 has_event/次数 event_count/按标识 key/标识+最低等级 minLevel，后两叶占位符需手工替换）
 * 5. 选项原值：选项单选型值槽 opt_value('indkey','valuekey')，同指标跨组合并去重
 * 6. 外部参数：全项目 PARAMJSON 声明汇总 {param.key}
 *
 * 纯前端切片：插入的每段语法都是后端早已支持的，无接口/契约/SQL 改动。
 */
import type { GitemNode, GitemValueView, GroupNode } from './perfproject';
import type { FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import type { KeyeventTypeOption } from '../../perfprocess/utils/perfprocess';

/**树节点直接复用公共面板 formula_tree_panel 的 FormulaNode（结构同构，免重复定义）*/
export type EnterVarNode = FormulaNode;

export interface EnterTreeInput {
  /** /design 接口全量组（含根组/引用组） */
  groups: GroupNode[];
  /** /design 接口全量挂接（取选项单选型值槽造 opt_value 树） */
  gitems: GitemNode[];
  /**事件字典选项（loadKeyeventTypes 已含兜底，绝不会空）*/
  eventTypes: KeyeventTypeOption[];
  /**全项目外部参数 key 集（collectParamKeys 汇总）*/
  paramKeys: Set<string>;
  /**根组 grpkey（函数示例与根组置顶用）*/
  rootGrpkey: string;
}

/**函数模板组（ENTER 白名单=标量 7 + 事件/选项 3，与 perfformula.ENTER_FUNCTIONS 同源）*/
const buildFunctionGroup = (rootGrpkey: string): EnterVarNode => ({
  id: 'g:fn', group: true, label: '函数模板',
  children: [
    { id: 'fn:if',
      insertText: `if({node.${rootGrpkey}.total} >= 90, true, false)`,
      label: 'if 条件取值', desc: 'if(条件, 真值, 假值)；条件成立取真值否则取假值' },
    { id: 'fn:case_range',
      insertText: `case_range({node.${rootGrpkey}.total}, 60, 80, 80, 100, 100)`,
      label: 'case_range 区间映射',
      desc: 'case_range(x, 低值, 阈值1, 映射值1, 阈值2, 映射值2)：x<80→60，80≤x<100→80，x≥100→100' },
    { id: 'fn:sum',
      insertText: `sum({node.${rootGrpkey}.total}, {sheet.coef})`,
      label: 'sum 求和', desc: '多个数值相加（把示例参数换成你的变量）' },
    { id: 'fn:avg',
      insertText: `avg({node.${rootGrpkey}.total}, {rank})`,
      label: 'avg 平均', desc: '多个数值取平均' },
    { id: 'fn:max',
      insertText: `max({node.${rootGrpkey}.total}, {rank})`,
      label: 'max 取大', desc: '取多个值中的最大值' },
    { id: 'fn:min',
      insertText: `min({node.${rootGrpkey}.total}, 100)`,
      label: 'min 取小/封顶', desc: '取多个值中的最小值，如与 100 封顶' },
    { id: 'fn:count',
      insertText: `count({node.${rootGrpkey}.total}, {rank})`,
      label: 'count 计数', desc: '统计参数中非空值的个数' },
    { id: 'fn:has_event',
      insertText: "has_event('PUNISH')",
      label: 'has_event 有命中',
      desc: '本周期存在指定类型事件即为真；事件码请到「事件判定」组点选中文名自动带入' },
    { id: 'fn:event_count',
      insertText: "event_count('PUNISH') >= 1",
      label: 'event_count 命中次数',
      desc: '本周期该类事件的条数，可与数字比较（如 >= 2）；事件码到「事件判定」组点选' },
    { id: 'fn:opt_value',
      insertText: "opt_value('指标key', '值key') == '选项值'",
      label: 'opt_value 选项原值',
      desc: '取选项型指标填的原始选项做资格判定；指标/值到「选项原值」组点选，须 == / != 字符串' },
  ],
});

/**运行变量组（GradeExprEnv 根级保留量）*/
const buildRuntimeGroup = (): EnterVarNode => ({
  id: 'g:runtime', group: true, label: '运行变量',
  children: [
    { id: 'rt:rank', insertText: '{rank}', label: '排名',
      desc: '当前分段内的排名（同分并列 1,1,3）' },
    { id: 'rt:size', insertText: '{roster_size}', label: '人数',
      desc: '当前分段参评人数 |R0|' },
    { id: 'rt:coef', insertText: '{sheet.coef}', label: '调节系数',
      desc: '本人考核表调节系数，默认 1.0' },
  ],
});

/**各组总分：根组置顶，余按 /design 原序；node 坐标后端只开放 .total（校验器同口径）*/
const buildNodeGroup = (groups: GroupNode[], rootGrpkey: string): EnterVarNode => {
  const roots = groups.filter((g) => g.grpkey === rootGrpkey);
  const rest = groups.filter((g) => g.grpkey !== rootGrpkey);
  const ordered = [...roots, ...rest];
  return {
    id: 'g:nodes', group: true, label: '各组总分（钳制后组分）',
    children: ordered.map((g) => ({
      id: `nd:${g.grpkey}`,
      insertText: `{node.${g.grpkey}.total}`,
      label: g.grpkey === rootGrpkey ? `${g.name}（${g.grpkey}）·根组` : `${g.name}（${g.grpkey}）`,
      desc: g.grouptype === '3' ? '引用组的被引项目组分' : '该组算分并钳制后的总分',
    })),
  };
};

/**事件判定组：每事件类型一个分组，下挂四叶（大类判定/次数/按标识/标识+等级）；NONE 不参与条件过滤掉*/
const buildEventGroup = (eventTypes: KeyeventTypeOption[]): EnterVarNode | null => {
  const usable = eventTypes.filter((t) => t.code !== 'NONE');
  if (!usable.length) { return null; }
  return {
    id: 'g:events', group: true, label: '事件判定（来自事件类型字典）',
    children: usable.map((t) => ({
      id: `ev:${t.code}`, group: true,
      label: `${t.name}（${t.code}）`,
      children: [
        { id: `ev:${t.code}:has`, insertText: `has_event('${t.code}')`,
          label: '有命中', desc: '本周期存在该类事件即为真（常配 ! 表达"无违规才入围"）' },
        { id: `ev:${t.code}:cnt`, insertText: `event_count('${t.code}')`,
          label: '命中次数', desc: '本周期该类事件条数，可写 >= 2 之类比较' },
        { id: `ev:${t.code}:haskey`, insertText: `has_event('${t.code}','事件标识')`,
          label: '有命中·按标识',
          desc: '把「事件标识」替换成事件里录的标识 key（如 safety），只认该类下这个具体事项；不替换则永远匹配不到' },
        { id: `ev:${t.code}:haslevel`, insertText: `has_event('${t.code}','事件标识',3)`,
          label: '有命中·标识+等级',
          desc: '第二参同上；第三参 3=最低等级，事件等级≥3 才命中，按你的规则改数字；测试数据里事件要带对应标识和等级' },
      ],
    })),
  };
};

/**选项原值组：只列选项单选（valuetype=11）值槽；同 indkey 跨组挂接合并去重*/
const buildOptValueGroup = (gitems: GitemNode[]): EnterVarNode | null => {
  const byInd = new Map<string, { name: string; vals: GitemValueView[] }>();
  for (const gi of gitems) {
    const opts = (gi.values || []).filter((v) => v.valuetype === '11');
    if (!opts.length) { continue; }
    const entry = byInd.get(gi.indkey) ?? { name: gi.indname, vals: [] };
    for (const v of opts) {
      if (!entry.vals.some((x) => x.valuekey === v.valuekey)) { entry.vals.push(v); }
    }
    byInd.set(gi.indkey, entry);
  }
  if (!byInd.size) { return null; }
  return {
    id: 'g:opt', group: true, label: '选项原值（opt_value，资格判定用）',
    children: Array.from(byInd.entries()).map(([indkey, entry]) => ({
      id: `oi:${indkey}`, group: true,
      label: `${entry.name}（${indkey}）`,
      children: entry.vals.map((v) => ({
        id: `oiv:${indkey}:${v.valuekey}`,
        insertText: `opt_value('${indkey}', '${v.valuekey}')`,
        label: v.name,
        desc: '与选项字符串 == / != 比较；未填报时不拦（nil != \'x\' 为真）',
      })),
    })),
  };
};

/**外部参数组：全项目评价组 PARAMJSON 声明汇总；空集整组不显示*/
const buildParamGroup = (paramKeys: Set<string>): EnterVarNode | null => {
  if (!paramKeys.size) { return null; }
  return {
    id: 'g:params', group: true, label: '外部参数（引用其他项目结果）',
    children: Array.from(paramKeys).map((k) => ({
      id: `pm:${k}`, insertText: `{param.${k}}`,
      label: k, desc: '评价组上声明的外部参数（实例聚合后的数值）',
    })),
  };
};

/**造 ENTER 语境插入树（空组自动剔除，顺序固定：函数→运行变量→组总分→事件→选项→参数）*/
export const buildEnterVarTree = (input: EnterTreeInput): EnterVarNode[] => {
  const tree: EnterVarNode[] = [
    buildFunctionGroup(input.rootGrpkey),
    buildRuntimeGroup(),
    buildNodeGroup(input.groups, input.rootGrpkey),
  ];
  const eventGroup = buildEventGroup(input.eventTypes);
  if (eventGroup) { tree.push(eventGroup); }
  const optGroup = buildOptValueGroup(input.gitems);
  if (optGroup) { tree.push(optGroup); }
  const paramGroup = buildParamGroup(input.paramKeys);
  if (paramGroup) { tree.push(paramGroup); }
  return tree;
};
