import { useUserInfoStore } from '@/store/useUserInfoStore';

/**
 * 按钮/列级功能权限判定（前端体验层）。
 *
 * 判定规则与后端 FarmActionCheck.has 严格一致（key 大写、整串匹配）：
 * 1. 管理员(type=3)直通；
 * 2. 精确授权：user.actions 含与 key 完全相等项 → 通过；
 * 3. 隐式通配：store.implicitActions（框架级，全员基础浏览）→ 通过，豁免收窄；
 * 4. 配置通配：user.actions 通配能匹配时，仅当 key 不在 concreteActions
 *    （权限节点定义的具体权限点）才通过。
 *
 * 注意：前端显隐只是体验优化，安全防线在后端 @PreAuthorize，二者必须同时存在。
 *
 * @example
 * const { hasPerm } = usePermission();
 * <el-button v-if="hasPerm('demoTask.add')">创建</el-button>
 * <el-table-column v-if="hasPerm('demoTask.viewNote')" ... />
 */
export function usePermission() {
  const userStore = useUserInfoStore();
  //权限数据随用户信息加载（含 sessionStorage 缓存）；未加载时触发，
  //加载完成后 pinia state 变化，模板中的 v-if 会自动重算
  if (!userStore.isLogin) {
    userStore.getUser();
  }

  /**
   * 通配匹配：* 转为 .*，整串正则匹配。
   * 刻意复刻后端实现（不转义 . 等其他正则字符），保证前后端口径一致
   */
  const matchWildcard = (targetUpper: string, pattern: string): boolean => {
    const regex = pattern.trim().toUpperCase().replace(/\*/g, '.*');
    return new RegExp(`^${regex}$`).test(targetUpper);
  };

  const hasPerm = (key: string): boolean => {
    const user = userStore.user;
    if (!user.loginname) {
      return false;//用户信息未就绪，加载后模板自动重渲染
    }
    if (user.type === '3') {
      return true;//管理员直通
    }
    const target = key.trim().toUpperCase();
    const actions = (user.actions || []).map(item => item.trim().toUpperCase());
    //1.精确授权
    if (actions.includes(target)) {
      return true;
    }
    //2.隐式通配（框架级，豁免收窄）
    for (const pattern of userStore.implicitActions) {
      if (matchWildcard(target, pattern)) {
        return true;
      }
    }
    //3.目标已被定义为具体权限点：配置通配不收口
    if (userStore.concreteActions.map(item => item.toUpperCase()).includes(target)) {
      return false;
    }
    for (const pattern of actions) {
      if (pattern.includes('*') && matchWildcard(target, pattern)) {
        return true;
      }
    }
    return false;
  };

  return { hasPerm };
}
