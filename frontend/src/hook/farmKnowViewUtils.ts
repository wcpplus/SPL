import Farm2Request from "@/service/remoteRequests/Farm2Request";
import type { SkcTag } from "@/types/knows/SkcTag";
import farmHtmlUtils from "./farmHtmlUtils";

/**获得知识标签的展示风格
 * import farmKnowViewUtils from '@/hook/farmKnowViewUtils'
 * @param type
 * @returns
 */
const getTagType = (type: string): string => {
  if (type == "0") {
    return "danger";
  }
  if (type == "3") {
    return "info";
  }
  return "primary";
};

const splitTags = (tags?: string | string[]): string[] => {
  // 兼容历史字符串（typeTitles/tagTitles，逗号分隔）与多值 KEYWORD 返回的数组（typeIds/tagKeys）
  if (Array.isArray(tags)) {
    return tags.map((item) => (item == null ? "" : String(item).trim())).filter((item) => item !== "");
  }
  // 确保 tagTitles 是一个字符串
  const tagTitles = tags || "";
  // 按逗号分割字符串
  const tagsArray = tagTitles.split(",").map((item) => item.trim()); // 去除每个元素首尾的空白字符
  // 过滤掉空字符串
  return tagsArray.filter((item) => item !== "");
};

/**
 * 将标签标题转换为标签对象
 */
const toSkcTag = (tags: string[]): SkcTag[] => {
  return tags.map((title: string) => {
    return { name: farmHtmlUtils.getTitle(title) };
  });
};

/**
 * 将标签标题转换为标签对象，并保留后端返回的关键词高亮 HTML。
 *
 * <p>使用场景：搜索结果列表里的标签 chip 渲染。
 * 区别于 {@link toSkcTag}：
 * <ul>
 *   <li>name：纯文本（弹窗/键盘输入等需要纯文本的场景）</li>
 *   <li>nameHtml：经 sanitizeHtml 清洗后的高亮 HTML（仅 chip 用 v-html 渲染）</li>
 * </ul>
 *
 * <p>后端检索会往 tagTitles 字段里塞 <code>&lt;span class='lucene_index'&gt;关键词&lt;/span&gt;</code>，
 * sanitizeHtml 的白名单允许 span + class，所以可以直接渲染。
 */
const toSkcTagWithHighlight = (tags: string[]): SkcTag[] => {
  return tags.map((title: string) => {
    return {
      name: farmHtmlUtils.getTitle(title),
      nameHtml: farmHtmlUtils.sanitizeHtml(title),
    };
  });
};

/**
 *  将附件id字符串，多个用逗号分隔
 * import farmKnowViewUtils from '@/hook/farmKnowViewUtils'
 * @param imgids  用逗号分隔的多个id
 * @param isThumbnail 是否加载缩略图
 * @returns
 */
const getImgFileUrls = (
  imgids: string,
  isThumbnail?: boolean,
  thumbnailType?: number,
): string[] => {
  if (!imgids || imgids.trim() === "") {
    // 如果输入为空或仅包含空白字符，直接返回空数组
    return [];
  }
  if (isThumbnail) {
    // 使用 split 分割字符串，并过滤掉空值或空白字符
    return imgids
      .split(",")
      .map((id) => id.trim()) // 去除每个 ID 的前后空白字符
      .filter((id) => id !== "") // 过滤掉空字符串
      .map((id) =>
        Farm2Request.getFullPath(
          "api/exfiles/download/thumbnail" + (thumbnailType ?? 0) + "/" + id,
        ),
      ); // 转换为完整 URL
  } else {
    // 使用 split 分割字符串，并过滤掉空值或空白字符
    return imgids
      .split(",")
      .map((id) => id.trim()) // 去除每个 ID 的前后空白字符
      .filter((id) => id !== "") // 过滤掉空字符串
      .map((id) => Farm2Request.getFullPath("api/files/download/" + id)); // 转换为完整 URL
  }
};

/**
 *  将附件扩展文件id字符串，多个用逗号分隔
 *  格式：/farm2/api/exfiles/download/imgs1/0/a36ca23431014f60b7ec21e54f22956e
 * @param extendFileIds  用逗号分隔的多个id
 * @returns
 */
const getFileIconsUrls = (extendFileIds: string): string[] => {
  if (!extendFileIds || extendFileIds.trim() === "") {
    // 如果输入为空或仅包含空白字符，直接返回空数组
    return [];
  }
  // 使用 split 分割字符串，并过滤掉空值或空白字符
  return extendFileIds
    .split(",")
    .map((id) => id.trim()) // 去除每个 ID 的前后空白字符
    .filter((id) => id !== "") // 过滤掉空字符串
    .map((id) =>
      Farm2Request.getFullPath("api/exfiles/download/imgs1/0/" + id),
    ); // 转换为完整 URL
};

export default {
  getTagType,
  splitTags,
  getImgFileUrls,
  getFileIconsUrls,
  toSkcTag,
  toSkcTagWithHighlight,
};
