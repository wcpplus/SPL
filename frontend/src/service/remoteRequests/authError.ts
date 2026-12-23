import axios from "axios";

/**
 * 静默鉴权重定向错误。
 * 未登录/登录失效触发跳转登录页时，用此错误 reject，调用方不应弹错误通知，
 * 以消除未登录访问首页时一闪而过的 "Axios Request aborted" / "请登录系统!" 提示。
 */
export class SilentAuthError extends Error {
  readonly __skcSilentAuth = true;
  constructor(message = "登录已失效，正在跳转登录页") {
    super(message);
    this.name = "SilentAuthError";
  }
}

/**
 * 是否为“正在跳转登录页”的静默鉴权错误（调用方应忽略，不弹通知）。
 */
export const isSilentAuthError = (error: unknown): boolean => {
  return !!error && typeof error === "object" && "__skcSilentAuth" in error;
};

/**
 * 请求错误是否应被调用方静默忽略：
 *  - 正在跳转登录页的 SilentAuthError
 *  - 页面卸载/跳转导致的请求被取消（CanceledError / ERR_CANCELED，错误信息即 "Request aborted"）
 * 这类错误再弹通知只会在未登录跳转时闪一下，体验很差。
 * 注意：超时（ECONNABORTED）是真实错误，不在忽略之列，仍应提示用户。
 */
export const shouldIgnoreRequestError = (error: unknown): boolean => {
  if (isSilentAuthError(error)) return true;
  if (axios.isCancel(error)) return true;
  if (error && typeof error === "object") {
    const code = (error as { code?: string }).code;
    if (code === "ERR_CANCELED") return true;
    const name = (error as { name?: string }).name;
    if (name === "CanceledError") return true;
  }
  return false;
};
