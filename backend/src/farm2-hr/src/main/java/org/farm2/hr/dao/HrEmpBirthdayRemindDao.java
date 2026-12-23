package org.farm2.hr.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.domain.HrEmpBirthdayRemind;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 员工生日提醒队列
 *
 * @author farm2-hr
 */
@Repository
public class HrEmpBirthdayRemindDao extends SuperDao {
    @Autowired
    private HrEmpBirthdayRemindMapper hrEmpBirthdayRemindMapper;
    private static String TABLE_NAME = "HR_EMP_BIRTHDAY_REMIND";
    private static String PRIMARY_KEY = "ID";

    public void insert(HrEmpBirthdayRemind entity) {
        insert(hrEmpBirthdayRemindMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 认领：0→1（多服务器互斥；0=他人已认领/行非待发态） */
    public int claim(String id) {
        return hrEmpBirthdayRemindMapper.claim(TABLE_NAME, id, FarmTimeTool.getTimeDate14(), currentUser());
    }

    /** 按 (USERKEY, YEAR, TIER) 锚查行（任何状态均算占位）；无行返回 null */
    public HrEmpBirthdayRemind findByUserYearTier(String userkey, String year, String tier) {
        return hrEmpBirthdayRemindMapper.findByUserYearTier(TABLE_NAME, userkey, year, tier);
    }

    private static String currentUser() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return user == null ? "SYSTEM" : user.getLoginname();
    }
}
