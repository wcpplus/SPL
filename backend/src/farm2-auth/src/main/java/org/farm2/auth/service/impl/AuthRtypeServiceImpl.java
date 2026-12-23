package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dao.AuthRoleRtypeDao;
import org.farm2.auth.domain.AuthRoleRtype;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.auth.dao.AuthRtypeDao;
import org.farm2.auth.domain.AuthRtype;
import org.farm2.auth.service.AuthRtypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色类别
 *
 * @author cbtg自动生成  2025-10-29 11:55:20
 */
@Service
@Slf4j
public class AuthRtypeServiceImpl implements AuthRtypeServiceInter {

    @Autowired
    private AuthRoleRtypeDao authRoleRtypeDao;
    @Autowired
    private AuthRtypeDao authRtypeDao;

    @Transactional
    @Override
    public AuthRtype insertAuthRtypeEntity(AuthRtype authRtype) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = authRtype.getSortcode();
        FarmDbFields.initInsertBean(authRtype, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(authRtype.getType(), "1", authRtype::setType);
        authRtypeDao.insert(authRtype);
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(authRtype.getId(), userSortcode);
        } else {
            // 未指定排序位：追加到末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(authRtype.getId(), authRtypeDao.findAll().size());
        }
        return authRtype;
    }

    @Transactional
    @Override
    public AuthRtype editAuthRtypeEntity(AuthRtype authRtype) {
        AuthRtype saveAuthRtype = getAuthRtypeById(authRtype.getId());
        FarmExceptionUtils.throwNullEx(saveAuthRtype, I18n.msg("角色类别不存在:?", authRtype.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveAuthRtype.getSortcode(), authRtype.getSortcode());
        saveAuthRtype.setId(authRtype.getId());
        saveAuthRtype.setCtime(authRtype.getCtime());
        saveAuthRtype.setEtime(authRtype.getEtime());
        saveAuthRtype.setEuserkey(authRtype.getEuserkey());
        saveAuthRtype.setCuserkey(authRtype.getCuserkey());
        saveAuthRtype.setState(authRtype.getState());
        saveAuthRtype.setNote(authRtype.getNote());
        saveAuthRtype.setName(authRtype.getName());
        saveAuthRtype.setSortcode(authRtype.getSortcode());

        FarmDbFields.initUpdateBean(saveAuthRtype, FarmUserContextLoader.getCurrentUser());
        authRtypeDao.update(saveAuthRtype);
        // sortcode 变化时按指定位置重排，避免排序重复
        if (needResort && authRtype.getSortcode() != null) {
            doSort(authRtype.getId(), authRtype.getSortcode());
        }
        return saveAuthRtype;
    }

    /**
     * 将指定记录插入到目标排序位（sort 从1开始），其余记录依次让位，全表从1开始重新编号，保证排序号不重号
     */
    private void doSort(String id, Integer sort) {
        List<AuthRtype> nodes = authRtypeDao.findAll();
        FarmSortUtils.doSort(nodes, id, sort, AuthRtype::getId, AuthRtype::getSortcode,
                AuthRtype::setSortcode, authRtypeDao::update);
    }

    @Transactional
    @Override
    public AuthRtype getAuthRtypeById(String id) {
        return authRtypeDao.findById(id);
    }

    @Override
    public List<AuthRtype> getAuthRtypes(DataQuery query) {
        return authRtypeDao.queryData(query.setCount(false)).getData(AuthRtype.class);
    }


    @Transactional
    @Override
    public DataResult searchAuthRtype(DataQuery query) {
        DataResult result = authRtypeDao.queryData(query);
        return result;
    }

    @Override
    public int getAuthRtypeNum(DataQuery query) {
        return authRtypeDao.countData(query);
    }


    @Transactional
    @Override
    public void delAuthRtype(String id) {
        /*[tree：树形结构使用]
        if ( authRtypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        //删除类别与角色的绑定（否则角色上的类别数量虚高，且残留脏数据）
        authRoleRtypeDao.delete(DBRule.getInstance("RTYPEID", id, "=").getRules());
        authRtypeDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return authRtypeDao.countData(query);
    }

    @Override
    public Set<String> getRoleIds(String ptypeId, int num) {
        List<AuthRoleRtype> tagCategorys = authRoleRtypeDao.queryData(DataQuery.getInstance().setPageSize(num).addRule(new DBRule("RTYPEID", ptypeId, "=")).setCount(false)).getData(AuthRoleRtype.class);
        return tagCategorys.stream().map(node -> node.getRoleid()).collect(Collectors.toSet());
    }

    @Override
    public Integer getRtypeNum(String roleId) {
        return authRoleRtypeDao.countData(DataQuery.getInstance().addRule(new DBRule("ROLEID", roleId, "=")));
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            AuthRtype node = getAuthRtypeById(sourceId);
            if (!"NONE".equals(targetId)) {
                AuthRtype target = getAuthRtypeById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            authRtypeDao.update(node);
            // 构造所有树TREECODE
            List<AuthRtype> list = authRtypeDao.findSubNodes(sourceId);
            for (AuthRtype treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    AuthRtype node = authRtypeDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(authRtypeDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    authRtypeDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            AuthRtype node =  authRtypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            authRtypeDao.update(node);
        }
    }*/
}
