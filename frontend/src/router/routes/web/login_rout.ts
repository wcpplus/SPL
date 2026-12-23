/**name必须等于component 必须等于组件名（注意大小写）*/
const login_rout = [
  {
    path: "/login",
    name: "login_page",
    component: () => import("@/views/login/login_page.vue"),
    meta: { title: "登陆页面" },
  },
  {
    path: "/sso/login",
    name: "login_sso",
    component: () => import("@/views/login/login_sso.vue"),
    meta: { title: "sso登陆页面" },
  },
  {
    // v0.4.2 B：企微 OAuth 回调页（接 code+state → 调后端 API → 走 3 路径）
    path: "/oauth/callback",
    name: "oauth_callback",
    component: () => import("@/views/oauth/oauth-callback.vue"),
    meta: { title: "企微登录回调" },
  },
  {
    // v0.4.3 K：企微 App 内点应用启动页（主页 URL 配这个简单路径 → 跳企微 OAuth → 回 callback）
    path: "/oauth/app-launch",
    name: "oauth_app_launch",
    component: () => import("@/views/oauth/app_launch.vue"),
    meta: { title: "企微 App 登录启动" },
  },
  {
    // v0.4.2 B-2: 扫码登录中间页（企微 App 打开，自动跳企微 OAuth）
    path: "/scan/:qrKey",
    name: "qrkey_page",
    component: () => import("@/views/oauth/qrkey_page.vue"),
    meta: { title: "扫码登录中间页" },
  },
  {
    // v0.4.3: 钉钉 OAuth 回调页（接 code+state → 调后端 API → 走 3 路径）
    path: "/oauth/dingtalk-callback",
    name: "dingtalk_oauth_callback",
    component: () => import("@/views/oauth/dingtalk-callback.vue"),
    meta: { title: "钉钉登录回调" },
  },
  {
    // v0.4.3: 钉钉端内点应用启动页（主页 URL 配这个简单路径 → 跳钉钉 OAuth → 回 callback）
    path: "/oauth/dingtalk-app-launch",
    name: "dingtalk_oauth_app_launch",
    component: () => import("@/views/oauth/dingtalk-app-launch.vue"),
    meta: { title: "钉钉 App 登录启动" },
  },
  {
    // v0.4.3: 钉钉扫码登录中间页（钉钉 App 打开，自动跳钉钉 OAuth）
    path: "/dingtalk-scan/:qrKey",
    name: "dingtalk_scan_page",
    component: () => import("@/views/oauth/dingtalk-scan-page.vue"),
    meta: { title: "钉钉扫码登录中间页" },
  },
];
export default login_rout;
