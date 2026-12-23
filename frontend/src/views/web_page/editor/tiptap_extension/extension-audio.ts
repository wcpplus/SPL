import { Node } from "@tiptap/core";

const Video = Node.create({
  name: "audio",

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
        tag: "div.video-wrapper", // 匹配 class="video-wrapper" 的 div
        getAttrs: (node) => {
          if (node && node.nodeType === 1 && node.tagName === "DIV") {
            const audioElement = node.querySelector("audio"); // 查找内部的 <audio> 标签
            if (audioElement) {
              const src = audioElement.getAttribute("src"); // 获取 <audio> 的 src 属性
              if (src) {
                return { src }; // 返回解析到的属性
              }
            }
          }
          return false; // 如果未找到匹配项，返回 false
        },
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const videoAttributes = {
      ...HTMLAttributes,
      controls: true,
    };
    // 使用一个 div 包裹 video 标签，并添加居中样式
    return [
      "div",
      {
        class: "video-wrapper", // 自定义类名
        // style: "text-align: center;", // 内联样式
      },
      ["audio", videoAttributes],
    ];
  },
});

export default Video;
