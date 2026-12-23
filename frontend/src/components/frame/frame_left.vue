<template>
  <div class="farm2_frame_left">
    <div class="farm2_header_container">
      <img class="logo" style="cursor: pointer;width: 28px;height: 28px;" @click="farmRoutUtils.goToHome()" :src="config.logoPath" alt="Logo" />
      <div class="farm2_sys_title"  style="cursor: pointer;font-size: 18px;" @click="farmRoutUtils.goToHome()">{{ config.title }}</div>
    </div>
    <div class="farm2_user_info">
      <div class="username" style="font-size: 16px;padding-right: 6px;">{{ user.name }}</div>
      <div class="flags">
        <el-button @click="goHome" type="primary" title="返回前台首页" size="small" icon="HomeFilled" circle />
        <el-button @click="goToLogin" style="margin-left: 8px;" index="/login"  title="退出系统" size="small"
          icon="SwitchButton" circle type="primary" plain/>
      </div>
    </div>
    <div class="farm2_menu_scroll" style="padding-left: 4px;padding-right: 4px;">
      <!--一级分组 ≤3 时默认展开到二级（default-openeds；用户仍可手动收起）；
          菜单异步到齐后再挂载，确保 default-openeds 生效-->
      <el-menu v-if="menuReady" :default-active="activeIndex" :router="true" class="el-menu-vertical-demo"
        :default-openeds="defaultOpeneds" :collapse="false">
        <el-sub-menu v-for="menu in menus" :key="menu.id" :index="menu.id.toString()">
          <template #title>
            <el-icon>
              <component :is="topMenuIcon(menu)" />
            </el-icon>
            <span>{{ menu.name }}</span>
          </template>
          <el-menu-item style="padding-left: 20px;" v-for="menu2 in menu.children" :key="menu2.id" :index="menu2.menukey">{{ menu2.name
          }}</el-menu-item>
        </el-sub-menu>
      </el-menu>
    </div>
    <!--页脚：固定在左栏最下方，不随菜单滚动-->
    <Frame_foot />
    <User_from_password update-url="api/current/reset.password" ref="rePasswordForm"></User_from_password>
    <user_logout ref="logoutRef"></user_logout>
  </div>
</template>
<script setup lang="ts">
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
import user_logout from '@/components/user/user_logout.vue';
import Frame_foot from '@/components/frame/frame_foot.vue';
import { computed, onMounted, reactive, ref } from 'vue';
import User_from_password from '@/views/system/localuser/components/user_form_password.vue';
import { useRoute, useRouter } from 'vue-router';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import notice from '@/components/msg/FarmNotice';
import { shouldIgnoreRequestError } from '@/service/remoteRequests/authError';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { Menu } from '@/types/system/menu';
import type { User } from '@/types/system/user';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { isEpIcon } from '@/hook/epIcons';
const sysConfig = useSystemConfigStore();
const userInfo = useUserInfoStore();
//回显菜单状态
const activeIndex = ref();
const logoutRef = ref();
activeIndex.value = useRoute().path;
const router = useRouter();
const isLoading = ref(false);
//修改密码窗口
const rePasswordForm = ref();
//后台参数
const config = reactive({ title: "", logoPath: "" });
/**
 * 用户登出
 */
const goToLogin = () => {
  logoutRef.value.goToLogin();
}
/**
 * 回到前台首页
 */
const goHome = () => {
  farmRoutUtils.goToHome();
}

/**
 * 菜单信息
 */
const menus = reactive<Menu[]>([]);
/**一级菜单图标：配置了合法 EP 图标名则显示，否则统一默认 Menu（二级菜单始终纯文字） */
const topMenuIcon = (menu: Menu): string => (isEpIcon(menu.icon) ? menu.icon : 'Menu');
/**菜单数据是否已到齐（控制 el-menu 挂载时机，使 default-openeds 生效） */
const menuReady = ref(false);
/**一级分组 ≤3 时默认全部展开（>3 为空=收起；用户可再手动收起/展开） */
const defaultOpeneds = computed(() =>
  menus.length > 0 && menus.length <= 3
    ? menus.map(m => m.id.toString()) : [] as string[]);
/**
 * 用户信息
 */
const user = reactive<User>({ name: "", loginname: "", type: "", tags: [] });
/**
 * 初始化用户信息
 */
const initUserInfo = () => {
  //加载用户信息
  //加载用户菜单
  Farm2Request.submit("api/current/user", RequestTypeEnum.post, isLoading, {}).then((dataResponse: DataResponse) => {
    //顶级仅作为分组容器渲染：过滤掉 children 为空的顶级，避免出现空的父菜单
    const frameMenus = ((dataResponse.data as { frameMenus: Menu[] }).frameMenus || [])
      .filter((menu) => menu.children && menu.children.length > 0);
    Object.assign(menus, frameMenus);
    menuReady.value = true;//菜单到齐，挂载 el-menu（default-openeds 据此生效）
    Object.assign(user, (dataResponse.data as { user: User }).user)
    Object.assign(userInfo.$state.user, (dataResponse.data as { user: User }).user)
  }).catch((msg: unknown) => {
    // 未登录跳转/请求中止时静默，不弹一闪而过的错误通知
    if (shouldIgnoreRequestError(msg)) return;
    notice.byError((msg as Error)?.message ?? (msg as string));
  });
}
initUserInfo();
// 监听路由变化，自动添加标签
router.afterEach((to) => {
  activeIndex.value = to.path;
});


onMounted(() => {
  sysConfig.getParameter("farm2.config.sys.title.head", (value) => {
    config.title = value as string;
  });
  sysConfig.getParameter("logoPath", (value) => {
    config.logoPath = value as string;
  });
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
.farm2_frame_left {
  display: flex;
  flex-direction: column;
  height: 100%;
}

/* 仅菜单区域滚动：顶部Logo/标题与用户信息固定 */
.farm2_menu_scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
}
</style>
