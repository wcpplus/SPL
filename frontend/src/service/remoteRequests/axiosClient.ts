import axios from "axios";
import { useUserInfoStore } from "@/store/useUserInfoStore";
import type { DataResponse } from "@/types/commons/DataResponse";
import farmHtmlConfig from "@/hook/farmHtmlConfig";
import { SilentAuthError, isSilentAuthError } from "@/service/remoteRequests/authError";

const getBaseUrl = () => {
  const appElement = document.getElementById("app");
  return appElement?.getAttribute("data-config-base-url") ?? "/farm2/";
};

// 创建一个 Axios 实例
const apiClient = axios.create({
  baseURL: getBaseUrl(),
  timeout: 20000,
  withCredentials: true, // 如果需要携带凭证（如Cookies），请确保设置此选项
});

/**
 * 不需要认证的接口白名单（登录页加载时就需要调用的接口）
 * 这些接口在未登录状态下也必须能正常访问，否则会形成死循环：
 *   无token → 跳转登录页 → 登录页加载配置 → 发请求 → 无token → 再跳转登录页 ...
 */
const NO_AUTH_URLS: readonly string[] = [
  "api/current/config", // 系统配置加载（登录页也需要）
  "api/login/info", // 获取登录盐
  "api/login/auth", // 登录认证
  "api/login/captcha", // 验证码
  "api/login/sso/login", // SSO登录
  "api/login/rekey", // 刷新JWT
];

/**
 * 判断当前请求是否在免认证白名单中
 */
const isNoAuthUrl = (url?: string): boolean => {
  if (!url) return false;
  // 去掉开头的 '/' 再匹配
  const cleanUrl = url.replace(/^\/+/, "");
  return NO_AUTH_URLS.some((prefix) => cleanUrl.startsWith(prefix));
};

// 添加请求拦截器
apiClient.interceptors.request.use(
  async (config) => {
    const userInfo = useUserInfoStore();

    if (farmHtmlConfig.isJwtModel("local")) {
      //前端存储jwt模式
      const currentPath = window.location.pathname;
      const isLoginPage =
        currentPath === "/login" || currentPath === "/sso/login";
      // 登录页 / 白名单接口：跳过“强制刷新JWT、未登录跳转”逻辑，
      // 避免登录页加载配置时形成跳转死循环。
      // 但绝不能因此丢弃 token：登录成功后、window.open 跳转首页前，goToHome()
      // 仍会在 /login 路径上请求 api/current/config 取首页地址，若此时不带 token，
      // 后端会按匿名返回系统默认配置（不含角色自定义参数），并污染登录态缓存。
      const noAuth = isLoginPage || isNoAuthUrl(config.url);
      if (!noAuth) {
        // 判断是否刷新JWT
        const jwt = await refreshJwt();
        if (jwt && jwt !== "") {
          userInfo.refreshJwt(jwt as string);
        }
      }
      const token = userInfo.getJwt; // 从Pinia store或其他存储中获取JWT
      if (token) {
        config.headers["token"] = token; // 将JWT添加到请求头
        // 无token时不跳转登录页，让请求不带token发出，由后端决定是否返回401
      }
    }

    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// 刷新jwt的并发去重：多个并发请求同时触发 refreshJwt 时，只发一次 rekey
let _refreshPromise: Promise<string | null> | null = null;

// 刷新jwt（导出供 SSE 客户端等非 axios 通道复用）
export const refreshJwt = async (): Promise<string | null> => {
  // 已有刷新请求在飞行中，直接复用其结果，避免首页并发请求打出 N 次 rekey
  if (_refreshPromise) return _refreshPromise;

  _refreshPromise = (async () => {
    const userInfo = useUserInfoStore();
    // 上次刷新jwt的时间
    const lastData = userInfo.getLastFreshTime;
    if (!(lastData instanceof Date)) {
      throw new Error("lastFreshTime 必须是一个有效的 Date 对象");
    }
    // 计算两个时间之间的差异（以毫秒为单位）
    const differenceInMilliseconds = new Date().getTime() - lastData.getTime();
    // 将毫秒转换为分钟
    const differenceInMinutes = differenceInMilliseconds / (1000 * 60);
    // 到达30分或没有jwt时刷新
    if (
      (differenceInMinutes >= userInfo.$state.refreshJwtTime ||
        !userInfo.getJwt) &&
      userInfo.getLongKey
    ) {
      // 刷新jwt
      try {
        // 发送 POST 请求到 Spring Boot 服务器（独立实例，不走响应拦截器）
        const response = await axios
          .create({
            baseURL: getBaseUrl(),
            timeout: 10000,
            withCredentials: false,
          })
          .request({
            method: "post",
            url: "api/login/rekey",
            data: { jwt: userInfo.getJwt, longKey: userInfo.getLongKey },
          });

        // 先判空再读取字段，避免 response/response.data 为空时访问异常
        if (!response || !response.data) {
          // rekey 返回空响应通常意味着刷新凭证已失效，清理登录态并跳转登录页
          userInfo.clearJwt();
          toLoginpage();
          throw new SilentAuthError();
        }
        const farmResponse = response.data as DataResponse;
        if (farmResponse.code === 1) {
          return farmResponse.data as string;
        } else {
          // 清空JWT
          const errorMsg = farmResponse.msg || "获取新 JWT 失败";
          userInfo.clearJwt();
          console.warn("刷新JWT失败，跳转登录页:", errorMsg);
          toLoginpage();
          throw new SilentAuthError(errorMsg);
        }
      } catch (error) {
        if (isSilentAuthError(error)) {
          throw error;
        }
        // 收到了 HTTP 错误响应（如 rekey 返回 401/403）：刷新凭证已失效，清理登录态并跳转登录页
        if ((error as { response?: unknown })?.response) {
          console.warn("刷新JWT失败（凭证失效），跳转登录页:", error);
          userInfo.clearJwt();
          toLoginpage();
          throw new SilentAuthError();
        }
        // 纯网络错误/超时等（无 response）：保持原有行为，不踢用户下线，向上抛由调用方处理
        throw error;
      }
    } else {
      return null;
    }
  })();

  try {
    return await _refreshPromise;
  } finally {
    // 兑现后清理，允许后续再次触发刷新
    _refreshPromise = null;
  }
};

/**
 * 跳转到登录页（带防重入保护）
 * 如果当前已经在 /login 页面，则不再重复跳转，避免死循环
 */
let _isRedirectingToLogin = false;
function toLoginpage() {
  // 防重入：如果已经在跳转中，或已经在登录页，则不再重复跳转
  if (_isRedirectingToLogin) return;
  const currentPath = window.location.pathname;
  if (currentPath === "/login" || currentPath === "/sso/login") return;
  _isRedirectingToLogin = true;
  const userInfo = useUserInfoStore();
  userInfo.toLoginpage();
  if (farmHtmlConfig.isJwtModel("local")) {
    userInfo.clearJwt();
  } else {
    userInfo.clearUser();
  }
  window.open("/login", "_self");
}

// 添加响应拦截器（可选）
apiClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    if (error.response && error.response.status === 401) {
      // 登录页上的401不触发跳转（用户本就在登录页，无需再跳转）
      const currentPath = window.location.pathname;
      // baseURL 末尾带 "/"、url 开头带 "/"，拼接会出现 //，这里规整成单斜杠用于日志展示
      const interceptedUrl = `${error.config?.baseURL ?? ""}${error.config?.url ?? ""}`.replace(
        /([^:])\/+/g,
        "$1/",
      );
      if (
        currentPath === "/login" ||
        currentPath === "/sso/login" ||
        isNoAuthUrl(error.config?.url)
      ) {
        // 登录页/白名单接口的 401：静默 reject，不弹“请登录系统!”
        console.warn("401（白名单/登录页）:", interceptedUrl);
        return Promise.reject(new SilentAuthError("未授权访问:" + interceptedUrl));
      }
      // 非白名单接口 401：清理登录态并跳转登录页，静默 reject，
      // 避免 N 个并发请求各弹一次错误通知、以及后续 uncaught promise。
      console.warn("401，跳转登录页:", interceptedUrl);
      toLoginpage();
      return Promise.reject(new SilentAuthError("请登录系统!"));
    }
    return Promise.reject(error);
  }
);

export default apiClient;
