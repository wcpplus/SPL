<template>
  <div class="farm2LoginForm">
    <div class="title">
      <img :src="config.logoPath" alt="Logo" /> {{ config.title }}
    </div>
    <el-form @keydown.enter="handleSubmit" ref="formRef" v-loading="isLoading" :inline="true" :model="form"
      class="demo-form-inline">
      <el-form-item style="width: 100%;" prop="loginname" :rules="v.getRegExpRules(v.ValidRxs.loginname, true)">
        <el-input prefix-icon="User" size="large" v-model="form.loginname" placeholder="登录名" clearable
          :validate-event="false" />
      </el-form-item>
      <el-form-item style="width: 100%;" prop="password" :rules="v.getRules(true)">
        <el-input prefix-icon="Lock" size="large" v-model="form.password" type="password" placeholder="登录密码"
          show-password :validate-event="false" />
      </el-form-item>
      <el-form-item style="width: 100%;" v-if="isShowImgCode" prop="imgcode" :rules="v.getRules(true)">
        <el-input prefix-icon="Picture" show-word-limit v-model="form.imgcode" maxlength="4" type="text"
          style="width: 100%;" placeholder="验证码">
          <template #suffix>
            <img @click="refreshCaptcha" :src="captchaUrl"
              style="height: 100%;width: 100px;padding: 2px;cursor: pointer;" alt="Logo" />
          </template>
        </el-input>
      </el-form-item>
      <div style="text-align: right;">
        <el-switch v-model="isSaveLogin" class="mt-2" style="margin-left: 24px" inline-prompt active-icon="Check"
          inactive-icon="Close" /><span style="font-size: 12px;color: #999999;">&nbsp;保持登录</span>
      </div>
      <div style="text-align: center;">
        <el-button style="width: 100%;margin-top:20px  ;" @click="doLogin" size="large" type="primary">登录</el-button>
      </div>
      <div style="text-align: center;margin-top: 12px;">
        <!-- v0.4.2 B-2: 用企业微信扫码登录（v0.4.3 K+：受 wecom.state 控制，未启用时隐藏） -->
        <el-button v-if="wecomEnabled" style="width: 100%;" @click="wecomQrVisible = true" size="large" plain>
          <el-icon><ChatDotRound /></el-icon>&nbsp;用企业微信登录
        </el-button>
      </div>
      <div style="text-align: center;margin-top: 12px;" v-if="dingtalkEnabled">
        <!-- v0.4.3: 用钉钉扫码登录（受 dingtalk.state 控制，未启用时隐藏） -->
        <el-button style="width: 100%;" @click="dingtalkQrVisible = true" size="large" plain>
          <el-icon><Promotion /></el-icon>&nbsp;用钉钉登录
        </el-button>
      </div>
      <div style="text-align: center;" v-if="isNeedLoginRef">
        <el-button style="width: 100%;margin-top:20px  ;" @click="farmRoutUtils.goToHome()" size="large" type="info"
          plain>免登录进入</el-button>
      </div>
    </el-form>
    <!-- 可选扩展位：登录页可在此插入快捷入口（PC 端用于演示账户一键登录），不传插槽则不渲染 -->
    <slot name="extra"></slot>
    <!-- 登录框底部 foot 栏：系统底部标题-版本号（与后台 frame_foot 同一组参数） -->
    <div class="login-foot">{{ footTitleRef }}-{{ footVersionRef }}</div>
    <!-- v0.4.2 B-2 / v0.4.3: 扫码登录二维码弹窗（企微 / 钉钉共用同一组件，外观表现完全一致） -->
    <qrcode_login_dialog v-model="wecomQrVisible" channel="wecom" />
    <qrcode_login_dialog v-model="dingtalkQrVisible" channel="dingtalk" />
  </div>
</template>
<script setup lang="ts">
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { onMounted, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import notice from '@/components/msg/FarmNotice';
import farmPasswordUtils from '@/hook/farmPasswordUtils';
import farmRoutUtils from '@/hook/farmRoutUtils';
import { useUserConfigStore } from '@/store/useUserConfigStore';
import farmHtmlConfig from '@/hook/farmHtmlConfig';
import { ChatDotRound, Promotion } from '@element-plus/icons-vue';
import qrcode_login_dialog from '@/components/login/qrcode_login_dialog.vue';
// 初始化验证码URL
const captchaUrl = ref(Farm2Request.getFullPath(''));
const sysConfig = useSystemConfigStore();
const userInfo = useUserInfoStore();
const isLoading = ref(false);
const userConfig = useUserConfigStore();
const isSaveLogin = ref(false);
const isShowImgCode = ref(false);
// v0.4.3 K+：是否启用企业微信（受 wecom.state 参数控制，关闭后「用企业微信登录」按钮隐藏）
const wecomEnabled = ref(false);
// v0.4.3：是否启用钉钉（受 dingtalk.state 参数控制，关闭后「用钉钉登录」按钮隐藏）
const dingtalkEnabled = ref(false);
// 扫码登录弹窗显隐（企微 / 钉钉各一个，逻辑在 qrcode_login_dialog 组件内）
const wecomQrVisible = ref(false);
const dingtalkQrVisible = ref(false);
//表单对象（可调用验证表单，清空表单方法）
const formRef = ref();
const isNeedLoginRef = ref(false);
//后台参数
const config = reactive({ title: "", logoPath: "" });
// 登录框底部 foot 栏：系统底部标题-版本号
const footTitleRef = ref('');
const footVersionRef = ref('');
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
const form = reactive({
  loginname: '',
  password: '',
  imgcode: '',
});
// 刷新验证码的方法
function refreshCaptcha() {
  // 使用时间戳作为查询参数以避免缓存
  if (form.loginname && form.loginname != '') {
    captchaUrl.value = `${Farm2Request.getFullPath('api/login/captcha/' + form.loginname)}?t=${new Date().getTime()}`;
  }
}

const handleSubmit = () => {
  doLogin();
}
let codes = { webcode: { code: "", val: "" }, syscode: "", imgcode: false }

/**
 * 执行登录
 */
const doLogin = async () => {
  //验证表单
  await formRef.value.validate((valid: boolean) => {
    if (valid) {
      //获取远程盐
      Farm2Request.submit("api/login/info", RequestTypeEnum.post, isLoading, {
        loginname: form.loginname, password: 'none', code: 'none'
      }).then((dataResponse: DataResponse) => {
        codes = dataResponse.data as { webcode: { code: string, val: string }, syscode: string, imgcode: boolean };
        if (codes.imgcode) {
          //需要验证码就展示验证码框
          isShowImgCode.value = true;
          //加载验证码
          if (!form.imgcode) {
            refreshCaptcha();
          }
        } else {
          isShowImgCode.value = false;
        }
        formRef.value.validate((revalid: boolean) => {
          if (revalid) {
            {//加密密码并提交
              farmPasswordUtils.encodeWebPassword(codes.syscode, codes.webcode.val, form.password, (webPassword: string) => {
                //提交登录
                Farm2Request.submit("api/login/auth", RequestTypeEnum.post, isLoading,
                  { loginname: form.loginname, password: webPassword, code: codes.webcode.code, imgcode: form.imgcode, saveLogin: isSaveLogin.value }
                ).then((dataResponse: DataResponse) => {
                  //登录成功
                  userInfo.login(farmHtmlConfig.isJwtModel("local") ? (dataResponse.data as { token: string }).token : '', isSaveLogin.value);
                  // 清除登录页加载的匿名配置缓存：登录页 onMounted 触发的 api/current/config 不带 JWT，
                  // 其返回的是系统默认配置（不含角色自定义参数），若不清除，整页跳转后会读到这份污染缓存。
                  sysConfig.clearCache();
                  const url = userConfig.getGotoUrl;
                  if (url && url.indexOf('/home') < 0 && url.indexOf('/info') < 0) {
                    //返回来时页面
                    farmRoutUtils.gotoPage(url);
                  } else {
                    //访问首页
                    farmRoutUtils.goToHome();
                  }
                }).catch((msg: Error) => {
                  notice.byError(msg.message);
                  form.imgcode = '';
                  form.password = '';
                  if (isShowImgCode.value) {
                    refreshCaptcha();
                  }
                });
              });
            }
          }
        });
      }).catch((msg: Error) => {
        notice.byError(msg.message);
      });
    }
  });

}
onMounted(() => {
  sysConfig.getParameter("farm2.config.sys.title.head", (value) => {
    config.title = value as string;
  });
  sysConfig.getParameter("logoPath", (value) => {
    config.logoPath = value as string;
  });
  sysConfig.getParameter("farm2.config.permission.login.need", (val) => {
    //是否必须登录
    isNeedLoginRef.value = !(val as boolean);
  })
  // v0.4.3 K+：读 wecom.state 决定是否显示「用企业微信登录」按钮
  sysConfig.getParameter("farm2.config.openplatform.wecom.state", (val) => {
    wecomEnabled.value = val as boolean;
  })
  // v0.4.3：读 dingtalk.state 决定是否显示「用钉钉登录」按钮
  sysConfig.getParameter("farm2.config.openplatform.dingtalk.state", (val) => {
    dingtalkEnabled.value = val as boolean;
  })
  // 登录框底部 foot 栏参数（与后台 frame_foot 同一组）
  sysConfig.getParameter("farm2.config.sys.title.foot", (value) => {
    footTitleRef.value = value as string;
  });
  sysConfig.getParameter("farm2.conf.server.version", (value) => {
    footVersionRef.value = value as string;
  });
  // 只要进入登录页面就清除缓存
  sysConfig.clearCache();
});
/**
 * 对外暴露：通过演示账户直接填充表单并登录
 */
const loginWithDemoUser = (ln: string, pwd: string) => {
  form.loginname = ln;
  form.password = pwd;
  form.imgcode = '';
  doLogin();
};
defineExpose({ loginWithDemoUser });

/**
 * v0.4.3：扫码登录逻辑已抽到通用组件 {@code @/components/login/qrcode_login_dialog.vue}
 * <p>
 * 企微（channel="wecom"）与钉钉（channel="dingtalk"）共用同一组件，
 * 保证两个渠道的二维码弹窗、2 秒轮询、自助绑定表单表现完全一致。
 */
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style>
.farm2LoginForm {
  padding-top: 5rem;
  max-width: 300px;
  margin: auto;
}

.farm2LoginForm img {
  border-radius: 10px;
  max-height: 32px;
}

.farm2LoginForm .title {
  font-size: 36px;
  padding-top: 50px;
  color: #25396f;
  font-weight: 700;
  margin-bottom: 20px;
}

.farm2LoginForm .el-form-item__error {
  color: #f3616d;
}

/* 登录框底部 foot 栏：系统底部标题-版本号 */
.farm2LoginForm .login-foot {
  margin-top: 40px;
  padding-top: 12px;
  border-top: 1px solid #eee;
  text-align: center;
  color: #7c8db5;
  font-size: 0.8em;
}

/* v0.4.3：扫码登录弹窗样式已迁到 @/components/login/qrcode_login_dialog.vue（两个渠道共用） */
</style>
