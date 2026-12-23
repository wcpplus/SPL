/**
 * 连线条件「公式构造」变量树工厂（2026-11-27）。
 *
 * 把 loadAllVars 的分组变量（sys 系统变量 + 各节点表单字段/决策变量/动作输出）
 * 转成公共树面板 formula_tree_panel 吃的 FormulaNode 结构，并在顶部固定加一组函数模板
 * （is_null + FlowFunctions 8 个，与后端 FlowExpressionEngine 注册函数同源）。
 * 本工厂只做结构转换，不做变量语义校验（失效变量由翻译器红标签软提示）。
 */
import type { FormulaNode } from '@/views/back_console/perf/perfindicator/components/formula_tree_panel.vue';

/**loadAllVars 返回的叶子变量（与 flowedge_condition_win 的 VarMeta 同构）*/
export interface FlowVarMeta {
  key: string;
  label: string;
  vtype?: string;
  source?: string;
  multi?: boolean;
  multiType?: string;
}
/**loadAllVars 返回的变量分组*/
export interface FlowVarGroup {
  key: string;
  label: string;
  children?: FlowVarMeta[];
}

/**函数模板（insertText 给调用骨架，零参函数给完整调用；参数说明放 desc）*/
const FUNCTION_TEMPLATES: Array<{ name: string; insertText: string; desc: string }> = [
  { name: '判空 is_null', insertText: 'is_null(', desc: "变量不存在/为 null 时返回 true，如 is_null(FLOW_X.f001)" },
  { name: '当前时间 dateNow', insertText: 'dateNow()', desc: '当前时间，14 位 yyyyMMddHHmmss' },
  { name: '时间加减 dateAdd', insertText: 'dateAdd(', desc: "dateAdd(时间, 数量, 单位)，单位 'd'天/'h'时/'m'分，数量正加负减" },
  { name: '时间格式化 dateFmt', insertText: 'dateFmt(', desc: "dateFmt(时间, 格式)，如 dateFmt(sys.startTime, 'yyyy-MM-dd')" },
  { name: '相差天数 daysBetween', insertText: 'daysBetween(', desc: 'daysBetween(t1, t2)：t2 − t1 的天数差' },
  { name: '拼接 concat', insertText: 'concat(', desc: 'concat(a, b, …)：拼接多个值，null 按空串处理' },
  { name: '截取 substr', insertText: 'substr(', desc: 'substr(s, start[, end])：截取子串，end 省略取到末尾' },
  { name: '长度 len', insertText: 'len(', desc: 'len(s)：字符串长度' },
  { name: '数字格式化 numFmt', insertText: 'numFmt(', desc: "numFmt(n, 格式)，如 numFmt(score, '0.00')" },
];

/**开窗载入的分组变量 → key→元数据 Map（翻译器查名用）*/
export const buildFlowVarMap = (groups: FlowVarGroup[]): Map<string, FlowVarMeta> => {
  const map = new Map<string, FlowVarMeta>();
  for (const g of groups || []) {
    for (const item of g.children || []) {
      if (item?.key) { map.set(item.key, item); }
    }
  }
  return map;
};

/**构造公式编辑器变量树（函数模板组置顶 + 各来源变量组）*/
export const buildFlowVarTree = (groups: FlowVarGroup[]): FormulaNode[] => {
  const fnGroup: FormulaNode = {
    id: 'flow-fn-group',
    group: true,
    label: '函数模板（点击插到光标处）',
    children: FUNCTION_TEMPLATES.map((fn, i) => ({
      id: `flow-fn-${i}`,
      label: fn.name,
      insertText: fn.insertText,
      desc: fn.desc,
    })),
  };

  const varGroups: FormulaNode[] = (groups || [])
    .filter((g) => (g.children || []).length > 0)
    .map((g) => ({
      id: `flow-g-${g.key}`,
      group: true,
      label: g.label,
      children: (g.children || []).map((item) => ({
        id: `flow-leaf-${g.key}-${item.key}`,
        label: item.label,
        insertText: item.key,
        desc: [item.vtype ? `类型 ${item.vtype}` : '', item.source ? `来源：${item.source}` : '']
          .filter(Boolean).join(' · '),
      })),
    }));

  return [fnGroup, ...varGroups];
};
