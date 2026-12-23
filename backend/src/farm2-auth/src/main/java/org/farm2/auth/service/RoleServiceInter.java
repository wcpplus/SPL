package org.farm2.auth.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.farm2.auth.domain.Role;
import org.farm2.base.domain.FarmRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**角色 
 * @author cbtg自动生成  2025-1-6 15:10:13 
 */
public interface RoleServiceInter {

    public Role insertRoleEntity(Role role);

    public Role editRoleEntity(Role role);

    public void delRole(String id);

    public Role getRoleById(String id);

    public List<Role> getRoles(DataQuery query);

    public DataResult searchRole(DataQuery query);

    public int getRoleNum(DataQuery query);
    
    public int getNum(DataQuery query);

    /**
     * 保存角色的权限设置
     *
     * @param roleid
     * @param actionsids
     */
    public void saveRoleActions(String roleid, List<String> actionsids);

    /**
     * 获得角色对应权限ids
     *
     * @param roleId
     * @return
     */
    public List<String> findActions(@Valid String roleId);

    /**
     * 保存用户角色
     *
     * @param role
     * @param loginname
     */
    public void saveRoleUser(String loginname, List<String> role);

    /**
     * 保存角色用户
     *
     * @param userkeys
     * @param roleid
     */
    public void saveRoleUser(List<String> userkeys, String roleid);

    /**
     * 获得用户角色
     *
     * @param loginname
     * @return
     */
    public List<String> getUserRoleIds(String loginname);

    /**
     * 获得用户角色
     *
     * @param loginname
     * @return
     */
    public List<FarmRole> getUserRoles(String loginname,boolean isCache);

    /**
     * 通过角色key查找角色
     *
     * @param key
     * @return
     */
    public Role getRoleByKey(String key);

    /**
     * 获得用户数量
     *
     * @param roleId
     * @return
     */
    public int getRoleUserNum(String roleId);

    /**
     * 获得角色菜单权限数量
     *
     * @param roleId
     * @return
     */
    public int getRoleActionNum(String roleId);

    public Set<String> getUserkeysByRoleKey(String rolekey);
    public Set<String> getUserkeysByRoleId(String rolekey);

    public List<Role> getUserRole(String loginname);
}
