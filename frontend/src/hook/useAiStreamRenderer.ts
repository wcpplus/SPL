/**
 * AI 流式回复渲染器（composable）：SSE token 帧 → 安全 HTML。
 *
 * 封装了 AI 流式输出的标准处理管线，任何"流式接收模型输出并渲染"的场景都应复用它，
 * 不要再各自重写（此前 ai_msg.vue 与流程测试面板各维护一份，改动需多处同步）：
 *   1. <think> 标签转义（farmAitalkUtils.processThinkTags）
 *   2. 后端转义还原（[KG|KG]→空格、[HH|HH]→换行，对应后端 LlmEmetMsgUtils.formatMsg）
 *   3. marked 解析（GFM + breaks）
 *   4. DOMPurify 消毒（farmHtmlUtils.sanitizeHtml）
 *   5. rAF 渲染节流：token 帧频率远高于刷新率，重活（marked+sanitize）合并到每帧最多一次
 *
 * 典型用法：
 * ```ts
 * const { html, append, flush, reset } = useAiStreamRenderer({
 *   onRender: (text, html) => { ... 每次实际渲染后回调（如同步到外部对象、滚动到底部） },
 * });
 * sseClient = Farm2SseClient.connect(url, {
 *   onMessage: (data) => append(data),
 *   onEnded: () => { flush(); archiveMsg(); },  // 归档前必须 flush 补齐最后一帧
 * });
 * ```
 */
import { ref, type Ref } from 'vue';
import { marked } from 'marked';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import farmAitalkUtils from '@/hook/farmAiTalkUtils';
import farmHtmlUtils from '@/hook/farmHtmlUtils';

export interface AiStreamRendererOptions {
  /** 每次实际渲染（rAF 帧或 flush）完成后回调；流式过程中并非每个 token 帧都会触发（节流） */
  onRender?: (text: string, html: string) => void;
}

export interface AiStreamRenderer {
  /** 原始 markdown 文本（响应式，流式过程中持续增长） */
  text: Ref<string>;
  /** 消毒后的 HTML（响应式，rAF 节流更新） */
  html: Ref<string>;
  /** 追加一个 SSE 文本帧（含转义还原与 think 标签处理），并调度一次节流渲染 */
  append: (chunk: string) => void;
  /** 立即执行一次完整渲染（流结束/归档前必须调用，补齐节流造成的最后一帧延迟） */
  flush: () => void;
  /** 清空文本与 HTML（开始新对话/清空记录时调用） */
  reset: () => void;
}

export function useAiStreamRenderer(options?: AiStreamRendererOptions): AiStreamRenderer {
  const text = ref('');
  const html = ref('');
  let renderScheduled = false;

  const renderNow = () => {
    const rawHtml = marked.parse(
      Farm2Request.initBasePathToHtml(text.value)
        .replaceAll('<think>', '<div class="think">')
        .replaceAll('</think>', '</div>'),
      {
        breaks: true, // 将 \n 转为 <br>
        gfm: true,
      }
    ) as string;
    html.value = farmHtmlUtils.sanitizeHtml(rawHtml);
    options?.onRender?.(text.value, html.value);
  };

  const scheduleRender = () => {
    if (renderScheduled) {
      return;
    }
    renderScheduled = true;
    requestAnimationFrame(() => {
      renderScheduled = false;
      renderNow();
    });
  };

  const append = (chunk: string) => {
    text.value += chunk;
    // 将 <think> 中的 xml 转义
    text.value = farmAitalkUtils.processThinkTags(text.value);
    // 处理 think 空标签 + 后端空格/换行转义还原
    text.value = text.value
      .replaceAll(/<div class="think">\s*<\/div>/g, '')
      .replaceAll('[KG|KG]', ' ')
      .replaceAll('[HH|HH]', '\n');
    scheduleRender();
  };

  const flush = () => {
    renderNow();
  };

  const reset = () => {
    text.value = '';
    html.value = '';
  };

  return { text, html, append, flush, reset };
}

export default useAiStreamRenderer;
