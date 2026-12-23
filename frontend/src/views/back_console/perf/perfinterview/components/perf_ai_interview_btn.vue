<template>
  <!-- 应用未建/停用或 AI 总开关关闭时整体不渲染（隐藏而非点击报错，同 ai_form_complete 策略） -->
  <el-popover v-if="appReady" popper-class="perf-ai-interview-popper" :visible="progressVisible"
    placement="top" :width="390">
    <div ref="previewRef" v-html="farmHtmlUtils.sanitizeHtml(aiHtml || '')" class="perf-ai-preview"></div>
    <el-button type="danger" size="small" class="perf-ai-stop" @click="stopGenerate" plain>停止生成</el-button>
    <template #reference>
      <!-- reference 必须恰好一个子节点（ElOnlyChild 约束），用 span 包裹 -->
      <span>
        <el-button type="success" plain icon="MagicStick" :loading="working" :disabled="disabled"
          @click="generate">智能点评</el-button>
      </span>
    </template>
  </el-popover>
  <!-- 隐藏的通用对话内核：承担 creattalk+SSE+停止，自有浮窗只展示流式 html -->
  <ai_msg v-show="false" ref="aiRef" :is-show-msg="false" :start-handle="onStart" :end-handle="onEnd" />
</template>

<script setup lang="ts">
import { nextTick, ref } from 'vue';
import ai_msg from '@/views/web_page/ai/ai_msg.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmClientUtils from '@/hook/farmClientUtils.ts';
import notice from '@/components/msg/FarmNotice';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { interviewApi, type InterviewAiMaterial } from '../utils/perfinterview';
import type { SendMsg } from '@/types/ai/SendMsg';

/** P7-2 用户提示词（D6：系统提示词在智能应用内配置，这里只管"写什么"）；ai_msg 要求 userMsg 非空 */
const PERF_INTERVIEW_INSTRUCTION = '请根据以下考核材料生成本次点评面谈记录初稿。';

const props = defineProps<{
  interviewId: string;
  /** 父级保存/确认等动作进行中时禁用 */
  disabled: boolean;
}>();
const emit = defineEmits<{
  (e: 'start'): void;
  (e: 'finished', html: string): void;
}>();

const sysConfig = useSystemConfigStore();
const aiRef = ref();
const previewRef = ref<HTMLElement | null>(null);
const appReady = ref(false);
const working = ref(false);
const progressVisible = ref(false);
const aiHtml = ref('');

//探测 AI 总开关 + 固定 key 应用是否启用（aiAppState 服务端缓存 10 分钟，应用启停会主动清缓存）
sysConfig.isAiAble((able) => {
  if (!able) return;
  farmClientUtils.postObject('api/current/aiAppState', { key: 'APP_PERF_INTERVIEW' }, (res: object) => {
    appReady.value = res as unknown as boolean;
  });
});

function scrollToBottom() {
  nextTick(() => {
    if (previewRef.value) previewRef.value.scrollTop = previewRef.value.scrollHeight;
  });
}

async function generate() {
  if (working.value) return;
  let material: InterviewAiMaterial;
  try {
    material = await interviewApi.aiMaterial(props.interviewId);
  } catch (e) {
    notice.byError((e as Error).message);
    return;
  }
  aiHtml.value = '';
  //D6：素材直接拼进用户消息，不走 materials 通道；应用 prompt 保持出厂默认 {{{MSG_FROM_USER}}}
  const msg = {
    userMsg: `${PERF_INTERVIEW_INSTRUCTION}\n【考核材料】\n${material.materialText}`,
    materials: [],
    commandMode: material.appKey || 'APP_PERF_INTERVIEW',
  } as SendMsg;
  aiRef.value.senMsg(msg, (_text: string, html?: string) => {
    if (html) aiHtml.value = html;
    scrollToBottom();
  });
}

function onStart() {
  working.value = true;
  progressVisible.value = true;
  emit('start');
}

function onEnd() {
  working.value = false;
  progressVisible.value = false;
  emit('finished', sanitizeDraft(aiHtml.value));
}

/** 入编辑器前三道工序：剥 think 推理块 → HTML 消毒 → 空白兜底（照抄 ai_form_complete 两正则） */
function sanitizeDraft(raw: string): string {
  if (!raw) return '';
  const noThink = raw
    .replace(/<div\s+class="think">\s*.*?<\/div>/gs, '')
    .replace(/<span\s+class="skc_line_think">[^]*?<\/span>/gs, '');
  const clean = farmHtmlUtils.sanitizeHtml(noThink);
  if (!farmHtmlUtils.removeHtmltags(clean).trim()) return '';
  return clean;
}

function stopGenerate() {
  try {
    aiRef.value?.stopTalk();
  } catch (e) {
    console.error(e);
  }
}
</script>

<style scoped>
.perf-ai-preview {
  padding: 12px 14px;
  max-height: 220px;
  overflow: auto;
  background-color: var(--el-color-success-light-9);
  border-radius: 8px;
  font-size: 13px;
  line-height: 1.7;
}

.perf-ai-stop {
  width: 100%;
  margin-top: 8px;
}
</style>
