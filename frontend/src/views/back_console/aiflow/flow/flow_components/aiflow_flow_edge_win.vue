<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" v-model="state.dialogVisible" draggable
    :width="(paras.length > 0) ? 520 : 240" style="background-color: var(--el-skc-theme-body-back-c);"
    class="edge-condition-dialog">
    <div v-if="paras.length <= 0" class="empty-hint">当前流程无需设置条件</div>
    <div v-else>
      <!-- 表达式预览（紧凑） -->
      <div v-if="hasAnyCondition()" class="expression-preview">
        <div class="expression-label" style="display: flex;">
          <div>生成的表达式</div>
          <div v-if="state.conditionGroups.length > 1" style="margin-left: auto;">
            <el-tag :type="state.groupRelation === 'or' ? 'primary' : 'info'" size="small" effect="plain"
              class="relation-tag" @click="state.groupRelation = 'or'">
              <el-icon>
                <Connection />
              </el-icon>
              满足任一组（或）
            </el-tag>
            <el-tag :type="state.groupRelation === 'and' ? 'success' : 'info'" size="small" effect="plain"
              style="margin-left: 8px;" class="relation-tag" @click="state.groupRelation = 'and'">
              <el-icon>
                <Link />
              </el-icon>
              满足所有组（且）
            </el-tag>
          </div>
        </div>
        <pre class="expression-content">{{ generateAviatorExpression() || '（空）' }}</pre>
      </div>
      <!-- 条件分组 -->
      <div class="condition-groups">
        <div v-for="(group, groupIndex) in state.conditionGroups" :key="groupIndex" class="condition-group"
          :class="{ 'group-or': state.groupRelation === 'or', 'group-and': state.groupRelation === 'and' }">
          <div class="condition-list">
            <div v-for="(cond, condIndex) in group" :key="condIndex" class="condition-row">
              <el-row :gutter="12">
                <el-col :xs="24" :sm="8">
                  <el-select v-model="cond.left" placeholder="变量" filterable clearable size="small" class="w-full">
                    <el-option v-for="p in paras" :key="p.key" :label="`${p.val}`" :value="p.key" />
                  </el-select>
                </el-col>
                <el-col :xs="24" :sm="6" >
                  <el-select v-model="cond.operator" placeholder="操作符" size="small" class="w-full">
                    <el-option value="==" label="等于" />
                    <el-option value="!=" label="不等于" />
                    <el-option value=">" label="大于" />
                    <el-option value="<" label="小于" />
                    <el-option value=">=" label="≥" />
                    <el-option value="<=" label="≤" />
                    <el-option value="contains" label="包含" />
                    <el-option value="not_contains" label="不包含" />
                    <el-option value="exists" label="存在" /> <!-- 新增 -->
                    <el-option value="not_exists" label="不存在" /> <!-- 新增 -->
                  </el-select>
                </el-col>
                <el-col :xs="24" :sm="8" >
                  <el-input v-model="cond.right" :placeholder="getRightPlaceholder(cond.operator)"
                    v-if="!['exists', 'not_exists'].includes(cond.operator)"
                    :type="isNumericOperator(cond.operator) ? 'number' : 'text'" clearable size="small"
                    class="w-full" />
                </el-col>
                <el-col :xs="24" :sm="2" class="mt-2 sm:mt-0 flex justify-end">
                  <el-button text type="danger" size="small" @click="removeCondition(groupIndex, condIndex)"
                    class="delete-cond-btn">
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
              @click="removeGroup(groupIndex)" class="delete-group-btn">
              <el-icon>
                <Delete />
              </el-icon>
            </el-button>
          </div>
        </div>
      </div>

      <!-- 固定在底部的“添加新组” -->
      <div class="fixed-add-group" v-if="state.conditionGroups.length >= 1">
        <el-button type="primary" plain size="small" @click="addGroup" class="add-group-btn">
          <el-icon>
            <Plus />
          </el-icon> 添加新条件组
        </el-button>
      </div>
    </div>

    <!-- 底部操作 -->
    <template #footer>
      <div class="dialog-footer">
        <el-button @click="state.dialogVisible = false" style="width: 100px;">取消</el-button>
        <el-button type="danger" plain @click="delEdge" style="width: 100px;" v-if="paras.length <= 0">
          删除连线
        </el-button>
        <el-button type="primary" v-if="paras.length > 0" @click="saveCondition" style="width: 100px;">
          保存
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import type { Edge, GraphEdge } from '@vue-flow/core';
import { reactive, type PropType } from 'vue';
import flow_utils from '../utils/AiflowUtils.ts';
import farmClientUtils from '@/hook/farmClientUtils.ts';
import {
  Delete,
  Close,
  CirclePlus,
  Plus,
  Connection,
  Link,
} from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';

interface Condition {
  left: string;
  operator: string;
  right: string;
}

const state = reactive({
  dialogVisible: false,
  conditionGroups: [[]] as Condition[][],
  groupRelation: 'or' as 'or' | 'and',
});

const props = defineProps({
  edges: {
    type: Object as PropType<Edge[]>,
    required: true,
  },
  componentBaseApiUrl: {
    type: String,
    required: true,
  },
});

const paras = reactive([] as Array<{ key: string; val: string }>);

const edgeState = reactive({
  edge: {} as GraphEdge,
});

// 打开窗口
const openWin = (isOpen: boolean, edge: GraphEdge) => {
  state.dialogVisible = isOpen;
  edgeState.edge = edge;

  farmClientUtils.postList(props.componentBaseApiUrl + '/loadAllVars', {}, (list: unknown[]) => {
    paras.length = 0;
    Object.assign(paras, list as Array<{ key: string; val: string }>);
  });

  const savedData = edge.data || {};
  const savedCond = savedData.condition || '';

  if (savedData.groupRelation === 'and' || savedData.groupRelation === 'or') {
    state.groupRelation = savedData.groupRelation;
  } else {
    state.groupRelation = savedCond.includes('||') ? 'or' : 'or';
  }

  try {
    state.conditionGroups = parseAviatorToConditionGroups(savedCond);
  } catch (e) {
    console.error('条件表达式解析失败:', savedCond, e);
    ElMessage.warning('条件格式异常，已重置为空');
    state.conditionGroups = [[]];
    state.groupRelation = 'or';
  }
};

const hasAnyCondition = (): boolean => {
  return state.conditionGroups.some(group =>
    group.some(cond => cond.left?.trim() && cond.operator && cond.right !== undefined)
  );
};

const addGroup = () => {
  state.conditionGroups.push([{ left: '', operator: '==', right: '' }]);
};

const addConditionToGroup = (groupIndex: number) => {
  state.conditionGroups[groupIndex].push({ left: '', operator: '==', right: '' });
};

const removeGroup = (groupIndex: number) => {
  if (state.conditionGroups.length <= 1) {
    ElMessage.warning('至少保留一个条件组');
    return;
  }
  state.conditionGroups.splice(groupIndex, 1);
};

const removeCondition = (groupIndex: number, condIndex: number) => {
  state.conditionGroups[groupIndex].splice(condIndex, 1);
};

const getRightPlaceholder = (op: string) => {
  if (['exists', 'not_exists'].includes(op)) return ''; // 对于exists和not_exists无需输入右侧值
  if (op === 'contains' || op === 'not_contains') return '要匹配的文本，如 admin';
  if (['>', '<', '>=', '<='].includes(op)) return '数字，如 18';
  return '值，如 admin / true / 文本';
};

const isNumericOperator = (op: string): boolean => {
  return ['>', '<', '>=', '<='].includes(op);
};

const escapeRegex = (str: string): string => {
  return str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
};

const generateAviatorExpression = (): string => {
  const exprGroups = state.conditionGroups
    .map(group => {
      const exprs = group
        .filter(cond => cond.left?.trim() && cond.operator && cond.right !== undefined)
        .map(cond => {
          const left = cond.left.trim();
          const right = cond.right.trim();

          if (cond.operator === 'contains') {
            if (!right) return 'true';
            const escaped = escapeRegex(right);
            return `${left} =~ /(?s).*${escaped}.*/`;
          }

          if (cond.operator === 'not_contains') {
            if (!right) return 'true';
            const escaped = escapeRegex(right);
            return `!(${left} =~ /(?s).*${escaped}.*/)`;
          }

          if (isNumericOperator(cond.operator)) {
            return `${left} ${cond.operator} ${right}`;
          }

          if (right === 'true' || right === 'false') {
            return `${left} ${cond.operator} ${right}`;
          }
          if (cond.operator === 'exists') {
            return `!is_null(${left})`;
          }
          if (cond.operator === 'not_exists') {
            return `is_null(${left})`;
          }
          const escapedStr = right.replace(/\\/g, '\\\\').replace(/"/g, '\\"');
          return `${left} ${cond.operator} "${escapedStr}"`;
        })
        .filter(expr => expr !== 'true');

      return exprs.length > 0 ? `(${exprs.join(' && ')})` : null;
    })
    .filter(Boolean) as string[];

  if (exprGroups.length === 0) return '';
  const joinOp = state.groupRelation === 'or' ? ' || ' : ' && ';
  return exprGroups.join(joinOp);
};

const parseAviatorToConditionGroups = (expr: string): Condition[][] => {
  if (!expr.trim()) return [[]];

  const groups: string[] = [];
  const useOr = expr.includes('||');

  if (useOr) {
    let depth = 0;
    let start = 0;
    for (let i = 0; i < expr.length; i++) {
      const ch = expr[i];
      if (ch === '(') depth++;
      else if (ch === ')') depth--;
      else if (depth === 0 && ch === '|' && expr[i + 1] === '|') {
        groups.push(expr.substring(start, i).trim());
        i++;
        start = i + 1;
      }
    }
    groups.push(expr.substring(start).trim());
  } else {
    let depth = 0;
    let start = 0;
    for (let i = 0; i < expr.length; i++) {
      const ch = expr[i];
      if (ch === '(') depth++;
      else if (ch === ')') depth--;
      else if (depth === 0 && ch === '&' && expr[i + 1] === '&') {
        groups.push(expr.substring(start, i).trim());
        i++;
        start = i + 1;
      }
    }
    groups.push(expr.substring(start).trim());
  }

  return groups.map(groupStr => {
    let inner = groupStr.trim();
    if (inner.startsWith('(') && inner.endsWith(')')) {
      inner = inner.slice(1, -1).trim();
    }
    if (!inner) return [];

    const conditions: Condition[] = [];
    let andDepth = 0;
    let condStart = 0;
    for (let i = 0; i < inner.length; i++) {
      const ch = inner[i];
      if (ch === '(') andDepth++;
      else if (ch === ')') andDepth--;
      else if (andDepth === 0 && ch === '&' && inner[i + 1] === '&') {
        const part = inner.substring(condStart, i).trim();
        if (part) conditions.push(parseSingleCondition(part));
        i++;
        condStart = i + 1;
      }
    }
    const last = inner.substring(condStart).trim();
    if (last) conditions.push(parseSingleCondition(last));

    return conditions.filter(c => c.left);
  });
};

const parseSingleCondition = (part: string): Condition => {

  part = part.trim();
  // exists: !is_null(var)
  const existsMatch = part.match(/^!\s*is_null\s*\(\s*([^)\s]+?)\s*\)$/);
  if (existsMatch) {
    return {
      left: existsMatch[1].trim(),
      operator: 'exists',
      right: '',
    };
  }

  // not_exists: is_null(var)
  const notExistsMatch = part.match(/^is_null\s*\(\s*([^)\s]+?)\s*\)$/);
  if (notExistsMatch) {
    return {
      left: notExistsMatch[1].trim(),
      operator: 'not_exists',
      right: '',
    };
  }

  // 更新notContainsMatch和containsMatch的正则表达式以适应新的格式
  const notContainsMatch = part.match(/^\!\s*\(\s*(.+?)\s*=~\s*\/(?:\(\?s\))?\.\*(.*?)\.\*\/\s*\)$/);
  if (notContainsMatch) {
    return {
      left: notContainsMatch[1].trim(),
      operator: 'not_contains',
      right: notContainsMatch[2] || '',
    };
  }

  const containsMatch = part.match(/^(.+?)\s*=~\s*\/(?:\(\?s\))?\.\*(.*?)\.\*\/$/);
  if (containsMatch) {
    return {
      left: containsMatch[1].trim(),
      operator: 'contains',
      right: containsMatch[2] || '',
    };
  }

  const opMatch = part.match(/^(.+?)\s*(==|!=|>=|<=|>|<)\s*(.+)$/);
  if (opMatch) {
    const left = opMatch[1].trim();
    const op = opMatch[2];
    let right = opMatch[3].trim();

    if ((right.startsWith('"') && right.endsWith('"')) ||
      (right.startsWith("'") && right.endsWith("'"))) {
      let unquoted = right.slice(1, -1);
      unquoted = unquoted.replace(/\\"/g, '"').replace(/\\\\/g, '\\');
      right = unquoted;
    }

    return { left, operator: op, right };
  }

  return { left: '', operator: '==', right: '' };
};

const saveCondition = () => {
  if (!hasAnyCondition()) {
    if (edgeState.edge.data) {
      edgeState.edge.data.condition = '';
      delete edgeState.edge.data.groupRelation;
    } else {
      edgeState.edge.data = { condition: '' };
    }
    edgeState.edge.label = '';
    edgeState.edge.style = { stroke: edgeState.edge.label ? '#bc2c2e' : '#435ebe', strokeWidth: edgeState.edge.label ? 3 : 2 };
    ElMessage.success('条件已清空');
    state.dialogVisible = false;
    return;
  }

  for (let gi = 0; gi < state.conditionGroups.length; gi++) {
    const group = state.conditionGroups[gi];
    for (let ci = 0; ci < group.length; ci++) {
      const c = group[ci];
      if (!c.left?.trim() && !c.operator && !c.right?.trim()) continue;

      const prefix = `第 ${gi + 1} 组，第 ${ci + 1} 行：`;
      if (!c.left?.trim()) return ElMessage.error(`${prefix}请选择变量`);
      if (!paras.some(p => p.key === c.left.trim())) return ElMessage.error(`${prefix}变量无效`);
      if (!c.operator) return ElMessage.error(`${prefix}请选择操作符`);

      if (['exists', 'not_exists'].includes(c.operator)) {
        // 不需要 right，直接通过
      } else if (c.operator === 'contains' || c.operator === 'not_contains') {
        if (!c.right?.trim()) return ElMessage.error(`${prefix}需输入要匹配的文本`);
      } else {
        if (!c.right?.trim()) return ElMessage.error(`${prefix}请输入右侧值`);
        if (isNumericOperator(c.operator)) {
          if (isNaN(Number(c.right.trim()))) return ElMessage.error(`${prefix}需为有效数字`);
        }
      }
    }
  }

  const expr = generateAviatorExpression();
  if (edgeState.edge.data) {
    edgeState.edge.data.condition = expr;
    edgeState.edge.data.groupRelation = state.groupRelation;
  } else {
    edgeState.edge.data = { condition: expr, groupRelation: state.groupRelation };
  }
  edgeState.edge.label = expr ? '【条件】' : '';
  edgeState.edge.style = { stroke: edgeState.edge.label ? '#bc2c2e' : '#435ebe', strokeWidth: edgeState.edge.label ? 3 : 2 };
  ElMessage.success('条件已保存');
  state.dialogVisible = false;
};

const delEdge = () => {
  flow_utils.removeEdge(props.edges, edgeState.edge.id);
  state.dialogVisible = false;
};

defineExpose({ openWin });
</script>

<style scoped>
.edge-condition-dialog :deep(.el-dialog) {
  border-radius: 12px;
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
}

.edge-condition-dialog :deep(.el-dialog__body) {
  padding: 16px !important;
  background-color: #fafafa;
  max-height: 70vh;
  overflow-y: auto;
}

.empty-hint {
  text-align: center;
  color: #94a3b8;
  font-size: 14px;
  padding: 20px 0;
}

/* 表达式预览 */
.expression-preview {
  margin-bottom: 16px;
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

/* 关系选择器 */
.relation-selector {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
}

.relation-tag {
  cursor: pointer;
  transition: all 0.2s;
  user-select: none;
}

.relation-tag:hover:not(.is-active) {
  transform: translateY(-1px);
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.1);
}

.relation-tag .el-icon {
  margin-right: 4px;
  vertical-align: middle;
}

/* 条件组 */
.condition-groups {
  margin-bottom: 10px;
}

.condition-group {
  position: relative;
  background: #fff;
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 16px;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.06);
  border-left: 4px solid #cbd5e1;
  transition: box-shadow 0.2s;
}

.condition-group:hover {
  box-shadow: 0 3px 8px rgba(0, 0, 0, 0.12);
}

.condition-group.group-or {
  border-left-color: #3b82f6;
}

.condition-group.group-and {
  border-left-color: #10b981;
}

.group-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.group-title {
  font-weight: 600;
  color: #334155;
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.group-icon {
  color: #64748b;
  font-size: 14px;
}

.delete-group-btn {
  padding: 4px;
}

.condition-list .condition-row {
  padding: 6px 0;
}

.condition-list .condition-row:not(:last-child) {
  border-bottom: 1px dashed #f1f5f9;
}

.delete-cond-btn {
  padding: 4px;
}

.add-condition-area {
  margin-top: 8px;
  text-align: left;
}

.add-condition-area .el-button {
  padding: 4px 8px;
  font-size: 12px;
}


.add-group-btn {
  width: 100%;
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
}

/* 底部 */
.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

/* 响应式 */
@media (max-width: 640px) {
  .condition-group {
    padding: 10px;
  }

  .group-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }

  .delete-group-btn {
    align-self: flex-end;
  }

  .fixed-add-group {
    position: static;
    background: transparent;
    padding: 0;
    margin: 16px 0 0 0;
  }

  .fixed-add-group .el-divider {
    display: none;
  }
}
</style>
