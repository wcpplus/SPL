package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.auth.dao.AuthRoleRtypeDao;
import org.farm2.auth.domain.AuthRoleRtype;
import org.farm2.auth.service.AuthRoleRtypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * 角色类别关系
 *
 * @author cbtg自动生成  2025-10-29 11:56:43
 */
@Service
@Slf4j
public class AuthRoleRtypeServiceImpl implements AuthRoleRtypeServiceInter {


    @Autowired
    private AuthRoleRtypeDao authRoleRtypeDao;

    @Transactional
    @Override
    public AuthRoleRtype insertAuthRoleRtypeEntity(AuthRoleRtype authRoleRtype) {
        authRoleRtypeDao.delete(DBRuleList.getInstance()
                .add(new DBRule("ROLEID", authRoleRtype.getRoleid(), "="))
                .add(new DBRule("RTYPEID", authRoleRtype.getRtypeid(), "="))
                .toList());
        FarmDbFields.initInsertBean(authRoleRtype, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(authRoleRtype.getType(), "1", authRoleRtype::setType);
        authRoleRtypeDao.insert(authRoleRtype);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return authRoleRtype;
    }

    @Transactional
    @Override
    public AuthRoleRtype editAuthRoleRtypeEntity(AuthRoleRtype authRoleRtype) {
        AuthRoleRtype saveAuthRoleRtype = getAuthRoleRtypeById(authRoleRtype.getId());
        FarmExceptionUtils.throwNullEx(saveAuthRoleRtype, I18n.msg("角色类别关系不存在:?", authRoleRtype.getId()));
        saveAuthRoleRtype.setId(authRoleRtype.getId());
        saveAuthRoleRtype.setRoleid(authRoleRtype.getRoleid());
        saveAuthRoleRtype.setRtypeid(authRoleRtype.getRtypeid());

        FarmDbFields.initUpdateBean(saveAuthRoleRtype, FarmUserContextLoader.getCurrentUser());
        authRoleRtypeDao.update(saveAuthRoleRtype);
        return saveAuthRoleRtype;
    }

    @Transactional
    @Override
    public AuthRoleRtype getAuthRoleRtypeById(String id) {
        return authRoleRtypeDao.findById(id);
    }

    @Override
    public List<AuthRoleRtype> getAuthRoleRtypes(DataQuery query) {
        return authRoleRtypeDao.queryData(query.setCount(false)).getData(AuthRoleRtype.class);
    }


    @Transactional
    @Override
    public DataResult searchAuthRoleRtype(DataQuery query) {
        DataResult result = authRoleRtypeDao.queryData(query);
        return result;
    }

    @Override
    public int getAuthRoleRtypeNum(DataQuery query) {
        return authRoleRtypeDao.countData(query);
    }


    @Transactional
    @Override
    public void delAuthRoleRtype(String id) {
        /*[tree：树形结构使用]
        if ( authRoleRtypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        authRoleRtypeDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return authRoleRtypeDao.countData(query);
    }

    @Transactional
    @Override
    public void bind(String roleId, String typeId) {
        AuthRoleRtype rrtype = new AuthRoleRtype();
        rrtype.setRtypeid(typeId);
        rrtype.setRoleid(roleId);
        insertAuthRoleRtypeEntity(rrtype);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            AuthRoleRtype node = getAuthRoleRtypeById(sourceId);
            if (!"NONE".equals(targetId)) {
                AuthRoleRtype target = getAuthRoleRtypeById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            authRoleRtypeDao.update(node);
            // 构造所有树TREECODE
            List<AuthRoleRtype> list = authRoleRtypeDao.findSubNodes(sourceId);
            for (AuthRoleRtype treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    AuthRoleRtype node = authRoleRtypeDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(authRoleRtypeDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    authRoleRtypeDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            AuthRoleRtype node =  authRoleRtypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            authRoleRtypeDao.update(node);
        }
    }*/
}
