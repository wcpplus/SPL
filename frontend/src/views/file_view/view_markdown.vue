<template>
  <div class="md-wrapper">
    <div class="markdown-body" v-html="htmlContent">
    </div>
    <div class="md-footer">markdown</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { marked } from 'marked';
import hljs from 'highlight.js';
import DOMPurify from 'dompurify';
import 'highlight.js/styles/github.css';

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const props = defineProps({
  scrollAble: {
    type: Boolean,
    required: false,
    default: true,
  },
  content: {
    type: String,
    required: true,
    default: '',
  },
});

// 配置 marked：开启 GFM（表格、删除线等），并接入 highlight.js 做代码高亮
marked.setOptions({
  gfm: true,
  breaks: false,
});
// marked v15 使用 token 对象作为 renderer 参数
marked.use({
  renderer: {
    code({ text, lang }: { text: string; lang?: string }) {
      const language = (lang || '').match(/\S*/)?.[0] || '';
      let highlighted: string;
      if (language && hljs.getLanguage(language)) {
        try {
          highlighted = hljs.highlight(text, { language, ignoreIllegals: true }).value;
        } catch {
          highlighted = hljs.highlightAuto(text).value;
        }
      } else {
        highlighted = hljs.highlightAuto(text).value;
      }
      return `<pre class="hljs"><code class="hljs language-${language}">${highlighted}</code></pre>`;
    },
  },
});

const htmlContent = computed(() => {
  const raw = marked.parse(props.content || '', { async: false }) as string;
  return DOMPurify.sanitize(raw, { USE_PROFILES: { html: true } });
});
</script>

<style scoped>
.md-wrapper {
  background-color: #eeeeee;
  padding: 4px;
}

.md-footer {
  font-size: 12px;
  color: #999999;
  padding-left: 20px;
  padding-top: 4px;
}

.markdown-body {
  background-color: #ffffff;
  border-radius: 12px 12px 4px 4px;
  padding: 20px 28px;
  overflow: auto;
  color: #24292f;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Helvetica, Arial, sans-serif, 'Apple Color Emoji', 'Segoe UI Emoji';
  font-size: 14px;
  line-height: 1.7;
  word-wrap: break-word;
}

/* 标题 */
.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4),
.markdown-body :deep(h5),
.markdown-body :deep(h6) {
  margin-top: 24px;
  margin-bottom: 16px;
  font-weight: 600;
  line-height: 1.25;
}

.markdown-body :deep(h1) {
  font-size: 2em;
  padding-bottom: 0.3em;
  border-bottom: 1px solid #eaecef;
}

.markdown-body :deep(h2) {
  font-size: 1.5em;
  padding-bottom: 0.3em;
  border-bottom: 1px solid #eaecef;
}

.markdown-body :deep(h3) {
  font-size: 1.25em;
}

.markdown-body :deep(h4) {
  font-size: 1em;
}

/* 段落与列表 */
.markdown-body :deep(p),
.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin-top: 0;
  margin-bottom: 16px;
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  padding-left: 2em;
}

.markdown-body :deep(li)+li {
  margin-top: 4px;
}

/* 引用 */
.markdown-body :deep(blockquote) {
  margin: 0 0 16px 0;
  padding: 0 1em;
  color: #6a737d;
  border-left: 0.25em solid #dfe2e5;
}

/* 链接 */
.markdown-body :deep(a) {
  color: #0366d6;
  text-decoration: none;
}

.markdown-body :deep(a:hover) {
  text-decoration: underline;
}

/* 行内代码 */
.markdown-body :deep(code) {
  padding: 0.2em 0.4em;
  margin: 0;
  font-size: 85%;
  background-color: rgba(27, 31, 35, 0.06);
  border-radius: 3px;
  font-family: SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
}

/* 代码块 */
.markdown-body :deep(pre) {
  padding: 16px;
  overflow: auto;
  font-size: 85%;
  line-height: 1.45;
  background-color: #f6f8fa;
  border-radius: 6px;
  margin-bottom: 16px;
}

.markdown-body :deep(pre code) {
  padding: 0;
  margin: 0;
  background-color: transparent;
  border: 0;
  font-size: 100%;
  word-break: normal;
  white-space: pre;
}

/* 表格 */
.markdown-body :deep(table) {
  border-collapse: collapse;
  margin-bottom: 16px;
  display: block;
  overflow: auto;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 6px 13px;
  border: 1px solid #dfe2e5;
}

.markdown-body :deep(tr) {
  background-color: #ffffff;
  border-top: 1px solid #c6cbd1;
}

.markdown-body :deep(tr:nth-child(2n)) {
  background-color: #f6f8fa;
}

/* 分隔线 */
.markdown-body :deep(hr) {
  height: 0.25em;
  padding: 0;
  margin: 24px 0;
  background-color: #e1e4e8;
  border: 0;
}

/* 图片 */
.markdown-body :deep(img) {
  max-width: 100%;
  box-sizing: content-box;
}

/* 任务列表 */
.markdown-body :deep(input[type='checkbox']) {
  margin-right: 6px;
}
</style>
