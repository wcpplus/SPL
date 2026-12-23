import { createApp, h } from "vue";
import App from "./App.vue";
import router from "./router";
import { createPinia } from "pinia";
// Element Plus 主体改为按需引入（unplugin-auto-import + unplugin-vue-components 处理 <el-xxx>）
// 注意：全部 ElementPlus CSS 仍保留——按需 JS 已经能砍掉 ~1MB；CSS 体积不大且可被分块缓存
import "element-plus/dist/index.css";
import "./assets/css/base.css";
import "./assets/css/element_pluss_over.css";
import "./assets/css/left_menu.css";
import "./assets/css/farm2_data.css";
import "./assets/css/farm2_form.css";
import zhCn from "element-plus/es/locale/lang/zh-cn";
import { ElConfigProvider } from "element-plus";
import * as ElementPlusIconsVue from "@element-plus/icons-vue";
import { useDeviceStore } from "./store/useDeviceStore";
import farmCreatFormInfoUtils from "./hook/farmKnowCreatFormInfoUtils";
// katex / highlight.js 的样式已移至各自使用方组件，避免首屏拖累

// 用 ElConfigProvider 包一层，提供全局 zh-cn locale（替代之前的 app.use(ElementPlus, { locale: zhCn })）
const Root = {
  render: () => h(ElConfigProvider, { locale: zhCn }, () => h(App)),
};

const app = createApp(Root);
const pinia = createPinia();
app.use(pinia);
app.use(router);

// 全量注册 ElementPlus 图标——项目内大量使用 icon="IconName" 字符串形式，必须全局可见
// 图标会随 element-plus chunk 一起打包并行下载，对首屏影响有限
Object.entries(ElementPlusIconsVue).forEach(([name, component]) => {
  app.component(name, component);
});

// 初始化设备类型检测
useDeviceStore().detectDevice();
// 清理创建知识表单信息
farmCreatFormInfoUtils.clearCreatFormInfo();

// 👇 关键：等路由首次导航完成后再隐藏 loading
router.isReady().then(() => {
  app.mount("#app");
  // 隐藏 loading mask
  const loadingMask = document.getElementById("loading-mask");
  if (loadingMask) {
    loadingMask.style.display = "none";
  }
  // 标记 Vue3 已加载完成，此后错误处理器不再显示错误窗口
  if (window.markVue3Loaded) {
    window.markVue3Loaded();
  }
}).catch(console.error);
