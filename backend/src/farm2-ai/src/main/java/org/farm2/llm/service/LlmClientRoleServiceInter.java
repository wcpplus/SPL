package org.farm2.llm.service;

import org.farm2.llm.domain.LlmClientRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 模型角色
 *
 * @author cbtg自动生成  2025-3-5 11:20:07
 */
public interface LlmClientRoleServiceInter {

    public LlmClientRole insertLlmClientRoleEntity(LlmClientRole llmClientRole);

    public LlmClientRole editLlmClientRoleEntity(LlmClientRole llmClientRole);

    public void delLlmClientRole(String id);

    public LlmClientRole getLlmClientRoleById(String id);

    public List<LlmClientRole> getLlmClientRoles(DataQuery query);

    public DataResult searchLlmClientRole(DataQuery query);

    public int getLlmClientRoleNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 获取模型绑定的角色名称
     *
     * @param clientid
     * @return
     */
    public String getClientRoleTitles(String clientid);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
