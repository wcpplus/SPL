package org.farm2.auth.service;

import org.farm2.auth.domain.AuthRoleRtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 角色类别关系
 *
 * @author cbtg自动生成  2025-10-29 11:56:43
 */
public interface AuthRoleRtypeServiceInter {

    public AuthRoleRtype insertAuthRoleRtypeEntity(AuthRoleRtype authRoleRtype);

    public AuthRoleRtype editAuthRoleRtypeEntity(AuthRoleRtype authRoleRtype);

    public void delAuthRoleRtype(String id);

    public AuthRoleRtype getAuthRoleRtypeById(String id);

    public List<AuthRoleRtype> getAuthRoleRtypes(DataQuery query);

    public DataResult searchAuthRoleRtype(DataQuery query);

    public int getAuthRoleRtypeNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 绑定一个角色到角色类别
     *
     * @param roleId
     * @param typeId
     */
    public void bind(String roleId, String typeId);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
