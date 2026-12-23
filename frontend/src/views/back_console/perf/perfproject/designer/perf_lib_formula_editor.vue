<template>
  <!--指标库得分公式编辑件（2026-11-27 旧 formula_insert_win 退役站，LIB 场景）。
      主表单=只读人话回显条+就地静态校验，点回显条进六场景通用编辑器弹窗；
      与 SCORE 宿主件同构，差异=无远程试编译（指标库无项目上下文，真编译由保存口后端兜底）。-->
  <div class="lib-formula-editor">
    <div class="lfe-strip" @click="openEditor">
      <template v-if="segments.length">
        <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
      </template>
      <span v-else class="lfe-strip-empty">
        留空=单数字值录入即得分/单选项取档分/纯佐证指标不计分；点击配置得分公式（五段式 {grp.unit.item.指标key.值key}）
      </span>
    </div>
    <div class="lfe-bar">
      <el-button link type="primary" size="small" @click="runCheck">校验</el-button>
      <el-tooltip placement="top" effect="light">
        <template #content>
          <div style="max-width: 320px; line-height: 1.6;">
            配置期做形态/值槽/佐证/函数白名单静态校验；Aviator 真编译在点「提交」时由后端兜底，
            语法错误保存即拦。坐标写法 {grp.unit.item.指标key.值key}，目标值等挂第六段小写属性。
          </div>
        </template>
        <el-icon class="lfe-tip-icon"><InfoFilled /></el-icon>
      </el-tooltip>
      <span v-if="manualMsg !== undefined" class="lfe-messages" :class="manualMsg ? 'lfe-err' : 'lfe-ok'">
        {{ manualMsg || '✓ 静态校验通过（保存时后端真编译兜底）' }}
      </span>
    </div>

    <Perf_formula_editor_dialog ref="dialogRef" v-model:open="dialogOpen"
      title="得分公式编辑器" scope="LIB" :lib-ctx="libCtx" @save="onDialogSave" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//指标库得分公式（SCOREFORMULA 五段式）：本指标值点插、跨指标引用手敲放行（挂接后再校存在性）。
//无远程编译：compile-check 端点属项目控制器且需项目编辑权限，指标库管理员未必具备；
//后端指标保存事务内本就有 Aviator compileChecked，防护不降级。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Perf_formula_editor_dialog from './perf_formula_editor_dialog.vue';
import { validateLibFormula, type LibFormulaCtx, type LibFormulaValue } from '../utils/perf_lib_formula';
import { translateLibFormula, type LibSegType } from '../utils/perf_lib_formula_translate';

const props = defineProps<{
  modelValue: string;
  /**当前指标 INDKEY（本指标判定锚）*/
  ownIndkey: string;
  /**当前指标中文名（翻译回显用，缺省回退 INDKEY）*/
  ownIndName?: string;
  /**本指标值定义（开窗鲜活数据，结构兼容 IndicatorValueForm）*/
  values: LibFormulaValue[];
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const dialogRef = ref<InstanceType<typeof Perf_formula_editor_dialog>>();
const dialogOpen = ref(false);
/**手动校验结论：undefined=未校验；null/''=通过；非空=错误消息。公式/指标 key/值定义变化即作废*/
const manualMsg = ref<string | null | undefined>(undefined);

const libCtx = computed<LibFormulaCtx>(() => ({
  ownIndkey: props.ownIndkey,
  ownIndName: props.ownIndName,
  values: props.values,
}));

const segments = computed(() =>
  props.modelValue ? translateLibFormula(props.modelValue, libCtx.value) : []);
const segClass = (t: LibSegType): string => `lfe-seg lfe-seg--${t}`;

//公式或上下文（含窗内值定义增删后的鲜活 values）一变，旧结论立即作废，防红标签与绿灯自相矛盾。
//deep 必带：指标抽屉的值数组走 splice/push 同引用变异（不像 SCORE 宿主整体换引用），不 deep 监听不到
watch([() => props.modelValue, () => props.ownIndkey, () => props.values], () => {
  manualMsg.value = undefined;
}, { deep: true });

/**供抽屉保存流程调用：返回错误（null=可保存；空公式同样 null，多计分值必填归抽屉保存口）*/
const validate = (): string | null => validateLibFormula(props.modelValue, libCtx.value);
defineExpose({ validate });

const openEditor = () => {
  dialogRef.value?.openWin(props.modelValue ?? '', '得分公式编辑器');
};

const onDialogSave = (text: string) => {
  emit('update:modelValue', text);
  manualMsg.value = undefined;
};

/**就地校验：纯静态（无远程），与弹窗内 staticValidate 同尺子*/
const runCheck = () => {
  if (!props.modelValue || !props.modelValue.trim()) {
    manualMsg.value = '公式为空（单计分值可留空；多个计分值时提交会被拦截）';
    return;
  }
  manualMsg.value = validateLibFormula(props.modelValue, libCtx.value);
};
</script>
<style scoped>
.lib-formula-editor {
  width: 100%;
}

.lfe-strip {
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
.lfe-strip:hover {
  border-color: var(--el-color-primary);
}
.lfe-strip-empty {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

.lfe-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.lfe-tip-icon {
  font-size: 15px;
  line-height: 1;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.lfe-tip-icon:hover {
  color: var(--el-color-primary);
}
.lfe-messages {
  font-size: 12px;
  line-height: 1.5;
}
.lfe-ok {
  color: var(--el-color-success);
}
.lfe-err {
  color: var(--el-color-danger);
}

.lfe-seg {
  font-size: 12.5px;
}
.lfe-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.lfe-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.lfe-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.lfe-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.lfe-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
