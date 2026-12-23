/**
 * 动态行行公式（ROW，{row}/{rows}/{echo} 方言）变量树工厂（2026-11-27 公式编辑器推广第四站）。
 *
 * 四组结构：函数模板（真实值 key 代入，无假占位）/本指标数字值（行变量+三档属性）/
 * 行间聚合（所有动态行）/回显源（前排已交票；限定源单元 key 不具名，语法进描述文案手敲）。
 * 变量世界只有本指标数字型值，与后端 checkRowExprStructure 同尺；无数字值时函数组灰化。
 */
import type { FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import type { RowFormulaCtx } from './perf_row_formula';
import type { GitemValueView } from './perfproject';

/**三档属性（行方言无 unit，与后端 ROW_VAR_PATTERN 同源）*/
const ROW_ATTRS: Array<[string, string, string]> = [
  ['targetval', '目标值', '挂接级三级目标值'],
  ['baseval', '底线值', '挂接级三级目标值'],
  ['stretchval', '挑战值', '挂接级三级目标值'],
];
const AGGR_LABEL: Record<string, string> = { sum: '之和', avg: '平均', max: '最大', min: '最小' };

const rowVar = (vk: string, attr?: string) => `{row.${vk}${attr ? `.${attr}` : ''}}`;
const rowsVar = (vk: string, fn: string) => `{rows.${vk}.${fn}}`;
const echoVar = (vk: string) => `{echo.${vk}}`;
const echoRowsVar = (vk: string, fn: string) => `{echo.rows.${vk}.${fn}}`;

/**函数模板组：取前两个数字值做真实代入，不足时单参/灰化降级*/
const fnGroup = (ctx: RowFormulaCtx): FormulaNode => {
  const nums = ctx.values.filter((v) => v.valuetype === '3');
  if (nums.length === 0) {
    return {
      id: 'r:fn', group: true, disabled: true, label: '函数模板（蛇形小写）',
      children: [{ id: 'r:fn:empty', disabled: true,
        label: '本指标没有数字型值，不能配置动态行公式' }],
    };
  }
  const first = nums[0];
  const second = nums[1] as GitemValueView | undefined;
  const a = rowVar(first.valuekey);
  const aTarget = rowVar(first.valuekey, 'targetval');
  const b = second ? rowVar(second.valuekey) : null;
  const children: FormulaNode[] = [
    { id: 'rfn:if', insertText: `if(${a} >= ${aTarget}, 100, 0)`,
      label: 'if 条件取值', desc: 'if(条件, 真值, 假值)；本行达目标值得 100，否则 0，阈值按需改' },
    { id: 'rfn:case_range', insertText: `case_range(${a}, 60, 80, 80, 100, 100)`,
      label: 'case_range 区间映射', desc: 'x<80→60，80≤x<100→80，x≥100→100，阈值/映射值按需改' },
    { id: 'rfn:sum', insertText: b ? `sum(${a}, ${b})` : `sum(${a})`,
      label: 'sum 求和', desc: b ? '已代入本指标两个真实数字值' : '只有一个数字值，先给单参，可自行补参数' },
    { id: 'rfn:avg', insertText: b ? `avg(${a}, ${b})` : `avg(${a})`,
      label: 'avg 平均', desc: '对本行多个值取平均' },
    { id: 'rfn:max', insertText: b ? `max(${a}, ${b})` : `max(${a})`,
      label: 'max 取大', desc: '取本行最大值' },
    { id: 'rfn:min', insertText: b ? `min(${a}, ${b})` : `min(${a})`,
      label: 'min 取小', desc: '取本行最小值' },
  ];
  if (b && second) {
    children.push({ id: 'rfn:count', insertText: `count(${a}, ${b})`,
      label: 'count 计数', desc: '统计本行中非空值的个数' });
    //动态权重加权平均是行公式头号场景：本行得分×本行权重/权重列合计
    children.push({
      id: 'rfn:weighted', insertText: `${a}*${b}/${rowsVar(second.valuekey, 'sum')}`,
      label: '加权平均（行间归一化）',
      desc: `本行${first.name}×本行${second.name}÷所有行${second.name}合计；多行再按外层 sum 聚合即动态权重加权平均`,
    });
  }
  return { id: 'r:fn', group: true, label: '函数模板（每行先算出一个值，再按行间方式聚合）', children };
};

/**造行公式变量树（无数字值时后三组为空，函数组显灰化空态）*/
export const buildRowVarTree = (ctx: RowFormulaCtx): FormulaNode[] => {
  const nums = ctx.values.filter((v) => v.valuetype === '3');
  const groups: FormulaNode[] = [fnGroup(ctx)];
  if (nums.length === 0) { return groups; }

  groups.push({
    id: 'r:row-values', group: true, label: '本指标数字值（行变量 {row.值key}）',
    children: nums.map((v): FormulaNode => ({
      id: `rv:${v.valuekey}`, group: true, label: `${v.name}（${v.valuekey}）`,
      children: [
        { id: `rv:${v.valuekey}:raw`, insertText: rowVar(v.valuekey),
          label: '本期实际值', desc: '该行录入值' },
        ...ROW_ATTRS.map(([attr, label, desc]): FormulaNode => ({
          id: `rv:${v.valuekey}:${attr}`, insertText: rowVar(v.valuekey, attr), label, desc,
        })),
      ],
    })),
  });

  groups.push({
    id: 'r:rows-aggr', group: true, label: '行间聚合（所有动态行 {rows.值key.聚合}）',
    children: nums.flatMap((v) => (Object.keys(AGGR_LABEL) as Array<keyof typeof AGGR_LABEL>)
      .map((fn): FormulaNode => ({
        id: `ra:${v.valuekey}:${fn}`, insertText: rowsVar(v.valuekey, fn),
        label: `${v.name}·所有行${AGGR_LABEL[fn]}`,
        desc: `全部动态行${v.name}的${AGGR_LABEL[fn]}（空行不计）`,
      }))),
  });

  groups.push({
    id: 'r:echo', group: true,
    label: '回显源值（{echo.…}，需评价单元配置前排回显并勾选该字段）',
    children: nums.flatMap((v): FormulaNode[] => [
      { id: `re:${v.valuekey}:peer`, insertText: echoVar(v.valuekey),
        label: `${v.name}·前排同行值`,
        desc: '前排已交票中同一动态行（按行序号对齐）的该值；多源时=职次最近源；指定源手敲 {echo.单元标识.' + v.valuekey + '}' },
      ...(Object.keys(AGGR_LABEL) as Array<keyof typeof AGGR_LABEL>).map((fn): FormulaNode => ({
        id: `re:${v.valuekey}:${fn}`, insertText: echoRowsVar(v.valuekey, fn),
        label: `${v.name}·前排所有行${AGGR_LABEL[fn]}`,
        desc: `前排票全部动态行${v.name}的${AGGR_LABEL[fn]}；指定源手敲 {echo.单元标识.rows.${v.valuekey}.${fn}}`,
      })),
    ]),
  });
  return groups;
};
