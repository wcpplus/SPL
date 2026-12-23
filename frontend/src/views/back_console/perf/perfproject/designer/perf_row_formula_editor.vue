<template>
  <!--动态行行公式编辑件（2026-11-27 第四站，ROW 行方言）。
      主表单=只读人话回显条+就地校验，点回显条进五场景通用编辑器弹窗；
      外层行间聚合方式（aggr）下拉保留在父组件 perfgitem_edit_win，本件只管 tpl。-->
  <div class="row-formula-editor">
    <div class="rfe-strip" @click="openEditor">
      <template v-if="segments.length">
        <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
      </template>
      <span v-else class="rfe-strip-empty">
        点击配置行公式（每行先算一个值，如 {row.得分}*{row.权重}/{rows.权重.sum}）
      </span>
    </div>
    <div class="rfe-bar">
      <el-button link type="primary" size="small" :loading="checking" @click="runCheck">校验</el-button>
      <el-tooltip placement="top" effect="light"
        content="行公式只引用本指标数字值：{row.值key} 本行值、{rows.值key.聚合} 所有行聚合、{echo.值key} 前排回显；函数限标量 7 个">
        <el-icon class="rfe-tip-icon"><InfoFilled /></el-icon>
      </el-tooltip>
      <span v-if="manualMsg !== undefined" class="rfe-messages" :class="manualMsg ? 'rfe-err' : 'rfe-ok'">
        {{ manualMsg || '✓ 校验通过（含后端真编译）' }}
      </span>
    </div>

    <Perf_formula_editor_dialog ref="dialogRef" v-model:open="dialogOpen"
      title="行公式编辑器" scope="ROW" :group-id="groupId" :indkey="ownIndkey"
      :row-ctx="rowCtx" @save="onDialogSave" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//动态行行模板（aggrfunc JSON 的 tpl 段）：本指标数字值点插、row/rows/echo 四形态，
//远程真编译按组 ID+INDKEY 锚定（后端复用保存闸同源 checkRowExpr）。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Perf_formula_editor_dialog from './perf_formula_editor_dialog.vue';
import { validateRowFormula, type RowFormulaCtx } from '../utils/perf_row_formula';
import { translateRowFormula, type RowSegType } from '../utils/perf_row_formula_translate';
import { checkExpr } from '../utils/perf_expr_check';
import type { GitemValueView } from '../utils/perfproject';

const props = defineProps<{
  modelValue: string;
  /**挂接所属组 ID（远程试编译上下文锚点）*/
  groupId: string;
  /**当前编辑挂接的指标 INDKEY*/
  ownIndkey: string;
  /**本指标值定义（开窗鲜活数据；工厂/校验只取数字型值）*/
  values: GitemValueView[];
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const dialogRef = ref<InstanceType<typeof Perf_formula_editor_dialog>>();
const dialogOpen = ref(false);
const checking = ref(false);
/**手动校验结论：undefined=未校验；''=通过；非空=错误消息。公式/上下文变化即作废*/
const manualMsg = ref<string | undefined>(undefined);

const rowCtx = computed<RowFormulaCtx>(() => ({ values: props.values }));

const segments = computed(() =>
  props.modelValue ? translateRowFormula(props.modelValue, rowCtx.value) : []);
const segClass = (t: RowSegType): string => `rfe-seg rfe-seg--${t}`;

//公式或上下文（含窗内编辑指标定义后鲜活重拉的 values）一变，旧结论与在途 loading 立即作废
watch([() => props.modelValue, () => props.groupId, () => props.ownIndkey,
  () => props.values], () => {
  manualMsg.value = undefined;
  checking.value = false;
});

/**供宿主保存流程调用：返回错误（null=可保存）*/
const validate = (): string | null => validateRowFormula(props.modelValue, rowCtx.value);
defineExpose({ validate });

const openEditor = () => {
  dialogRef.value?.openWin(props.modelValue ?? '', '行公式编辑器');
};

const onDialogSave = (text: string) => {
  emit('update:modelValue', text);
  manualMsg.value = undefined;
};

/**就地校验：静态闸秒回→后端真编译（按组 ID+INDKEY 走保存闸同源行公式校验）。
 * 快照覆盖 watch 全部四源，响应回来任一源已变（含窗内编辑指标定义后 values 整体替换）
 * 即整体丢弃，防旧绿灯回灌与红标签自相矛盾（独立审查 L1）*/
const runCheck = async () => {
  const staticErr = validateRowFormula(props.modelValue, rowCtx.value);
  if (staticErr) {
    manualMsg.value = staticErr;
    return;
  }
  const snapshot = props.modelValue;
  const snapGroupId = props.groupId;
  const snapIndkey = props.ownIndkey;
  const snapValues = props.values;
  const stale = () => props.modelValue !== snapshot || props.groupId !== snapGroupId
    || props.ownIndkey !== snapIndkey || props.values !== snapValues;
  checking.value = true;
  try {
    const r = await checkExpr(snapshot, 'ROW', snapGroupId, snapIndkey);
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
.row-formula-editor {
  width: 100%;
}

.rfe-strip {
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
.rfe-strip:hover {
  border-color: var(--el-color-primary);
}
.rfe-strip-empty {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

.rfe-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.rfe-tip-icon {
  font-size: 15px;
  line-height: 1;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.rfe-tip-icon:hover {
  color: var(--el-color-primary);
}
.rfe-messages {
  font-size: 12px;
  line-height: 1.5;
}
.rfe-ok {
  color: var(--el-color-success);
}
.rfe-err {
  color: var(--el-color-danger);
}

.rfe-seg {
  font-size: 12.5px;
}
.rfe-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.rfe-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.rfe-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.rfe-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.rfe-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
