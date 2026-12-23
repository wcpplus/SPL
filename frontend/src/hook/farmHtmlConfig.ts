import v, { type ValidRx } from "@/hook/farmFormValids";
import { useSystemConfigStore } from "@/store/useSystemConfigStore";
/**
 * 获得参赛值
 * @param html - 大段的HTML字符串
 * @returns 包含标题名称、标签、层级和顺序号的数组
 */
const getStringVal = (key: string): string | null => {
  const appElement = document.getElementById("app");
  return appElement?.getAttribute(key) ?? null;
};

const getBooleanVal = (key: string): boolean => {
  const raw = getStringVal(key);
  // 显式处理所有 falsy 情况
  if (
    raw === null ||
    raw === undefined ||
    raw === "" ||
    raw === "0" ||
    raw === "false"
  ) {
    return false;
  }
  return true;
};
/**
 *
 * @param eqModel  local：表示通过前端缓存存储JWT
 * @returns
 */

const isJwtModel = (eqModel: string): boolean => {
  const appElement = document.getElementById("app");
  const model = appElement?.getAttribute("data-config-auth-jwt-model") ?? null;
  if (!model) {
    alert("data-config-auth-jwt-model is nudefind");
    return false;
  }
  if (model === eqModel) {
    return true;
  } else {
    return false;
  }
};
/**
 * 密码复杂度校验规则。
 * 已迁移至后台参数 farm2.config.sys.password.valid.model（sim/stan），
 * router.beforeEach 已预加载配置，此处同步读取；缺省回退为简化规则。
 */
const getPasswordValid = (): ValidRx => {
  const model = useSystemConfigStore().dic.get(
    "farm2.config.sys.password.valid.model",
  );
  if (model === "stan") {
    return v.ValidRxs.password;
  }
  return v.ValidRxs.password_sim;
};

export default {
  getBooleanVal,
  isJwtModel,
  getPasswordValid,
};
