<template>
  <!--连线条件「公式构造」编辑器弹窗（2026-11-27，形态同绩效五场景公式弹窗、流程方言独立成件）。
      上=表达式编辑区（手敲 textarea + 人话翻译回显 + 实时形态校验），下=变量树面板
      （点叶子插光标处、不关窗可连点）。编辑草稿副本，保存才回写宿主；下半部独立滚动。-->
  <Farm_section_dialog :model-value="open" :title="dialogTitle" width="900px"
    :body-max-height="BODY_MAX_HEIGHT" :saving="saving"
    @update:model-value="(v: boolean) => emit('update:open', v)"
    @save="onSave">
    <div class="eed-root" :style="{ height: BODY_MAX_HEIGHT }">
      <Farm_dialog_section class="eed-edit-section">
        <template #title>
          <span class="eed-title-text">表达式编辑</span>
          <div class="eed-title-actions">
            <el-button size="small" plain type="primary" :loading="checking" @click="runCheck">
              校验
            </el-button>
            <el-button size="small" plain :disabled="!draft.trim()" @click="clearDraft">清除</el-button>
            <span v-if="checkOk && !error && !remoteError" class="eed-ok">✓ 校验通过（含后端真编译）</span>
          </div>
        </template>
        <el-input ref="inputRef" v-model="draft" type="textarea"
          :autosize="{ minRows: 3, maxRows: 7 }" maxlength="2048" show-word-limit
          :class="{ 'eed-input--err': !!error }"
          placeholder='直接输入，或在下方树中点选变量/函数自动插到光标处，如 FLOW_LEAVE_N1.days > 3 && sys.starterKey != "admin"' />
        <div v-if="error || remoteError" class="eed-err">{{ error || remoteError }}</div>

        <!--回显区：无表达式整块不出现，输入框 placeholder 已承担引导-->
        <div v-if="segments.length" class="eed-preview">
          <div class="eed-segs">
            <span v-for="(s, i) in segments" :key="i" :class="segClass(s.type)" :title="s.raw">{{ s.label }}</span>
          </div>
        </div>
      </Farm_dialog_section>

      <Farm_dialog_section title="变量 / 函数（点击插到光标处，弹窗不关闭，可连续点选）"
        class="eed-tree-section">
        <FormulaTreePanel ref="panelRef" :groups="tree" class="eed-tree-panel"
          @leaf-click="insertAtCursor" />
      </Farm_dialog_section>
    </div>
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//流程连线条件 Aviator 表达式编辑器：草稿副本 + 翻译回显 + 形态静态闸 + 远程真编译。
//远程端点 /api/flownode/expr/compile-check 与发布闸同一沙箱，只查语法不查变量存在性。
import { computed, nextTick, ref, watch } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import FormulaTreePanel from '@/views/back_console/perf/perfindicator/components/formula_tree_panel.vue';
import { validateConditionExpr } from './flowedge_expr_formula';
import { translateConditionExpr, type FlowSegType } from './flowedge_expr_translate';
import { buildFlowVarMap, buildFlowVarTree, type FlowVarGroup } from './flowedge_expr_vartree';
import { checkConditionExpr } from './flowedge_expr_check';

const props = defineProps<{
  open: boolean;
  /**弹窗标题（默认"公式构造"；显式声明避免 attrs 透传与内部标题互相覆盖，独立审查 N2）*/
  title?: string;
  /**开窗载入的变量分组（loadAllVars 产物；函数模板组由工厂固定置顶）*/
  varGroups: FlowVarGroup[];
}>();

/**外壳 body 最大高与根容器高的单一事实源（独立审查 N5：消除两处手工同步的 72vh 魔数）*/
const BODY_MAX_HEIGHT = '72vh';
const emit = defineEmits<{
  (e: 'update:open', v: boolean): void;
  (e: 'save', text: string): void;
}>();

const dialogTitle = ref(props.title || '公式构造');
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
/**请求序号：开窗/发请求递增，响应回来序号不符即丢弃（防跨开窗串台）*/
let reqSeq = 0;

const varMap = computed(() => buildFlowVarMap(props.varGroups));
const tree = computed(() => buildFlowVarTree(props.varGroups));
const segments = computed(() => translateConditionExpr(draft.value, varMap.value));
/**实时形态校验：空串不报错（保存时再拦必填）*/
const error = computed(() => {
  if (!draft.value || !draft.value.trim()) { return ''; }
  return validateConditionExpr(draft.value) ?? '';
});
const segClass = (t: FlowSegType): string => `eed-seg eed-seg--${t}`;

//草稿一变，旧结论与在途 loading 全部作废
watch(draft, () => {
  remoteError.value = '';
  checkOk.value = false;
  checking.value = false;
  saving.value = false;
});

/**命令式开窗：带初始表达式与标题；每次开窗重置草稿（副本编辑，取消不影响原值）*/
const openWin = (initial: string, winTitle?: string) => {
  reqSeq++;
  draft.value = initial ?? '';
  remoteError.value = '';
  checkOk.value = false;
  saving.value = false;
  checking.value = false;
  panelRef.value?.resetFilter();
  dialogTitle.value = winTitle || props.title || '公式构造';
  emit('update:open', true);
};

/**一键清空：焦点回输入框*/
const clearDraft = () => {
  draft.value = '';
  remoteError.value = '';
  checkOk.value = false;
  nextTick(() => {
    const ta = inputRef.value?.textarea as HTMLTextAreaElement | undefined;
    ta?.focus();
  });
};

/**独立校验：静态形态闸→后端真编译，结果就地显红/绿字，不保存、不关窗。
 * 快照防护：在途敲字后响应回来草稿已变则丢弃结论*/
const runCheck = async () => {
  //保存在途时禁触发校验：两动作各自 ++reqSeq，穿插会让保存响应因序号不符被丢弃、saving 永不复位（独立审查 L3）
  if (saving.value) { return; }
  const msg = validateConditionExpr(draft.value);
  if (msg) {
    remoteError.value = msg;
    checkOk.value = false;
    return;
  }
  const mySeq = ++reqSeq;
  const snapshot = draft.value;
  checking.value = true;
  try {
    const r = await checkConditionExpr(draft.value);
    if (mySeq !== reqSeq || draft.value !== snapshot) { return; }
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

/**树叶子点击：插到 textarea 光标处并保持弹窗打开；远程校验在途时禁用*/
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

/**保存两阶段：前端形态闸（零延迟）→后端 Aviator 真编译；任一失败留弹窗显红字不关窗*/
const onSave = async () => {
  const msg = validateConditionExpr(draft.value);
  if (msg) {
    remoteError.value = msg;
    return;
  }
  const mySeq = ++reqSeq;
  const snapshot = draft.value;
  saving.value = true;
  try {
    const r = await checkConditionExpr(draft.value);
    if (mySeq !== reqSeq) { return; }
    if (draft.value !== snapshot) {
      remoteError.value = '表达式在校验过程中被修改，请重新校验后再保存';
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
/*根容器高度由 BODY_MAX_HEIGHT 内联绑定，与外壳 body-max-height 同一事实源*/
.eed-root {
  display: flex;
  flex-direction: column;
}
.eed-edit-section {
  flex: none;
}
.eed-title-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 10px;
}
.eed-ok {
  font-size: 12px;
  color: var(--el-color-success);
}
.eed-err {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-color-danger);
}
.eed-input--err :deep(.el-textarea__inner) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}

/*回显条：灰底块内标签流式排列（无表达式时整块不渲染）*/
.eed-preview {
  margin-top: 10px;
  padding: 8px 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
}
.eed-segs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  line-height: 1.8;
  word-break: break-all;
}
.eed-seg {
  font-size: 12.5px;
}
.eed-seg--text {
  color: var(--el-text-color-regular);
  font-family: ui-monospace, Consolas, monospace;
}
.eed-seg--name {
  background: var(--el-color-primary-light-8);
  color: var(--el-color-primary);
  border-radius: 4px;
  padding: 1px 7px;
}
.eed-seg--fn {
  color: var(--el-color-primary);
  font-weight: 600;
}
.eed-seg--bad {
  background: var(--el-color-danger-light-8);
  color: var(--el-color-danger);
  border-radius: 4px;
  padding: 1px 7px;
}

/*下部树卡：占满剩余高度，滚动只发生在树体；横向 min-width:0 链条防长 key 撑出横滚条*/
.eed-tree-section {
  flex: 1;
  min-width: 0;
  min-height: 200px;
  display: flex;
  flex-direction: column;
  margin-bottom: 0;
}
.eed-tree-section :deep(.fds-body) {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
}
.eed-tree-panel {
  flex: 1;
  min-width: 0;
  min-height: 0;
}
</style>
