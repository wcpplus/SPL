<template>
  <div v-if="ready" class="spl-portal">
    <Portal_top_bar :can-hr="canHr" :can-perf="canPerf" @open-messages="openMessages" />
    <div class="wrap">
      <Hr_cockpit v-if="canHr && portalStore.viewMode === 'hr'" />
      <Perf_cockpit v-else-if="canPerf && portalStore.viewMode === 'perf'" />
      <Me_workbench v-else />
    </div>
    <!-- 页脚真实数据：系统参数 foot 标题-服务端版本（同 web_foot 口径；未配置不渲染） -->
    <div v-if="footText" class="foot">{{ footText }}</div>
    <!-- 右下悬浮组：帮助按钮在上、HR 智能助手胶囊在下；任一不显示时另一个自然落位 -->
    <div class="fab-stack">
      <Portal_help_fab />
      <Portal_ai_fab />
    </div>

    <!-- 消息中心抽屉放页面根（避免 sticky 顶栏 backdrop-filter 裁切） -->
    <Message_list ref="messageRef" />
    <!-- 知识库抽屉：门户不在 frame_page 组件树内，需在本页根另挂一份，由全局 store 唤起 -->
    <Type_knows_drawer ref="knowDrawerRef" />
    <!-- 全文检索抽屉：同上，由全局 store 唤起（不传 showOpenButton，不显示右下悬浮圆钮） -->
    <Search_right_bar ref="searchDrawerRef" />
  </div>
</template>
<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { usePortalStore } from '@/store/usePortalStore';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useKnowDrawerStore } from '@/store/useKnowDrawerStore';
import { useSearchDrawerStore } from '@/store/useSearchDrawerStore';
import Portal_top_bar from './pc/portal_top_bar.vue';
import Portal_ai_fab from './components/portal_ai_fab.vue';
import Portal_help_fab from './components/portal_help_fab.vue';
import Message_list from '@/views/web_page/social/message/message_list.vue';
import Type_knows_drawer from '@/views/web_page/know/components/type_knows_drawer.vue';
import Search_right_bar from '@/views/web_page/search/search_box/search_right_bar.vue';
import Hr_cockpit from './pc/hr/hr_cockpit.vue';
import Me_workbench from './pc/me/me_workbench.vue';
import Perf_cockpit from './pc/perf/perf_cockpit.vue';

defineOptions({ name: 'PortalInfosPage' });

const router = useRouter();
const userStore = useUserInfoStore();
const portalStore = usePortalStore();
const deviceStore = useDeviceStore();
const sysConfig = useSystemConfigStore();
const knowDrawerStore = useKnowDrawerStore();
const searchDrawerStore = useSearchDrawerStore();
const ready = ref(false);
const canHr = ref(false);
const canPerf = ref(false);
const messageRef = ref();
const knowDrawerRef = ref();
const searchDrawerRef = ref();

// 知识卡“知识库”按钮 → 全局 store 唤起本页抽屉（支持带分类定位）
watch(() => knowDrawerStore.triggerId, () => {
  knowDrawerRef.value?.openWin(true, knowDrawerStore.typeId);
});
// 知识卡“检索”按钮 → 全局 store 唤起全文检索抽屉（支持预填关键词）
watch(() => searchDrawerStore.triggerId, () => {
  searchDrawerRef.value?.openWin(true, searchDrawerStore.word || undefined);
});

/** 顶栏铃铛 / 用户下拉“我的消息”均打开页面根的消息抽屉 */
const openMessages = () => messageRef.value?.openWin(true);

/** 页脚文案：farm2.config.sys.title.foot + farm2.conf.server.version（未配置/NONE 不渲染） */
const footTitle = ref('');
const footVersion = ref('');
const footText = computed(() => {
  if (!footTitle.value || footTitle.value === 'NONE') return '';
  const ver = footVersion.value && footVersion.value !== 'NONE' ? footVersion.value : '';
  return ver ? `${footTitle.value}-${ver}` : footTitle.value;
});

onMounted(async () => {
  // 移动专项 D5：移动端访问 PC 门户自动转移动门户（/home 反向不跳，防死循环）
  if (deviceStore.isMobile) {
    router.replace('/home');
    return;
  }
  // 门户要求登录：未登录跳登录页
  await userStore.getUser();
  if (!userStore.isLogin) {
    router.replace('/login');
    return;
  }
  // 两个管理视图门控并行查询，都回来后一次性注入 store（默认档判定需要两个结果）
  const menuCheck = (key: string) =>
    new Promise<boolean>((resolve) => userStore.containAppMenu(key, resolve));
  const [hrOk, perfOk] = await Promise.all([
    menuCheck('PORTAL_HR'),
    menuCheck('PORTAL_PERF'),
  ]);
  canHr.value = hrOk;
  canPerf.value = perfOk;
  portalStore.configure(hrOk, perfOk);
  ready.value = true;
  sysConfig.getParameter('farm2.config.sys.title.foot', (v) => { footTitle.value = v as string; });
  sysConfig.getParameter('farm2.conf.server.version', (v) => { footVersion.value = v as string; });
});
</script>
<style src="./portal.css"></style>
