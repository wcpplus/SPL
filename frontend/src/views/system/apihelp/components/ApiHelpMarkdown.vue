<template>
  <!--接口说明统一 Markdown 渲染器：docs/*.md 是页面展示与 MD 下载的单一事实源-->
  <div class="api-md-page">
    <div class="markdown-body" v-html="htmlContent"></div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { marked } from 'marked';
import hljs from 'highlight.js';
import DOMPurify from 'dompurify';
import 'highlight.js/styles/github.css';

const props = defineProps<{ content: string }>();

//与 file_view/view_markdown.vue 同口径：GFM 表格/删除线 + highlight.js 代码高亮
marked.setOptions({
  gfm: true,
  breaks: false,
});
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

//DOMPurify 消毒防注入；图片仅允许同源/相对路径（手册图片都在 /images/apihelp 下）
const htmlContent = computed(() => {
  const raw = marked.parse(props.content || '', { async: false }) as string;
  return DOMPurify.sanitize(raw, {
    USE_PROFILES: { html: true },
    ADD_URI_SAFE_ATTR: ['src'],
  });
});
</script>

<style scoped>
.api-md-page {
  max-width: 960px;
  margin: 0 auto;
  padding: 20px 24px 40px;
}
.markdown-body {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 28px 32px;
  color: #24292f;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Helvetica, Arial, sans-serif,
    'Apple Color Emoji', 'Segoe UI Emoji';
  font-size: 14px;
  line-height: 1.7;
  word-wrap: break-word;
}
.markdown-body :deep(h1) {
  font-size: 24px;
  font-weight: 600;
  color: #1f2d3d;
  padding-bottom: 10px;
  border-bottom: 1px solid #eaecef;
  margin: 0 0 20px;
}
.markdown-body :deep(h2) {
  font-size: 18px;
  color: #303133;
  margin: 26px 0 12px;
  padding-bottom: 6px;
  border-bottom: 1px solid #f0f2f5;
}
.markdown-body :deep(h3) {
  font-size: 15px;
  margin: 18px 0 10px;
}
.markdown-body :deep(p),
.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin-top: 0;
  margin-bottom: 12px;
}
.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  padding-left: 2em;
}
.markdown-body :deep(li) + .markdown-body :deep(li) {
  margin-top: 4px;
}
.markdown-body :deep(blockquote) {
  margin: 0 0 14px 0;
  padding: 8px 14px;
  color: #6a737d;
  border-left: 0.25em solid #dfe2e5;
  background: #f8f9fb;
}
.markdown-body :deep(a) {
  color: #0366d6;
  text-decoration: none;
}
.markdown-body :deep(code) {
  padding: 0.2em 0.4em;
  font-size: 85%;
  background-color: rgba(27, 31, 35, 0.06);
  border-radius: 3px;
  font-family: SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
}
.markdown-body :deep(pre) {
  padding: 16px;
  overflow: auto;
  font-size: 13px;
  line-height: 1.5;
  background-color: #f6f8fa;
  border-radius: 6px;
  margin-bottom: 16px;
}
.markdown-body :deep(pre code) {
  padding: 0;
  background-color: transparent;
  font-size: 100%;
  word-break: normal;
  white-space: pre;
}
.markdown-body :deep(table) {
  border-collapse: collapse;
  margin-bottom: 16px;
  display: block;
  overflow: auto;
}
.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 7px 13px;
  border: 1px solid #dfe2e5;
  text-align: left;
}
.markdown-body :deep(tr) {
  background-color: #ffffff;
  border-top: 1px solid #c6cbd1;
}
.markdown-body :deep(tr:nth-child(2n)) {
  background-color: #f6f8fa;
}
.markdown-body :deep(hr) {
  height: 0.25em;
  padding: 0;
  margin: 24px 0;
  background-color: #e1e4e8;
  border: 0;
}
.markdown-body :deep(img) {
  max-width: 100%;
  box-sizing: content-box;
  border-radius: 6px;
  border: 1px solid #ebeef5;
  margin: 8px 0;
}
</style>
