import farmSessionStorageUtils from "@/hook/farmSessionCacheUtils";
import Farm2Request from "@/service/remoteRequests/Farm2Request";
import { RequestTypeEnum } from "@/types/commons/RequestTypeEnum";
import { defineStore } from "pinia";
import { useUserInfoStore } from "@/store/useUserInfoStore";

export const CONFIG_KEYS = [
  "farm2.config.file.exnames",
  "farm2.config.file.length.max",
  "farm2.config.img.exnames",
  "farm2.config.img.length.max",
  "farm2.config.media.exnames",
  "farm2.config.media.length.max",
  "farm2.config.sys.title.head",
  "farm2.config.sys.logo",
  "farm2.config.sys.favicon",
  "farm2.config.sys.login.bg",
  "farm2.config.data.file.clear.auto",
  "farm2.config.sys.title.foot",
  "farm2.config.sys.home.url",
  "farm2.conf.server.version",
  "farm2.compute.ai.able",
  "farm2.config.permission.login.need",
  "farm2.config.sys.help.url",
  "farm2.config.sys.tip.login.html",
  "farm2.config.sys.login.demo.users",
  "farm2.config.sys.water.able",
  "farm2.config.web.wide.model",
  "farm2.config.openplatform.wecom.state",
  "farm2.config.openplatform.dingtalk.state",
  "farm2.config.sys.password.valid.model",
  "farm2.config.permission.know.type.num.max",
  "farm2.config.column.head.show.know",
  "farm2.config.lucene.search.accurate",
  "farm2.config.column.head.show.infos",
  "farm2.config.system.windows.new",
  "farm2.config.system.head.search",
  "farm2.config.system.editor.ai.open",
  "farm2.config.system.list.pagesize",
  "farm2.config.openapi.type.able",
  "farm2.config.openapi.tag.able",
  "farm2.config.system.style.key.able",
  "farm2.config.perf.target.default.view",
] as const;

type ConfigValue = string | number | boolean | null | undefined;
type ConfigMap = Map<string, ConfigValue>;

// 👇 新增：定义带时间戳的缓存结构
interface CachedConfig {
  data: Record<string, ConfigValue>;
  /** 缓存创建的时间戳（毫秒） */
  timestamp: number; // 毫秒时间戳
}

const CACHE_EXPIRE_MS = 30 * 60 * 1000; // 30 分钟 = 1800000 毫秒
// sessionStorage 缓存有效期（分钟），需与 CACHE_EXPIRE_MS 保持一致
const CACHE_EXPIRE_MINUTE = 30;

/**
 * 当前是否为匿名（未登录）状态。
 * 登录页加载配置时 axios 拦截器不带 JWT，后端返回的是系统默认配置（不含角色自定义参数），
 * 这类匿名结果绝不能写入 sessionStorage，否则会污染登录后的配置缓存。
 */
const isAnonymous = (): boolean => {
  // SSR / 非浏览器环境不做缓存判断
  if (typeof window === "undefined") return true;
  try {
    const userInfo = useUserInfoStore();
    return !userInfo.getJwt;
  } catch {
    return true;
  }
};

export const useSystemConfigStore = defineStore("systemConfigStore", {
  state: (): {
    dic: ConfigMap;
    configKey: string;
  } => ({
    dic: new Map([
      ["logoPath", "/images/logo.png"],
      ["loginBgPath", "/images/login/bg1.jpg"],
    ]),
    configKey: "LOCAL_CONFIG",
  }),

  actions: {
    async loadRemotePara(callback?: () => void): Promise<void> {
      try {
        const anonymous = isAnonymous();

        // 匿名（未登录）状态不读取登录态缓存，也不会写入缓存，避免匿名返回的系统默认配置污染登录后的缓存
        if (!anonymous) {
          // 读取带时间戳的缓存
          const cached = farmSessionStorageUtils.get(
            this.configKey,
          ) as CachedConfig | null;

          if (
            cached &&
            cached.data &&
            Date.now() - cached.timestamp < CACHE_EXPIRE_MS
          ) {
            this._updateDicFromObject(cached.data);
            callback?.();
            return;
          }
        }

        interface ConfigRequestPayload {
          keys: Readonly<typeof CONFIG_KEYS>;
        }

        const response = await Farm2Request.submit(
          "api/current/config",
          RequestTypeEnum.post,
          null,
          {
            keys: CONFIG_KEYS,
          } as ConfigRequestPayload,
        );

        const data = response.data as Record<string, ConfigValue>;
        this._updateDicFromObject(data);

        // 仅登录态才写入缓存；匿名结果（系统默认配置，不含角色自定义参数）不缓存
        if (!anonymous) {
          farmSessionStorageUtils.put(
            this.configKey,
            {
              data,
              timestamp: Date.now(),
            },
            CACHE_EXPIRE_MINUTE,
          );
        }

        callback?.();
      } catch (error) {
        console.error("加载远程配置失败:", error);
        // 👇 关键修复：catch 分支也必须调用 callback，否则 loadParaByPromise 的 Promise 永远不 resolve，
        // 会导致 router.beforeEach 中的 await 永远挂起，页面白屏或卡死
        callback?.();
      }
    },

    _updateDicFromObject(data: Record<string, ConfigValue>): void {
      for (const key in data) {
        if (data.hasOwnProperty(key)) {
          this.dic.set(key, data[key]);
        }
      }
      // vtype=8 图片参数统一派生：值为附件ID时转成可访问URL覆盖 dic 内置默认；
      // NONE（未上传）/NO_VALUE（后端无值）时保留默认静态资源
      const deriveImagePath = (
        paraKey: string,
        dicKey: string,
      ): string | null => {
        const fileId = this.dic.get(paraKey);
        if (fileId && fileId !== "NONE" && fileId !== "NO_VALUE") {
          const url = Farm2Request.getFullPath("api/files/download/" + fileId);
          this.dic.set(dicKey, url);
          return url;
        }
        return null;
      };
      // 系统LOGO
      deriveImagePath("farm2.config.sys.logo", "logoPath");
      // 登录页背景图
      deriveImagePath("farm2.config.sys.login.bg", "loginBgPath");
      // 浏览器页签图标：无组件消费方，直接改写 document 的 icon 链接
      const faviconUrl = deriveImagePath("farm2.config.sys.favicon", "faviconPath");
      if (faviconUrl && typeof document !== "undefined") {
        let link = document.querySelector<HTMLLinkElement>("link[rel~='icon']");
        if (!link) {
          link = document.createElement("link");
          link.rel = "icon";
          document.head.appendChild(link);
        }
        link.href = faviconUrl;
      }
    },

    clearCache(): void {
      this.dic.clear();
      farmSessionStorageUtils.clear(this.configKey); // 👈 补充：清除 sessionStorage
    },

    getParameter(key: string, handle: (value: ConfigValue) => void): void {
      if (this.dic.has(key)) {
        handle(this.dic.get(key));
        return;
      }
      this.loadRemotePara(() => {
        handle(this.dic.get(key));
      });
    },

    /**
     * 同步读取布尔型配置。
     * 依赖 router.beforeEach 中 await loadParaByPromise 已将全部 CONFIG_KEYS 预加载进 dic，
     * 因此组件 setup/模板阶段可直接同步取值（配置 Map 本身是响应式的，即使后续刷新也能更新）。
     */
    isConfigTrue(key: string): boolean {
      const value = this.dic.get(key);
      return value === true || value === 1 || value === "true" || value === "1";
    },

    isAiAble(handle: (value: boolean) => void): void {
      this.getParameter("farm2.compute.ai.able", (value) => {
        // 👇 改进：更安全的布尔判断（兼容字符串 'true'/'false'）
        const boolValue =
          value === true || value === 1 || value === "true" || value === "1";
        handle(boolValue);
      });
    },
  },
});
