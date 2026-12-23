/**
 * 指标库得分公式（LIB）变量树工厂（2026-11-27 旧 formula_insert_win 退役站）。
 *
 * 三组结构：
 * 1. 函数模板：7 标量函数，全部用本指标真实值 key 代入（治旧窗 sales_amount 假占位插进来必报错的老毛病）；
 *    本指标无非佐证计分值时整组灰化（配了也会被保存口拒）；
 * 2. 内置参数：{grp.unit.total}/{sheet.coef}/{param.xxx}（沿用旧插入窗能力，运行期引擎环境提供）；
 * 3. 本指标值：五段式坐标 {grp.unit.item.INDKEY.VALUEKEY}，仅数字/选项入树，数字型挂四属性；
 *    佐证值与文本/日期/附件等非计分值不进树（不给点了必错的叶子，手敲仍由校验器拦）。
 * 跨指标引用本树不提供叶子（无上下文不知道邻居），需要时手敲，校验器放行。
 */
import type { FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import { SCORABLE_TYPES, SCORE_VALUE_SCOPE_NOTE } from './perfformula';
import type { LibFormulaCtx, LibFormulaValue } from './perf_lib_formula';

/**值型中文名（与 perfindicator 字典 VALUE_TYPE_OPTIONS 同码）*/
const VALUE_TYPE_TEXT: Record<string, string> = {
  '1': '文本', '2': '长文本', '3': '数字', '4': '日期', '7': '附件', '11': '选项单选',
};

/**数字型值可挂的四属性（与后端 NUMBER_VALUE_ATTRS 同源）*/
const NUM_ATTRS: Array<[string, string, string]> = [
  ['targetval', '目标值', '挂接层配置的目标值'],
  ['baseval', '底线值', '挂接层配置的底线值'],
  ['stretchval', '挑战值', '挂接层配置的挑战值'],
  ['unit', '计量单位', '该值配置的计量单位'],
];

const fiveSeg = (indkey: string, valuekey: string, attr?: string) =>
  `{grp.unit.item.${indkey}.${valuekey}${attr ? `.${attr}` : ''}}`;

/**函数模板组：取本指标第一个非佐证可计分值真实代入，不足时按单参/灰化降级*/
const fnGroup = (ctx: LibFormulaCtx): FormulaNode => {
  const scorable = ctx.values.filter(
    (v) => SCORABLE_TYPES.has(v.valuetype) && v.isassist !== '1');
  const first = scorable[0];
  if (!first) {
    return {
      id: 'l:fn', group: true, disabled: true, label: '函数模板（蛇形小写）',
      children: [{ id: 'l:fn:empty', disabled: true,
        label: '本指标无非佐证计分值（数字/选项），不能配置得分公式' }],
    };
  }
  const own = fiveSeg(ctx.ownIndkey, first.valuekey);
  //属性叶仅数字型可挂：取第一个数字型值；纯选项型指标没有数字值
  const firstNumber = scorable.find((v) => v.valuetype === '3');
  const ownTarget = firstNumber
    ? fiveSeg(ctx.ownIndkey, firstNumber.valuekey, 'targetval')
    : null;
  const second = scorable[1];
  const secondSeg = second ? fiveSeg(ctx.ownIndkey, second.valuekey) : null;

  const children: FormulaNode[] = [
    //有数字值=达目标值得分形态；纯选项型=字面阈值形态（60 按需改），两种插进来即合法
    { id: 'lfn:if',
      insertText: ownTarget ? `if(${own} >= ${ownTarget}, 100, 0)` : `if(${own} >= 60, 100, 0)`,
      label: 'if 条件取值',
      desc: ownTarget
        ? 'if(条件, 真值, 假值)；达目标值得 100，否则 0，阈值按需改'
        : 'if(条件, 真值, 假值)；选项型指标用字面阈值（60 按需改），目标值属性仅数字型值可挂' },
    { id: 'lfn:case', insertText: `case_range(${own}, 60, 80, 80, 100, 100)`,
      label: 'case_range 区间映射', desc: 'x<80→60，80≤x<100→80，x≥100→100，阈值/映射值按需改' },
    { id: 'lfn:sum',
      insertText: secondSeg ? `sum(${own}, ${secondSeg})` : `sum(${own})`,
      label: 'sum 求和', desc: secondSeg ? '已代入本指标两个真实计分值' : '只有一个可计分值，先给单参，可自行补参数' },
    { id: 'lfn:avg',
      insertText: secondSeg ? `avg(${own}, ${secondSeg})` : `avg(${own})`,
      label: 'avg 平均', desc: '对多个值取平均' },
    { id: 'lfn:max',
      insertText: secondSeg ? `max(${own}, ${secondSeg})` : `max(${own})`,
      label: 'max 取大', desc: '取多个值中的最大值' },
    //有数字值=达成率封顶；纯选项型=直接对值封顶 100
    { id: 'lfn:min',
      insertText: ownTarget ? `min(${own} / ${ownTarget} * 100, 100)` : `min(${own}, 100)`,
      label: 'min 取小/封顶',
      desc: ownTarget ? '达成率封顶示例：实际/目标*100，最高 100 分' : '选项型指标直接对值封顶 100；目标值属性仅数字型值可挂' },
  ];
  if (secondSeg) {
    children.push({ id: 'lfn:count', insertText: `count(${own}, ${secondSeg})`,
      label: 'count 计数', desc: '统计多个值中非空值的个数' });
  }
  return { id: 'l:fn', group: true, label: '函数模板（蛇形小写）', children };
};

/**内置参数组（运行期引擎环境提供；形态校验放行，与旧插入窗三叶一致）*/
const paramGroup = (): FormulaNode => ({
  id: 'l:param', group: true, label: '内置参数（占位符，运行时替换为值）',
  children: [
    { id: 'lp:unit-total', insertText: '{grp.unit.total}',
      label: '单元合计', desc: '该评分单元在组内的汇总分（评价人聚合后的单元值）' },
    { id: 'lp:sheet-coef', insertText: '{sheet.coef}',
      label: '考核表调节系数', desc: '按人调节的负荷与价值系数，默认 1.0' },
    { id: 'lp:param', insertText: '{param.xxx}',
      label: '外部参数', desc: '评价组上声明的外部参数；xxx 换成参数 key' },
  ],
});

/**单个值节点（调用方已过滤为非佐证数字/选项值；数字型带四属性）*/
const valueNode = (indkey: string, v: LibFormulaValue): FormulaNode => ({
  id: `lv:${v.valuekey}`,
  group: true,
  label: `${v.name}（${v.valuekey}）`,
  children: [
    { id: `lv:${v.valuekey}:raw`,
      insertText: fiveSeg(indkey, v.valuekey),
      label: '本期实际值', desc: `${VALUE_TYPE_TEXT[v.valuetype] ?? v.valuetype}·评价期录入` },
    ...(v.valuetype === '3'
      ? NUM_ATTRS.map(([attr, label, desc]) => ({
        id: `lv:${v.valuekey}:${attr}`,
        insertText: fiveSeg(indkey, v.valuekey, attr),
        label, desc,
      }))
      : []),
  ],
});

/**造指标库得分公式变量树（仅非佐证数字/选项值入树，其他值不占节点）*/
export const buildLibVarTree = (ctx: LibFormulaCtx): FormulaNode[] => {
  const groups: FormulaNode[] = [fnGroup(ctx), paramGroup()];
  const usable = ctx.values.filter(
    (v) => v.isassist !== '1' && SCORABLE_TYPES.has(v.valuetype));
  if (usable.length > 0) {
    groups.push({
      id: 'l:own', group: true,
      label: `本指标值（${ctx.ownIndkey}）`,
      children: usable.map((v) => valueNode(ctx.ownIndkey, v)),
    });
  }
  groups.push({ id: 'l:scope-note', disabled: true, label: '可引用值范围', desc: SCORE_VALUE_SCOPE_NOTE });
  return groups;
};
