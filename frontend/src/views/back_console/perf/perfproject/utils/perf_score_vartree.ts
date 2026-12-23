/**
 * 覆盖公式（SCORE，五段式）变量树工厂（2026-11-27 公式编辑器推广第三站）。
 *
 * 三组结构：函数模板（真实值 key 代入，无假占位）/本指标值（仅数字/选项入树，数字型挂四属性）/
 * 同组他指标（跨指标点插，同样只列数字/选项；后端 checkGitemFormula 支持，旧插入窗只能手敲）。
 * 坐标前缀固定 {grp.unit.item.INDKEY.VALUEKEY}，与指标库 formula 模式同源。
 */
import type { FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import { SCORABLE_TYPES, SCORE_VALUE_SCOPE_NOTE } from './perfformula';
import type { ScoreFormulaCtx } from './perf_score_formula';
import type { GitemNode, GitemValueView } from './perfproject';

/**值型中文名（仅列白名单 6 型，与后端 PerfValueType 同码）*/
const VALUE_TYPE_TEXT: Record<string, string> = {
  '1': '文本', '2': '长文本', '3': '数字', '4': '日期', '7': '附件', '11': '选项单选',
};

/**数字型值可挂的四属性（与后端 NUMBER_VALUE_ATTRS 同源）*/
const NUM_ATTRS: Array<[string, string, string]> = [
  ['targetval', '目标值', '挂接级配置的目标值'],
  ['baseval', '底线值', '挂接级配置的底线值'],
  ['stretchval', '挑战值', '挂接级配置的挑战值'],
  ['unit', '计量单位', '该值配置的计量单位'],
];

const fiveSeg = (indkey: string, valuekey: string, attr?: string) =>
  `{grp.unit.item.${indkey}.${valuekey}${attr ? `.${attr}` : ''}}`;

/**可进得分公式的值：数字/选项且不是佐证值（与后端 checkScoreValueRef 同口径）*/
const isUsableValue = (v: GitemValueView): boolean =>
  SCORABLE_TYPES.has(v.valuetype) && v.isassist !== '1';

/**单个指标的值节点组（只保留数字/选项；本指标数字型带四属性，他指标只给原值叶）*/
const valueNodes = (
  idPrefix: string,
  indkey: string,
  values: GitemValueView[],
  withAttrs: boolean,
): FormulaNode[] => values
  .filter((v) => isUsableValue(v))
  .map((v) => ({
    id: `${idPrefix}:${v.valuekey}`,
    group: true,
    label: `${v.name}（${v.valuekey}）`,
    children: [
      { id: `${idPrefix}:${v.valuekey}:raw`, insertText: fiveSeg(indkey, v.valuekey),
        label: '本期实际值',
        desc: `${VALUE_TYPE_TEXT[v.valuetype] ?? v.valuetype}·评价期录入` },
      //仅本指标数字型给属性叶（后端 attr 仅允许挂数字型值）
      ...(withAttrs && v.valuetype === '3'
        ? NUM_ATTRS.map(([attr, label, desc]) => ({
          id: `${idPrefix}:${v.valuekey}:${attr}`,
          insertText: fiveSeg(indkey, v.valuekey, attr),
          label, desc,
        }))
        : []),
    ],
  }));

/**函数模板组：取本指标第一个可计分値做真实代入，不足时按单参/灰化降级。
 * 注意 .targetval 等属性只能挂数字型（3）值，纯选项型（11）指标改给字面阈值/封顶形态*/
const fnGroup = (ctx: ScoreFormulaCtx): FormulaNode => {
  const firstScorable = ctx.values.find((v) => isUsableValue(v));
  if (!firstScorable) {
    return {
      id: 's:fn', group: true, disabled: true, label: '函数模板（蛇形小写）',
      children: [{ id: 's:fn:empty', disabled: true,
        label: '本指标无可计分值（数字/选项），不能配置得分公式' }],
    };
  }
  const own = fiveSeg(ctx.ownIndkey, firstScorable.valuekey);
  //属性叶仅数字型可挂：取第一个数字型值；纯选项型指标没有数字值
  const firstNumber = ctx.values.find((v) => v.valuetype === '3' && v.isassist !== '1');
  const ownTarget = firstNumber
    ? fiveSeg(ctx.ownIndkey, firstNumber.valuekey, 'targetval')
    : null;
  //第二参数：本指标第二个可计分值，否则取同组他指标第一个值
  const secondScorable = ctx.values.filter((v) => isUsableValue(v))[1];
  const sibling = ctx.siblings.find((g) => g.indkey !== ctx.ownIndkey
    && (g.values || []).some((v) => isUsableValue(v)));
  const sibValue = sibling?.values.find((v) => isUsableValue(v));
  const second = secondScorable
    ? fiveSeg(ctx.ownIndkey, secondScorable.valuekey)
    : sibValue ? fiveSeg(sibling!.indkey, sibValue.valuekey) : null;

  const children: FormulaNode[] = [
    //有数字值=达目标值得分形态；纯选项型=字面阈值形态（60 按需改），两种都插进来即合法
    { id: 'sfn:if',
      insertText: ownTarget
        ? `if(${own} >= ${ownTarget}, 100, 0)`
        : `if(${own} >= 60, 100, 0)`,
      label: 'if 条件取值',
      desc: ownTarget
        ? 'if(条件, 真值, 假值)；达目标值得 100，否则 0，阈值按需改'
        : 'if(条件, 真值, 假值)；选项型指标用字面阈值（60 按需改），目标值属性仅数字型值可挂' },
    { id: 'sfn:case', insertText: `case_range(${own}, 60, 80, 80, 100, 100)`,
      label: 'case_range 区间映射', desc: 'x<80→60，80≤x<100→80，x≥100→100，阈值/映射值按需改' },
    { id: 'sfn:sum',
      insertText: second ? `sum(${own}, ${second})` : `sum(${own})`,
      label: 'sum 求和', desc: second ? '已代入本指标/同组他指标两个真实值' : '只有一个可计分值，先给单参，可自行补参数' },
    { id: 'sfn:avg',
      insertText: second ? `avg(${own}, ${second})` : `avg(${own})`,
      label: 'avg 平均', desc: '对多个值取平均' },
    { id: 'sfn:max',
      insertText: second ? `max(${own}, ${second})` : `max(${own})`,
      label: 'max 取大', desc: '取多个值中的最大值' },
    //有数字值=达成率封顶；纯选项型=直接对值封顶 100
    { id: 'sfn:min',
      insertText: ownTarget ? `min(${own} / ${ownTarget} * 100, 100)` : `min(${own}, 100)`,
      label: 'min 取小/封顶',
      desc: ownTarget ? '达成率封顶示例：实际/目标*100，最高 100 分' : '选项型指标直接对值封顶 100；目标值属性仅数字型值可挂' },
  ];
  if (second) {
    children.push({ id: 'sfn:count', insertText: `count(${own}, ${second})`,
      label: 'count 计数', desc: '统计多个值中非空值的个数' });
  }
  return { id: 's:fn', group: true, label: '函数模板（蛇形小写）', children };
};

/**造覆盖公式变量树（只列数字/选项值；无可用值的指标/分组不出空节点）*/
export const buildScoreVarTree = (ctx: ScoreFormulaCtx): FormulaNode[] => {
  const groups: FormulaNode[] = [fnGroup(ctx)];
  const ownValues = valueNodes('sown', ctx.ownIndkey, ctx.values, true);
  if (ownValues.length) {
    groups.push({
      id: 's:own', group: true,
      label: `本指标值（${ctx.ownIndkey}）`,
      children: ownValues,
    });
  }
  const otherGroups = ctx.siblings
    .filter((g) => g.indkey !== ctx.ownIndkey)
    .map((g: GitemNode): FormulaNode => ({
      id: `ssib:${g.indkey}`, group: true,
      label: `同组他指标·${g.indname}（${g.indkey}）`,
      children: valueNodes(`ssib:${g.indkey}`, g.indkey, g.values || [], false),
    }))
    .filter((g) => (g.children?.length ?? 0) > 0);
  if (otherGroups.length) {
    groups.push({ id: 's:siblings', group: true, label: '同组他指标（跨指标引用）', children: otherGroups });
  }
  groups.push({ id: 's:scope-note', disabled: true, label: '可引用值范围', desc: SCORE_VALUE_SCOPE_NOTE });
  return groups;
};
