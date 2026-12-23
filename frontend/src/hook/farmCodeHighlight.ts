import hljs from 'highlight.js';
import 'highlight.js/styles/atom-one-light.css'; // 代码高亮主题——按需随 hook 加载，避免污染首屏

/**
 * 不做语法着色的语言标识（仅用于判断 class 标记是否可信）
 * - plaintext/text/plain: 不做语法着色的通用标记
 * - html/xml: 编辑器粘贴代码时默认设置的语言，经常与实际内容不符
 * 注意：自动检测结果为 html/xml 时不应被过滤，因为那说明代码确实是 HTML/XML
 */
const untrustedClassLangs = ['plaintext', 'text', 'plain', 'html', 'xml', ''];

/**
 * 语言显示名映射（常见语言的可读名称）
 */
const languageLabels: Record<string, string> = {
  javascript: 'JavaScript',
  typescript: 'TypeScript',
  python: 'Python',
  java: 'Java',
  c: 'C',
  cpp: 'C++',
  csharp: 'C#',
  go: 'Go',
  rust: 'Rust',
  ruby: 'Ruby',
  php: 'PHP',
  swift: 'Swift',
  kotlin: 'Kotlin',
  sql: 'SQL',
  bash: 'Bash',
  shell: 'Shell',
  xml: 'XML',
  html: 'HTML',
  css: 'CSS',
  scss: 'SCSS',
  less: 'Less',
  json: 'JSON',
  yaml: 'YAML',
  markdown: 'Markdown',
  plaintext: 'Text',
};

/**
 * 从 class 列表中提取语言名
 */
const getLanguageFromClass = (el: HTMLElement): string | null => {
  for (const cls of el.classList) {
    if (cls.startsWith('language-')) return cls.replace('language-', '');
    if (cls.startsWith('lang-')) return cls.replace('lang-', '');
  }
  return null;
};

/**
 * 获取语言的可读显示名
 */
const getLanguageLabel = (lang: string): string => {
  return languageLabels[lang] || lang.toUpperCase();
};

/**
 * 对指定容器内的所有 pre>code 元素应用语法高亮
 * - 如果 code 元素已有 language-xxx 类名且非 plaintext，则按指定语言高亮
 * - 如果语言为 plaintext 或无语言标记，则自动检测语言类型
 * @param container - 包含代码块的容器 DOM 元素
 */
export const highlightCodeBlocks = (container: HTMLElement) => {
  const codeBlocks = container.querySelectorAll('pre code');
  codeBlocks.forEach((block) => {
    const el = block as HTMLElement;
    const langFromClass = getLanguageFromClass(el);
    const needAutoDetect = !langFromClass || untrustedClassLangs.includes(langFromClass);

    // 已被 hljs 处理过
    if (el.classList.contains('hljs')) {
      if (needAutoDetect) {
        // plaintext 被 hljs 处理过但没有语法着色，需要重新自动检测
        reHighlightAuto(el);
      } else {
        // 已有正确语言的高亮，只补充 data-language 标签
        if (!el.dataset.language) {
          el.dataset.language = getLanguageLabel(langFromClass);
        }
      }
      return;
    }

    // 未被 hljs 处理
    if (needAutoDetect) {
      // 无语言或 plaintext → 自动检测语言类型
      autoHighlight(el);
    } else {
      // 有明确语言 → 按指定语言高亮
      hljs.highlightElement(el);
      el.dataset.language = getLanguageLabel(langFromClass);
    }
  });
};

/**
 * 自动检测语言并高亮
 */
const autoHighlight = (el: HTMLElement) => {
  const result = hljs.highlightAuto(el.textContent || '');
  if (result.language) {
    el.innerHTML = result.value;
    el.classList.remove('language-plaintext', 'language-text', 'language-plain', 'language-html', 'language-xml');
    el.classList.add('hljs', `language-${result.language}`);
    el.dataset.language = getLanguageLabel(result.language);
  } else {
    // 检测不出语言，保持原样，标记为 Text
    el.classList.add('hljs');
    el.dataset.language = 'Text';
  }
};

/**
 * 对已被 hljs 标记但语言不可信的元素重新自动检测
 */
const reHighlightAuto = (el: HTMLElement) => {
  const textContent = el.textContent || '';
  const result = hljs.highlightAuto(textContent);
  if (result.language) {
    el.innerHTML = result.value;
    el.classList.remove('language-plaintext', 'language-text', 'language-plain', 'language-html', 'language-xml');
    el.classList.add(`language-${result.language}`);
    el.dataset.language = getLanguageLabel(result.language);
  } else {
    el.dataset.language = 'Text';
  }
};

export default { highlightCodeBlocks };
