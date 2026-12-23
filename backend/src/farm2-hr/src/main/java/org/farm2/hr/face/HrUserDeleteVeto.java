package org.farm2.hr.face;

import org.farm2.auth.face.LocalUserDeleteVeto;
import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dao.HrEmpManagerDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 账号删除 HR 校验：用户仍存在任一 HR 业务数据（生命周期/任职/汇报）时拒绝删除账号。
 * 否则逻辑删除改名后 HR 台账成为孤儿，且将来同名新账号会"附身"旧数据。
 *
 * @author SPL
 */
@Component
public class HrUserDeleteVeto implements LocalUserDeleteVeto {

    @Autowired
    private HrEmpLifecycleDao hrEmpLifecycleDao;
    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private HrEmpManagerDao hrEmpManagerDao;

    @Override
    public String vetoDelete(String loginname) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("USERKEY", loginname, "="));
        if (hrEmpLifecycleDao.countData(query) > 0
                || hrEmpPositionDao.countData(query) > 0
                || hrEmpManagerDao.countData(query) > 0) {
            return "该用户存在HR业务数据（任职/汇报/生命周期），请先使用顶部「删除清理→清理HR数据」清理后再删除账号";
        }
        return null;
    }
}
