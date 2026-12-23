<template>
  <div v-if="ready" class="spl-portal-m">
    <M_header :can-hr="canHr" :refreshing="refreshing" @refresh="onRefresh" @open-messages="openMessages" />
    <M_hr_cockpit v-if="canHr && portalStore.viewMode === 'hr'" />
    <M_me_workbench v-else ref="meRef" />
    <!-- 页脚真实数据：系统参数 foot 标题-服务端版本（同 web_foot 口径；未配置不渲染） -->
    <div v-if="footText" class="m-foot">{{ footText }}</div>
    <!-- 移动 AI 悬浮钮：点击跳 /aimin 全页助手（抽屉为 PC 宽度，移动不走抽屉） -->
    <Portal_ai_fab to-page />

    <!-- 消息中心抽屉放页面根（窄屏全屏化在组件内按 isMobile 处理） -->
    <Message_list ref="messageRef" />
  </div>
</template>
<script setup lang="ts">
/**
 * 移动门户 /home 壳（移动专项 P2：HR 视图 + 员工视图双视图）。
 * 口径：有 PORTAL_HR 默认 HR 视图、头栏胶囊可切员工视图（D3 第二阶段，占位卡已随员工视图落地退役）；
 * 头栏手动刷新按当前视图分派（D2）；AI 入口跳 /aimin 全页。
 */
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { usePortalStore } from '@/store/usePortalStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { notifyMsgRefresh } from '@/hook/useMsgRefresh';
import M_header from './m/m_header.vue';
import M_hr_cockpit from './m/hr/m_hr_cockpit.vue';
import M_me_workbench from './m/me/m_me_workbench.vue';
import { usePortalTodoBadge } from './pc/usePortalTodoBadge';
import Portal_ai_fab from './components/portal_ai_fab.vue';
import Message_list from '@/views/web_page/social/message/message_list.vue';

defineOptions({ name: 'PortalMobilePage' });

const router = useRouter();
const userStore = useUserInfoStore();
const portalStore = usePortalStore();
const sysConfig = useSystemConfigStore();
const ready = ref(false);
const canHr = ref(false);
const messageRef = ref();
const meRef = ref();
/** 顶栏待办角标单例（start 由 m_header 负责，这里只接手动刷新的重查） */
const { reload: reloadTodoBadge } = usePortalTodoBadge();

/** 刷新反馈态：仅驱动头栏图标旋转，保证至少转满 MIN_VISIBLE 毫秒（与 PC 同口径） */
const refreshing = ref(false);
const MIN_VISIBLE = 600;

const openMessages = () => messageRef.value?.openWin(true);

/** 页脚文案：farm2.config.sys.title.foot + farm2.conf.server.version（未配置/NONE 不渲染） */
const footTitle = ref('');
const footVersion = ref('');
const footText = computed(() => {
  if (!footTitle.value || footTitle.value === 'NONE') return '';
  const ver = footVersion.value && footVersion.value !== 'NONE' ? footVersion.value : '';
  return ver ? `${footTitle.value}-${ver}` : footTitle.value;
});

/** 头栏手动刷新：按当前视图强刷对应汇总（员工视图连同待办/申请列表）+ 重查未读角标 */
const onRefresh = async () => {
  if (refreshing.value) return;
  refreshing.value = true;
  const started = Date.now();
  try {
    if (canHr.value && portalStore.viewMode === 'hr') {
      await portalStore.loadHr(true);
    } else {
      await meRef.value?.reload();
    }
    //头栏"员工视图"待办角标同步重查（单例自治，不在视图汇总内）
    reloadTodoBadge();
    notifyMsgRefresh();
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    const wait = MIN_VISIBLE - (Date.now() - started);
    if (wait > 0) await new Promise((r) => setTimeout(r, wait));
    refreshing.value = false;
  }
};

onMounted(async () => {
  // 门户要求登录：未登录跳登录页
  await userStore.getUser();
  if (!userStore.isLogin) {
    router.replace('/login');
    return;
  }
  // HR 视图门控：拥有应用组菜单 PORTAL_HR 即代表有 HR 视图（与 PC 同一口径）
  userStore.containAppMenu('PORTAL_HR', (ok) => {
    canHr.value = ok;
    portalStore.configure(ok);
    ready.value = true;
  });
  sysConfig.getParameter('farm2.config.sys.title.foot', (v) => { footTitle.value = v as string; });
  sysConfig.getParameter('farm2.conf.server.version', (v) => { footVersion.value = v as string; });
});
</script>
<style src="./portal_mobile.css"></style>
