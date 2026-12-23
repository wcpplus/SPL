<template>
  <!--连线条件「公式构造」宿主件（2026-11-27）。
      主表单=只读人话回显条+就地校验，点回显条进 900px 编辑器弹窗；
      v-model 绑 Aviator 表达式原文（edge.data.condition），不感知构建器/系统模式。-->
  <div class="expr-editor">
    <div class="exe-strip" @click="openEditor">
      <template v-if="segments.length">
        <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
      </template>
      <span v-else class="exe-strip-empty">
        点击配置公式构造表达式（裸变量+比较/逻辑运算，如 FLOW_LEAVE_N1.days &gt; 3）
      </span>
    </div>
    <div class="exe-bar">
      <el-button link type="primary" size="small" :loading="checking" @click="runCheck">校验</el-button>
      <el-tooltip placement="top" effect="light"
        content="变量请从编辑器下方变量树点选（裸标识符，非花括号）；支持比较/逻辑运算符、=~ 正则匹配、is_null 与 8 个模板函数；表达式异常运行时按条件不成立处理，不中断流程">
        <el-icon class="exe-tip-icon"><InfoFilled /></el-icon>
      </el-tooltip>
      <span v-if="manualMsg !== undefined" class="exe-messages" :class="manualMsg ? 'exe-err' : 'exe-ok'">
        {{ manualMsg || '✓ 校验通过（含后端真编译）' }}
      </span>
    </div>

    <Flowedge_expr_dialog ref="dialogRef" v-model:open="dialogOpen"
      title="公式构造" :var-groups="varGroups" @save="onDialogSave" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//连线条件 Aviator 表达式宿主：翻译回显 + 形态静态闸 + 远程真编译（与发布闸同沙箱）。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Flowedge_expr_dialog from './flowedge_expr_dialog.vue';
import { validateConditionExpr } from './flowedge_expr_formula';
import { translateConditionExpr, type FlowSegType } from './flowedge_expr_translate';
import { buildFlowVarMap, type FlowVarGroup } from './flowedge_expr_vartree';
import { checkConditionExpr } from './flowedge_expr_check';

const props = defineProps<{
  modelValue: string;
  /**开窗载入的变量分组（loadAllVars 产物；整体替换引用，非原地 mutate）*/
  varGroups: FlowVarGroup[];
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const dialogRef = ref<InstanceType<typeof Flowedge_expr_dialog>>();
const dialogOpen = ref(false);
const checking = ref(false);
/**手动校验结论：undefined=未校验；''=通过；非空=错误消息。表达式/变量分组变化即作废*/
const manualMsg = ref<string | undefined>(undefined);

const varMap = computed(() => buildFlowVarMap(props.varGroups));
const segments = computed(() =>
  props.modelValue ? translateConditionExpr(props.modelValue, varMap.value) : []);
const segClass = (t: FlowSegType): string => `exe-seg exe-seg--${t}`;

//表达式或变量分组（窗内画布改动后 loadAllVars 整体重拉）一变，旧结论与在途 loading 立即作废
watch([() => props.modelValue, () => props.varGroups], () => {
  manualMsg.value = undefined;
  checking.value = false;
});

/**供外层保存流程调用：形态闸返回错误（null=可保存；空表达式由外层按无条件边自行放行）*/
const validate = (): string | null => validateConditionExpr(props.modelValue);
defineExpose({ validate });

const openEditor = () => {
  dialogRef.value?.openWin(props.modelValue ?? '', '公式构造');
};

const onDialogSave = (text: string) => {
  emit('update:modelValue', text);
  manualMsg.value = undefined;
};

/**就地校验：形态闸秒回→后端真编译。快照覆盖 watch 全部两源，任一变化即丢弃过期响应*/
const runCheck = async () => {
  const staticErr = validateConditionExpr(props.modelValue);
  if (staticErr) {
    manualMsg.value = staticErr;
    return;
  }
  const snapshot = props.modelValue;
  const snapGroups = props.varGroups;
  const stale = () => props.modelValue !== snapshot || props.varGroups !== snapGroups;
  checking.value = true;
  try {
    const r = await checkConditionExpr(snapshot);
    if (stale()) { return; }
    manualMsg.value = r.valid ? '' : (r.error || '表达式不合法');
  } catch (e) {
    if (stale()) { return; }
    manualMsg.value = `校验请求失败：${(e as Error).message}`;
  } finally {
    if (!stale()) { checking.value = false; }
  }
};
</script>
<style scoped>
.expr-editor {
  width: 100%;
}

.exe-strip {
  min-height: 36px;
  padding: 6px 10px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color);
  border-radius: 6px;
  cursor: pointer;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  line-height: 1.8;
  word-break: break-all;
  transition: border-color 0.15s;
}
.exe-strip:hover {
  border-color: var(--el-color-primary);
}
.exe-strip-empty {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

.exe-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.exe-tip-icon {
  font-size: 15px;
  line-height: 1;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.exe-tip-icon:hover {
  color: var(--el-color-primary);
}
.exe-messages {
  font-size: 12px;
  line-height: 1.5;
}
.exe-ok {
  color: var(--el-color-success);
}
.exe-err {
  color: var(--el-color-danger);
}

.exe-seg {
  font-size: 12.5px;
}
.exe-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.exe-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.exe-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.exe-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
