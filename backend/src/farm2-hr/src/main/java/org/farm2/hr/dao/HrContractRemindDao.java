package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.hr.domain.HrContractRemind;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 合同到期提醒队列
 *
 * @author farm2-hr
 */
@Repository
public class HrContractRemindDao extends SuperDao {
    @Autowired
    private HrContractRemindMapper hrContractRemindMapper;
    private static String TABLE_NAME = "HR_CONTRACT_REMIND";
    private static String PRIMARY_KEY = "ID";

    public HrContractRemind findById(String id) {
        return hrContractRemindMapper.findById(TABLE_NAME, id);
    }

    public void insert(HrContractRemind entity) {
        insert(hrContractRemindMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 认领：0→1（多服务器互斥；0=他人已认领/行非待发态） */
    public int claim(String id) {
        return hrContractRemindMapper.claim(TABLE_NAME, id, FarmTimeTool.getTimeDate14(), currentUser());
    }

    /** 取消待发：0→9（合同解除/删除；已发行不撤回） */
    public int cancelPending(String contractid) {
        return hrContractRemindMapper.cancelPending(TABLE_NAME, contractid, FarmTimeTool.getTimeDate14(), currentUser());
    }

    /** 复活已取消：9→0（解除撤销；已发行不动） */
    public int reviveCancelled(String contractid) {
        return hrContractRemindMapper.reviveCancelled(TABLE_NAME, contractid, FarmTimeTool.getTimeDate14(), currentUser());
    }

    /** 按 (CONTRACTID, TIER) 锚查行（任何状态均算占位）；无行返回 null */
    public HrContractRemind findByContractAndTier(String contractid, String tier) {
        return hrContractRemindMapper.findByContractAndTier(TABLE_NAME, contractid, tier);
    }

    private static String currentUser() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return user == null ? "SYSTEM" : user.getLoginname();
    }
}
