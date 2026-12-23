<template>
  <!--挂接覆盖公式编辑件（2026-11-27 第三站，五段式 SCORE）。
      主表单=只读人话回显条+就地校验，点回显条进四场景通用编辑器弹窗；
      "清除覆盖（回退指标库公式）"链接在父组件 perfgitem_edit_win 内（本件不含该链接）。-->
  <div class="score-formula-editor">
    <div class="sfe-strip" @click="openEditor">
      <template v-if="segments.length">
        <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
      </template>
      <span v-else class="sfe-strip-empty">
        留空=用指标库公式；点击配置覆盖公式（五段式 {grp.unit.item.指标key.值key}）
      </span>
    </div>
    <div class="sfe-bar">
      <el-button link type="primary" size="small" :loading="checking" @click="runCheck">校验</el-button>
      <el-tooltip v-if="modelValue" placement="top" effect="light"
        content="清空本挂接的覆盖公式，保存后回退到指标库定义的得分公式">
        <el-button link type="info" size="small" @click="onClear">清除</el-button>
      </el-tooltip>
      <el-tooltip placement="top" effect="light"
        content="覆盖公式只引用五段式坐标（本指标值/同组他指标值），函数限标量 7 个；配置期校验与保存闸同尺子">
        <el-icon class="sfe-tip-icon"><InfoFilled /></el-icon>
      </el-tooltip>
      <span v-if="manualMsg !== undefined" class="sfe-messages" :class="manualMsg ? 'sfe-err' : 'sfe-ok'">
        {{ manualMsg || '✓ 校验通过（含后端真编译）' }}
      </span>
    </div>

    <Perf_formula_editor_dialog ref="dialogRef" v-model:open="dialogOpen"
      title="覆盖公式编辑器" scope="SCORE" :group-id="groupId" :indkey="ownIndkey"
      :score-ctx="scoreCtx" @save="onDialogSave" />
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//挂接覆盖公式（SCOREFORMULA 五段式）：本指标值+同组他指标点插、远程真编译按组+指标锚定。
import { computed, ref, watch } from 'vue';
import { InfoFilled } from '@element-plus/icons-vue';
import Perf_formula_editor_dialog from './perf_formula_editor_dialog.vue';
import { validateScoreFormula, type ScoreFormulaCtx } from '../utils/perf_score_formula';
import { translateScoreFormula, type ScoreSegType } from '../utils/perf_score_formula_translate';
import { checkExpr } from '../utils/perf_expr_check';
import type { GitemNode, GitemValueView } from '../utils/perfproject';

const props = defineProps<{
  modelValue: string;
  /**挂接所属组 ID（远程试编译上下文锚点）*/
  groupId: string;
  /**当前编辑挂接的指标 INDKEY*/
  ownIndkey: string;
  /**当前指标中文名（新建态同组清单尚无本指标时，翻译回显靠它显名）*/
  ownIndName: string;
  /**本指标值定义（开窗鲜活数据）*/
  values: GitemValueView[];
  /**同组全部挂接（跨指标引用上下文；含自身无妨，工厂/校验按 ownIndkey 去重）*/
  siblings: GitemNode[];
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();

const dialogRef = ref<InstanceType<typeof Perf_formula_editor_dialog>>();
const dialogOpen = ref(false);
const checking = ref(false);
/**手动校验结论：undefined=未校验；''=通过；非空=错误消息。公式/切组变化即作废*/
const manualMsg = ref<string | undefined>(undefined);

const scoreCtx = computed<ScoreFormulaCtx>(() => ({
  ownIndkey: props.ownIndkey,
  ownIndName: props.ownIndName,
  values: props.values,
  siblings: props.siblings,
}));

const segments = computed(() =>
  props.modelValue ? translateScoreFormula(props.modelValue, scoreCtx.value) : []);
const segClass = (t: ScoreSegType): string => `sfe-seg sfe-seg--${t}`;

//公式或上下文（含窗内编辑指标定义后鲜活重拉的 values/siblings）一变，旧结论与在途 loading 立即作废：
//防回显已翻红"失效值"而绿灯仍残留的自相矛盾
watch([() => props.modelValue, () => props.ownIndkey, () => props.groupId,
  () => props.values, () => props.siblings], () => {
  manualMsg.value = undefined;
  checking.value = false;
});

/**供宿主保存流程调用：返回错误（null=可保存）*/
const validate = (): string | null => validateScoreFormula(props.modelValue, scoreCtx.value);
defineExpose({ validate });

const openEditor = () => {
  dialogRef.value?.openWin(props.modelValue ?? '', '覆盖公式编辑器');
};

const onDialogSave = (text: string) => {
  emit('update:modelValue', text);
  manualMsg.value = undefined;
};

/**清除覆盖公式：回退指标库公式，并复位在途校验结论（watch 也会兜底，显式置空更直观）*/
const onClear = () => {
  emit('update:modelValue', '');
  manualMsg.value = undefined;
  checking.value = false;
};

/**就地校验：静态闸秒回→后端真编译（按组 ID+INDKEY 装配同组上下文）。
 * 快照覆盖 watch 全部五源，响应回来任一源已变（含 values/siblings 鲜活重拉）
 * 即整体丢弃，防旧绿灯回灌与红标签自相矛盾（行公式批独立审查 L1 同型收口）*/
const runCheck = async () => {
  const staticErr = validateScoreFormula(props.modelValue, scoreCtx.value);
  if (staticErr) {
    manualMsg.value = staticErr;
    return;
  }
  const snapshot = props.modelValue;
  const snapGroupId = props.groupId;
  const snapIndkey = props.ownIndkey;
  const snapValues = props.values;
  const snapSiblings = props.siblings;
  const stale = () => props.modelValue !== snapshot || props.groupId !== snapGroupId
    || props.ownIndkey !== snapIndkey || props.values !== snapValues
    || props.siblings !== snapSiblings;
  checking.value = true;
  try {
    const r = await checkExpr(snapshot, 'SCORE', snapGroupId, snapIndkey);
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
.score-formula-editor {
  width: 100%;
}

.sfe-strip {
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
.sfe-strip:hover {
  border-color: var(--el-color-primary);
}
.sfe-strip-empty {
  font-size: 12.5px;
  color: var(--el-text-color-placeholder);
}

.sfe-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
}
.sfe-tip-icon {
  font-size: 15px;
  line-height: 1;
  color: var(--el-text-color-secondary);
  cursor: help;
}
.sfe-tip-icon:hover {
  color: var(--el-color-primary);
}
.sfe-messages {
  font-size: 12px;
  line-height: 1.5;
}
.sfe-ok {
  color: var(--el-color-success);
}
.sfe-err {
  color: var(--el-color-danger);
}

.sfe-seg {
  font-size: 12.5px;
}
.sfe-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.sfe-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.sfe-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.sfe-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.sfe-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}
</style>
