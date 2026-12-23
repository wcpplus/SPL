package org.farm2.auth.service;

import org.farm2.auth.domain.Actions;
import org.farm2.auth.dto.MenusDto;
import org.farm2.base.domain.FarmRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**系统权限
 * @author cbtg自动生成  2025-1-6 11:01:26 
 */
public interface ActionsServiceInter {

    public Actions insertActionsEntity(Actions actions);

    public Actions editActionsEntity(Actions actions);

    public void delActions(String id);

    public Actions getActionsById(String id);

    public List<Actions> getActionss(DataQuery query);

    public DataResult searchActions(DataQuery query);

    public int getActionsNum(DataQuery query);
    
    public int getNum(DataQuery query);
    /*[tree：树形结构使用] */
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);

    /**
     * 获得用户菜单
     *
     * @param loginname
     * @param domain
     * @return
     */
    public List<MenusDto> getMenusByUserKey(String loginname, String domain);

    /**获得全部菜单
     * @param domain
     * @return
     */
    public List<MenusDto> getAllMenus(String domain);

    /**
     * 获得用户的所有权限key
     *
     * @param loginname
     * @return
     */
    public List<String> getActionsKeysByUserKey(String loginname);

    /**
     * 具体权限点全集：所有 STATE=1 权限节点（type=2）上配置的非通配 key（大写）。
     * <p>
     * 语义：通配符授权（如 demoTask*）遇到这些 key 时不"收口放行"，
     * 用户必须被显式授予该权限点；菜单节点上配置的 key 不算"定义"。
     * 带缓存（CONCRETE_ACTIONS），权限树增删改后自动清。
     */
    public Set<String> getConcreteActionKeys();

    /**
     * 用户的虚拟默认角色：系统参数 farm2.config.permission.default.roles 配置的角色中，
     * 用户未在 user_role 直接关联的部分（已直接拥有者不再算作虚拟角色）。
     * <p>
     * 与菜单/权限装配同口径（withDefaultRoleIds）：仅虚拟合并权限、不写关联表，
     * 专供前端展示"我的角色"时标明默认授予来源。参数为 NONE/空/含无效 KEYID 时跳过对应项。
     */
    public List<FarmRole> getVirtualDefaultRoles(String loginname);

    /**
     * 初始化treecode
     */
    public void initTreeCode();
}
