<template>
  <el-dialog v-if="state.dialogVisible" :append-to-body="true" :close-on-click-modal="false"
    style="background-color: rgb(248, 248, 250);" v-model="state.dialogVisible" width="600">
    <div style="margin: 16px;">
      <el-input size="large" v-model="state.title" style="width: 240px;width: 100%;margin-bottom: 8px;font-weight: 700;"
        placeholder="组件名称" />
      <div style="color:#666666; background-color: #ffffff;padding: 20px;border-radius: 8px;"> {{ state.data.note
      }}</div>

    </div>
    <div
      style="display: flex; justify-content: space-between; align-items: center; font-size: 10px;color:#999999;margin-top: 4px;margin-left: 10px;margin-right: 20px; color:chocolate;">
      <span style="font-size: 14px;">{{
        props.componentBaseApiUrl }} &nbsp;&nbsp;&nbsp;&nbsp; {{ (state.data.appId || '') }}</span>

      <!-- 节点级"从同类型组件复用"按钮：节点 type 非空即可（即使 appId 为空——即未保存的新节点——也允许复用） -->
      <div v-if="state.data.type">
        <el-button type="primary" size="default" round icon="CopyDocument" @click="onOpenReuse">复用同类组件</el-button>
      </div>
    </div>
    <div>
      <Param_Fields_form ref="paramFieldsFormRef"></Param_Fields_form>
    </div>
    <template #footer>
      <el-button @click="state.dialogVisible = false" style="width: 100px;">取消</el-button>
      <el-button type="primary" @click="saveFields" style="width: 100px;">保存</el-button>
    </template>
  </el-dialog>
  <!-- 复用选择器（不放 el-dialog 内部，避免嵌套弹窗体验差） -->
  <AiflowAppComponent_choose ref="chooseRef" :chooseHandle="onReuseChosen" />
</template>
<script setup lang="ts">
import { reactive, ref } from 'vue';
import Param_Fields_form from '../../aiflowchunker/components/param_Fields_form.vue';
import AiflowAppComponent_choose from '../../aiflowappcomponent/components/aiflowappcomponent_choose.vue';
import type { AiflowNodeComponent } from '../type/AiflowNodeComponent';
import type { AiflowAppComponent } from '../../aiflowappcomponent/utils/aiflowappcomponent';
import farmClientUtils from '@/hook/farmClientUtils';
import FarmNotice from '@/components/msg/FarmNotice';
import type { JsonParamFieldModel } from '../../aiflowchunker/utils/JsonParamFieldType';
import { ElMessageBox } from 'element-plus';
const paramFieldsFormRef = ref();
const chooseRef = ref<InstanceType<typeof AiflowAppComponent_choose>>();//从同类型组件复用-选择抽屉引用
const state = reactive({
  dialogVisible: false,
  data: {} as AiflowNodeComponent,
  title: '',
})

/**
 * modelKey → aiflowappcomponent.classkey（短类名）映射
 * 节点配置拿到的 data.type 是 modelKey（如 APPCOM-LLMTALK-USERMSG），
 * 但 aiflowappcomponent 表的 classkey 列存的是短类名（如 FarmAppComponentBackUserLlmTalkImpl），
 * 查同类型组件时需先把 modelKey 转成 classkey 再按 classkey 等值过滤。
 * 来源：AppComponentUtils.getComponentImplDtos()（后端 farm2-ai-flow）
 * 后端新增组件时，本表需要同步追加；选择器查 0 条时请先检查本表是否漏写
 */
const MODELKEY_TO_CLASSKEY: Record<string, string> = {
  'APPCOM-SEARCH-CHUNK': 'FarmAppComponentChunkQueryImpl',
  'APPCOM-LLMTALK-BOOLEAN': 'FarmAppComponentBooleanLlmTalkImpl',
  'APPCOM-LLMTALK-STANDARD': 'FarmAppComponentLlmTalkImpl',
  'APPCOM-LLMTALK-USERMSG': 'FarmAppComponentBackUserLlmTalkImpl',
  'APPCOM-LLMTALK-RERANK': 'FarmAppComponentRerankLlmTalkImpl',
  'APPCOM-LLMTALK-INJECT': 'FarmAppComponentInjectLlmTalkImpl',
  'APPCOM-SYS-SEND-MSG': 'FarmAppComponentSendMsgImpl',
  'APPCOM-SYS-PARACOVER': 'FarmAppComponentVarCorveImpl',
  'APPCOM-SYS-KNOWSEND': 'FarmAppComponentSendKnowsImpl',
  'APPCOM-DIFY-INVOKE': 'FarmAppComponentDifyImpl',
  'APPCOM-AGENT-TALK': 'FarmAppComponentAgentImpl',
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  componentBaseApiUrl: {//组件保存地址前缀
    type: String,
    required: true,
  },
  flowId: {//当前所在流程的 id（用于"从同类型组件复用"抽屉展示节点名）
    type: String,
    required: false,
    default: '',
  },
});

const openWin = (isOpen: boolean, data: AiflowNodeComponent) => {
  state.dialogVisible = isOpen;
  state.data = data;
  state.title = data.title;
  farmClientUtils.postList(props.componentBaseApiUrl + '/loadFields', { key: data.type, val: data.appId }, (list: []) => {
    const fields = list as Array<JsonParamFieldModel>;
    initAllFlags(fields);
    paramFieldsFormRef.value.initFields(list);
  });
}

const marks = new Set<string>();

const initAllFlags = (fields: Array<JsonParamFieldModel>) => {
  fields.forEach(field => {
    const flags = extractTripleBraceTokens(field.placeholder || '');
    flags.forEach(flag => marks.add(flag)); // 添加到 Set
  });
};

// 新增：提取 {{{xxx}}} 占位符的工具函数（返回完整带花括号的字符串数组）
function extractTripleBraceTokens(text: string): string[] {
  if (!text || typeof text !== 'string') return [];
  const regex = /\{\{\{[^}]*?\}\}\}/g;
  return Array.from(text.matchAll(regex), match => match[0]);
}

const saveFields = async () => {
  const isValid = await paramFieldsFormRef.value.isValided();
  // 如果验证不通过 (isValid 为 false)，则提示错误并返回
  if (!isValid) {
    FarmNotice.byError("请检查必填项！");
    return;
  }
  const paras = JSON.stringify(paramFieldsFormRef.value.getFields());
  // 从 paras 中提取所有 {{{xxx}}}
  const usedPlaceholders = extractTripleBraceTokens(paras);

  // 检查是否有非法占位符（不在 marks 中）
  const invalidPlaceholders = usedPlaceholders.filter(ph => !marks.has(ph));
  // 如果有非法占位符，弹出确认框
  if (invalidPlaceholders.length > 0) {
    const uniqueInvalids = [...new Set(invalidPlaceholders)];
    const message = `检测到未在 placeholder 中声明的占位符：<br/><strong>${uniqueInvalids.join(', ')}</strong><br/>是否仍要保存？`;

    try {
      await ElMessageBox.confirm(message, '占位符校验提醒', {
        confirmButtonText: '仍然保存',
        cancelButtonText: '取消',
        type: 'warning',
        dangerouslyUseHTMLString: true, // 允许 <br/> 换行
      });
      // eslint-disable-next-line @typescript-eslint/no-unused-vars
    } catch (err) {
      // 用户点击“取消”或关闭弹窗，直接返回，不保存
      return;
    }
  }

  state.data.title = state.title;
  farmClientUtils.postObject(props.componentBaseApiUrl + '/saveFields',
    { key: state.data.type, val: state.data.appId, note: paras },
    (id: object) => {
      state.data.appId = id as unknown as string;
      state.dialogVisible = false;
    });
}

/**
 * 打开"从同类型组件复用"抽屉（标题栏按钮触发）
 * modelKey → classkey 转换在本地映射表里查（10 个组件）
 */
const onOpenReuse = () => {
  if (!state.data.type) {
    FarmNotice.byError('当前节点类型为空，无法复用');
    return;
  }
  const classkey = MODELKEY_TO_CLASSKEY[state.data.type];
  if (!classkey) {
    FarmNotice.byError(`未配置 modelKey「${state.data.type}」的 classkey 映射，请联系开发补全 MODELKEY_TO_CLASSKEY 表`);
    return;
  }
  // 排除当前节点自身的 appId（更新已有节点时）
  const excludeId = state.data.appId || '';
  // flowId 已废弃：节点名显示走"全系统"视角，不再需要传 flowId（保留兼容位置）
  chooseRef.value?.openWin(true, classkey, excludeId);
};

/**
 * 选中抽屉中的某条记录后回填（含二次确认 + 格式化参数预览）
 * 在 ElMessageBox.confirm 的 message 里以 HTML 展示源组件的 NAME/CLASSKEY/PARAS（格式化 JSON），
 * 让用户基于完整参数决定是否覆盖当前节点。
 * @param src 源组件完整 DTO（已通过 GET /{id} 拉取，含 paras 全文）
 */
const onReuseChosen = async (src: AiflowAppComponent) => {
  if (!src.paras) {
    FarmNotice.byError('选中组件参数为空，无法复用');
    return;
  }
  let parsed: Record<string, unknown>;
  try {
    parsed = JSON.parse(src.paras);
  } catch {
    FarmNotice.byError('选中组件参数不是合法 JSON，无法复用');
    return;
  }
  const confirmMessage = buildReuseConfirmMessage(
    src,
    '确认用选中组件的配置覆盖当前节点？当前未保存的修改将会丢失。',
  );
  try {
    await ElMessageBox.confirm(confirmMessage, '复用配置', {
      icon: 'DocumentCopy',
      confirmButtonText: '确认覆盖',
      cancelButtonText: '取消',
      type: 'warning',
      dangerouslyUseHTMLString: true,
      customClass: 'skc-reuse-confirm',
      confirmButtonClass: 'skc-reuse-confirm-confirm',
      cancelButtonClass: 'skc-reuse-confirm-cancel',
      center: false,
      roundButton: true,
      customStyle: { width: '760px', maxWidth: '90vw' },
    });
  } catch {
    return; // 用户取消——抽屉保持打开，让用户继续选其他组件
  }
  paramFieldsFormRef.value?.setFields(parsed);
  FarmNotice.bySuccess('已复用选中组件的配置（请点击保存生效）');
  // 用户确认覆盖后才关闭抽屉——之前是 chooseDate 时就关，导致用户看完参数不满意也无法选其他组件
  chooseRef.value?.openWin(false);
};

/**
 * 构造复用确认框的 HTML message
 * 卡片式 key-value 列表布局：每个字段独立卡片，长字符串自动换行（保留 \n），
 * 字符串值用 pre 标签 + 等宽字体 + 白底深灰字，比 JSON 树状格式易读得多
 * 重要字段（prompt/sys_prompt 之类）自动加 ⭐ 标记
 * 截断过长字符串值（>2000 字符）避免单字段撑爆弹窗
 */
const buildReuseConfirmMessage = (src: AiflowAppComponent, header: string): string => {
  // 解析 paras：成功用对象渲染，失败用原文
  let parsedObj: Record<string, unknown> | null = null;
  if (src.paras) {
    try {
      parsedObj = JSON.parse(src.paras);
    } catch {
      parsedObj = null;
    }
  }

  // HTML 转义工具
  const esc = (s: string): string =>
    s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

  // 重要字段自动加 ⭐（prompt 类长文本）
  const importantKeys = new Set(['sys_prompt', 'prompt', 'system_prompt', 'user_prompt']);

  // 渲染单个 value：字符串用 pre（保留 \n 自动换行），其他类型 JSON 缩进
  const renderValue = (val: unknown): string => {
    if (val === null || val === undefined) {
      return '<span style="color:#999;font-style:italic;">（空）</span>';
    }
    if (typeof val === 'string') {
      let s = val;
      if (s.length > 2000) {
        s = s.substring(0, 2000) + '\n…(已截断，原文 ' + val.length + ' 字符)';
      }
      return (
        '<pre style="background:#ffffff;border:1px solid #d4dae3;border-radius:6px;padding:10px 12px;' +
        'overflow:auto;font-family:Menlo,Consolas,monospace;font-size:13px;' +
        'line-height:1.6;color:#2c3e50;white-space:pre-wrap;word-break:break-word;margin:0;' +
        'box-shadow:inset 0 1px 2px rgba(0,0,0,0.04);">' +
        esc(s) +
        '</pre>'
      );
    }
    if (typeof val === 'number' || typeof val === 'boolean') {
      return (
        '<pre style="background:#f8fbff;border:1px solid #c8d8f0;border-radius:6px;padding:6px 12px;' +
        'margin:0;font-family:Menlo,Consolas,monospace;font-size:13px;color:#1f4e89;font-weight:600;">' +
        String(val) +
        '</pre>'
      );
    }
    if (Array.isArray(val) || typeof val === 'object') {
      let s = JSON.stringify(val, null, 2);
      if (s.length > 2000) {
        s = s.substring(0, 2000) + '\n…(已截断)';
      }
      return (
        '<pre style="background:#f5f7fa;border:1px solid #d4dae3;border-radius:6px;padding:10px 12px;' +
        'overflow:auto;font-family:Menlo,Consolas,monospace;font-size:13px;' +
        'line-height:1.6;color:#2c3e50;white-space:pre-wrap;word-break:break-word;margin:0;">' +
        esc(s) +
        '</pre>'
      );
    }
    return esc(String(val));
  };

  // 渲染整个参数区
  let paramsBlock: string;
  if (!src.paras) {
    paramsBlock = '<div style="color:#999;text-align:center;padding:8px;">（空）</div>';
  } else if (parsedObj && typeof parsedObj === 'object' && !Array.isArray(parsedObj)) {
    // 卡片式 key-value 列表
    const entries = Object.entries(parsedObj);
    if (entries.length === 0) {
      paramsBlock = '<div style="color:#999;text-align:center;padding:8px;">（空对象）</div>';
    } else {
      const cards = entries
        .map(([key, val], idx) => {
          const isImportant = importantKeys.has(key);
          const importantTag = isImportant
            ? '<span style="background:#fff3cd;color:#856404;padding:1px 6px;border-radius:3px;font-size:11px;margin-left:6px;">⭐ 重要</span>'
            : '';
          return (
            '<div style="margin-bottom:' + (idx === entries.length - 1 ? '0' : '10') + 'px;">' +
            '<div style="font-size:12px;color:#666;margin-bottom:4px;font-weight:600;">' +
            esc(key) + importantTag +
            '</div>' +
            renderValue(val) +
            '</div>'
          );
        })
        .join('');
      paramsBlock =
        '<div style="max-height:420px;overflow-y:auto;padding-right:4px;">' + cards + '</div>';
    }
  } else {
    // 不是合法 JSON 对象（或解析失败），用原文展示
    let s = src.paras;
    if (s.length > 5000) {
      s = s.substring(0, 5000) + '\n…(已截断)';
    }
    paramsBlock =
      '<pre style="background:#fff5f5;border:1px solid #f5c2c2;border-radius:4px;padding:8px 10px;' +
      'max-height:280px;overflow:auto;font-family:Menlo,Consolas,monospace;font-size:12px;' +
      'line-height:1.5;color:#a94442;white-space:pre-wrap;word-break:break-word;margin:0;">' +
      esc(s) +
      '</pre>' +
      '<div style="color:#a94442;font-size:11px;margin-top:4px;">⚠ 解析失败，以上为原文</div>';
  }

  const escName = esc(src.name || '');
  const escClasskey = esc(src.classkey || '');
  return (
    '<div style="font-size:13px;line-height:1.6;color:#333;">' +
    '<div style="margin-bottom:10px;">' + header + '</div>' +
    '<div style="background:#f0f7ff;border:1px solid #d6e8ff;border-radius:4px;padding:8px 10px;margin-bottom:10px;">' +
    '<div><strong>选中组件：</strong>' + escName + '</div>' +
    '<div><strong>实现类：</strong><code style="background:#e8f0ff;padding:1px 4px;border-radius:3px;">' +
    escClasskey + '</code></div>' +
    '</div>' +
    '<div style="font-weight:600;margin-bottom:6px;">参数预览：</div>' +
    paramsBlock +
    '</div>'
  );
};
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
defineExpose({
  openWin,
});
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
