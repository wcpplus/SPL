<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" v-model="state.dialogVisible"
    title="连线条件" width="720px" style="background-color: var(--el-skc-theme-body-back-c);"
    class="edge-condition-dialog">
    <!--连线名称：画布标签（留空=默认；条件为决策变量=某按钮值时保存自动预填按钮名）-->
    <div class="edge-name-bar">
      <span class="edge-name-label">连线名称</span>
      <el-input v-model="state.edgeName"  maxlength="16" show-word-limit
        placeholder="如：同意 / 金额>3万（留空按默认显示）" />
    </div>

    <!--并行连线开关（v0.10.0）：parallel 与条件正交（实线可同时带条件，
        无条件=恒开）；系统模式（失败/无人分支）禁用——系统边不允许并行。
        视觉只靠线形：并行=连续实线、普通=虚线，不用颜色区分 -->
    <div class="edge-parallel-bar">
      <el-switch v-model="state.parallel" :disabled="state.mode === 'system'" />
      <span class="edge-parallel-label">并行连线</span>
      <span class="edge-parallel-tip">
        {{ state.mode === 'system'
          ? '系统分支不支持并行'
          : '命中时与其他命中的并行线同时开支路；并行线显示为实线，普通线为虚线；可与条件同时配置' }}
      </span>
    </div>
    <!--模式切换：条件构建器 / 公式构造（手编 Aviator 表达式，内部标识仍为 advanced）/ 系统模式（系统级边语义，低频）-->
    <div class="mode-bar">
      <el-radio-group v-model="state.mode">
        <el-radio-button value="builder">条件构建器</el-radio-button>
        <el-radio-button value="advanced">公式构造</el-radio-button>
        <el-radio-button value="system">系统模式</el-radio-button>
      </el-radio-group>
      <div v-if="state.mode === 'builder' && state.conditionGroups.length > 1" class="relation-switch">
        <el-tag :type="state.groupRelation === 'or' ? 'primary' : 'info'"  effect="plain"
          class="relation-tag" @click="state.groupRelation = 'or'">满足任一组（或）</el-tag>
        <el-tag :type="state.groupRelation === 'and' ? 'success' : 'info'"  effect="plain"
          class="relation-tag" @click="state.groupRelation = 'and'">满足所有组（且）</el-tag>
      </div>
    </div>

    <!--系统模式：连线的系统级语义（失败分支等；容器，后续可扩展更多系统项）-->
    <div v-if="state.mode === 'system'" class="system-mode">
      <el-radio v-model="state.systemKind" value="normal" class="system-item">
        <span class="system-item-main">普通连线</span>
        <span class="system-item-desc">默认，按条件或无条件正常流转</span>
      </el-radio>
      <el-radio v-model="state.systemKind" value="error" class="system-item">
        <span class="system-item-main">失败分支</span>
        <span class="system-item-desc">业务动作失败时走此连线（忽略条件）</span>
      </el-radio>
      <el-radio v-model="state.systemKind" value="noassignee" class="system-item">
        <span class="system-item-main">无人分支</span>
        <span class="system-item-desc">人工节点解析不出执行人（如未定岗、无上级）时走此连线</span>
      </el-radio>
    </div>

    <!--公式构造：只读人话回显条+点条开编辑器弹窗（变量树连点/真编译校验，2026-11-27 换代）-->
    <Flowedge_expr_editor v-if="state.mode === 'advanced'" ref="exprEditorRef"
      v-model="state.rawExpression" :var-groups="varGroups" />

    <!--构建器模式-->
    <template v-if="state.mode === 'builder'">
      <div v-if="hasAnyCondition()" class="expression-preview">
        <div class="expression-label">生成的表达式</div>
        <pre class="expression-content">{{ generateAviatorExpression() || '（空）' }}</pre>
      </div>
      <div class="condition-groups">
        <div v-for="(group, groupIndex) in state.conditionGroups" :key="groupIndex" class="condition-group"
          :class="{ 'group-or': state.groupRelation === 'or', 'group-and': state.groupRelation === 'and' }">
          <div class="condition-list">
            <div v-for="(cond, condIndex) in group" :key="condIndex" class="condition-row">
              <el-row :gutter="8">
                <!--左操作数：变量树选择（能选不填）-->
                <el-col :span="7">
                  <div class="var-pick" @click="openVarChoose(groupIndex, condIndex, 'left')">
                    <span v-if="cond.left" class="var-pick-label">{{ cond.leftLabel || cond.left }}</span>
                    <span v-else class="var-pick-placeholder">选择变量</span>
                    <el-tag v-if="cond.left && varMap[cond.left]"  effect="plain"
                      :type="varMap[cond.left].vtype === 'N' ? 'warning' : 'info'">
                      {{ varMap[cond.left].vtype }}</el-tag>
                  </div>
                </el-col>
                <!--操作符：按左操作数类型过滤-->
                <el-col :span="4">
                  <el-select v-model="cond.operator" placeholder="操作符"  class="w-full">
                    <el-option v-for="op in operatorsOf(cond.left)" :key="op.value" :value="op.value"
                      :label="op.label" />
                  </el-select>
                </el-col>
                <!--右值：常量 或 变量-->
                <el-col :span="11">
                  <div v-if="!['exists', 'not_exists'].includes(cond.operator)" class="right-value">
                    <el-radio-group v-model="cond.rightMode"  class="right-mode">
                      <el-radio-button value="const">常量</el-radio-button>
                      <el-radio-button value="var">变量</el-radio-button>
                    </el-radio-group>
                    <el-input v-if="cond.rightMode === 'const'" v-model="cond.right"
                      :placeholder="getRightPlaceholder(cond.operator)"
                      :type="isNumericOperator(cond.operator) ? 'number' : 'text'" clearable
                      class="right-input" />
                    <div v-else class="var-pick right-var" @click="openVarChoose(groupIndex, condIndex, 'right')">
                      <span v-if="cond.right" class="var-pick-label">{{ cond.rightLabel || cond.right }}</span>
                      <span v-else class="var-pick-placeholder">选择变量</span>
                    </div>
                  </div>
                </el-col>
                <el-col :span="2" class="cond-del">
                  <el-button text type="danger" size="small" @click="removeCondition(groupIndex, condIndex)">
                    <el-icon>
                      <Close />
                    </el-icon>
                  </el-button>
                </el-col>
              </el-row>
            </div>
          </div>
          <div class="add-condition-area">
            <el-button text type="primary" size="small" @click="addConditionToGroup(groupIndex)">
              <el-icon>
                <CirclePlus />
              </el-icon> 添加条件
            </el-button>
            <el-button title="删除分组" v-if="state.conditionGroups.length > 1" text type="danger" size="small"
              @click="removeGroup(groupIndex)">
              <el-icon>
                <Delete />
              </el-icon>
            </el-button>
          </div>
        </div>
      </div>
      <div v-if="state.conditionGroups.length >= 1">
        <el-button type="primary" plain  @click="addGroup" class="add-group-btn">
          <el-icon>
            <Plus />
          </el-icon> 添加新条件组
        </el-button>
      </div>
    </template>

    <template #footer>
      <div class="dialog-footer">
        <el-button type="danger" plain @click="delEdge">删除连线</el-button>
        <el-button @click="state.dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveCondition">保存</el-button>
      </div>
    </template>
    <!--变量树选择器（条件构建器左操作数/右值变量共用；公式构造模式用独立编辑器弹窗）-->
    <Flow_var_choose ref="varChooseRef" :defineid="props.defineid" :livenodes="props.livenodes"
      :choosehandle="onVarChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
//------------------------------------------------------------------------------------
//连线条件弹窗（三段式：变量树选左操作数 + 按类型过滤操作符 + 常量/变量右值；公式构造手编表达式兜底）
//改自 aiflow_flow_edge_win.vue；存储 edge.data.condition（Aviator）+ groupRelation。
import { reactive, ref, type PropType } from 'vue';
import type { GraphEdge } from '@vue-flow/core';
import { Delete, Close, CirclePlus, Plus } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Flow_var_choose from '@/components/datas/flow_var_choose.vue';
import Flowedge_expr_editor from './flowedge_expr_editor.vue';
import type { FlowVarGroup } from './flowedge_expr_vartree';

interface Condition {
  left: string;
  leftLabel: string;
  operator: string;
  rightMode: 'const' | 'var';
  right: string;
  rightLabel: string;
}
interface VarMeta { key: string; label: string; vtype: string; source: string; }
interface VarGroup { key: string; label: string; children?: VarMeta[]; }

const props = defineProps({
  /**流程定义 ID（变量树数据源） */
  defineid: { type: String, required: true },
  /**画布实时节点提供者（传入则变量树按内存图聚合，与画布即时一致；见 flow_var_choose 同名 prop） */
  livenodes: { type: Function as unknown as PropType<(() => unknown[]) | null>, required: false, default: null },
});
/**删除连线上报父组件处理（单向数据流：子组件不改父级 edges） */
const emit = defineEmits<{ (e: 'delEdge', edgeId: string): void }>();

type EdgeMode = 'builder' | 'advanced' | 'system';
const state = reactive({
  dialogVisible: false,
  mode: 'builder' as EdgeMode,//三态：条件构建器 / 公式构造（标识 advanced 不变，存储兼容）/ 系统模式
  rawExpression: '',
  conditionGroups: [[]] as Condition[][],
  groupRelation: 'or' as 'or' | 'and',
  edgeName: '',//连线名称（edge.data.name；画布标签优先于默认【条件】）
  systemKind: 'normal',//系统模式下选中的边语义：normal 普通 / error 失败分支
  parallel: false,//并行连线标记（v0.10.0 实线；与条件正交，系统模式强制关）
});

/**变量 key→元数据（操作符过滤/展示用；打开时随变量树一并载入） */
const varMap = reactive<{ [key: string]: VarMeta }>({});
/**变量分组原文（公式构造编辑器的变量树/翻译数据源；loadAllVars 整体替换） */
const varGroups = ref<FlowVarGroup[]>([]);
const edgeState = reactive({ edge: {} as GraphEdge });
const varChooseRef = ref();
/**公式构造宿主件（外层保存闸调其 validate 做形态校验）*/
const exprEditorRef = ref<InstanceType<typeof Flowedge_expr_editor>>();
/**当前选择目标：条件行左/右值变量（公式构造模式改用独立编辑器，不再走本选择器）*/
let pickTarget: { groupIndex: number; condIndex: number; side: 'left' | 'right' } =
  { groupIndex: -1, condIndex: -1, side: 'left' };

//---------------- 操作符（按变量类型过滤：N 有比较符，S 有包含符；exists 全系可用） ----------------
const ALL_OPERATORS = [
  { value: '==', label: '等于', types: 'SN' },
  { value: '!=', label: '不等于', types: 'SN' },
  { value: '>', label: '大于', types: 'N' },
  { value: '<', label: '小于', types: 'N' },
  { value: '>=', label: '≥', types: 'N' },
  { value: '<=', label: '≤', types: 'N' },
  { value: 'contains', label: '包含', types: 'S' },
  { value: 'not_contains', label: '不包含', types: 'S' },
  { value: 'exists', label: '存在', types: 'SNA' },
  { value: 'not_exists', label: '不存在', types: 'SNA' },
];
const operatorsOf = (leftKey: string) => {
  const vtype = varMap[leftKey]?.vtype || 'S';
  return ALL_OPERATORS.filter(op => op.types.includes(vtype));
};

//---------------- 打开/变量树 ----------------
const openWin = (isOpen: boolean, edge: GraphEdge) => {
  state.dialogVisible = isOpen;
  edgeState.edge = edge;
  loadVars();
  const savedData = edge.data || {};
  const savedCond = (savedData.condition as string) || '';
  state.groupRelation = savedData.groupRelation === 'and' ? 'and' : 'or';
  state.edgeName = (savedData.name as string) || '';
  //并行标记回显（容错字符串 "true"，与后端读取口径一致）
  state.parallel = savedData.parallel === true || savedData.parallel === 'true';
  //系统语义分支回显：error 失败 / noassignee 无人 → 进系统模式并选中对应项
  const savedResult = savedData.result === 'error' || savedData.result === 'noassignee'
    ? savedData.result : '';
  state.systemKind = savedResult || 'normal';
  //已存表达式解析失败（手编过/结构不可识别）→ 自动落公式构造模式，不丢表达式
  const parsed = parseAviatorToConditionGroups(savedCond);
  const parseFailed = savedCond.trim().length > 0
    && parsed.every(g => g.length === 0) ;
  if (savedResult) {
    state.mode = 'system';
    state.rawExpression = savedCond;
    state.conditionGroups = [[]];
  } else if (parseFailed) {
    state.mode = 'advanced';
    state.rawExpression = savedCond;
    state.conditionGroups = [[]];
  } else {
    state.mode = 'builder';
    state.rawExpression = '';
    state.conditionGroups = parsed;
  }
};

const loadVars = () => {
  //画布实时模式（有 livenodes）走 POST 携带内存图；否则 GET 已存草稿模式
  const request = props.livenodes
    ? farm2Request.submit('api/flownode/loadAllVars', RequestTypeEnum.post, null,
      { defineid: props.defineid, nodes: props.livenodes() })
    : farm2Request.submit('api/flownode/loadAllVars?defineid=' + props.defineid,
      RequestTypeEnum.get, null, undefined);
  request
    .then((response) => {
      const groups = (response.data as VarGroup[]) || [];
      varGroups.value = groups;
      Object.keys(varMap).forEach(k => delete varMap[k]);
      for (const group of groups) {
        for (const item of group.children || []) {
          varMap[item.key] = item;
        }
      }
      backfillLabels();
    }).catch((msg: string) => notice.byError(msg));
};

/**
 * 已存表达式反解析后标题回填：条件行只有 key（表达式不存 label），
 * 变量树加载完后按 varMap 补 leftLabel/右值变量 label；查不到（变量已删）保留 key。
 */
const backfillLabels = () => {
  for (const group of state.conditionGroups) {
    for (const cond of group) {
      if (cond.left) cond.leftLabel = varMap[cond.left]?.label || '';
      if (cond.rightMode === 'var' && cond.right) {
        cond.rightLabel = varMap[cond.right]?.label || '';
      }
    }
  }
};

const openVarChoose = (groupIndex: number, condIndex: number, side: 'left' | 'right') => {
  pickTarget = { groupIndex, condIndex, side };
  //回显当前行已选变量（左操作数/右值）
  const cond = state.conditionGroups[groupIndex]?.[condIndex];
  const cur = side === 'left' ? cond?.left : cond?.right;
  varChooseRef.value?.openWin(true, cur || undefined);
};

const onVarChosen = (v: VarMeta) => {
  const cond = state.conditionGroups[pickTarget.groupIndex]?.[pickTarget.condIndex];
  if (!cond) return;
  if (pickTarget.side === 'left') {
    cond.left = v.key;
    cond.leftLabel = v.label;
    //类型变化后当前操作符可能非法，回退到「等于」
    if (!operatorsOf(v.key).some(op => op.value === cond.operator)) {
      cond.operator = '==';
    }
  } else {
    cond.right = v.key;
    cond.rightLabel = v.label;
  }
};

//---------------- 条件组操作 ----------------
const emptyCondition = (): Condition =>
  ({ left: '', leftLabel: '', operator: '==', rightMode: 'const', right: '', rightLabel: '' });

const hasAnyCondition = (): boolean =>
  state.conditionGroups.some(group => group.some(cond => cond.left?.trim() && cond.operator));

const addGroup = () => state.conditionGroups.push([emptyCondition()]);
const addConditionToGroup = (groupIndex: number) =>
  state.conditionGroups[groupIndex].push(emptyCondition());
const removeGroup = (groupIndex: number) => {
  if (state.conditionGroups.length <= 1) { ElMessage.warning('至少保留一个条件组'); return; }
  state.conditionGroups.splice(groupIndex, 1);
};
const removeCondition = (groupIndex: number, condIndex: number) =>
  state.conditionGroups[groupIndex].splice(condIndex, 1);

const getRightPlaceholder = (op: string) => {
  if (op === 'contains' || op === 'not_contains') return '要匹配的文本';
  if (['>', '<', '>=', '<='].includes(op)) return '数字';
  return '文本 / 布尔 / 数字';
};
const isNumericOperator = (op: string): boolean => ['>', '<', '>=', '<='].includes(op);
const escapeRegex = (str: string): string => str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

//---------------- Aviator 序列化（右值变量=裸标识符；常量=引号/数字/布尔） ----------------
const generateAviatorExpression = (): string => {
  const exprGroups = state.conditionGroups
    .map(group => {
      const exprs = group
        .filter(cond => cond.left?.trim() && cond.operator)
        .map(cond => {
          const left = cond.left.trim();
          const right = cond.right.trim();
          if (cond.operator === 'exists') return `!is_null(${left})`;
          if (cond.operator === 'not_exists') return `is_null(${left})`;
          if (cond.operator === 'contains') {
            if (!right) return 'true';
            return `${left} =~ /(?s).*${escapeRegex(right)}.*/`;
          }
          if (cond.operator === 'not_contains') {
            if (!right) return 'true';
            return `!(${left} =~ /(?s).*${escapeRegex(right)}.*/)`;
          }
          if (!right) return 'true';
          if (cond.rightMode === 'var') return `${left} ${cond.operator} ${right}`;
          if (right === 'true' || right === 'false') return `${left} ${cond.operator} ${right}`;
          if (isNumericOperator(cond.operator)) return `${left} ${cond.operator} ${right}`;
          const escapedStr = right.replace(/\\/g, '\\\\').replace(/"/g, '\\"');
          return `${left} ${cond.operator} "${escapedStr}"`;
        })
        .filter(expr => expr !== 'true');
      return exprs.length > 0 ? `(${exprs.join(' && ')})` : null;
    })
    .filter(Boolean) as string[];
  if (exprGroups.length === 0) return '';
  return exprGroups.join(state.groupRelation === 'or' ? ' || ' : ' && ');
};

//---------------- Aviator 解析（蓝本 aiflow_flow_edge_win；右值裸标识符=变量） ----------------
const parseAviatorToConditionGroups = (expr: string): Condition[][] => {
  if (!expr.trim()) return [[]];
  const useOr = expr.includes('||');
  const splitTop = (str: string, token: string): string[] => {
    const parts: string[] = [];
    let depth = 0, start = 0;
    for (let i = 0; i < str.length; i++) {
      const ch = str[i];
      if (ch === '(') depth++;
      else if (ch === ')') depth--;
      else if (depth === 0 && ch === token[0] && str[i + 1] === token[1]) {
        parts.push(str.substring(start, i).trim());
        i++;
        start = i + 1;
      }
    }
    parts.push(str.substring(start).trim());
    return parts;
  };
  return splitTop(expr, useOr ? '||' : '&&').map(groupStr => {
    let inner = groupStr.trim();
    if (inner.startsWith('(') && inner.endsWith(')')) inner = inner.slice(1, -1).trim();
    if (!inner) return [];
    const conditions: Condition[] = [];
    for (const part of splitTop(inner, '&&')) {
      if (part) conditions.push(parseSingleCondition(part));
    }
    return conditions.filter(c => c.left);
  });
};

const parseSingleCondition = (raw: string): Condition => {
  const part = raw.trim();
  const fail = emptyCondition();
  const existsMatch = part.match(/^!\s*is_null\s*\(\s*([^)\s]+?)\s*\)$/);
  if (existsMatch) return { ...emptyCondition(), left: existsMatch[1].trim(), operator: 'exists' };
  const notExistsMatch = part.match(/^is_null\s*\(\s*([^)\s]+?)\s*\)$/);
  if (notExistsMatch) return { ...emptyCondition(), left: notExistsMatch[1].trim(), operator: 'not_exists' };
  const notContainsMatch = part.match(/^\!\s*\(\s*(.+?)\s*=~\s*\/(?:\(\?s\))?\.\*(.*?)\.\*\/\s*\)$/);
  if (notContainsMatch) {
    return { ...emptyCondition(), left: notContainsMatch[1].trim(), operator: 'not_contains', right: notContainsMatch[2] || '' };
  }
  const containsMatch = part.match(/^(.+?)\s*=~\s*\/(?:\(\?s\))?\.\*(.*?)\.\*\/$/);
  if (containsMatch) {
    return { ...emptyCondition(), left: containsMatch[1].trim(), operator: 'contains', right: containsMatch[2] || '' };
  }
  const opMatch = part.match(/^(.+?)\s*(==|!=|>=|<=|>|<)\s*(.+)$/);
  if (opMatch) {
    const left = opMatch[1].trim();
    const op = opMatch[2];
    let right = opMatch[3].trim();
    let rightMode: 'const' | 'var' = 'const';
    if ((right.startsWith('"') && right.endsWith('"')) || (right.startsWith("'") && right.endsWith("'"))) {
      right = right.slice(1, -1).replace(/\\"/g, '"').replace(/\\\\/g, '\\');
    } else if (right !== 'true' && right !== 'false' && isNaN(Number(right))) {
      rightMode = 'var';//裸标识符=变量引用
    }
    return { ...emptyCondition(), left, operator: op, right, rightMode };
  }
  return fail;
};

/**决策变量智能预填：条件为 node.<节点ID>.result == <按钮值> 时，取该按钮名作为连线名称 */
const deriveEdgeName = (): string => {
  for (const group of state.conditionGroups) {
    for (const cond of group) {
      const left = cond.left.trim();
      if (!/^node\..+\.result$/.test(left)) continue;
      if (cond.operator !== '==' || cond.rightMode !== 'const' || !cond.right.trim()) continue;
      //变量 label 形如「办理结果（同意=1/拒绝=2）」，反查 值→按钮名
      const match = (varMap[left]?.label || '').match(/（(.+)）/);
      if (!match) continue;
      for (const opt of match[1].split('/')) {
        const [btnLabel, btnValue] = opt.split('=');
        if (btnValue === cond.right.trim()) return btnLabel;
      }
    }
  }
  return '';
};

//---------------- 保存/删除 ----------------
const saveCondition = () => {
  //系统模式：error 失败分支 / noassignee 无人分支（运行时 condition 被忽略，保留原值），不做条件校验
  const systemResult = state.mode === 'system'
    && (state.systemKind === 'error' || state.systemKind === 'noassignee')
    ? state.systemKind : '';
  let expr = '';
  if (systemResult) {
    expr = (edgeState.edge.data?.condition as string) || '';
  } else if (state.mode === 'advanced') {
    //非空表达式先过本地形态闸（括号/引号配对等，零延迟）；空串=无条件兜底边照旧放行
    if (state.rawExpression.trim()) {
      const tplErr = exprEditorRef.value?.validate();
      if (tplErr) { ElMessage.error(tplErr); return; }
    }
    expr = state.rawExpression.trim();
  } else {
    if (hasAnyCondition()) {
      for (let gi = 0; gi < state.conditionGroups.length; gi++) {
        const group = state.conditionGroups[gi];
        for (let ci = 0; ci < group.length; ci++) {
          const c = group[ci];
          if (!c.left?.trim()) continue;
          const prefix = `第 ${gi + 1} 组，第 ${ci + 1} 行：`;
          if (!varMap[c.left.trim()]) return ElMessage.error(`${prefix}变量无效（可能已被移除，请重新选择）`);
          if (!c.operator) return ElMessage.error(`${prefix}请选择操作符`);
          if (['exists', 'not_exists'].includes(c.operator)) continue;
          if (!c.right?.trim()) return ElMessage.error(`${prefix}请输入/选择右值`);
          if (c.rightMode === 'var' && !varMap[c.right.trim()]) {
            return ElMessage.error(`${prefix}右值变量无效（可能已被移除，请重新选择）`);
          }
          if (c.rightMode === 'const' && isNumericOperator(c.operator) && isNaN(Number(c.right.trim()))) {
            return ElMessage.error(`${prefix}需为有效数字`);
          }
        }
      }
    }
    expr = generateAviatorExpression();
  }
  //名称留空：构建器模式→决策变量预填按钮名（如"同意"）；系统模式→把类型写进名称（【失败】/【无人】）。
  //系统类型必须落 data.name 而非只写临时 label，否则画布刷新后标签丢失
  let name = state.edgeName.trim();
  if (!name && state.mode === 'builder') name = deriveEdgeName();
  if (!name && systemResult) name = systemResult === 'error' ? '【失败】' : '【无人】';
  state.edgeName = name;
  //并行最终值：系统模式强制 false（系统边不允许并行）；非系统取开关
  const parallel = !systemResult && state.parallel;
  if (edgeState.edge.data) {
    edgeState.edge.data.condition = expr;
    edgeState.edge.data.groupRelation = state.groupRelation;
    if (systemResult) edgeState.edge.data.result = systemResult;
    else delete edgeState.edge.data.result;
    if (name) edgeState.edge.data.name = name;
    else delete edgeState.edge.data.name;
    if (parallel) edgeState.edge.data.parallel = true;
    else delete edgeState.edge.data.parallel;
  } else {
    edgeState.edge.data = {
      condition: expr, groupRelation: state.groupRelation,
      ...(systemResult ? { result: systemResult } : {}),
      ...(name ? { name } : {}),
      ...(parallel ? { parallel: true } : {}),
    };
  }
  //系统语义边配色：失败=黄、无人=灰青，条件=红、普通=蓝；标签默认【失败】/【无人】
  const systemLabel = systemResult === 'error' ? '【失败】'
    : systemResult === 'noassignee' ? '【无人】' : '';
  edgeState.edge.label = name
    || (systemLabel || (parallel ? '【并行】' : expr ? '【条件】' : ''));
  //配色只按系统/条件/普通语义（并行不靠颜色区分）
  edgeState.edge.style = {
    stroke: systemResult === 'error' ? '#e6a700'
      : systemResult === 'noassignee' ? '#0e9aa7'
      : expr ? '#bc2c2e' : '#435ebe',
    strokeWidth: systemResult || expr ? 3 : 2,
    //线形：并行=连续实线（无 dasharray）；非并行=虚线
    strokeDasharray: parallel ? undefined : '6 4',
  };
  //设计器：并行边关闭 animated（否则 vue-flow 强制流动虚线，盖掉实线）；非并行开
  edgeState.edge.animated = !parallel;
  ElMessage.success(systemResult === 'error' ? '失败分支已保存'
    : systemResult === 'noassignee' ? '无人分支已保存'
    : expr ? '条件已保存' : '条件已清空（无条件连线=兜底线）');
  state.dialogVisible = false;
};

const delEdge = () => {
  emit('delEdge', edgeState.edge.id);
  state.dialogVisible = false;
};

defineExpose({ openWin });
</script>

<style scoped>
.edge-condition-dialog :deep(.el-dialog__body) {
  max-height: 70vh;
  overflow-y: auto;
}
.edge-name-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.edge-name-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  flex-shrink: 0;
}
/*并行连线开关行*/
.edge-parallel-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: -2px 0 14px;
}
.edge-parallel-label {
  font-size: 13px;
  font-weight: 600;
}
.edge-parallel-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
/*系统模式：系统级边语义列表（失败分支等）*/
.system-mode {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 6px 2px;
}
.system-item {
  display: flex;
  align-items: center;
  gap: 10px;
  height: auto;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  margin-right: 0;
}
.system-item.is-checked {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}
.system-item-main {
  font-size: 13px;
  font-weight: 600;
}
.system-item-desc {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: 4px;
}
.mode-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}
.relation-switch {
  display: flex;
  gap: 8px;
}
.relation-tag {
  cursor: pointer;
  user-select: none;
}
.expression-preview {
  margin-bottom: 14px;
}
.expression-label {
  font-size: 12px;
  color: #64748b;
  margin-bottom: 4px;
  font-weight: 600;
}
.expression-content {
  background: #f8fafc;
  padding: 8px 10px;
  border-radius: 4px;
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 12px;
  color: #334155;
  margin: 0;
  white-space: pre-wrap;
  border: 1px solid #e2e8f0;
  line-height: 1.4;
}
.condition-groups {
  margin-bottom: 10px;
}
.condition-group {
  position: relative;
  background: #fff;
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 14px;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.06);
  border-left: 4px solid #cbd5e1;
}
.condition-group.group-or {
  border-left-color: #3b82f6;
}
.condition-group.group-and {
  border-left-color: #10b981;
}
.condition-list .condition-row {
  padding: 6px 0;
}
.condition-list .condition-row:not(:last-child) {
  border-bottom: 1px dashed #f1f5f9;
}
.var-pick {
  display: flex;
  align-items: center;
  gap: 6px;
  box-sizing: border-box;
  width: 100%;
  height: 32px;
  padding: 0 8px;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  cursor: pointer;
  font-size: 12px;
  background: var(--el-fill-color-blank);
  overflow: hidden;
}
.var-pick:hover {
  border-color: var(--el-color-primary);
}
.var-pick-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.var-pick-placeholder {
  color: var(--el-text-color-placeholder);
}
.right-value {
  display: flex;
  align-items: center;
  gap: 6px;
}
.right-mode {
  flex-shrink: 0;
}
.right-input {
  flex: 1;
  min-width: 0;
}
.right-var {
  flex: 1;
  min-width: 0;
}
.cond-del {
  display: flex;
  justify-content: flex-end;
}
.add-condition-area {
  text-align: left;
}
.add-condition-area .el-button {
  padding: 4px 8px;
  font-size: 12px;
}
.add-group-btn {
  width: 100%;
}
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
