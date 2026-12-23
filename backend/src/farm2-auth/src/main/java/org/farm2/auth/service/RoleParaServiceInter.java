package org.farm2.auth.service;

import org.farm2.auth.domain.RolePara;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 角色参数
 *
 * @author cbtg自动生成  2026-4-30 21:28:16
 */
public interface RoleParaServiceInter {

    public RolePara insertRoleParaEntity(RolePara rolePara);

    public RolePara editRoleParaEntity(RolePara rolePara);

    public void delRolePara(String id);

    public RolePara getRoleParaById(String id);

    public List<RolePara> getRoleParas(DataQuery query);

    public DataResult searchRolePara(DataQuery query);

    public int getRoleParaNum(DataQuery query);

    public int getNum(DataQuery query);

    public int getRoleParasNum(String roleId);

    /**
     * 获得角色参数
     *
     * @param key
     * @param currentUser
     * @return
     */
    public String getParameterByKey(String key, FarmUserContext currentUser, boolean isCache);

    String getParameterByKey(String key, String roleId, boolean isCache);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
