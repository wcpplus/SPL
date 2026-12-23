import type { MsgLink } from "./MsgLink";

/** KNOW 标记（知识直达，skc 既有）：[KNOW:id:标题] */
const KNOW_LINK_REGEX = /\[KNOW:([a-zA-Z0-9]+):([^\]]+)\]/g;
/** LINK 标记整体（剥离用，兼容单段/三段）：[LINK:...] */
const LINK_MARK_ANY = /\[LINK:[^\]]*\]/g;
/** TASK 标记整体（剥离用）：[TASK:...] */
const TASK_MARK_ANY = /\[TASK:[^\]]*\]/g;
/** LINK 单段形式的默认按钮文案 */
export const LINK_DEFAULT_TITLE = '前往处理';
/** TASK 单段形式的默认按钮文案 */
export const TASK_DEFAULT_TITLE = '去办理';

/**
 * 正文纯文本化：剥离 KNOW/LINK/TASK 标记（正文展示部分不残留协议串），
 * 并归并标记剥离后残留的连续空格/制表符（pre-wrap 下可见空洞）。
 */
const clearLinkMark = (msg: string): string => {
  return msg
    .replace(KNOW_LINK_REGEX, "")
    .replace(LINK_MARK_ANY, "")
    .replace(TASK_MARK_ANY, "")
    .replace(/[ \t]{2,}/g, " ");
};

/**
 * 解析 msg 中所有可点击链接标记，按出现顺序返回 MsgLink 数组：
 * - [KNOW:id:标题] → 知识直达 /knowview/{id}（既有）
 * - [LINK:路径] → 页面跳转深链，文案默认"前往处理"（v0.18.0 F3）
 * - [LINK:路径:按钮文案] → 页面跳转深链自定义文案
 * - [TASK:任务ID] → 任务执行弹窗（原地浮起办理窗不跳转，v0.18.0 F3 件④），
 *   文案默认"去办理"；[TASK:任务ID:按钮文案] 自定义
 */
const parseLinkMar = (msg: string): Array<MsgLink> => {
  const links: MsgLink[] = [];
  //单趟扫描 KNOW/LINK/TASK 三种标记，保持消息中的出现顺序
  const combined = /\[KNOW:([a-zA-Z0-9]+):([^\]]+)\]|\[LINK:([^\]:]+)(?::([^\]]+))?\]|\[TASK:([a-zA-Z0-9]+)(?::([^\]]+))?\]/g;
  let match: RegExpExecArray | null;
  while ((match = combined.exec(msg)) !== null) {
    if (match[1]) {
      links.push({ model: "KNOW", id: match[1], title: match[2], link: `/knowview/${match[1]}` });
    } else if (match[3]) {
      const title = (match[4] || "").trim();
      links.push({ model: "LINK", id: "", title: title || LINK_DEFAULT_TITLE, link: match[3] });
    } else if (match[5]) {
      const title = (match[6] || "").trim();
      //link 留空：消费方按 model=TASK 走弹窗分支，不做页面跳转
      links.push({ model: "TASK", id: match[5], title: title || TASK_DEFAULT_TITLE, link: "" });
    }
  }
  return links;
};

export default {
  clearLinkMark,
  parseLinkMar,
};
