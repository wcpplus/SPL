/**
 * /api/current/user 下发的角色引用（后端 FarmRole 序列化）。
 * 注意字段是 key（角色 KEYID），不是后台角色实体的 keyid。
 */
export interface UserRoleRef {
  key?: string;
  name?: string;
  id?: string;
}

export interface User {
  loginname?: string;
  name?: string;
  type?: string;
  tags?: string[];
  photoid?: string;
  frameMenuNum?: number;
  isAdmin?: boolean;
  /**直接关联角色（user_role 表；含 HR 定岗同步的岗位默认角色） */
  roles?: UserRoleRef[];
  /**虚拟默认角色（farm2.config.permission.default.roles 合并、未直接关联） */
  virtualRoles?: UserRoleRef[];
  isChangePassword?: boolean;
  //用户经角色配置（含默认菜单节点）获得的权限 key 列表，可含 * 通配
  actions?: string[];
}
