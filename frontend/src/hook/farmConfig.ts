import { useSystemConfigStore } from "@/store/useSystemConfigStore";

const loadPara = (
  key: string,
  handle: (val: string | number | boolean | null | undefined) => void
): void => {
  const sysConfig = useSystemConfigStore();
  sysConfig.getParameter(key, (value) => {
    handle(value);
  });
};

// 改为返回 Promise，便于 await 使用
const loadParaByPromise = (
  key: string
): Promise<string | number | boolean | null | undefined> => {
  return new Promise((resolve) => {
    const sysConfig = useSystemConfigStore();
    sysConfig.getParameter(key, (value) => {
      resolve(value);
    });
  });
};
// 列表默认每页条数白名单（与后端 farm2.config.system.list.pagesize 的枚举 options 保持一致）
const PAGE_SIZE_OPTIONS = [10, 20, 30, 50] as const;
/**
 * 同步读取后台「列表默认每页条数」参数。
 * 配置经 router.beforeEach 预载进 store（登录态 30 分钟缓存），组件/请求发出时通常已就绪；
 * 未加载/缺失/非法值时回退 10，与后端 DataQueryDto 的默认值一致。
 */
const getDefaultPageSize = (): number => {
  const sysConfig = useSystemConfigStore();
  const n = Number(sysConfig.dic.get("farm2.config.system.list.pagesize"));
  return (PAGE_SIZE_OPTIONS as readonly number[]).includes(n) ? n : 10;
};
const isMobile = (): boolean => {
  // SSR / Node.js 环境兼容
  if (typeof window === "undefined") {
    return false;
  }
  // 获取 UA 字符串（navigator.userAgent 最标准）
  const ua = navigator.userAgent;
  // 检测移动端关键词
  return /android|iphone|ipad|ipod|iemobile|opera mini|mobile|webos|windows phone/i.test(
    ua
  );
};
export default { loadPara, loadParaByPromise, isMobile, getDefaultPageSize };
