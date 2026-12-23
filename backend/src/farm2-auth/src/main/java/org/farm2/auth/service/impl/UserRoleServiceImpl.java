package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**用户角色 
 * @author cbtg自动生成  2025-5-10 22:11:54 
 */
@Service
@Slf4j
public class UserRoleServiceImpl implements UserRoleServiceInter {


    @Autowired
    private UserRoleDao userRoleDao;

    @Transactional
    @Override
    public UserRole insertUserRoleEntity(UserRole userRole) {
        FarmDbFields.initInsertBean(userRole, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(userRole.getType(), "1", userRole::setType);
        userRoleDao.insert(userRole);
       //[tree：树形结构使用]
       //initTreeCode(actions.getId());
        return userRole;
    }

    @Transactional
    @Override
    public void deleteUserRolesByUserkey(String userkey) {
        userRoleDao.deleteByUserkey(userkey);
    }

    @Transactional
    @Override
    public UserRole editUserRoleEntity(UserRole userRole) {
        UserRole saveUserRole = getUserRoleById(userRole.getId());
        FarmExceptionUtils.throwNullEx(saveUserRole, I18n.msg("用户角色不存在:?", userRole.getId()));
        saveUserRole.setId(userRole.getId());
        saveUserRole.setUserkey(userRole.getUserkey());
        saveUserRole.setRoleid(userRole.getRoleid());
         
        FarmDbFields.initUpdateBean(saveUserRole, FarmUserContextLoader.getCurrentUser());
        userRoleDao.update(saveUserRole);
        return saveUserRole;
    }

    @Transactional
    @Override
    public UserRole getUserRoleById(String id) {
        return userRoleDao.findById(id);
    }

    @Override
    public List<UserRole> getUserRoles(DataQuery query) {
        return userRoleDao.queryData(query.setCount(false)).getData(UserRole.class);
    }



    @Transactional
    @Override
    public DataResult searchUserRole(DataQuery query) {
        DataResult result = userRoleDao.queryRoleUserData(query);
        return result;
    }

    @Override
    public int getUserRoleNum(DataQuery query) {
        return userRoleDao.countData(query);
    }


    @Transactional
    @Override
    public void delUserRole(String id) {
        /*[tree：树形结构使用]
        if ( userRoleDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        userRoleDao.deleteById(id);
    }
    
    @Override
    public int getNum(DataQuery query) {
        return  userRoleDao.countData(query);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            UserRole node = getUserRoleById(sourceId);
            if (!"NONE".equals(targetId)) {
                UserRole target = getUserRoleById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            userRoleDao.update(node);
            // 构造所有树TREECODE
            List<UserRole> list = userRoleDao.findSubNodes(sourceId);
            for (UserRole treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/
    
     /**[tree：树形结构使用]
      * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
        UserRole node = userRoleDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(userRoleDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        userRoleDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            UserRole node =  userRoleDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            userRoleDao.update(node);
        }
    }*/
}
