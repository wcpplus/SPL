<template><!--head中的tools-->
  <div class="skc-heand-menus">
    <div v-if="showMenu.creatKnow && isLogin && !props.isHidenCreat" style="margin-left: 10px;margin-right: 10px;">

    </div>
    <div>
      <el-dropdown v-if="isLogin">
        <el-badge :value="messageNumRef" :max="9" class="item" :offset="[-26, 28]" :show-zero="false">
          <img v-if="cuser.photoid" style="height: 32px;width: 32px;cursor: pointer; border-radius: 32px; "
            :src="farmFileUtils.getUserIcon(cuser.photoid)" />
        </el-badge>
        <template #dropdown>
          <div style="min-width: 130px;padding: 20px;">
            <el-container>
              <el-aside width="43px" class="skc-user-photo">
                <!--头像-->
                <web_user_photo v-if="cuser.photoid" :photo-id="cuser.photoid" :user-key="cuser.loginname" :width="36">
                </web_user_photo>
              </el-aside>
              <el-main>
                <div class="skc-user-name">
                  {{ cuser.name }}
                </div>
              </el-main>
            </el-container>
            <div v-if="cuser.roles && cuser.roles.length > 0">
              <!--用户角色列表-->
              <div v-if="false">
                <el-tag size="small" link v-for="role in cuser.roles" :key="role.id" style="margin: 2px;" round>{{
                  role.name
                }}</el-tag>
              </div>
              <el-text class="mx-1" type="primary" size="small">{{ cuser.roles[0].name }}</el-text>
              <el-text class="mx-1" type="info" size="small" v-if="cuser.roles.length > 0"> 等</el-text> <el-text
                class="mx-1" type="primary" size="small">{{
                  cuser.roles.length }}</el-text><el-text class="mx-1" type="info" size="small"> 角色</el-text>
            </div>
            <hr style="border: 0px;  border-bottom:1px solid #eeeeee;  margin-top: 10px;margin-bottom: 2px;" />
            <el-dropdown-menu>
              <el-dropdown-item v-if="(isMobile)" @click="farmRoutUtils.goToHome()">
                <el-icon>
                  <House />
                </el-icon>返回首页
              </el-dropdown-item>
              <el-dropdown-item @click="openMessageWindow()"><el-icon>
                  <Message />
                </el-icon>我的消息 <span style="color:var(--el-color-danger);margin-left: 8px;"> {{ messageNumRef }}</span>
              </el-dropdown-item>
              <el-dropdown-item v-if="(!isMobile)" divided @click="myInfoSettingRef.openWin()"><el-icon>
                  <Setting />
                </el-icon>个人信息</el-dropdown-item>
              <el-dropdown-item @click="reSetPassword(true)"><el-icon>
                  <Unlock />
                </el-icon>修改密码</el-dropdown-item>
              <el-dropdown-item
                v-if="(!isMobile) && cuser.frameMenuNum && cuser.frameMenuNum > 0 && !props.isHidenConsole"
                @click="gotoPage('/system/home')"><el-icon>
                  <Setting />
                </el-icon>管理控制台</el-dropdown-item>
              <el-dropdown-item v-if="helpUrlRef && helpUrlRef != 'NONE'"
                @click="farmRoutUtils.gotoPage(helpUrlRef, true)" divided><el-icon>
                  <QuestionFilled />
                </el-icon>帮助&nbsp;|&nbsp;反馈
              </el-dropdown-item>
              <el-dropdown-item v-if="(!isMobile)" @click="openNewWindow()"><el-icon>
                  <Monitor />
                </el-icon>新窗口打开
              </el-dropdown-item>
              <el-dropdown-item divided @click="logout()"><el-icon>
                  <SwitchButton />
                </el-icon>退出登录
              </el-dropdown-item>
            </el-dropdown-menu>
          </div>
        </template>
      </el-dropdown>
      <el-button v-if="!isLogin && isloadedRef && !isMobile" type="primary" @click="gotoPage('/login')"
        style="margin-left: 20px;" icon="UserFilled" round>
        登录
      </el-button>
      <el-button v-if="!isLogin && isloadedRef && isMobile" type="primary" @click="gotoPage('/login')"
        style="margin-left: 20px;" round>
        登录
      </el-button>
    </div>
  </div>
  <my_info_setting ref="myInfoSettingRef"></my_info_setting>
  <user_logout ref="logoutRef"></user_logout>
  <User_from_password update-url="api/current/reset.password" ref="rePasswordForm"></User_from_password>
  <message_list ref="mssageWinRef"></message_list>
</template>
<script setup lang="ts">
import my_info_setting from '../user/my_info_setting.vue';
import message_list from '../social/message/message_list.vue';
import web_user_photo from './web_user_photo.vue';
import user_logout from '@/components/user/user_logout.vue';
import User_from_password from '@/views/system/localuser/components/user_form_password.vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { onMounted, ref } from 'vue';
import type { User } from '@/types/system/user';
import { reactive } from 'vue';
import { computed } from 'vue';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useUserConfigStore } from '@/store/useUserConfigStore';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import farmFileUtils from '@/hook/farmFileUtils';
const isloadedRef = ref(false);
const myInfoSettingRef = ref();
const mssageWinRef = ref();
const sysConfig = useSystemConfigStore();
const userConfig = useUserConfigStore();
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const props = defineProps({
  isHidenCreat: {
    type: Boolean,
    required: false,
  },
  isHidenConsole: {//是否隐藏控制台菜单
    type: Boolean,
    required: false,
    default: false,
  },
});

const messageNumRef = ref(0);//用户未读消息数量
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const userInfo = useUserInfoStore();
const helpUrlRef = ref('');
const logoutRef = ref();
const isLogin = computed(() => {
  return userInfo.isLogin;
});
//修改密码窗口
const rePasswordForm = ref();
const cuser: User = reactive({});
const showMenu = reactive({
  creatKnow: false,
})
const gotoPage = (path: string) => {
  const currentUrl = window.location.href;
  userConfig.setGoUrl(currentUrl);
  farmRoutUtils.gotoPage(path);
}

const logout = () => {
  logoutRef.value.goToLogin();
}

const openNewWindow = () => {
  if (props.isHidenConsole) {
    window.open('/system');
  } else {
    farmRoutUtils.getHomeUrl((url: string) => {
      window.open(url);
    });
  }

}
/**
 * 我的消息
 */
const openMessageWindow = () => {
  mssageWinRef.value.openWin(true);
  loadMessage();
}
/**
 * 修改密码
 */
const reSetPassword = (closeAble: boolean, title?: string) => {
  rePasswordForm.value.openWin([userInfo.$state.user.loginname], closeAble, title);
}

/**
 * 加载我的消息
 */
const loadMessage = () => {
  farm2Request
    .submit('api/wmsg/num', RequestTypeEnum.post)
    .then((response: DataResponse) => {
      messageNumRef.value = response.data as number;
    })
    .catch((msg: string) => {
      notice.byError(msg); // 报错
    });
}

onMounted(() => {
  userInfo.getUser().then((user: User) => {
    if (user.isChangePassword) {
      //强制修改密码
      reSetPassword(false, '安全策略:强制密码修改');
    }
    isloadedRef.value = true;
    if (userInfo.isLogin) {
      loadMessage();
      Object.assign(cuser, user)
    } else {
      sysConfig.getParameter("farm2.config.permission.login.need", (isNeedLogin) => {
        if (isNeedLogin as boolean) {
          farmRoutUtils.goToLogin();
        }
      })
    }

    sysConfig.getParameter("farm2.config.sys.help.url", (value) => {
      helpUrlRef.value = value as string;
    });
  });
  //是否有知识创建菜单
  userInfo.containAppMenu('CREAT_KNOW', (isContain: boolean) => {
    showMenu.creatKnow = isContain;
  });
});

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style>
div {
  outline: none;
}
</style>
<style scoped>
/* 样式可以根据需要添加 */
.skc-heand-menus {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  /* 垂直居中对齐 */
  text-align: right;
  border-radius: 0px 0px 0px 32px;
  height: 50px;
  float: right;
}

.skc-heand-menus img {
  -webkit-user-select: none;
  /* Safari */
  -moz-user-select: none;
  /* Firefox */
  -ms-user-select: none;
  /* Internet Explorer/Edge */
  user-select: none;
  /* 标准语法 */
}

.skc-heand-menus img {
  -webkit-user-select: none;
  /* Safari */
  -moz-user-select: none;
  /* Firefox */
  -ms-user-select: none;
  /* Internet Explorer/Edge */
  user-select: none;
  outline: none;
  /* 标准语法 */
}

.skc-heand-menus img:hover {
  filter: brightness(90%);
  /* 提高亮度 */
}

.skc-user-photo {
  img {
    cursor: pointer;
  }

  img:hover {
    opacity: 0.8;
  }
}

.skc-user-name {
  font-weight: 600;
  padding-bottom: 15px;
  white-space: nowrap;
  padding-top: 8px;
  font-size: 14px;
  padding-right: 10px;
  color: #25396f;
  cursor: pointer;
}

.skc-user-name:hover {
  opacity: 0.9;
}
</style>
