package org.farm2.auth.service;

import org.farm2.auth.domain.UserRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**用户角色 
 * @author cbtg自动生成  2025-5-10 22:11:54 
 */
public interface UserRoleServiceInter {

    public UserRole insertUserRoleEntity(UserRole userRole);

    public UserRole editUserRoleEntity(UserRole userRole);

    public void delUserRole(String id);

    /** 按用户物理删除全部角色绑定（清理用户HR业务数据用；手工/自动授予的角色不区分，一并删除） */
    public void deleteUserRolesByUserkey(String userkey);

    public UserRole getUserRoleById(String id);

    public List<UserRole> getUserRoles(DataQuery query);

    public DataResult searchUserRole(DataQuery query);

    public int getUserRoleNum(DataQuery query);
    
    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
