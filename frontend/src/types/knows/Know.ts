import type { SkcType } from "@/views/back_console/skc_know/skctype/utils/skctype";
import type { SkcTag } from "./SkcTag";
import type { SocialInfo } from "./SocialInfo";
import type { SkcKnowVersion } from "@/views/back_console/skc_know/skcknowversion/utils/skcknowversion";

//知识封装
export interface Know {
  title?: string;
  author?: string;
  versionid?: string;
  pubtime?: string;
  etime?: string;
  text?: string;
  id?: string;
  sno?:number;
  docdescribe?: string;
  validitys?: string;
  validitye?: string;
  tags?: [SkcTag];
  types?: [SkcType];
  fullFileId?: string; //在正文中需要全屏展示的附件
  state?: string;
  info?: SocialInfo;
  version?: SkcKnowVersion;
  editPop?: string;
  /**
   * 分享场景下由后端 /api/wknow/share 返回的、"分享人对该知识的 pop 权限集合"。
   * 前端在分享上下文里据此判断按钮是否显示（下载、预览等）——分享 = 让渡分享人已有的权限。
   * 非分享接口（/view /version）不返回此字段。
   * 值对应 KnowPopKeyEnum 的枚举值字符串，如 "FILE_DOWNLOAD" / "FILE_VIEW"。
   */
  sharePops?: string[];
}
