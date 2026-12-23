import { Node } from "@tiptap/core";

const Video = Node.create({
  name: "video",

  group: "block",
  selectable: true,
  atom: true,

  addAttributes() {
    return {
      src: {
        default: null,
        parseHTML: (element) => element.getAttribute("src"),
      },
    };
  },

  parseHTML() {
    return [
      {
        tag: "video", // 匹配 <video> 标签
        getAttrs: (node) => {
          if (node && node.nodeType === 1 && node.tagName === "VIDEO") {
            return {
              src: node.getAttribute("src"), // 提取 src 属性
            };
          }
          return false;
        },
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const videoAttributes = {
      ...HTMLAttributes,
      // 跨域 + Firefox ORB 治理：把跨域 no-cors 请求升级为 cors，
      // 避免 OpaqueResponseBlocking 屏蔽 + seek 时 NS_ERROR_DOM_MEDIA_RANGE_ERR。
      // 关键链路：Tiptap 渲染时带 crossorigin → 存入 DB 的 unit.html 含此属性 →
      // v-html 加载时由 farmHtmlUtils.SAFE_ALLOW_ATTR 白名单保留 → 浏览器走 CORS 模式 →
      // Spring Security 的 corsConfigurationSource 自动处理 preflight 和响应头。
      // 插入的源 URL 来自本系统 /api/files/media/{id}（已 permitAll），因此统一加
      // anonymous 模式是安全的；外部 URL 走 cors 失败也会 fallback 为 no-cors。
      crossorigin: "anonymous",
      controls: true, // 确保有控制按钮
    };
    // 使用一个 div 包裹 video 标签，并添加居中样式
    return [
      "div",
      {
        class: "video-wrapper", // 自定义类名
        // style: "text-align: center;", // 内联样式
      },
      ["video", videoAttributes],
    ];
  },
});

export default Video;
