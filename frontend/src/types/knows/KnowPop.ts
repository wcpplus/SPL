/**
 * 描述当前用户的知识权限
 */
export interface KnowPop {
  edit?: boolean;
  delete?: boolean;
  share?: boolean;
  audit?: boolean;
  download?: boolean;
}
