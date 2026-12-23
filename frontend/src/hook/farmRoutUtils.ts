import Farm2Request from "@/service/remoteRequests/Farm2Request";
import type { Router } from "vue-router";
import { useDeviceStore } from "@/store/useDeviceStore";
import farmConfig from "./farmConfig";
import { useUserConfigStore } from "@/store/useUserConfigStore";

/**
 * 获取html中由H1H2H3组成的标题
 * @param html - 大段的HTML字符串
 * @returns 包含标题名称、标签、层级和顺序号的数组
 */
const openPageByPathId = (path: string, id: string, type: string) => {
  window.open(path + "/" + id, type == "_blank" ? "_blank" : "_self");
};

/**
 * 文件下载
 * @param fileid
 */
const downloadFile = (id: string) => {
  const url = Farm2Request.getFullPath("api/files/download/" + id);
  window.open(url, "_blank");
};
/**
 *
 * @param id
 * @param thumbnailLevel  0小1中2大
 * @returns
 */
const getImgUrl = (id: string, thumbnailLevel?: number) => {
  let url = Farm2Request.getFullPath("api/files/download/" + id);
  if (thumbnailLevel !== undefined) {
    url = Farm2Request.getFullPath(
      "api/exfiles/download/thumbnail" + thumbnailLevel + "/" + id,
    );
  }
  return url;
};

/**
 * 返回首页
 */
const goToHome = (isGotoSearchHome?: boolean) => {
  const deviceStore = useDeviceStore();
  // PC 且显式传 false 时才回到 /home，其余情况都走配置的首页
  if (!deviceStore.$state.isMobile && isGotoSearchHome === false) {
    window.open("/home", "_self");
    return;
  }
  farmConfig.loadPara("farm2.config.sys.home.url", (url) => {
    const target = deviceStore.$state.isMobile
      ? getModileHomeUrl(url as string)
      : (url as string);
    window.open(target, "_self");
  });
};
/**
 * 移动端地址过滤器，有些地址移动端不支持展示，比如/info，所以此处配置这些地址的转义地址（会在获取首页地址时自动进行转义）
 * @param url
 * @returns
 */
const getModileHomeUrl = (url: string) => {
  if (url === "/info") {
    return "/home";
  }
  return url;
};

/**
 * 返回首页地址
 */
const getHomeUrl = (urlHandle: (url: string) => void) => {
  const deviceStore = useDeviceStore();
  if (deviceStore.$state.isMobile) {
    farmConfig.loadPara("farm2.config.sys.home.url", (url) => {
      urlHandle(getModileHomeUrl(url as string));
    });
  } else {
    farmConfig.loadPara("farm2.config.sys.home.url", (url) => {
      urlHandle(url as string);
    });
  }
};

const gotoPage = (url: string, isNewPage?: boolean) => {
  if (isNewPage) {
    window.open(url, "_blank");
  } else {
    window.open(url, "_self");
  }
};

/**
 * 进入登录
 * @param backUrl 登录成功后返回得页面
 */
const goToLogin = (backUrl?: string) => {
  if (backUrl) {
    const userConfig = useUserConfigStore();
    userConfig.setGoUrl(backUrl);
  }
  window.open("/login", "_self");
};
/**
 * 跳转到分类知识页面（窄屏布局 /types）。
 * 历史上曾通过 data-config-typeknow-url 在 typeknows(宽屏)/types(窄屏) 间切换，
 * 宽屏页已废弃移除，固定跳转窄屏页。
 */
/**
 * 刷新当前页面
 */
const reLoad = () => {
  window.location.reload();
};

/**
 * 从超链接中提取知识id
 * @param url
 * @returns
 */
const getKnowIdByUrl = (url: string) => {
  if (url.indexOf("/knowview/") != 0) {
    return;
  }
  const parts = url.split("/");
  const id = parts.length > 0 ? parts[parts.length - 1] : "";
  if (id?.length == 32) {
    return id;
  } else {
    return;
  }
};

const getFileIdByUrl = (url: string): string | undefined => {
  // 使用正则直接匹配 /files/download/ 后的 32 位十六进制字符串
  const match = url.match(/\/files\/download\/([a-f0-9]{32})(?:[/?#]|$)/i);
  return match ? match[1] : undefined;
};

const getFqaIdByUrl = (url: string) => {
  if (url.indexOf("/fqa/view/") != 0) {
    return;
  }
  const parts = url.split("/");
  const id = parts.length > 0 ? parts[parts.length - 1] : "";
  if (id?.length == 32) {
    return id;
  } else {
    return;
  }
};

/**vue3路由页面
 * const router = useRouter()
 *
 * @param router
 * @param url
 */
const routToPage = (router: Router, url: string) => {
  router.push(url);
};

export default {
  routToPage,
  openPageByPathId,
  downloadFile,
  reLoad,
  goToHome,
  goToLogin,
  gotoPage,
  getKnowIdByUrl,
  getFqaIdByUrl,
  getHomeUrl,
  getImgUrl,
  getFileIdByUrl,
  getModileHomeUrl,
};
