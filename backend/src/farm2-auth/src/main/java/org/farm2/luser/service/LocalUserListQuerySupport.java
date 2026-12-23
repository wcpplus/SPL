package org.farm2.luser.service;

import org.apache.commons.lang3.StringUtils;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 用户列表查询的共享规则装配：系统用户管理与 HR 员工管理共源，规则预处理必须一致，禁止各页复制。
 * <p>
 * 装配内容（与原 LocalUserController.queryAll 内联逻辑等价）：
 * 1. STATE：默认排除逻辑删除（STATE='9'）；
 * 2. ORGID：机构树节点 → TREECODE 前缀匹配（含本机构及全部子孙），NONE/空 = 全部；
 * 3. default：简单关键字框 → 姓名/登录名双侧模糊；
 * 4. 默认排序 LOGINNAME DESC。
 * <p>
 * 不含：ROLEID 转换（仅用户管理的选择器使用）、HR 富化、缓存清理——这些留在各自调用方。
 */
@Component
public class LocalUserListQuerySupport {

    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    /**
     * @param dataQuery            待装配查询
     * @param forceExcludeDeleted  true=无条件强制排除 STATE='9'（员工管理等业务名册，构造请求也不能查删除账号）；
     *                             false=保持用户管理现状，仅在未显式传 STATE 规则时补排除
     */
    public void configure(DataQuery dataQuery, boolean forceExcludeDeleted) {
        configureState(dataQuery, forceExcludeDeleted);
        configureOrg(dataQuery);
        dataQuery.addDefaultSort(new DBSort("LOGINNAME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", " and (A.NAME like ?  or LOGINNAME like ?)", FarmDbLikeModel.ALL);
    }

    private void configureState(DataQuery dataQuery, boolean forceExcludeDeleted) {
        String stateRuleVal = (String) dataQuery.getRuleValue("A.STATE");
        if (forceExcludeDeleted) {
            // 无条件排除删除账号：先移除调用方可能传入的任何 STATE 规则（含显式 ='9'）
            dataQuery.removeRule("A.STATE");
            dataQuery.addRule(new DBRule("A.STATE", "9", "!="));
        } else if (StringUtils.isBlank(stateRuleVal)) {
            dataQuery.addRule(new DBRule("A.STATE", "9", "!="));
        }
    }

    private void configureOrg(DataQuery dataQuery) {
        String orgid = (String) dataQuery.getRuleValue("ORGID");
        if ("NONE".equals(orgid) || orgid == null) {
            dataQuery.removeRule("ORGID");
            return;
        }
        LocalOrg org = localOrgServiceImpl.getLocalOrgById(orgid);
        dataQuery.removeRule("ORGID");
        // 物化路径：本机构 treecode 前缀匹配圈定本机构及全部子孙
        dataQuery.addRule(new SqlRule(" and (TREECODE like ?)", org.getTreecode() + "%"));
    }
}
