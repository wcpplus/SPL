<template>
  <el-container>
    <el-aside width="200px" id="farm2-frame-left">
      <!--菜单menus-->
      <Frame_left></Frame_left>
    </el-aside>
    <el-container id="farm2-frame-container">
      <el-header>
        <div class="frame-head"> <!-- 缓存标签页tabs + 右上角工具-->
          <div class="frame-head-tabs"> <!-- 缓存标签页tabs-->
            <frame_tabs />
          </div>
          <div class="frame-head-tools">
            <el-button size="small" class="head-tool-btn" icon="Search" title="全文检索" @click="openSearchBar">
              <span class="btn-label">检索</span>
            </el-button>
            <el-button size="small" class="head-tool-btn" icon="Collection" title="知识库"
              @click="openTypeKnowsBar">
              <span class="btn-label">知识库</span>
            </el-button>
            <el-button v-if="isAiAbleRef" size="small" class="head-tool-btn ai-head-btn" icon="MagicStick"
              title="AI 对话（绩效问答 / 菜单导航）" @click="openAiDrawer">
              <span class="btn-label">AI 对话</span>
            </el-button>
          </div>
          <div class="frame-head-user">
            <Web_head_tools :isHidenConsole="true"></Web_head_tools>
          </div>
        </div>
      </el-header>
      <el-main> <!--首页-->
        <router-view v-slot="{ Component }">
          <keep-alive :max="5" :include="cachedViews">
            <component :is="Component" />
          </keep-alive>
        </router-view>
      </el-main>
    </el-container>
  </el-container>
  <!-- 知识检索侧边栏，通过 ref 控制 -->
  <search_right_bar ref="searchBarRef" />
  <!-- 知识库抽屉，通过 ref 控制 -->
  <Type_knows_drawer ref="typeKnowsBarRef" />
</template>
<script setup lang="ts">
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
import Frame_left from '@/components/frame/frame_left.vue';
import frame_tabs from '@/components/frame/frame_tabs.vue';
import search_right_bar from '@/views/web_page/search/search_box/search_right_bar.vue';
import Type_knows_drawer from '@/views/web_page/know/components/type_knows_drawer.vue';

import { computed, onMounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { useFrameTabStore } from '@/store/useFrameTabStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useAiDrawerStore } from '@/store/useAiDrawerStore';
import { useKnowDrawerStore } from '@/store/useKnowDrawerStore';
import { useSearchDrawerStore } from '@/store/useSearchDrawerStore';
import Web_head_tools from '../web_page/components/web_head_tools.vue';
const sysConfig = useSystemConfigStore();
const aiDrawerStore = useAiDrawerStore();
const knowDrawerStore = useKnowDrawerStore();
const searchDrawerStore = useSearchDrawerStore();
const helpUrlRef = ref('');
const searchBarRef = ref();
const typeKnowsBarRef = ref();
// 与前台门户 AI 悬浮钮使用同一个应用（APP_QA_HR），应用启用时才显示按钮
const AI_APP_KEY = 'APP_QA_HR';
const isAiAbleRef = computed(() => aiDrawerStore.appKeyState[AI_APP_KEY]?.able === true);
const route = useRoute();
const frameTabStore = useFrameTabStore();
const cachedViews = computed(() => {
  return frameTabStore.$state.tabs.map((node) => node.name);
});
// 打开知识检索侧边栏：统一走全局 store，顶栏按钮与门户知识卡均可唤起
function openSearchBar() {
  searchDrawerStore.open();
}
// 全局唤起信号（含预填关键词）→ 打开检索抽屉
watch(() => searchDrawerStore.triggerId, () => {
  searchBarRef.value?.openWin(true, searchDrawerStore.word || undefined);
});
// 打开知识库抽屉（分类知识浏览）：统一走全局 store，顶栏按钮与门户知识卡均可唤起
function openTypeKnowsBar() {
  knowDrawerStore.open();
}
// 全局唤起信号（含其他页面传入的分类定位）→ 打开抽屉
watch(() => knowDrawerStore.triggerId, () => {
  typeKnowsBarRef.value?.openWin(true, knowDrawerStore.typeId);
});
// 打开/关闭 AI 对话侧边栏；若抽屉正以其他应用打开，则先切换为 APP_QA_HR 而不是直接关闭
function openAiDrawer() {
  const switchingApp = aiDrawerStore.isOpen && aiDrawerStore.command !== AI_APP_KEY;
  aiDrawerStore.open({ command: AI_APP_KEY, toggleClose: !switchingApp });
}
onMounted(() => {
  // 页面初次加载时执行逻辑
  const name = route.name as string || 'default-name';
  frameTabStore.addTab({
    path: route.path,
    title: route.meta.title as string,
    name: name,
    isCloase: true,
  });
  sysConfig.getParameter("farm2.config.sys.help.url", (value) => {
    helpUrlRef.value = value as string;
  });
  // 与前台一致：检查 APP_QA_HR 是否启用（内部会先检查 AI 总开关）
  aiDrawerStore.loadAppKeyAble(AI_APP_KEY);
});




//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style>
/* Firefox切换Tab白屏修复：keep-alive缓存组件在Firefox中合成层丢失问题 */
#farm2-frame-container {
  /* 强制Firefox为keep-alive容器维持独立的渲染上下文 */
  transform: translateZ(0);
  will-change: auto;
  /* 备用方案：使用backface-visibility触发硬件加速 */
  -webkit-backface-visibility: hidden;
  backface-visibility: hidden;
}

/* 顶栏布局：标签页占满剩余空间，右侧按钮区与头像区都按 50px 高度垂直居中 */
.frame-head {
  display: flex;
  align-items: flex-start;
  width: 100%;
  min-width: 0;
}

.frame-head-tabs {
  flex: 1;
  min-width: 0;
}

.frame-head-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
  height: 50px;
  padding: 0 6px 0 12px;
}

/* 清掉 Element Plus 相邻按钮默认的 12px 左边距，统一用 gap 控制间距 */
.frame-head-tools .el-button + .el-button {
  margin-left: 0;
}

.frame-head-user {
  flex: none;
  margin-right: 20px;
}

/* 检索 / 知识库 / AI 对话统一为浅底胶囊；hover 轻微上浮 */
.frame-head-tools .head-tool-btn.el-button {
  height: 32px;
  padding: 0 14px;
  border: 1px solid transparent;
  border-radius: 999px;
  background-color: var(--el-fill-color-light);
  border-color: transparent;
  color: var(--el-text-color-regular);
  font-size: 13px;
  box-shadow: none;
  transition: background-color 0.2s ease, color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease;
}

.frame-head-tools .head-tool-btn.el-button:hover,
.frame-head-tools .head-tool-btn.el-button:focus {
  background-color: var(--el-color-primary-light-9);
  border-color: transparent;
  color: var(--el-color-primary);
  transform: translateY(-1px);
  box-shadow: 0 3px 8px rgba(67, 121, 198, 0.12);
}

.frame-head-tools .head-tool-btn.el-button:active {
  transform: translateY(0);
  box-shadow: none;
}

.frame-head-tools .head-tool-btn .el-icon {
  font-size: 15px;
}

/* AI 对话：蓝色渐变实心（站内蓝色系 #7ba1d7→#4379c6）+ 柔光，
   与旁边浅色按钮拉开层级 */
.frame-head-tools .ai-head-btn.el-button {
  background: linear-gradient(135deg, #7ba1d7, #4379c6);
  border: none;
  color: #ffffff;
  box-shadow: 0 2px 6px rgba(67, 121, 198, 0.35);
}

.frame-head-tools .ai-head-btn.el-button:hover,
.frame-head-tools .ai-head-btn.el-button:focus {
  background: linear-gradient(135deg, #5f8ecc, #3563ab);
  color: #ffffff;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(67, 121, 198, 0.5);
}

.frame-head-tools .ai-head-btn.el-button:active {
  background: linear-gradient(135deg, #5f8ecc, #3563ab);
  box-shadow: 0 2px 6px rgba(67, 121, 198, 0.35);
}

/* 窄屏只保留图标，少占标签页空间；按钮自带 title，鼠标悬停可看名称 */
@media (max-width: 1200px) {
  .frame-head-tools {
    gap: 6px;
    padding-left: 6px;
  }

  .frame-head-tools .head-tool-btn.el-button {
    width: 32px;
    padding: 0;
  }

  /* 同时覆盖 Element Plus 包裹按钮文字的内层 span，避免隐藏文字后仍留图标右边距 */
  .frame-head-tools .head-tool-btn.el-button>span {
    display: none;
  }
}
</style>
