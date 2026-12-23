<template>
  <div v-if="!isMobile" class="common-layout" style="height: 100%;">
    <!--PC端-->
    <el-container>
      <el-main style="background-color: var(--el-color-primary);overflow: hidden;">
        <img src="/images/login/bg1.jpg" style="height: 100%;min-width: 100%;" />
      </el-main>
    </el-container>
  </div>
</template>
<script setup lang="ts">
import { computed, reactive } from 'vue';
import { useDeviceStore } from '@/store/useDeviceStore';
import FarmNotice from '@/components/msg/FarmNotice';
import { useUserConfigStore } from '@/store/useUserConfigStore';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmClientUtils from '@/hook/farmClientUtils';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import farmHtmlConfig from '@/hook/farmHtmlConfig';
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const userConfig = useUserConfigStore();
const userInfo = useUserInfoStore();
const config = reactive({
  tip: '',
  ticket: '',
  path: '' // 默认跳转路径
});
const urlParams = new URLSearchParams(window.location.search);
const ticket = urlParams.get('ticket');
const path = urlParams.get('path');
let url = userConfig.getGotoUrl;
if (ticket) {
  config.ticket = ticket;
} else {
  FarmNotice.byError("ticket不可为空");
}
if (path && path.startsWith('/') && !path.startsWith('//')) {
  config.path = path;
  url = path;
}
if (config.ticket) {
  farmClientUtils.postObject('api/login/sso/login', { key: ticket }, (obj: object) => {
    userInfo.login(farmHtmlConfig.isJwtModel("local") ? (obj as { token: string }).token : '', false);
    if (url && url.indexOf('/home') < 0) {
      //返回来时页面
      farmRoutUtils.gotoPage(url);
    } else {
      //访问首页
      farmRoutUtils.goToHome();
    }
  });
}
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
