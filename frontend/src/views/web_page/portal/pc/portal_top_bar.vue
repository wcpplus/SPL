<template>
  <!-- 多根节点：弹窗类组件置于 header 之外，避免 sticky 顶栏 backdrop-filter 裁切其 fixed 定位 -->
  <header class="p-top" :class="{ scrolled }">
    <div class="top-inner">
      <a class="logo" title="返回首页" @click="farmRoutUtils.goToHome()">
        <img v-if="logoPath" class="logo-img" :src="logoPath" alt="logo" />
        <span v-else class="logo-mark"><el-icon class="hi">
            <Compass />
          </el-icon></span>
        <span class="logo-title">{{ title }}</span>
      </a>

      <div v-if="canHr || canPerf" class="seg">
        <button v-if="canHr" :class="{ active: portalStore.viewMode === 'hr' }" @click="switchToHr">HR 视图</button>
        <button v-if="canPerf" :class="{ active: portalStore.viewMode === 'perf' }" @click="switchToPerf">
          绩效视图
        </button>
        <!-- 员工视图钮挂红色待办角标：在 HR/绩效视图也能瞟到本人待办（颜色/口径同员工视图待办卡头胶囊） -->
        <el-badge :value="todoTotal" :max="99" :hidden="todoTotal <= 0" type="danger"
          class="seg-badge" :offset="[4, 2]">
          <button :class="{ active: portalStore.viewMode === 'employee' }" @click="switchToEmployee">
            员工视图
          </button>
        </el-badge>
      </div>

      <div class="head-tools">
        <el-badge :value="unread" :max="99" :hidden="unread <= 0" :offset="[-3, 9]" class="head-badge">
          <span class="hicon" title="我的消息" @click="$emit('openMessages')">
            <el-icon class="hi" style="width:19px;height:19px;color:var(--t1)">
              <Bell />
            </el-icon>
          </span>
        </el-badge>
        <a v-if="canConsole" class="hicon" title="进入管理控制台" @click="goConsole">
          <el-icon class="hi">
            <Grid />
          </el-icon>
        </a>

        <!-- 用户下拉（对齐管理控制台 web_head_tools） -->
        <el-dropdown>
          <span class="huser">
            <span class="av">
              <Web_user_photo v-if="cuser.photoid" :photo-id="cuser.photoid" :user-key="cuser.loginname" :width="34" />
              <template v-else>{{ avatarText }}</template>
            </span>
            {{ cuser.name }}
            <el-icon class="arr hi">
              <CaretBottom />
            </el-icon>
          </span>
          <template #dropdown>
            <div class="p-user-pop">
              <el-container>
                <el-aside width="43px" class="p-user-photo">
                  <Web_user_photo v-if="cuser.photoid" :photo-id="cuser.photoid" :user-key="cuser.loginname"
                    :width="36" />
                </el-aside>
                <el-main>
                  <div class="p-user-name">{{ cuser.name }}</div>
                  <template v-if="cuser.roles && cuser.roles.length">
                    <el-text type="primary" size="small">{{ cuser.roles[0].name }}</el-text>
                    <el-text type="info" size="small"> 等 {{ cuser.roles.length }} 角色</el-text>
                  </template>
                </el-main>
              </el-container>
              <hr class="p-divider" />
              <el-dropdown-menu>
                <el-dropdown-item @click="$emit('openMessages')">
                  <el-icon>
                    <Message />
                  </el-icon>我的消息
                  <span v-if="unread" class="p-msg-num">{{ unread }}</span>
                </el-dropdown-item>
                <el-dropdown-item divided @click="myInfoSettingRef?.openWin()"><el-icon>
                    <Setting />
                  </el-icon>个人信息</el-dropdown-item>
                <el-dropdown-item @click="rePasswordForm?.openWin([cuser.loginname], true)"><el-icon>
                    <Unlock />
                  </el-icon>修改密码</el-dropdown-item>
                <el-dropdown-item v-if="canConsole" @click="goConsole()"><el-icon>
                    <Setting />
                  </el-icon>管理控制台</el-dropdown-item>
                <el-dropdown-item v-if="helpUrl && helpUrl !== 'NONE'" divided
                  @click="farmRoutUtils.gotoPage(helpUrl, true)">
                  <el-icon>
                    <QuestionFilled />
                  </el-icon>帮助&nbsp;|&nbsp;反馈
                </el-dropdown-item>
                <el-dropdown-item @click="openNewWindow()"><el-icon>
                    <Monitor />
                  </el-icon>新窗口打开</el-dropdown-item>
                <el-dropdown-item divided @click="logoutRef?.goToLogin()"><el-icon>
                    <SwitchButton />
                  </el-icon>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </div>
          </template>
        </el-dropdown>
      </div>
    </div>
  </header>

  <!-- 个人信息 / 改密 / 登出（与管理控制台同一组件，置于 header 外防裁切） -->
  <My_info_setting ref="myInfoSettingRef" />
  <User_logout ref="logoutRef" />
  <User_from_password update-url="api/current/reset.password" ref="rePasswordForm" />
</template>
<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import farmClientUtils from '@/hook/farmClientUtils';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { usePortalStore } from '@/store/usePortalStore';
import type { User } from '@/types/system/user';
import Web_user_photo from '@/views/web_page/components/web_user_photo.vue';
import My_info_setting from '@/views/web_page/user/my_info_setting.vue';
import User_logout from '@/components/user/user_logout.vue';
import User_from_password from '@/views/system/localuser/components/user_form_password.vue';
import { useMsgRefreshFlag } from '@/hook/useMsgRefresh';
import { usePerfDialogs } from '@/views/web_page/portal/pc/perf/usePerfDialogs';
import { usePortalTodoBadge } from './usePortalTodoBadge';

defineOptions({ name: 'PortalTopBar' });
defineProps<{ canHr: boolean; canPerf?: boolean }>();
defineEmits<{ (e: 'openMessages'): void }>();

const router = useRouter();
const portalStore = usePortalStore();
const userStore = useUserInfoStore();
const sysConfig = useSystemConfigStore();

const cuser = reactive<User>({} as User);
const avatarText = computed(() => (cuser.name || '').slice(0, 1));
/** 拥有后台 FRAME 菜单才展示“进入管理控制台” */
const canConsole = computed(() => (cuser.frameMenuNum ?? 0) > 0);

const unread = ref(0);
const logoPath = ref('');
const title = ref('');
const helpUrl = ref('');
const myInfoSettingRef = ref();
const logoutRef = ref();
const rePasswordForm = ref();

const goConsole = () => router.push('/system/home');
const openNewWindow = () => farmRoutUtils.getHomeUrl((url: string) => window.open(url));

/** P6-4：切视图前过绩效评分窗草稿脏检查（切视图不触发路由守卫），取消则不切。
 *  绩效舱也挂同一套办结窗，故三个切换钮统一过 guard；无草稿时 guard 透明放行 */
const perfDialogs = usePerfDialogs();
/** 员工视图钮待办角标（单例：首挂拉数＋接线办结广播，三视图顶栏共用一份计数） */
const { total: todoTotal, start: startTodoBadge } = usePortalTodoBadge();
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

const scrolled = ref(false);
const onScroll = () => { scrolled.value = window.scrollY > 8; };

onMounted(() => {
  userStore.getUser().then((u: User) => Object.assign(cuser, u));
  startTodoBadge();
  farmClientUtils.getNum('api/wmsg/num', (n) => { unread.value = n || 0; });
  sysConfig.getParameter('logoPath', (v) => { logoPath.value = v as string; });
  sysConfig.getParameter('farm2.config.sys.title.head', (v) => { title.value = v as string; });
  sysConfig.getParameter('farm2.config.sys.help.url', (v) => { helpUrl.value = v as string; });
  window.addEventListener('scroll', onScroll, { passive: true });
});
onUnmounted(() => window.removeEventListener('scroll', onScroll));
//门户刷新按钮组信号：重查未读消息角标
watch(useMsgRefreshFlag(), () => {
  farmClientUtils.getNum('api/wmsg/num', (n) => { unread.value = n || 0; });
});
</script>
<style scoped>
/* 角标根节点作为分段器 flex 子项：内联对齐，不改变按钮胶囊尺寸与 active 态 */
.seg-badge {
  display: inline-flex;
}

.p-user-pop {
  min-width: 150px;
  padding: 16px 18px 8px;
}

.p-user-photo img {
  cursor: pointer;
}

.p-user-name {
  font-weight: 600;
  padding: 6px 0 2px;
  font-size: 14px;
  color: #25396f;
  white-space: nowrap;
}

.p-divider {
  border: 0;
  border-bottom: 1px solid #eee;
  margin: 10px 0 2px;
}

.p-msg-num {
  color: var(--el-color-danger);
  margin-left: 8px;
}
</style>
