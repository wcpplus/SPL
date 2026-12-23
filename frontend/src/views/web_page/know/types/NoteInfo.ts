//笔记/划线书签信息
//定位采用 W3C Web Annotation 的 TextQuoteSelector：
//  text   = exact，选中的原文
//  prefix = 选区前上下文，用于回显时在正文中消歧定位
//  suffix = 选区后上下文
export interface NoteInfo {
  appId?: string;
  appModel?: string;
  id?: string;
  able: boolean;
  text: string;
  prefix: string;
  suffix: string;
  document?: Node;
  color?: string;
  share?: string;
  selfMark?: boolean;
  clickFunc?: (spanDom: HTMLSpanElement) => void;
}
