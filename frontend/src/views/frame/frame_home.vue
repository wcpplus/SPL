<template>
  <!-- 判档完成前 tier 空串：整区加载遮罩，避免慢网络下全白无反馈（P3 审查修复） -->
  <div v-loading="tier === ''" element-loading-text="加载中…" style="min-height:200px">
    <!-- P3 后台首页三档化：管理员=系统指标墙 / HR·经理=门户嵌入(可切双视图) / 普通员工=员工工作台嵌入
         （2026-10-15 拍板：员工档与 HR 档形态对称，信息卡方案退役） -->
    <Home_admin_wall v-if="tier === 'admin'" />
    <!-- 嵌入档不渲染 Data_navigate（空蓝条+20px 留白）：顶部分隔由嵌入态吸附蓝条贴 tabs 承担。
         两门控都无时 store.configure 强制锁员工视图，与原纯员工档行为一致 -->
    <Home_portal_embed v-else-if="tier === 'portal'" :can-hr="canHr" :can-perf="canPerf" />
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { usePortalStore } from '@/store/usePortalStore';
import Home_admin_wall from './components/home_admin_wall.vue';
import Home_portal_embed from './components/home_portal_embed.vue';

const userStore = useUserInfoStore();
const portalStore = usePortalStore();
/** 首页档位：判定完成前空串不渲染（避免闪错档）。portal=门户嵌入档（HR/绩效任一管理视图有权限） */
const tier = ref<'' | 'admin' | 'portal'>('');
const canHr = ref(false);
const canPerf = ref(false);

onMounted(async () => {
  await userStore.getUser();
  // 管理员（TYPE=3）永远指标墙（即使有 PORTAL_HR；P1P2P3 拍板）
  if (userStore.user?.type === '3') {
    tier.value = 'admin';
    return;
  }
  // 两个管理视图门控并行查询（与前台 /info 同一口径），任一有权限即进门户嵌入档
  const menuCheck = (key: string) =>
    new Promise<boolean>((resolve) => userStore.containAppMenu(key, resolve));
  const [hrOk, perfOk] = await Promise.all([
    menuCheck('PORTAL_HR'),
    menuCheck('PORTAL_PERF'),
  ]);
  canHr.value = hrOk;
  canPerf.value = perfOk;
  portalStore.configure(hrOk, perfOk);
  tier.value = 'portal';
});
</script>
<style></style>
