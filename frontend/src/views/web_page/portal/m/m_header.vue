<template>
  <header class="m-top">
    <span class="m-logo" @click="farmRoutUtils.goToHome()">
      <img v-if="logoPath" class="m-logo-img" :src="logoPath" alt="logo" />
      <span v-else class="m-logo-mark"><el-icon class="hi"><Compass /></el-icon></span>
    </span>
    <!-- 有权用户出 HR/员工视图胶囊（占标题位，保头栏宽度）；无权员工只看文字标题 -->
    <span v-if="!canHr" class="m-title">{{ title }}</span>
    <div v-else class="m-seg">
      <button :class="{ active: portalStore.viewMode === 'hr' }" @click="switchView('hr')">HR 视图</button>
      <!-- 员工视图钮红色待办角标：待在 HR 视图也能瞟到本人待办（颜色/口径同 PC/待办卡头胶囊） -->
      <el-badge :value="todoTotal" :max="99" :hidden="todoTotal <= 0" type="danger"
        class="m-seg-badge" :offset="[2, 2]">
        <button :class="{ active: portalStore.viewMode === 'employee' }"
          @click="switchView('employee')">员工视图</button>
      </el-badge>
    </div>

    <div class="m-tools">
      <span class="m-hicon" title="刷新" @click="$emit('refresh')">
        <el-icon class="hi" :class="{ spinning: refreshing }"><Refresh /></el-icon>
      </span>
      <el-badge :value="unread" :max="99" :hidden="unread <= 0" :offset="[-2, 6]">
        <span class="m-hicon" title="我的消息" @click="$emit('openMessages')">
          <el-icon class="hi"><Bell /></el-icon>
        </span>
      </el-badge>
      <!-- 用户下拉（手机端仅改密/退出两项；click 触发适配触屏） -->
      <el-dropdown trigger="click" placement="bottom-end">
        <span class="m-hicon m-havatar" title="我的账户">
          <Web_user_photo v-if="cuser.photoid" :photo-id="cuser.photoid"
            :user-key="cuser.loginname" :width="34" />
          <template v-else>{{ avatarText }}</template>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item @click="rePasswordForm?.openWin([cuser.loginname], true)">
              <el-icon><Unlock /></el-icon>修改密码
            </el-dropdown-item>
            <el-dropdown-item @click="logoutRef?.goToLogin()">
              <el-icon><SwitchButton /></el-icon>退出登录
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>

  <!-- 改密 / 登出（与 PC 顶栏同一组件，置 header 外防 sticky 裁切） -->
  <User_logout ref="logoutRef" />
  <User_from_password update-url="api/current/reset.password" ref="rePasswordForm" />
</template>
<script setup lang="ts">
/**
 * 移动门户头栏：logo + 标题/视图胶囊 + 手动刷新 + 消息铃铛（角标）+ 用户头像下拉。
 * D2 拍板：仅手动刷新图标，不移植 PC 的自动间隔按钮组；
 * D3 第二阶段（员工视图落地后）：canHr 出 HR/员工视图胶囊（占文字标题位），无权员工只看标题。
 * 绩效化：视图切换过 usePerfDialogs.guardSwitch，评价窗有未保存草稿时先确认（与 PC 顶栏同尺）。
 * 用户下拉仅两项：修改密码、退出登录（个人信息等其余项手机端不提供）；组件与 PC 顶栏同源。
 */
import { computed, onMounted, reactive, ref, watch } from 'vue';
import farmClientUtils from '@/hook/farmClientUtils';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { usePortalStore } from '@/store/usePortalStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { useMsgRefreshFlag } from '@/hook/useMsgRefresh';
import { usePerfDialogs } from '../pc/perf/usePerfDialogs';
import { usePortalTodoBadge } from '../pc/usePortalTodoBadge';
import Web_user_photo from '@/views/web_page/components/web_user_photo.vue';
import User_logout from '@/components/user/user_logout.vue';
import User_from_password from '@/views/system/localuser/components/user_form_password.vue';
import type { User } from '@/types/system/user';

defineOptions({ name: 'MHeader' });
defineProps<{ refreshing?: boolean; canHr?: boolean }>();
defineEmits<{ (e: 'refresh'): void; (e: 'openMessages'): void }>();

const sysConfig = useSystemConfigStore();
const portalStore = usePortalStore();
const userStore = useUserInfoStore();
const perfDialogs = usePerfDialogs();
/** 员工视图钮待办角标（与 PC 顶栏同一单例，计数/广播监听只初始化一次） */
const { total: todoTotal, start: startTodoBadge } = usePortalTodoBadge();

/*---------------- 用户头像下拉（仅修改密码/退出登录） ----------------*/
const cuser = reactive<User>({} as User);
const avatarText = computed(() => (cuser.name || '').slice(0, 1));
const logoutRef = ref();
const rePasswordForm = ref();

/**
 * 头栏切视图守卫：员工视图评价窗有未保存草稿时先弹确认（与 PC 顶栏 guardSwitch 同尺），
 * 取消则留在当前视图；确认或无草稿时关窗并放行。
 */
const switchView = async (mode: 'hr' | 'employee') => {
  if (await perfDialogs.guardSwitch()) {
    portalStore.setViewMode(mode);
  }
};
const logoPath = ref('');
const title = ref('');
const unread = ref(0);

const loadUnread = () => farmClientUtils.getNum('api/wmsg/num', (n) => { unread.value = n || 0; });

onMounted(() => {
  loadUnread();
  startTodoBadge();
  userStore.getUser().then((u: User) => Object.assign(cuser, u));
  sysConfig.getParameter('logoPath', (v) => { logoPath.value = v as string; });
  sysConfig.getParameter('farm2.config.sys.title.head', (v) => { title.value = v as string; });
});
//门户刷新信号：重查未读消息角标（与 PC 顶栏同一信号源）
watch(useMsgRefreshFlag(), loadUnread);
</script>
<style scoped>
/* 小胶囊按钮上的角标缩一号，避免压住"员工视图"文字 */
.m-seg-badge :deep(.el-badge__content) {
  height: 16px;
  line-height: 16px;
  font-size: 10px;
  padding: 0 4px;
}
</style>
