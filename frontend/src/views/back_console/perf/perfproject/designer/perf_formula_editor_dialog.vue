<template>
  <!--公式编辑器弹窗（2026-11-27 起支持 ENTER/CHILD/ITEM/SCORE/ROW/LIB 六场景）。
      上=公式编辑区（手敲 textarea + 人话转义回显 + 实时校验），下=变量树面板（点叶子插光标处、不关窗，可连点）。
      编辑的是草稿副本，保存才回写宿主；下半部独立滚动，弹窗整体不滚（flex min-height:0 纪律）。
      ENTER：tree/dict 由分档树宿主构造；CHILD/ITEM：传 ctx+groupId 自行造组公式树；
      SCORE：传 scoreCtx 造五段式树；ROW：传 rowCtx 造行方言四组树；
      LIB（指标库得分公式）：传 libCtx 造本指标值树，纯静态闸不调远程（真编译由指标库保存口后端兜底）。-->
  <Farm_section_dialog :model-value="open" :title="dialogTitle" width="900px"
    body-max-height="72vh" :saving="saving"
    @update:model-value="(v: boolean) => emit('update:open', v)"
    @save="onSave">
    <div class="fed-root">
      <Farm_dialog_section class="fed-edit-section">
        <template #title>
          <span class="fed-title-text">公式编辑</span>
          <div class="fed-title-actions">
            <el-button size="small" plain type="primary" :loading="checking" @click="runCheck">
              校验
            </el-button>
            <el-button size="small" plain :disabled="!draft.trim()" @click="clearDraft">清除</el-button>
            <span v-if="checkOk && !error && !remoteError" class="fed-ok">{{ okText }}</span>
          </div>
        </template>
        <el-input ref="inputRef" v-model="draft" type="textarea"
          :autosize="{ minRows: 3, maxRows: 7 }" maxlength="2048" show-word-limit
          :class="{ 'fed-input--err': !!error }"
          :placeholder="inputPlaceholder" />
        <div v-if="error || remoteError" class="fed-err">{{ error || remoteError }}</div>

        <!--回显区只展示公式本身：无公式整块不出现，输入框 placeholder 已承担引导-->
        <div v-if="segments.length" class="fed-preview">
          <div class="fed-segs">
            <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
          </div>
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section :title="treeSectionTitle" class="fed-tree-section">
        <FormulaTreePanel ref="panelRef" :groups="effectiveTree" class="fed-tree-panel"
          @leaf-click="insertAtCursor" />
      </Farm_dialog_section>
    </div>
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//六场景公式编辑器：草稿副本编辑 + 翻译回显 + 实时静态校验（与各场景保存闸同口径）。
//ENTER 用宿主传入的 tree/dict 与无上下文编译；CHILD/ITEM 用 ctx 造组公式树/词典并带 groupId；
//SCORE（挂接覆盖公式）用 scoreCtx 造五段式树/词典，远程编译带 groupId+indkey；
//ROW（动态行行模板）用 rowCtx 造行方言四组树，远程编译同样带 groupId+indkey；
//LIB（指标库得分公式）用 libCtx 造本指标值树，纯静态闸不调远程，真编译由指标库保存口后端兜底。
import { computed, nextTick, ref, watch } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import FormulaTreePanel, { type FormulaNode } from '../../perfindicator/components/formula_tree_panel.vue';
import { validateFormula, type FormulaCtx, type FormulaScope } from '../utils/perfformula';
import { translateEnterFormula, type TranslateDict, type TranslateSegType } from '../utils/perf_formula_translate';
import { buildGroupTranslateDict, translateGroupFormula, type GroupSegType } from '../utils/perf_group_formula_translate';
import { buildGroupVarTree } from '../utils/perf_group_vartree';
import { validateScoreFormula, type ScoreFormulaCtx } from '../utils/perf_score_formula';
import { translateScoreFormula, type ScoreSegType } from '../utils/perf_score_formula_translate';
import { buildScoreVarTree } from '../utils/perf_score_vartree';
import { validateRowFormula, type RowFormulaCtx } from '../utils/perf_row_formula';
import { translateRowFormula, type RowSegType } from '../utils/perf_row_formula_translate';
import { buildRowVarTree } from '../utils/perf_row_vartree';
import { validateLibFormula, type LibFormulaCtx } from '../utils/perf_lib_formula';
import { translateLibFormula, type LibSegType } from '../utils/perf_lib_formula_translate';
import { buildLibVarTree } from '../utils/perf_lib_vartree';
import { checkExpr } from '../utils/perf_expr_check';

const props = defineProps<{
  open: boolean;
  title: string;
  /**公式场景：ENTER=分档树条件/资格；CHILD=组下级汇总；ITEM=票内指标汇总；SCORE=挂接覆盖公式；ROW=动态行行模板；LIB=指标库得分公式（纯静态）*/
  scope: FormulaScope;
  /**ENTER 变量树（perf_enter_vartree 构造；其余场景不传，由上下文现场造）*/
  tree?: FormulaNode[];
  /**ENTER 翻译词典（组/事件/指标值/参数）*/
  dict?: TranslateDict;
  /**CHILD/ITEM 静态校验上下文（同时供变量树工厂/翻译词典构造）*/
  ctx?: FormulaCtx;
  /**CHILD/ITEM/SCORE 试编译上下文锚点组 ID（ENTER 忽略）*/
  groupId?: string;
  /**SCORE 五段式上下文（本指标值+同组挂接）*/
  scoreCtx?: ScoreFormulaCtx;
  /**ROW 行模板上下文（本指标值定义，工厂/校验只取数字型值）*/
  rowCtx?: RowFormulaCtx;
  /**LIB 指标库得分公式上下文（本指标值定义，无项目/组上下文，不做远程编译）*/
  libCtx?: LibFormulaCtx;
  /**SCORE/ROW 当前编辑挂接的指标 INDKEY（远程试编译锚点）*/
  indkey?: string;
}>();
const emit = defineEmits<{
  (e: 'update:open', v: boolean): void;
  (e: 'save', text: string): void;
}>();

/**ENTER 语境无组结构上下文，静态校验固定空 ctx*/
const EMPTY_CTX: FormulaCtx = { childGroups: [], units: [], gitems: [], paramKeys: new Set<string>() };

const isEnter = computed(() => props.scope === 'ENTER');
const isScore = computed(() => props.scope === 'SCORE');
const isRow = computed(() => props.scope === 'ROW');
/**LIB=指标库得分公式：无项目上下文，纯静态闸，不调远程试编译*/
const isLib = computed(() => props.scope === 'LIB');
/**输入框引导文案：仅 ENTER 场景树里有事件类叶子*/
const inputPlaceholder = computed(() => isEnter.value
  ? '直接输入，或在下方树中点选变量/函数/事件自动插到光标处'
  : '直接输入，或在下方树中点选变量/函数自动插到光标处');
/**树卡标题：仅 ENTER 场景有事件函数，其余场景不出现"事件"字样*/
const treeSectionTitle = computed(() => isEnter.value
  ? '变量 / 函数 / 事件（点击插到光标处，弹窗不关闭，可连续点选）'
  : '变量 / 函数（点击插到光标处，弹窗不关闭，可连续点选）');
/**静态校验用上下文：ENTER 空 ctx；组公式用宿主传入的 ctx*/
const staticCtx = computed<FormulaCtx>(() => (isEnter.value ? EMPTY_CTX : (props.ctx ?? EMPTY_CTX)));
/**变量树：ENTER 用宿主树；组公式按 scope+ctx 现场造；SCORE 按五段式上下文造；ROW 按行方言四组造；LIB 按本指标值造*/
const effectiveTree = computed<FormulaNode[]>(() => {
  if (isEnter.value) { return props.tree ?? []; }
  if (isScore.value) { return props.scoreCtx ? buildScoreVarTree(props.scoreCtx) : []; }
  if (isRow.value) { return props.rowCtx ? buildRowVarTree(props.rowCtx) : []; }
  if (isLib.value) { return props.libCtx ? buildLibVarTree(props.libCtx) : []; }
  return buildGroupVarTree(props.scope === 'ITEM' ? 'ITEM' : 'CHILD', staticCtx.value);
});
/**组公式翻译词典（ENTER 走 props.dict，不用这个）*/
const groupDict = computed(() => (props.ctx ? buildGroupTranslateDict(props.ctx) : null));

/**静态校验统一入口：各场景用各自的校验器，空串统一闭嘴（必填由按钮路径/宿主保存闸拦）*/
const staticValidate = (raw: string): string | null => {
  if (isScore.value) {
    return props.scoreCtx ? validateScoreFormula(raw, props.scoreCtx) : '缺少覆盖公式上下文';
  }
  if (isRow.value) {
    return props.rowCtx ? validateRowFormula(raw, props.rowCtx) : '缺少行公式上下文';
  }
  if (isLib.value) {
    return props.libCtx ? validateLibFormula(raw, props.libCtx) : '缺少指标库公式上下文';
  }
  return validateFormula(raw, props.scope, staticCtx.value);
};

const dialogTitle = ref(props.title);
const draft = ref('');
const inputRef = ref();
const panelRef = ref<InstanceType<typeof FormulaTreePanel>>();
/**保存按钮 loading（远程试编译期间防连点）*/
const saving = ref(false);
/**独立"校验"按钮 loading*/
const checking = ref(false);
/**手动校验通过绿字（draft 变化即清，开窗也重置）*/
const checkOk = ref(false);
/**远程真编译错误/静态必填错误（error computed 对空串闭嘴，按钮路径靠它显红）*/
const remoteError = ref('');
/**请求序号：开窗/发请求递增，响应回来序号不符即丢弃（防单例跨分支行串台）*/
let reqSeq = 0;
//草稿一变，旧结论与在途 loading 全部作废（在途敲字后响应靠快照比对丢弃，loading 也得在这复位防卡转圈）
watch(draft, () => {
  remoteError.value = '';
  checkOk.value = false;
  checking.value = false;
  saving.value = false;
});

/**回显分段：五套翻译器段类型同名（text/var/fn/name/bad）共用样式*/
interface AnySegment {
  type: TranslateSegType | GroupSegType | ScoreSegType | RowSegType | LibSegType;
  raw: string; label: string;
}
const segments = computed<AnySegment[]>(() => {
  if (isEnter.value) {
    return props.dict ? translateEnterFormula(draft.value, props.dict) : [];
  }
  if (isScore.value) {
    return props.scoreCtx ? translateScoreFormula(draft.value, props.scoreCtx) : [];
  }
  if (isRow.value) {
    return props.rowCtx ? translateRowFormula(draft.value, props.rowCtx) : [];
  }
  if (isLib.value) {
    return props.libCtx ? translateLibFormula(draft.value, props.libCtx) : [];
  }
  return groupDict.value ? translateGroupFormula(draft.value, groupDict.value) : [];
});
/**实时校验：空串不报错（保存时再拦必填），与旧内联编辑器行为一致*/
const error = computed(() => {
  if (!draft.value || !draft.value.trim()) { return ''; }
  return staticValidate(draft.value) ?? '';
});

const segClass = (t: TranslateSegType | GroupSegType | ScoreSegType | RowSegType | LibSegType): string =>
  `fed-seg fed-seg--${t}`;

/**通过绿字文案：LIB 无远程编译，如实说明只过了静态闸、真编译在保存口兜底*/
const okText = computed(() => isLib.value
  ? '✓ 静态校验通过（保存时后端真编译兜底）'
  : '✓ 校验通过（含后端真编译）');

/**命令式开窗：带初始公式与标题；每次开窗重置草稿（副本编辑，取消不影响原值）*/
const openWin = (initial: string, winTitle?: string) => {
  reqSeq++;//作废旧弹窗在途响应
  draft.value = initial ?? '';
  remoteError.value = '';
  checkOk.value = false;
  saving.value = false;
  checking.value = false;
  panelRef.value?.resetFilter();
  if (winTitle) { dialogTitle.value = winTitle; }
  emit('update:open', true);
};

/**一键清空：草稿/校验结论全清（watch(draft) 也会作废结论，显式重置更直观），焦点回输入框*/
const clearDraft = () => {
  draft.value = '';
  remoteError.value = '';
  checkOk.value = false;
  nextTick(() => {
    const ta = inputRef.value?.textarea as HTMLTextAreaElement | undefined;
    ta?.focus();
  });
};

/**远程试编译：ENTER 无上下文；CHILD/ITEM 带组 ID；SCORE/ROW 带组 ID+指标 key。
 * LIB 不调远程（无项目上下文，真编译由指标库保存口后端兜底），调用方须先走 isLib 早分支*/
const remoteCheck = async (): Promise<{ valid: boolean; error?: string }> => {
  if (isEnter.value) { return checkExpr(draft.value, 'ENTER'); }
  if (isScore.value) { return checkExpr(draft.value, 'SCORE', props.groupId, props.indkey); }
  if (isRow.value) { return checkExpr(draft.value, 'ROW', props.groupId, props.indkey); }
  if (isLib.value) { return { valid: true }; }
  return checkExpr(draft.value, props.scope, props.groupId);
};

/**独立校验：静态形态闸→后端真编译，结果就地显红/绿字，不保存、不关窗。
 * 快照防护：请求在途期间键盘仍可输入（树叶子插入已禁），响应回来若草稿已变则丢弃结论*/
const runCheck = async () => {
  //保存在途时禁触发校验：两动作各自 ++reqSeq，穿插会让保存响应因序号不符被丢弃、saving 永不复位（流程线批独立审查 L3 同型收口）
  if (saving.value) { return; }
  const msg = staticValidate(draft.value);
  if (msg) {
    //静态错（含空草稿必填）也要显红字，不能静默像按钮失灵
    remoteError.value = msg;
    checkOk.value = false;
    return;
  }
  //LIB：纯静态场景，过闸即绿，不发远程请求（空串闭嘴同 error computed，不亮绿灯）
  if (isLib.value) {
    checkOk.value = draft.value.trim() !== '';
    return;
  }
  const mySeq = ++reqSeq;
  const snapshot = draft.value;
  checking.value = true;
  try {
    const r = await remoteCheck();
    if (mySeq !== reqSeq || draft.value !== snapshot) { return; }//在途手敲/开窗/新请求：旧响应丢弃
    if (r.valid) {
      remoteError.value = '';
      checkOk.value = true;
    } else {
      remoteError.value = r.error || '表达式不合法';
      checkOk.value = false;
    }
  } catch (e) {
    if (mySeq !== reqSeq || draft.value !== snapshot) { return; }
    remoteError.value = `校验请求失败：${(e as Error).message}`;
    checkOk.value = false;
  } finally {
    if (mySeq === reqSeq && draft.value === snapshot) { checking.value = false; }
  }
};

/**树叶子点击：插到 textarea 光标处并保持弹窗打开（与旧弹窗点一下就关的关键差异）；
 * 远程校验在途时禁用，防插入未参与当次编译的文本*/
const insertAtCursor = (text: string) => {
  if (saving.value || checking.value) { return; }
  const ta = inputRef.value?.textarea as HTMLTextAreaElement | undefined;
  const cur = draft.value ?? '';
  if (!ta) {
    draft.value = cur + text;
    return;
  }
  const start = ta.selectionStart ?? cur.length;
  const end = ta.selectionEnd ?? cur.length;
  draft.value = cur.slice(0, start) + text + cur.slice(end);
  nextTick(() => {
    ta.focus();
    const pos = start + text.length;
    ta.setSelectionRange(pos, pos);
  });
};

/**保存两阶段：前端静态形态闸（零延迟）→ 后端 Aviator 真编译（与保存闸同尺子）；
 * 任一失败都留在弹窗内显红字、不关窗；通过才回写宿主。
 * 快照防护：在途期间草稿被改动则本次编译结论作废，禁止把未参与编译的文本回写宿主*/
const onSave = async () => {
  const msg = staticValidate(draft.value);
  if (msg) {
    remoteError.value = msg;
    return;
  }
  //LIB：无远程编译，静态闸通过即回写（空串=清空公式，LIB 合法；多计分值必填归宿主保存口）
  if (isLib.value) {
    emit('save', draft.value.trim());
    emit('update:open', false);
    return;
  }
  const mySeq = ++reqSeq;
  const snapshot = draft.value;
  saving.value = true;
  try {
    const r = await remoteCheck();
    if (mySeq !== reqSeq) { return; }
    if (draft.value !== snapshot) {
      remoteError.value = '公式在校验过程中被修改，请重新校验后再保存';
      return;
    }
    if (!r.valid) {
      remoteError.value = r.error || '表达式不合法';
      return;
    }
  } catch (e) {
    if (mySeq !== reqSeq) { return; }
    remoteError.value = `校验请求失败：${(e as Error).message}`;
    return;
  } finally {
    if (mySeq === reqSeq && draft.value === snapshot) { saving.value = false; }
  }
  emit('save', snapshot.trim());
  emit('update:open', false);
};

defineExpose({ openWin });
</script>
<style scoped>
/*根容器与 body max-height 同高：内部两区消化全部高度，fsd-body 不出现整体滚动。
  注意：72vh 须与模板外壳 body-max-height 手工保持一致，改一处必须改另一处*/
.fed-root {
  display: flex;
  flex-direction: column;
  height: 72vh;
}
/*上部编辑卡：按内容自然高，不参与弹性压缩*/
.fed-edit-section {
  flex: none;
}
/*标题行右侧操作区：fds-head 是 flex，margin-left:auto 把校验/清除推到行尾，省出独立一行*/
.fed-title-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 10px;
}
.fed-ok {
  font-size: 12px;
  color: var(--el-color-success);
}
.fed-err {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-color-danger);
}
.fed-input--err :deep(.el-textarea__inner) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}

/*回显条：灰底块内标签流式排列（无公式时整块不渲染，故仅在有内容时占上边距）*/
.fed-preview {
  margin-top: 10px;
  padding: 8px 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
}
.fed-segs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  line-height: 1.8;
  word-break: break-all;
}
/*变量=灰底标签；翻译名（事件/指标/值）=浅蓝标签；函数=蓝色文本；失效=红标签；运算符=普通文本*/
.fed-seg {
  font-size: 12.5px;
}
.fed-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.fed-seg--var {
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.fed-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.fed-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.fed-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}

/*下部树卡：占满剩余高度，卡体与面板层层 min-height/width:0，滚动只发生在树体；
  横向 min-width:0 链条防长模板代码把卡片撑出横向滚动条*/
.fed-tree-section {
  flex: 1;
  min-width: 0;
  min-height: 200px;
  display: flex;
  flex-direction: column;
  margin-bottom: 0;
}
.fed-tree-section :deep(.fds-body) {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
}
.fed-tree-panel {
  flex: 1;
  min-width: 0;
  min-height: 0;
}
</style>
