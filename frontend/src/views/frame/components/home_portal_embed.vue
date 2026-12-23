<template>
  <div class="spl-portal spl-portal--embedded">
    <!-- 顶部品牌条：sticky 吸附在 tabs 下沿，内容滚动时始终贴住 tabs 形成分隔（用户走查拍板） -->
    <div class="embed-accent"></div>
    <Hr_cockpit v-if="hrActive" ref="hrRef" embedded />
    <Perf_cockpit v-else-if="perfActive" ref="perfRef" embedded />
    <Me_workbench v-else ref="meRef" embedded />

    <!-- 右缘悬浮图标坞（走查拍板：不占独立横条；竖排大胶囊盒被否，改窄条图标列）：
         视图切换图标钮（仅 canHr，激活主色底+左弹提示）+ 刷新组竖排压缩。
         teleport 到 body：祖先 #farm2-frame-container 带 transform，fixed 直接写会锚定容器而非视口（P3 审查修复）
         v-if=dockAlive：首页被 keep-alive 缓存切走时，teleport 内容游离于组件 DOM 子树之外不会随页签隐藏，
         须在 onDeactivated 主动注销（同时停掉刷新按钮的后台计时），onActivated 再挂载回来 -->
    <Teleport v-if="dockAlive" to="body">
      <div class="embed-dock">
        <template v-if="canHr || canPerf">
          <el-tooltip v-if="canHr" content="HR 视图" placement="left">
            <button class="dock-ico" :class="{ active: portalStore.viewMode === 'hr' }"
              @click="switchToHr">
              <el-icon class="hi"><DataAnalysis /></el-icon>
            </button>
          </el-tooltip>
          <el-tooltip v-if="canPerf" content="绩效视图" placement="left">
            <button class="dock-ico" :class="{ active: portalStore.viewMode === 'perf' }"
              @click="switchToPerf">
              <el-icon class="hi"><TrendCharts /></el-icon>
            </button>
          </el-tooltip>
          <el-tooltip content="员工视图" placement="left">
            <button class="dock-ico" :class="{ active: portalStore.viewMode === 'employee' }"
              @click="switchToEmployee">
              <el-icon class="hi"><User /></el-icon>
            </button>
          </el-tooltip>
          <span class="dock-div"></span>
        </template>
        <Portal_refresh_button :loading="refreshing" :busy="busyOfActive" @refresh="onRefresh" />
      </div>
    </Teleport>
  </div>
</template>
<script setup lang="ts">
/**
 * P3 后台首页 HR 档：门户 HR 驾驶舱/员工工作台嵌入态。
 * 根挂 .spl-portal（引 portal.css，作用域天然隔离后台）+ .spl-portal--embedded（去页面底色与视高）；
 * 两座舱件 PC 原样复用（弹窗/深链/行内办理在后台照常），刷新经其 expose 的 onRefresh 分派。
 */
import { computed, onActivated, onBeforeUnmount, onDeactivated, ref } from 'vue';
import { usePortalStore } from '@/store/usePortalStore';
import Hr_cockpit from '@/views/web_page/portal/pc/hr/hr_cockpit.vue';
import Me_workbench from '@/views/web_page/portal/pc/me/me_workbench.vue';
import Perf_cockpit from '@/views/web_page/portal/pc/perf/perf_cockpit.vue';
import Portal_refresh_button from '@/views/web_page/portal/components/portal_refresh_button.vue';
import { usePerfDialogs } from '@/views/web_page/portal/pc/perf/usePerfDialogs';

defineOptions({ name: 'HomePortalEmbed' });
/** 两个管理视图门控：普通员工档恒 false，直嵌员工工作台 */
const props = withDefaults(defineProps<{ canHr?: boolean; canPerf?: boolean }>(), {
  canHr: true,
  canPerf: false,
});
const portalStore = usePortalStore();
/** P6-4：切视图前过绩效评分窗草稿脏检查（与前台顶栏同尺），取消则不切 */
const perfDialogs = usePerfDialogs();
const switchToHr = async () => {
  if (await perfDialogs.guardSwitch()) {
    portalStore.setViewMode('hr');
  }
};
const switchToPerf = async () => {
  if (await perfDialogs.guardSwitch()) {
    portalStore.setViewMode('perf');
  }
};
const switchToEmployee = async () => {
  if (await perfDialogs.guardSwitch()) {
    portalStore.setViewMode('employee');
  }
};
/** 座舱是否激活：模板/忙判定/刷新分派共用一个口径（P3 审查修复，防分叉） */
const hrActive = computed(() => props.canHr && portalStore.viewMode === 'hr');
const perfActive = computed(() => props.canPerf && portalStore.viewMode === 'perf');
const hrRef = ref();
const perfRef = ref();
const meRef = ref();
/** 刷新反馈态：仅驱动按钮图标旋转（座舱 onRefresh 自身已有 600ms 下限，此处不叠加等待） */
const refreshing = ref(false);
/**
 * 悬浮坞存活开关：首页在 keep-alive 下被切走时只停用不卸载，而 Teleport 到 body 的坞不在组件 DOM 子树内，
 * 不会随页签隐藏。停用即注销（刷新钮定时器随之清理，杜绝后台空跑自动刷新），激活再挂载。
 */
const dockAlive = ref(true);
onActivated(() => { dockAlive.value = true; });
onDeactivated(() => { dockAlive.value = false; });
onBeforeUnmount(() => { dockAlive.value = false; });

/** 定时自动刷新忙时判定：透传当前视图座舱的 isBusy（弹窗/办理窗打开时跳过本轮） */
const busyOfActive = () => {
  if (hrActive.value) return hrRef.value?.isBusy?.() ?? false;
  if (perfActive.value) return perfRef.value?.isBusy?.() ?? false;
  return meRef.value?.isBusy?.() ?? false;
};

const onRefresh = async () => {
  if (refreshing.value) return;
  refreshing.value = true;
  try {
    if (hrActive.value) await hrRef.value?.onRefresh();
    else if (perfActive.value) await perfRef.value?.onRefresh();
    else await meRef.value?.onRefresh();
  } finally {
    refreshing.value = false;
  }
};
</script>
<style src="../../web_page/portal/portal.css"></style>
