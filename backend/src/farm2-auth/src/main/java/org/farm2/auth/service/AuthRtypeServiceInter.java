package org.farm2.auth.service;

import org.farm2.auth.domain.AuthRtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 角色类别
 *
 * @author cbtg自动生成  2025-10-29 11:55:20
 */
public interface AuthRtypeServiceInter {

    public AuthRtype insertAuthRtypeEntity(AuthRtype authRtype);

    public AuthRtype editAuthRtypeEntity(AuthRtype authRtype);

    public void delAuthRtype(String id);

    public AuthRtype getAuthRtypeById(String id);

    public List<AuthRtype> getAuthRtypes(DataQuery query);

    public DataResult searchAuthRtype(DataQuery query);

    public int getAuthRtypeNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 获得类别下的角色
     *
     * @param ptypeId
     * @param num
     * @return
     */
    public Set<String> getRoleIds(String ptypeId, int num);

    /**
     * 获得角色绑定分类的数量
     *
     * @param roleId
     * @return
     */
    public Integer getRtypeNum(String roleId);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
