<template>
  <div v-if="!isMobile" class="common-layout" style="height: 100%;">
    <!--PC端-->
    <el-container class="login-container">
      <!-- 背景图铺满整个登录页（含右侧登录框区域，供其毛玻璃透出）；可被参数 farm2.config.sys.login.bg 覆盖 -->
      <img class="login-bg" :src="loginBgPath" />
      <el-main class="login-left-main" style="overflow: hidden;">
        <!-- 背景压暗蒙层：托住白色品牌大字，保证换任何背景图文字都清晰 -->
        <div class="login-hero-mask"></div>
        <!-- 居中品牌大字：系统标题（后台可配）+ 装饰线 + 固定产品全称 -->
        <div class="login-hero" v-if="headTitle">
          <div class="login-hero-title">{{ headTitle }}</div>
          <div class="login-hero-line"></div>
          <div class="login-hero-sub">SPL智能绩效人资</div>
        </div>
        <!-- 左下角温馨提示浮卡（后台配了公告才出现，避免与居中大字重叠） -->
        <div class="login-tip-float" v-if="hasOverlay">
          <div class="tip-panel-title">
            <el-icon>
              <InfoFilled />
            </el-icon>
            <span>温馨提示</span>
          </div>
          <div class="tip-panel-body" v-html="farmHtmlUtils.sanitizeHtml(config.tip)"></div>
        </div>
      </el-main>
      <el-aside width="550px" class="login-right-aside">
        <login_box ref="loginBoxRef">
          <!-- 演示账户一键登录：紧凑小胶囊，嵌在登录按钮与版本栏之间（PC/手机共用同一组件） -->
          <template #extra>
            <demo_user_chips :users="demoUsers" @pick="onPickDemoUser" />
          </template>
        </login_box>
      </el-aside>
    </el-container>
  </div>
  <div v-if="isMobile">
    <!--移动端-->
    <login_box ref="loginBoxRef">
      <!-- 演示账户一键登录：与 PC 端共用同一胶囊组件 -->
      <template #extra>
        <demo_user_chips :users="demoUsers" @pick="onPickDemoUser" />
      </template>
    </login_box>
    <div class="skc_tip_box" v-if="config.tip && config.tip != 'NONE'" v-html="farmHtmlUtils.sanitizeHtml(config.tip)"></div>
  </div>
</template>
<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import login_box from './login_box.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmFileUtils from '@/hook/farmFileUtils';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataResponse } from '@/types/commons/DataResponse';
import { useDeviceStore } from '@/store/useDeviceStore';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import { InfoFilled } from '@element-plus/icons-vue';
import demo_user_chips, { type DemoUser } from './demo_user_chips.vue';
const sysConfig = useSystemConfigStore();
const deviceStore = useDeviceStore();
const isMobile = computed(() => { return deviceStore.$state.isMobile });
const config = reactive({
  tip: ''
});
sysConfig.getParameter("farm2.config.sys.tip.login.html", (val) => {
  config.tip = val as string;
})
// 左侧品牌大字：系统标题，与右侧登录框读同一参数（store 缓存命中，不重复请求）
const headTitle = ref('');
sysConfig.getParameter("farm2.config.sys.title.head", (val) => {
  headTitle.value = (val as string) || '';
})
// 登录页背景图：store 已将 farm2.config.sys.login.bg（附件ID）派生为 loginBgPath URL，默认 /images/login/bg1.jpg
const loginBgPath = ref('/images/login/bg1.jpg');
sysConfig.getParameter("loginBgPath", (val) => {
  if (val) {
    loginBgPath.value = val as string;
  }
})
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
// DemoUser 类型定义已随胶囊组件收敛到 ./demo_user_chips.vue（PC/手机共用）
const loginBoxRef = ref<InstanceType<typeof login_box> | null>(null);
/**
 * 解析后端参数 farm2.config.sys.login.demo.users（逗号分隔）
 * 单项格式：登录名|密码|描述；为空或 NONE 时不展示。
 * 该参数在 farm2config.xml 中定义为 scope="frontend"，登录页匿名即可拉取。
 */
const parseDemoUsersRaw = (raw: string | null | undefined): DemoUser[] => {
  if (!raw || raw === 'NONE') return [];
  return raw.split(',').map(seg => seg.trim()).filter(Boolean).map(seg => {
    const parts = seg.split('|').map(s => s.trim());
    return {
      loginname: parts[0] || '',
      password: parts[1] || '',
      desc: parts[2] || '',
      photo: farmFileUtils.getUserIcon(undefined),
    } as DemoUser;
  }).filter(u => u.loginname && u.password);
};
const demoUsers = ref<DemoUser[]>([]);
/**头像按用户加载：经匿名预登录接口取 photoid → getUserIcon（取不到保留默认图）。
 * 注意必须先声明再被 getParameter 回调引用——缓存命中时回调同步执行（TDZ） */
const resolveDemoPhotos = () => {
  for (const u of demoUsers.value) {
    Farm2Request.submit('api/login/info', RequestTypeEnum.post, ref(false), {
      loginname: u.loginname, password: 'none', code: 'none',
    }).then((dataResponse: DataResponse) => {
      const photoid = (dataResponse.data as { photoid?: string })?.photoid;
      if (photoid) u.photo = farmFileUtils.getUserIcon(photoid);
    }).catch(() => { });
  }
};
sysConfig.getParameter("farm2.config.sys.login.demo.users", (val) => {
  demoUsers.value = parseDemoUsersRaw(val as string);
  resolveDemoPhotos();
});
// 左下角温馨提示浮卡的显隐：后台配了公告才出现
const hasOverlay = computed(() => {
  return !!config.tip && config.tip !== 'NONE';
});
const onPickDemoUser = (u: DemoUser) => {
  loginBoxRef.value?.loginWithDemoUser(u.loginname, u.password);
};
</script>
<style>
.skc_tip_box {
  text-align: left;
  color: var(--el-color-info-dark-2);
  margin: auto;
  margin-top: 20px;
  max-width: 260px;
  background-color: var(--el-color-warning-light-9);
  padding: 20px;
  border-radius: 10px;
  border: 1px dashed var(--el-color-warning-dark-2);
  font-size: 14px;
}

/* ===== 整页背景图 ===== */
.login-container {
  position: relative;
  overflow: hidden;
  background-color: var(--el-color-primary); /* 图片加载失败时的底色 */
}

.login-container > .login-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  z-index: 0;
  /* 预放大一圈：漂浮/摇摆位移时边缘不露底色；动画只动 transform，走显卡合成不引起重排 */
  transform: scale(1.08);
  animation: login-bg-float 48s ease-in-out infinite;
  will-change: transform;
}

/* 背景图似动非动的缓慢漂浮：48 秒一个循环、位移压到 1% 以内、摇摆不到半度；scale 恒定 1.08 保证不露白边 */
@keyframes login-bg-float {
  0% {
    transform: scale(1.08) translate(0, 0) rotate(0deg);
  }
  25% {
    transform: scale(1.08) translate(0.9%, -0.7%) rotate(0.45deg);
  }
  50% {
    transform: scale(1.08) translate(0.45%, 0.9%) rotate(-0.25deg);
  }
  75% {
    transform: scale(1.08) translate(-0.9%, -0.6%) rotate(-0.45deg);
  }
  100% {
    transform: scale(1.08) translate(0, 0) rotate(0deg);
  }
}

/* 内容层压在背景图之上 */
.login-container .login-left-main,
.login-container .login-right-aside {
  position: relative;
  z-index: 1;
}

/* ===== 右侧登录框区域：毛玻璃半透明，透出背景图 ===== */
.login-right-aside {
  background: rgba(255, 255, 255, 0.92);
  backdrop-filter: blur(14px) saturate(180%);
  -webkit-backdrop-filter: blur(14px) saturate(180%);
  border-left: 1px solid rgba(255, 255, 255, 0.65);
  overflow-y: auto; /* 演示账户入框后内容变高，小屏高度不够时右侧可滚动 */
}

/* ===== 左侧视觉区 ===== */
.login-left-main {
  position: relative;
  padding: 0 !important;
}

/* 背景压暗蒙层：斜向深色渐变，托住居中白色大字 */
.login-hero-mask {
  position: absolute;
  inset: 0;
  z-index: 0;
  pointer-events: none;
  background: linear-gradient(135deg,
      rgba(13, 28, 56, 0.3) 0%,
      rgba(13, 28, 56, 0.12) 55%,
      rgba(13, 28, 56, 0.22) 100%);
}

/* 居中品牌大字 */
.login-hero {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  z-index: 1;
  width: 86%;
  text-align: center;
  animation: login-hero-in 0.9s ease both;
}

.login-hero-title {
  font-size: clamp(40px, 5.6vw, 84px);
  font-weight: 700;
  color: rgba(255, 255, 255, 0.92);
  letter-spacing: 0.08em;
  line-height: 1.25;
  text-shadow: 0 4px 24px rgba(8, 20, 44, 0.45);
  word-break: break-word; /* 管理员把标题改超长时兜底换行，不撑破版面 */
}

.login-hero-line {
  width: 64px;
  height: 3px;
  margin: 22px auto;
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.65);
}

.login-hero-sub {
  font-size: clamp(14px, 1.3vw, 19px);
  font-weight: 300;
  color: rgba(255, 255, 255, 0.72);
  letter-spacing: 0.32em; /* 大字距显精致；text-indent 抵消末字字距的视觉偏移 */
  text-indent: 0.32em;
  text-shadow: 0 2px 12px rgba(8, 20, 44, 0.4);
}

@keyframes login-hero-in {
  from {
    opacity: 0;
    transform: translate(-50%, calc(-50% + 18px));
  }
  to {
    opacity: 1;
    transform: translate(-50%, -50%);
  }
}

/* 用户系统设置了减少动态效果时，关闭入场动画与背景漂浮 */
@media (prefers-reduced-motion: reduce) {
  .login-hero,
  .login-bg {
    animation: none;
  }
}

/* 左下角温馨提示浮卡（毛玻璃，尺寸比旧版面板小一圈） */
.login-tip-float {
  position: absolute;
  left: 32px;
  bottom: 32px;
  z-index: 1;
  width: min(400px, 46%);
  max-height: 46%;
  overflow-y: auto;
  background: rgba(255, 255, 255, 0.82);
  backdrop-filter: blur(14px) saturate(180%);
  -webkit-backdrop-filter: blur(14px) saturate(180%);
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.65);
  box-shadow: 0 10px 30px rgba(30, 60, 120, 0.22);
  padding: 14px 18px;
}

.login-tip-float .tip-panel-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #25396f;
  margin-bottom: 8px;
}

.login-tip-float .tip-panel-title .el-icon {
  color: var(--el-color-primary);
  font-size: 17px;
}

/* 提示浮卡正文 */
.login-tip-float .tip-panel-body {
  font-size: 13px;
  line-height: 1.7;
  color: #4a5568;
  text-align: left;
  word-break: break-word;
}

.login-tip-float .tip-panel-body a {
  color: var(--el-color-primary);
}
</style>
