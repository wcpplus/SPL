<template>
  <!--组公式编辑件（2026-11-27 黑盒换代：对外 props/v-model/validate() 全不变，5 个宿主零感知）。
      主表单只放只读人话回显条+就地校验按钮，点击回显条进编辑器弹窗（连点变量树/独立滚动/后端真编译），
      公式只能在弹窗内改，保存才回写；弹窗由本组件内部持有，每个实例一个。-->
  <div class="formula-editor">
    <div class="fe-strip" @click="openEditor">
      <template v-if="segments.length">
        <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
      </template>
      <span v-else class="fe-strip-empty">{{ emptyHint }}</span>
    </div>
    <div class="fe-bar">
      <el-button link type="primary" size="small" :loading="checking" @click="runCheck">校验</el-button>
      <el-tooltip placement="top" effect="light" :content="tipText">
        <el-icon class="fe-tip-icon"><InfoFilled /></el-icon>
      </el-tooltip>
      <span v-if="manualMsg !== undefined" class="fe-messages" :class="manualMsg ? 'fe-err' : 'fe-ok'">
        {{ manualMsg || '✓ 校验通过（含后端真编译）' }}
      </span>
    </div>

    <!--编辑器弹窗（本组件内部单例；ENTER 弹窗通用化后按 scope 分流，组公式带 ctx+groupId）-->
    <Perf_formula_editor_dialog ref="dialogRef" v-model:open="dialogOpen"
      :title="dialogTitle" :scope="scope" :ctx="ctx" :group-id="self?.id"
      @save="onDialogSave" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//组公式编辑件（CHILD 下级汇总 / ITEM 票内汇总）：黑盒换代，宿主契约=v-model+props+validate()。
//静态校验与后端 PerfFormulaUtils 同口径（utils/perfformula.ts）；远程真编译按 self.id 查库装配上下文。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Perf_formula_editor_dialog from './perf_formula_editor_dialog.vue';
import { validateFormula, type FormulaCtx, type FormulaScope } from '../utils/perfformula';
import { buildGroupTranslateDict, translateGroupFormula, type GroupSegType } from '../utils/perf_group_formula_translate';
import { checkExpr } from '../utils/perf_expr_check';
import type { GitemNode, GroupNode, UnitNode } from '../utils/perfproject';

const props = defineProps<{
  modelValue: string;
  scope: FormulaScope;
  self?: GroupNode | null;
  childGroups: GroupNode[];
  units: UnitNode[];
  gitems: GitemNode[];
  paramKeys: Set<string>;
  /**结构上永不出分的直接子组 grpkey 集（纯收集组；灰化禁插，手敲由保存校验硬拦）*/
  nonScorableChildKeys?: Set<string>;
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const dialogRef = ref<InstanceType<typeof Perf_formula_editor_dialog>>();
const dialogOpen = ref(false);
/**就地校验按钮 loading*/
const checking = ref(false);
/**手动校验结论：undefined=未校验；''=通过；非空=错误消息。公式变更即作废*/
const manualMsg = ref<string | undefined>(undefined);

const ctx = computed<FormulaCtx>(() => ({
  self: props.self,
  childGroups: props.childGroups,
  units: props.units,
  gitems: props.gitems,
  paramKeys: props.paramKeys,
  nonScorableChildKeys: props.nonScorableChildKeys,
}));

const dict = computed(() => buildGroupTranslateDict(ctx.value));
const segments = computed(() =>
  props.modelValue ? translateGroupFormula(props.modelValue, dict.value) : []);
const segClass = (t: GroupSegType): string => `fe-seg fe-seg--${t}`;

const dialogTitle = computed(() => props.scope === 'ITEM' ? '指标汇总公式编辑器' : '下级汇总公式编辑器');
const emptyHint = computed(() => props.scope === 'ITEM'
  ? '点击配置指标汇总公式（如 {ind.i001} * 0.6 + {ind.i002} * 0.4）'
  : '点击配置下级汇总公式（如 {grp.yeji.total} * 0.7 + {grp.suzhi.total} * 0.3）');
const tipText = computed(() => props.scope === 'ITEM'
  ? '单花括号坐标：本票指标项得分（{ind.指标key}）、原始值槽（{val.指标key.值key}，数字/选项档分）/参数/调节系数。指标汇总到评价人不跨评价人，对每张票各算一遍；引用了没人填的值槽则整票挂待完善，不拿 0 凑分'
  : '单花括号坐标：直接下级（子组或本组单元）/参数/调节系数；只点插不手敲 key。配置期远程真编译与保存闸同一把尺子');

//公式一变或切到别的组（组件实例被 Vue 复用、仅 props 变），旧结论与在途 loading 立即作废：
//防"同文异境串结论"与响应回来时快照已变导致 checking 永久转圈
watch([() => props.modelValue, () => props.self?.id], () => {
  manualMsg.value = undefined;
  checking.value = false;
});

/**供宿主保存按钮调用：含必填校验，返回错误（null=可保存）。契约与换代前完全一致*/
const validate = (): string | null => validateFormula(props.modelValue, props.scope, ctx.value);
defineExpose({ validate });

const openEditor = () => {
  dialogRef.value?.openWin(props.modelValue ?? '', dialogTitle.value);
};

const onDialogSave = (text: string) => {
  emit('update:modelValue', text);
  manualMsg.value = undefined;
};

/**就地校验：静态闸秒回→后端真编译（按组 ID 装配上下文）；快照比对丢弃过期响应*/
const runCheck = async () => {
  const staticErr = validateFormula(props.modelValue, props.scope, ctx.value);
  if (staticErr) {
    manualMsg.value = staticErr;
    return;
  }
  const snapshot = props.modelValue;
  checking.value = true;
  try {
    const r = await checkExpr(snapshot, props.scope, props.self?.id);
    if (props.modelValue !== snapshot) { return; }//公式已变，过期结论丢弃
    manualMsg.value = r.valid ? '' : (r.error || '表达式不合法');
  } catch (e) {
    if (props.modelValue !== snapshot) { return; }
    manualMsg.value = `校验请求失败：${(e as Error).message}`;
  } finally {
    if (props.modelValue === snapshot) { checking.value = false; }
  }
};
</script>
<style scoped>
.formula-editor {
  width: 100%;
}

/*只读人话回显条：灰底圆角，整段可点进编辑器（与分档树 gtn-formula 同构）*/
.fe-strip {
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
.fe-strip:hover {
  border-color: var(--el-color-primary);
}
.fe-strip-empty {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

.fe-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.fe-tip-icon {
  font-size: 15px;
  line-height: 1;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.fe-tip-icon:hover {
  color: var(--el-color-primary);
}
.fe-messages {
  font-size: 12px;
  line-height: 1.5;
}
.fe-ok {
  color: var(--el-color-success);
}
.fe-err {
  color: var(--el-color-danger);
}

/*回显分段配色与编辑器弹窗 fed-seg 同一套口径*/
.fe-seg {
  font-size: 12.5px;
}
.fe-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.fe-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.fe-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.fe-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.fe-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
