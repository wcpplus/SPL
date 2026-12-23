import { fileURLToPath, URL } from "node:url";

import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import AutoImport from "unplugin-auto-import/vite";
import Components from "unplugin-vue-components/vite";
import { ElementPlusResolver } from "unplugin-vue-components/resolvers";

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    // 自动按需 import（代码中直接用 ElMessage / ElMessageBox 等也无需手动 import）
    AutoImport({
      resolvers: [ElementPlusResolver()],
      // 不生成 .d.ts，避免污染源码目录；项目里已经显式 import 了 ElMessage 等，TS 类型通过 element-plus 自身导出
      dts: false,
    }),
    // 自动按需注册组件：模板里写的 <el-xxx> 会被自动 import
    Components({
      resolvers: [ElementPlusResolver()],
      dts: false,
    }),
  ],
  resolve: {
    alias: [
      { find: "@", replacement: fileURLToPath(new URL("./src", import.meta.url)) },
      // CJS/UMD 依赖（如 vuedraggable）require('vue') 也指向 ESM 构建：
      // 避免包内出现 ESM+CJS 两份 Vue——CJS 版被 manualChunks 切进 vue-core 后
      // 与 vendor 形成跨 chunk 循环依赖，生产构建启动即崩（Object.defineProperty on non-object）
      { find: /^vue$/, replacement: "vue/dist/vue.esm-bundler.js" },
    ],
  },
  server: {
    host: "0.0.0.0", // 允许所有地址访问
    port: 5173, // 默认5173
  },
  // 注意：不要在这里设全局 esbuild.target 做 dev 降级——会误伤 vite 的 import.meta/HMR 客户端
  // （旧内核上表现为 TypeError: import_meta.hot is undefined）。
  // 旧 WebView 真机验证请走：npm run build && npm run preview（build.target 已降级）
  // 👇 强制拆分第三方依赖，避免单一 chunk 过大
  // 注意：要用 /node_modules/<pkg>/ 这样的精确匹配，避免 id.includes('vue') 误伤 @vue-flow / @tiptap/vue-3 / vue-clipboard3 等
  build: {
    // 生产构建同步降级到 es2017（默认 modules≈Chrome87），兼容低版本 WebView 的扫码/端内登录用户
    target: "es2017",
    chunkSizeWarningLimit: 1500,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes("node_modules")) return;

          // 用统一的 helper 匹配 node_modules/<pkg>/ 或 node_modules/<scope>/<pkg>/
          const match = (pkg: string) =>
            new RegExp(`[\\\\/]node_modules[\\\\/]${pkg}[\\\\/]`).test(id);

          // ⓪ pdfjs-dist 必须交给 Rollup 默认切块（返回 undefined），不能进任何命名块/兜底 vendor：
          // 其顶层 `Iterator.prototype.join` 垫片在旧内核（Chrome<122）会抛 ReferenceError。
          // 已由 view_pdf_iframe.vue 改为动态 import，返回 undefined 后 Rollup 会自然形成异步 chunk；
          // 若显式归块（包括兜底 vendor）会把该异步块重新合并进首屏必载块，启动崩溃复发。
          if (match("pdfjs-dist")) return;

          // ① Vue 全家桶（精确匹配，避免吸进 @vue-flow / @tiptap/vue-3）
          if (
            match("vue") ||
            match("@vue") ||
            match("pinia") ||
            match("vue-router") ||
            match("vue-clipboard3")
          )
            return "vue-core";

          // ② Element Plus + 它依赖的 @element-plus/* 图标等
          if (match("element-plus") || match("@element-plus"))
            return "element-plus";

          // ③ ECharts（6.x 整包很大，单独切）
          if (match("echarts") || match("zrender")) return "echarts";

          // ④ Tiptap / ProseMirror 富文本生态
          if (match("@tiptap") || match("prosemirror-.*")) return "tiptap";

          // ⑤ Vue Flow 流程图
          if (match("@vue-flow")) return "vue-flow";

          // ⑥ 代码高亮 / 代码编辑器（ace、highlight.js、lowlight）
          if (match("ace-builds")) return "ace";
          if (match("highlight\\.js") || match("lowlight")) return "highlight";

          // ⑦ 截图/预览/播放 等大块工具
          if (match("html2canvas")) return "html2canvas";
          if (match("plyr")) return "plyr";
          if (match("viewerjs")) return "viewerjs";
          if (match("katex")) return "katex";

          // 注：pdfjs-dist 不再在此归块。它的顶层 `Iterator.prototype.join` 兼容垫片在旧内核
          // （Chrome<122）会抛 ReferenceError，若被归进首屏必载块会拖垮整站启动。
          // 已由 view_pdf_iframe.vue 改为动态 import 自然切块（仅 PDF 预览时加载），
          // 切勿再加 match("pdfjs-dist") 规则——会把 worker 的 ?url 静态引用也归进该块重新拖入首屏。

          // ⑧ Markdown / 富文本转换
          if (match("marked") || match("turndown") || match("dompurify"))
            return "markdown";

          // ⑧.5 vuedraggable + sortablejs 独立成块：UMD 老包在模块顶层 require('vue')，
          // 若进 vendor 杂项块会与 vue-core 形成跨 chunk 循环依赖（生产构建启动即崩）；
          // 独立后仅被流程设计器页懒加载，依赖边单向，循环断开
          if (match("vuedraggable") || match("sortablejs"))
            return "vuedraggable";

          // ⑨ 其他剩下的小杂项
          return "vendor";
        },
      },
    },
  },
});
