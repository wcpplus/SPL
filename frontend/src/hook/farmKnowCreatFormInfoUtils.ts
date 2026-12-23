import type { CreatKnowFormInfo } from "@/types/knows/CreatKnowFormInfo";
import type { Know } from "@/types/knows/Know";
import type { TagInfoMin } from "@/types/knows/TagInfoMin";
import type { TypeInfoMin } from "@/types/knows/TypeInfoMin";

const clearCreatFormInfo = () => {
  sessionStorage.removeItem("CREAT_KNOW_TYPES");
  sessionStorage.removeItem("CREAT_KNOW_TAGS");
  sessionStorage.removeItem("CREAT_KNOW_TITLE");
};
const setCreatFormInfo = (
  types: Array<TypeInfoMin>,
  tagkeys?: Array<TagInfoMin>,
  title?: string
) => {
  clearCreatFormInfo();
  sessionStorage.setItem("CREAT_KNOW_TYPES", JSON.stringify(types));
  if (tagkeys) {
    sessionStorage.setItem("CREAT_KNOW_TAGS", JSON.stringify(tagkeys));
  }
  if (title) {
    sessionStorage.setItem("CREAT_KNOW_TITLE", title);
  }
};
const getCreatFormInfo = () => {
  const types = sessionStorage.getItem("CREAT_KNOW_TYPES");
  const tags = sessionStorage.getItem("CREAT_KNOW_TAGS");
  const title = sessionStorage.getItem("CREAT_KNOW_TITLE");
  const obj = {} as CreatKnowFormInfo;
  if (types) {
    obj.types = JSON.parse(types);
  }
  if (tags) {
    obj.tags = JSON.parse(tags);
  }
  if (title) {
    obj.title = title;
  }
  return obj;
};
/**
 *
 * @returns 直接返回Know类型可以直接用于创建知识表单
 */
const getCreatFormInfoByKnow = () => {
  const formInfo = getCreatFormInfo() as CreatKnowFormInfo;
  return {
    title: formInfo.title,
    tags: formInfo.tags?.map((node) => ({
      name: node.title,
      tagkey: node.key,
    })),
    types: formInfo.types,
  } as Know;
};
/**
 * 缓存创建知识时的初始富文本内容（如从任务转知识时带入任务描述、日报等）
 * @param html
 */
const setCreatInitHtml = (html: string) => {
  sessionStorage.setItem("CREAT_KNOW_INIT_HTML", html);
};
const getCreatInitHtml = () => {
  return sessionStorage.getItem("CREAT_KNOW_INIT_HTML");
};
const clearCreatInitHtml = () => {
  sessionStorage.removeItem("CREAT_KNOW_INIT_HTML");
};
// 导出封装好的方法
export default {
  clearCreatFormInfo,
  setCreatFormInfo,
  getCreatFormInfo,
  getCreatFormInfoByKnow,
  setCreatInitHtml,
  getCreatInitHtml,
  clearCreatInitHtml,
};
