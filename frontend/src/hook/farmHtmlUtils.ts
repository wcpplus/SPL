import type { HtmlTitle } from "@/types/knows/HtmlTitle";
import TurndownService from "turndown";
import { marked } from "marked"; // 如果需要解析 Markdown
import DOMPurify from "dompurify";
import farmHtmlConfig from "./farmHtmlConfig";

/**
 * DOMPurify 安全配置：允许的标签白名单（覆盖知识正文、FAQ、课程、搜索结果等所有 v-html 渲染场景）
 * 原则：保留富文本格式化能力，但剥离所有可执行脚本/事件注入向量
 */
const SAFE_ALLOW_TAGS = [
  // 文本格式化
  "p",
  "br",
  "strong",
  "em",
  "b",
  "i",
  "u",
  "s",
  "sub",
  "sup",
  "small",
  "mark",
  "del",
  "ins",
  // 标题
  "h1",
  "h2",
  "h3",
  "h4",
  "h5",
  "h6",
  // 列表
  "ul",
  "ol",
  "li",
  "dl",
  "dt",
  "dd",
  // 链接与媒体
  "a",
  "img",
  "video",
  "audio",
  "source",
  "figure",
  "figcaption",
  // 代码
  "code",
  "pre",
  // 表格
  "table",
  "thead",
  "tbody",
  "tr",
  "th",
  "td",
  "caption",
  "colgroup",
  "col",
  // 容器与引用
  "div",
  "span",
  "blockquote",
  "hr",
  "section",
  "article",
  "aside",
  "header",
  "footer",
  "main",
  "details",
  "summary",
  // SVG 图标（仅允许安全子集，不含 foreignObject/use 等可引入外部资源的元素）
  "svg",
  "path",
  "circle",
  "rect",
  "line",
  "polyline",
  "polygon",
  "g",
  "defs",
  "clipPath",
  "linearGradient",
  "radialGradient",
  "stop",
  "mask",
];

const SAFE_ALLOW_ATTR = [
  // 通用属性
  "class",
  "style",
  "id",
  "title",
  "alt",
  "name",
  // 链接
  "href",
  "target",
  "rel",
  // 图片/媒体
  "src",
  "width",
  "height",
  "loading",
  "controls",
  "preload",
  "type",
  "poster",
  "autoplay",
  "loop",
  "muted",
  "playsinline",
  // 跨域 + Firefox ORB 治理：crossorigin 允许 video/audio 元素走 CORS 模式，
  // 否则跨域 no-cors 响应会被 Firefox 的 OpaqueResponseBlocking 屏蔽，导致
  // NS_ERROR_DOM_MEDIA_RANGE_ERR（详见 sendVideoFilePlus CORS 头注释）。
  "crossorigin",
  // 表格
  "colspan",
  "rowspan",
  "align",
  "valign",
  "border",
  "cellpadding",
  "cellspacing",
  // 自定义 data-* 属性（用于懒加载、图片查看器、数学公式等）
  "data-src",
  "data-min-src",
  "data-lazy",
  "data-index",
  "data-latex",
  "data-fileid",
  "data-auth",
  "data-mime",
  // TipTap 扩展自定义属性（非 data- 前缀，但渲染/交互必需）
  "fileid", // extension-file: 附件节点 fileid，bindFileClickEvents 依赖此属性
  "contenteditable", // extension-math: 数学公式节点标记
  // SVG 图标属性
  "xmlns",
  "viewBox",
  "fill",
  "d",
  "stroke",
  "stroke-width",
  "stroke-linecap",
  "stroke-linejoin",
  "cx",
  "cy",
  "r",
  "x",
  "y",
  "rx",
  "ry",
  "x1",
  "y1",
  "x2",
  "y2",
  "points",
  "transform",
  "clip-path",
  "gradientUnits",
  "offset",
  "stop-color",
  "stop-opacity",
  "fill-rule",
  "fill-opacity",
  "opacity",
  "mask",
  // ARIA 无障碍
  "aria-label",
  "aria-describedby",
  "role",
];

/**
 * 对 HTML 进行安全清洗，防止存储型 XSS
 * - 剥离 <script>、<iframe>、<object>、<embed>、<form> 等危险标签
 * - 剥离所有 on* 事件属性（onerror、onclick 等）
 * - 剥离 javascript: 协议链接
 * - 保留富文本格式化所需的标签和属性
 *
 * ⚠️ 仅用于 v-html 渲染场景（知识查看、搜索结果、FAQ 等），不要用于编辑器内容插入
 *
 * @param html - 待清洗的 HTML 字符串
 * @returns 清洗后的安全 HTML
 */
const sanitizeHtml = (html: string): string => {
  const fileterAble = farmHtmlConfig.getBooleanVal("data-config-xss-filter");
  if (!fileterAble) {
    // 强制不过滤xss
    console.warn("[SKC默认配置：XSS 过滤器已禁用] XSS filter is DISABLED by config");
    return html;
  }

  if (!html) return "";
  return DOMPurify.sanitize(html, {
    ALLOWED_TAGS: SAFE_ALLOW_TAGS,
    ALLOWED_ATTR: SAFE_ALLOW_ATTR,
    // 允许 data-* 自定义属性（懒加载、公式等依赖）
    ALLOW_DATA_ATTR: true,
    // 强制保留非标准自定义属性（如 fileid、contenteditable）
    // DOMPurify 在 ALLOWED_ATTR 模式下会验证属性是否属于 HTML 标准，
    // 非标准属性即使列入白名单也会被剥离，必须通过 ADD_ATTR 声明
    ADD_ATTR: ["fileid", "contenteditable"],
    // 禁止的标签（即使不在白名单中也显式禁止，双重保险）
    FORBID_TAGS: [
      "style",
      "script",
      "iframe",
      "object",
      "embed",
      "applet",
      "form",
      "input",
      "textarea",
      "button",
      "select",
      "option",
      "noscript",
      // SVG 危险元素（可引入外部资源或执行脚本）
      "foreignObject",
      "use", // 可引用外部 SVG 资源
      "animate", // 可触发事件
      "set", // 可触发事件
      "handler", // 事件处理器
    ],
    // 禁止的属性（所有 on* 事件属性）
    FORBID_ATTR: [
      "onerror",
      "onload",
      "onclick",
      "onmouseover",
      "onfocus",
      "onblur",
      "onsubmit",
      "onchange",
      "onkeydown",
      "onkeyup",
      "onkeypress",
    ],
  });
};
/**
 * 获取html中由H1H2H3组成的标题
 * @param html - 大段的HTML字符串
 * @returns 包含标题名称、标签、层级和顺序号的数组
 */
const getTitles = (html: string): Array<HtmlTitle> => {
  const parser = new DOMParser();
  const doc = parser.parseFromString(html, "text/html");

  // 查找所有的 H1, H2, H3 标签
  const headings = Array.from(doc.querySelectorAll("h1, h2, h3"));

  // 提取每个非空标题的信息并分配顺序号
  const titles: Array<HtmlTitle> = [];
  let index = 0;

  headings.forEach((heading) => {
    const titleText = heading.textContent?.trim() || "";
    index++;
    if (titleText.length > 0) {
      titles.push({
        title: titleText,
        mark: heading.tagName,
        level: parseInt(heading.tagName.replace("H", ""), 10),
        index: index,
      });
    }
  });

  return titles;
};
/**
 * 获取html中由H1H2H3组成的标题
 * @param html - 大段的HTML字符串
 * @returns 包含标题名称、标签、层级和顺序号的数组
 */
const getTitlesByDom = (
  doms: NodeListOf<HTMLElement>,
  ovHand: (index: number) => void,
): Array<HtmlTitle> => {
  // 提取每个非空标题的信息并分配顺序号
  const titles: Array<HtmlTitle> = [];
  let index = 0;
  doms.forEach((heading) => {
    const titleText = heading.textContent?.trim() || "";
    index++;
    if (titleText.length > 0) {
      heading.setAttribute("data-index", "" + index);
      titles.push({
        title: titleText,
        mark: heading.tagName,
        level: parseInt(heading.tagName.replace("H", ""), 10),
        index: index,
      });
    }
  });
  {
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            const dom = entry.target as HTMLImageElement;
            if (dom.getAttribute("data-index")) {
              ovHand(dom.getAttribute("data-index") as unknown as number);
            }
          }
        });
      },
      {
        rootMargin: "0% 0% -10% 0%",
        threshold: 0.01,
      },
    );
    doms.forEach((image) => {
      if (image.getAttribute("data-index")) {
        observer.observe(image);
      }
    });
  }

  return titles;
};
/**
 * 删除html标签返回纯文本
 * @param html
 * @returns
 */
const removeHtmltags = (html: string) => {
  return html.replace(/<[^>]+>/g, "");
};

/**
 * html转markdown
 * @param html
 * @returns
 */
const getMarkDown = (html: string) => {
  const turndownService = new TurndownService();
  return turndownService.turndown(html);
};

/**
 * 转换为html
 * @param text markDown文本
 * @returns
 */
const getHtmlByMarkDown = (text: string) => {
  return marked.parse(text) as string;
};
/**
 * 页面选中内容时的回调函数
 * @param document
 * @param handle
 */
const pageHtmSelectedHandle = (
  document: Document,
  handle: (html: string) => void,
) => {
  // 监听 selectionchange 事件
  document.addEventListener("selectionchange", () => {
    // 获取用户选中的内容
    const selection = document.getSelection();
    if (!selection || selection.isCollapsed) {
      // 检查是否有选中的文本
      // console.log("没有选中的内容");
      return;
    }

    // 获取选中的 HTML 内容
    const range = selection.getRangeAt(0); // 获取选区范围
    const tempDiv = document.createElement("div");
    tempDiv.appendChild(range.cloneContents()); // 将选区内容克隆到临时 div 中
    const selectedHtml = tempDiv.innerHTML; // 获取 HTML 格式的内容

    // 如果成功获取到 HTML 内容，则调用 handle 函数
    if (selectedHtml) {
      handle(selectedHtml);
    } else {
      //console.error("无法获取选中的 HTML 内容");
    }
  });
};

/**
 * 获得适合html的title标签中存放的字符串
 * @param html 任意字符
 * @returns 删除html和引号
 */
const getTitle = (text: string): string => {
  if (!text) {
    return "";
  }
  //console.log(text);
  // 1. 替换图片标签为 [图片]
  let processed = text.replace(/<img\b[^>]*>/gi, "[图片]");

  // 2. 替换视频标签为 [视频]
  processed = processed.replace(/<video\b[^>]*>[\s\S]*?<\/video>/gi, "[视频]");

  // 3. 替换音频标签为 [音频]
  processed = processed.replace(/<audio\b[^>]*>[\s\S]*?<\/audio>/gi, "[音频]");

  // 3.替换公式为[公式]
  // 替换所有 <span> 标签，只处理 math-node
  processed = processed.replace(
    /<span\b([^>]*)>([^<]*)<\/span>/gi,
    (match, attrs) => {
      // 判断是否包含 class="...math-node..."
      const hasMathClass = /class\s*=\s*["'][^"']*math-node[^"']*["']/i.test(
        attrs,
      );
      // 提取 data-latex
      const latexMatch = attrs.match(/data-latex\s*=\s*["']([^"']*)["']/i);

      if (hasMathClass && latexMatch) {
        return `[公式：${latexMatch[1]}]`;
      }
      return match; // 不是公式，保留原标签
    },
  );
  //console.log(processed);

  // 4. 移除所有其他 HTML 标签
  const withoutTags = removeHtmltags(processed);

  // 5. 清理引号
  return withoutTags.replaceAll('"', "").replaceAll("'", "");
};
/**
 * 删除html两个标签之间的空白
 * @param html
 * @returns
 */
function removeWhitespaceBetweenTags(html: string): string {
  // 保护 <pre> 代码块内容，避免空白被删除
  const preBackups: string[] = [];
  let result = html.replace(/<pre[^>]*>[\s\S]*?<\/pre>/gi, (match) => {
    preBackups.push(match);
    return `___PRE_BACKUP_${preBackups.length - 1}___`;
  });
  // 删除标签之间的空白
  result = result.replace(/>\s+</g, "><");
  // 删除开始标签后的空白和结束标签前的空白
  result = result.replace(/(?<=>)\s+/g, "");
  result = result.replace(/\s+(?=<)/g, "");
  // 还原 <pre> 代码块
  preBackups.forEach((block, index) => {
    result = result.replace(`___PRE_BACKUP_${index}___`, block);
  });
  return result;
}
export default {
  getTitles,
  removeHtmltags,
  getTitle,
  getMarkDown,
  getHtmlByMarkDown,
  pageHtmSelectedHandle,
  removeWhitespaceBetweenTags,
  getTitlesByDom,
  sanitizeHtml,
};
