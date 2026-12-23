package org.farm2.llm.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.Role;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.llm.dao.LlmClientRoleDao;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domain.LlmClientRole;
import org.farm2.llm.service.LlmClientRoleServiceInter;
import org.farm2.llm.service.LlmClientServiceInter;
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
 * 模型角色
 *
 * @author cbtg自动生成  2025-3-5 11:20:07
 */
@Service
@Slf4j
public class LlmClientRoleServiceImpl implements LlmClientRoleServiceInter {
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private LlmClientRoleDao llmClientRoleDao;

    @Transactional
    @Override
    public LlmClientRole insertLlmClientRoleEntity(LlmClientRole llmClientRole) {
        for (String key : llmClientRole.getRolekey().split(",")) {
            LlmClient client = llmClientServiceImpl.getLlmClientById(llmClientRole.getClientid());
            Role role = roleServiceImpl.getRoleByKey(key);
            llmClientRoleDao.delete(DBRuleList.getInstance().add(new DBRule("CLIENTID", client.getId(), "=")).add(new DBRule("ROLEKEY", key, "=")).toList());
            if (role != null && client != null) {
                LlmClientRole clentRole = new LlmClientRole();
                clentRole.setClientid(client.getId());
                clentRole.setRolekey(key);
                clentRole.setRolename(role.getName());
                llmClientRoleDao.insert(clentRole);
                llmClientRole.setId(client.getId());
            }
        }
        return llmClientRole;
    }

    @Transactional
    @Override
    public LlmClientRole editLlmClientRoleEntity(LlmClientRole llmClientRole) {
        LlmClientRole saveLlmClientRole = getLlmClientRoleById(llmClientRole.getId());
        FarmExceptionUtils.throwNullEx(saveLlmClientRole, I18n.msg("模型角色不存在:?", llmClientRole.getId()));
        saveLlmClientRole.setId(llmClientRole.getId());
        saveLlmClientRole.setRolekey(llmClientRole.getRolekey());
        saveLlmClientRole.setRolename(llmClientRole.getRolename());
        saveLlmClientRole.setClientid(llmClientRole.getClientid());

        FarmDbFields.initUpdateBean(saveLlmClientRole, FarmUserContextLoader.getCurrentUser());
        llmClientRoleDao.update(saveLlmClientRole);
        return saveLlmClientRole;
    }

    @Transactional
    @Override
    public LlmClientRole getLlmClientRoleById(String id) {
        return llmClientRoleDao.findById(id);
    }

    @Override
    public List<LlmClientRole> getLlmClientRoles(DataQuery query) {
        return llmClientRoleDao.queryData(query.setCount(false)).getData(LlmClientRole.class);
    }

    @Transactional
    @Override
    public DataResult searchLlmClientRole(DataQuery query) {
        DataResult result = llmClientRoleDao.queryData(query);
        return result;
    }

    @Override
    public int getLlmClientRoleNum(DataQuery query) {
        return llmClientRoleDao.countData(query);
    }

    @Transactional
    @Override
    public void delLlmClientRole(String id) {
        /*[tree：树形结构使用]
        if ( llmClientRoleDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        llmClientRoleDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return llmClientRoleDao.countData(query);
    }

    @Override
    public String getClientRoleTitles(String clientid) {
        StringBuffer titles = new StringBuffer();
        for (LlmClientRole crole : llmClientRoleDao.find(DBRuleList.getInstance().add(new DBRule("CLIENTID", clientid, "=")).toList())) {
            titles.append(crole.getRolename()+" | ");
        }
        if (StringUtils.isBlank(titles.toString())) {
            titles.append("默认全部");
        }
        return titles.toString();
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            LlmClientRole node = getLlmClientRoleById(sourceId);
            if (!"NONE".equals(targetId)) {
                LlmClientRole target = getLlmClientRoleById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            llmClientRoleDao.update(node);
            // 构造所有树TREECODE
            List<LlmClientRole> list = llmClientRoleDao.findSubNodes(sourceId);
            for (LlmClientRole treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            LlmClientRole node =  llmClientRoleDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            llmClientRoleDao.update(node);
        }
    }*/
}
