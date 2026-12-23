/**
 * 组公式变量树工厂（2026-11-27 公式编辑器推广，从 perf_formula_editor 内联逻辑迁出）。
 *
 * 按 CHILD（下级汇总）/ITEM（票内指标汇总）两语境，把 FormulaCtx 现成的组/单元/挂接/
 * 参数数据造成 FormulaTreePanel 可直接消费的 FormulaNode[]；纯收集子组灰化禁插、
 * 非数值值槽灰化，口径与 perfformula.validateFormula 的硬拦一一对应。
 *
 * 顺带修旧瑕疵：旧内联件 ITEM 场景的函数模板示例用的是 {grp.*} 坐标（ITEM 域必被校验拦），
 * 本工厂按场景给合法示例（ITEM 用 {ind.}/{weight.}）。
 */
import type { FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import { SCORABLE_TYPES, type FormulaCtx } from './perfformula';
import type { GitemNode } from './perfproject';

/**值型中文名（仅列白名单 6 型，与后端 PerfValueType 同码）*/
const VALUE_TYPE_TEXT: Record<string, string> = {
  '1': '文本', '2': '长文本', '3': '数字', '4': '日期', '7': '附件', '11': '选项单选',
};

/**行模板（expr）模式：动态加行且 aggrfunc 为 {expr,aggr,tpl} JSON——塌缩仅一个合成分，值槽不可单取*/
const isExprRowMode = (g: GitemNode): boolean =>
  g.dynamicadd === '1' && !!g.aggrfunc && g.aggrfunc.trim().startsWith('{');

/**可引用坐标：value=参与运算的分变量，weight=配套权重变量（CHILD=下级；ITEM=挂接指标）*/
interface RefCoord {
  key: string;
  value: string;
  weight: string;
}

/**CHILD 可引用坐标：有子组取直接子组（纯收集组跳过），否则（评价组）取本组评分单元*/
const childRefCoords = (ctx: FormulaCtx): RefCoord[] => {
  if (ctx.childGroups.length > 0) {
    return ctx.childGroups
      .filter((g) => !ctx.nonScorableChildKeys?.has(g.grpkey))
      .map((g) => ({
        key: g.grpkey,
        value: `{grp.${g.grpkey}.total}`,
        weight: `{grp.${g.grpkey}.weight}`,
      }));
  }
  return ctx.units.map((u) => ({
    key: u.unitkey,
    value: `{grp.${u.unitkey}.total}`,
    weight: `{grp.${u.unitkey}.weight}`,
  }));
};

/**ITEM 可引用坐标：本组挂接指标的票内得分+权重*/
const itemRefCoords = (ctx: FormulaCtx): RefCoord[] =>
  ctx.gitems.map((g) => ({
    key: g.indkey,
    value: `{ind.${g.indkey}}`,
    weight: `{weight.${g.indkey}}`,
  }));

/**无可用对象时的整组灰化占位（insertText 缺省=叶子点击不上抛）*/
const noRefLeaf = (scope: 'CHILD' | 'ITEM'): FormulaNode[] => [{
  id: 'fn:empty',
  label: scope === 'CHILD'
    ? '暂无可引用对象，请先配置下级分组/评分单元'
    : '暂无可引用对象，请先挂接指标',
  disabled: true,
}];

/**
 * 函数模板组：坐标直接代入当前上下文的真实 key（不再用 a/b 假占位——假占位插进来必报
 * "不在直接下级中"）。取前两个可引用对象造双参雏形，只有一个时收单参，一个都没有则整组灰化。
 */
const fnGroup = (scope: 'CHILD' | 'ITEM', ctx: FormulaCtx): FormulaNode => {
  const refs = scope === 'CHILD' ? childRefCoords(ctx) : itemRefCoords(ctx);
  if (refs.length === 0) {
    return { id: 'g:fn', group: true, disabled: true, label: '函数模板（蛇形小写）',
      children: noRefLeaf(scope) };
  }
  const r1 = refs[0];
  const r2 = refs[1];
  const refText = refs.slice(0, 2).map((r) => r.key).join('、');
  const childWord = scope === 'CHILD' ? '下级' : '指标';
  /**双参用前两个真实对象；单参回退单参形态（min 单参保留与 100 封顶的经典示例）*/
  const pair = (fn: string): string =>
    r2 ? `${fn}(${r1.value}, ${r2.value})` : `${fn}(${r1.value})`;
  const children: FormulaNode[] = [
    { id: 'fn:weighted',
      insertText: r2
        ? `${r1.value}*${r1.weight}/100 + ${r2.value}*${r2.weight}/100`
        : `${r1.value}*${r1.weight}/100`,
      label: '加权合计模板（权重自动跟随）',
      desc: `已代入${childWord} ${refText} 的配置权重，调权重无需改公式；权重百分制须 /100` },
    { id: 'fn:sum', insertText: pair('sum'), label: 'sum 求和',
      desc: `多个${childWord}分量相加（当前代入：${refText}）` },
    { id: 'fn:avg', insertText: pair('avg'), label: 'avg 平均',
      desc: `多个${childWord}取平均（当前代入：${refText}）` },
    { id: 'fn:max', insertText: pair('max'), label: 'max 取大', desc: '取多个值中的最大值' },
    { id: 'fn:min',
      insertText: r2 ? `min(${r1.value}, ${r2.value})` : `min(${r1.value}, 100)`,
      label: 'min 取小/封顶', desc: r2 ? '取两个值中的较小值' : '示例：分量与 100 取小封顶' },
    { id: 'fn:if', insertText: `if(${r1.value} >= 60, ${r1.value}, 0)`,
      label: 'if 条件取值', desc: 'if(条件, 真值, 假值)，阈值 60 按需修改' },
  ];
  return { id: 'g:fn', group: true, label: '函数模板（蛇形小写）', children };
};

/**内置参数组：sheet.coef 免声明 + 已声明的外部参数*/
const builtinGroup = (ctx: FormulaCtx): FormulaNode => ({
  id: 'g:builtin', group: true, label: '内置参数',
  children: [
    { id: 'b:coef', insertText: '{sheet.coef}', label: '考核表调节系数',
      desc: '按人调节的负荷/价值系数，默认 1.0' },
    ...Array.from(ctx.paramKeys).map((k) => ({
      id: `b:p:${k}`, insertText: `{param.${k}}`, label: k,
      desc: '外部参数（本项目评价组声明）',
    })),
  ],
});

/**CHILD 变量：有直接子组→子组四内置量；否则（评价组）→本组单元合计/权重。
 * 纯收集子组整组灰化禁插，与后端 nonScorableChildNames 硬拦同口径*/
const childRefsGroup = (ctx: FormulaCtx): FormulaNode => {
  if (ctx.childGroups.length > 0) {
    return {
      id: 'g:children', group: true, label: '直接下级分组（仅直接孩子）',
      children: ctx.childGroups.map((g) => {
        const nonScorable = !!ctx.nonScorableChildKeys?.has(g.grpkey);
        const disabledDesc = '纯收集组（无计分指标，永不出分），不能在公式中引用';
        return {
          id: `c:${g.id}`, group: true, disabled: nonScorable,
          label: nonScorable ? `${g.name}（${g.grpkey}）·纯收集·不出分` : `${g.name}（${g.grpkey}）`,
          children: [
            { id: `c:${g.id}:total`, insertText: `{grp.${g.grpkey}.total}`, label: '合计',
              desc: nonScorable ? disabledDesc : '该子组的汇总分', disabled: nonScorable },
            { id: `c:${g.id}:max`, insertText: `{grp.${g.grpkey}.maxscore}`, label: '上限分',
              desc: nonScorable ? disabledDesc : '该子组配置的上限分', disabled: nonScorable },
            { id: `c:${g.id}:init`, insertText: `{grp.${g.grpkey}.initscore}`, label: '起始分',
              desc: nonScorable ? disabledDesc : '该子组配置的起始分', disabled: nonScorable },
            { id: `c:${g.id}:weight`, insertText: `{grp.${g.grpkey}.weight}`, label: '权重',
              desc: nonScorable ? disabledDesc : '该子组配置权重（百分制，公式中须 /100）', disabled: nonScorable },
          ],
        };
      }),
    };
  }
  return {
    id: 'g:units', group: true, label: '评分单元（本组直接下级，取合计/权重）',
    children: ctx.units.map((u) => ({
      id: `u:${u.id}`, group: true,
      label: `${u.name}（${u.unitkey}）`,
      children: [
        { id: `u:${u.id}:total`, insertText: `{grp.${u.unitkey}.total}`, label: '合计',
          desc: '该评价人单元的单元分（票间聚合产出）' },
        { id: `u:${u.id}:weight`, insertText: `{grp.${u.unitkey}.weight}`, label: '权重',
          desc: '该单元配置权重（百分制，公式中须 /100）' },
      ],
    })),
  };
};

/**ITEM 变量：本组挂接指标的票内得分/权重/原始值（不跨评价人；非数值值槽灰化、行模板模式禁原值）*/
const itemRefsGroup = (ctx: FormulaCtx): FormulaNode => ({
  id: 'g:item-inds', group: true,
  label: ctx.gitems.length > 0 ? '本组指标项（本票得分/权重/原始值）' : '本组指标项（尚未挂接指标）',
  children: ctx.gitems.map((g) => {
    const exprMode = isExprRowMode(g);
    const valueGroup: FormulaNode = {
      id: `ii:${g.id}:vals`, group: true, disabled: exprMode,
      label: '原始值（{val.指标key.值key}）',
      desc: exprMode ? '行模板模式：各值已在动态行模板内消费，仅产出合成分，值槽不可单独引用' : undefined,
      children: (g.values || []).map((v) => {
        const scorable = SCORABLE_TYPES.has(v.valuetype);
        const assist = v.isassist === '1';
        return {
          id: `ii:${g.id}:val:${v.valuekey}`,
          insertText: scorable ? `{val.${g.indkey}.${v.valuekey}}` : undefined,
          label: `${v.name}（${v.valuekey}）${assist ? '·佐证值' : ''}`,
          disabled: !scorable,
          desc: !scorable
            ? `${VALUE_TYPE_TEXT[v.valuetype] ?? '非数值'}型不能参与数值公式，仅留痕`
            : v.valuetype === '11'
              ? '单选取值=所选档的档分（档分缺失视为该槽缺值）'
              : '数字录入值（动态多行已按行间聚合塌缩为单值）',
        };
      }),
    };
    return {
      id: `ii:${g.id}`, group: true,
      label: `${g.indname}（${g.indkey}）`,
      children: [
        { id: `ii:${g.id}:score`, insertText: `{ind.${g.indkey}}`, label: '票内得分',
          desc: '该指标项在本评价人票内的得分（指标计算公式/档分归约产出）' },
        { id: `ii:${g.id}:weight`, insertText: `{weight.${g.indkey}}`, label: '权重',
          desc: '该指标项的配置权重（百分制，公式中须 /100）' },
        valueGroup,
      ],
    };
  }),
});

/**造组公式变量树（CHILD=函数+下级+内置参数；ITEM=函数+挂接指标+内置参数；空组保留由面板显空态）*/
export const buildGroupVarTree = (scope: 'CHILD' | 'ITEM', ctx: FormulaCtx): FormulaNode[] =>
  scope === 'CHILD'
    ? [fnGroup('CHILD', ctx), childRefsGroup(ctx), builtinGroup(ctx)]
    : [fnGroup('ITEM', ctx), itemRefsGroup(ctx), builtinGroup(ctx)];
