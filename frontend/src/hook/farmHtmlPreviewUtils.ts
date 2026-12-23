/**
 * 文件预览专用的 HTML 安全清洗工具。
 *
 * 与 farmHtmlUtils.sanitizeHtml 的区别：
 * 文件预览（Excel/Word/WPS 导出的 HTML）把单元格背景色、字体、对齐等格式写在
 * 文档顶部的 <style> 样式表里，单元格通过 class 引用。公共 sanitizeHtml 出于
 * 防止样式污染知识正文的考虑禁止了 <style>，会导致这些格式丢失。
 *
 * 本工具专为受控的文件预览源（view_html.vue）使用，额外允许 <style> 标签。
 * DOMPurify 仍会过滤 CSS 中的 expression()、javascript: url 等危险内容，
 * 其余危险标签（script/iframe/form 等）和 on* 事件属性一律禁止，安全性不降级。
 *
 * 注意：仅用于文件预览，不要用于知识正文/搜索结果等其他 v-html 场景。
 */
import DOMPurify from "dompurify";
import farmHtmlConfig from "./farmHtmlConfig";

// 标签白名单：在公共 farmHtmlUtils 安全标签集的基础上额外允许 <style>
const PREVIEW_ALLOW_TAGS = [
  // 文本格式化
  "p", "br", "strong", "em", "b", "i", "u", "s", "sub", "sup", "small",
  "mark", "del", "ins",
  // 文件预览专用：Excel/WPS/Sheets 用 <font face color size> 设字体和字色，
  // 缺失会导致单元格字色/字体丢失
  "font",
  // 标题
  "h1", "h2", "h3", "h4", "h5", "h6",
  // 列表
  "ul", "ol", "li", "dl", "dt", "dd",
  // 链接与媒体
  "a", "img", "video", "audio", "source", "figure", "figcaption",
  // 代码
  "code", "pre",
  // 表格
  "table", "thead", "tbody", "tr", "th", "td", "caption", "colgroup", "col",
  // 容器与引用
  "div", "span", "blockquote", "hr", "section", "article", "aside",
  "header", "footer", "main", "details", "summary",
  // 文件预览专用：LibreOffice 导出的多 sheet 概览链接块在 <center> 内，
  // 后端给它加了 fixed-excel-top class，需保留以识别和还原
  "center", "em",
  // 文件预览专用：允许 <style>，以还原 Excel/Word 单元格样式
  "style",
  // SVG 图标安全子集
  "svg", "path", "circle", "rect", "line", "polyline", "polygon", "g",
  "defs", "clipPath", "linearGradient", "radialGradient", "stop", "mask",
];

const PREVIEW_ALLOW_ATTR = [
  "class", "style", "id", "title", "alt", "name",
  "href", "target", "rel",
  "src", "width", "height", "loading", "controls", "preload", "type",
  "poster", "autoplay", "loop", "muted", "playsinline",
  // 跨域 + Firefox ORB 治理：crossorigin 允许 video/audio 走 CORS 模式，
  // 否则跨域 no-cors 响应会被 Firefox 的 OpaqueResponseBlocking 屏蔽
  // （同 farmHtmlUtils.SAFE_ALLOW_ATTR）
  "crossorigin",
  "colspan", "rowspan", "align", "valign", "border", "cellpadding",
  "cellspacing",
  // 文件预览专用：Excel/WPS/Sheets 单元格/行/列的背景色常用 bgcolor 属性，
  // <font> 标签的字色/字体/字号通过 color/face/size
  "bgcolor", "color", "face", "size", "background",
  "data-src", "data-min-src", "data-lazy", "data-index", "data-latex",
  "data-fileid", "data-auth", "data-mime",
  "fileid", "contenteditable",
  "xmlns", "viewBox", "fill", "d", "stroke", "stroke-width", "stroke-linecap",
  "stroke-linejoin", "cx", "cy", "r", "x", "y", "rx", "ry", "x1", "y1",
  "x2", "y2", "points", "transform", "clip-path", "gradientUnits", "offset",
  "stop-color", "stop-opacity", "fill-rule", "fill-opacity", "opacity", "mask",
  "aria-label", "aria-describedby", "role",
];

/**
 * 把完整 HTML 文档中 <head>（含可能散落于 body 内）的 <style> 样式表提取出来，
 * 拼接到 body 内容前面，作为一个 body 片段返回。
 *
 * 背景：Excel/OpenOffice/WPS 导出的 HTML 是完整文档，单元格样式规则
 * （如 .xl65{background-color:#ffff00}）写在 <head><style> 里，单元格只通过 class
 * 引用。而 DOMPurify 默认只清洗并返回 <body> 的 innerHTML（WHOLE_DOCUMENT=false），
 * <head> 会被整体丢弃，导致这些 class 失去规则、背景色/字体/边框全部失效。
 *
 * 这里先解析出样式表，使其进入 body 片段，随后的 DOMPurify 清洗会保留 <style>
 * （已在白名单）并过滤掉 expression()/javascript: 等危险 CSS。
 */
const extractStyleSheets = (html: string): string => {
  let doc: Document;
  try {
    doc = new DOMParser().parseFromString(html, "text/html");
  } catch {
    return html;
  }
  // 文档无 head（本身就是片段），无需搬运，原样返回交给 DOMPurify
  if (!doc.head) return html;

  const styles: string[] = [];
  doc.querySelectorAll("head style, body style").forEach((node) => {
    const css = node.textContent || "";
    if (css.trim()) styles.push(node.outerHTML);
  });

  const bodyHtml = doc.body ? doc.body.innerHTML : html;
  return styles.length > 0 ? styles.join("") + bodyHtml : bodyHtml;
};

/**
 * 清洗文件预览 HTML，允许 <style> 标签以还原 Excel/Word 原生样式。
 * @param html - 待清洗的 HTML 字符串
 * @returns 清洗后的安全 HTML
 */
const sanitizePreviewHtml = (html: string): string => {
  const filterAble = farmHtmlConfig.getBooleanVal("data-config-xss-filter");
  if (!filterAble) {
    console.warn(
      "[SKC默认配置：XSS 过滤器已禁用] XSS filter is DISABLED by config",
    );
    return html;
  }

  if (!html) return "";
  // 先把 <head> 中的样式表搬到 body 片段内，否则 DOMPurify 默认丢弃 head 会导致
  // Excel/Word 单元格的 class 样式（背景色、字体、边框等）全部失效
  const payload = extractStyleSheets(html);
  return DOMPurify.sanitize(payload, {
    ALLOWED_TAGS: PREVIEW_ALLOW_TAGS,
    ALLOWED_ATTR: PREVIEW_ALLOW_ATTR,
    ALLOW_DATA_ATTR: true,
    ADD_ATTR: ["fileid", "contenteditable"],
    FORBID_TAGS: [
      "script", "iframe", "object", "embed", "applet", "form", "input",
      "textarea", "button", "select", "option", "noscript",
      "foreignObject", "use", "animate", "set", "handler",
    ],
    FORBID_ATTR: [
      "onerror", "onload", "onclick", "onmouseover", "onfocus", "onblur",
      "onsubmit", "onchange", "onkeydown", "onkeyup", "onkeypress",
    ],
  });
};

export default { sanitizePreviewHtml };
