package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.archive.PerfAuditCycleResolver;
import org.farm2.perf.dao.PerfAuditDao;
import org.farm2.perf.domain.PerfAudit;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 统一审计日志
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfAuditServiceImpl implements PerfAuditServiceInter {

    @Autowired
    private PerfAuditDao perfAuditDao;
    @Autowired
    private org.farm2.perf.archive.PerfAuditCycleResolver auditCycleResolver;

    @Override
    public PerfAudit append(String objtype, String objid, String action,
                            Map<String, Object> before, Map<String, Object> after, String reason) {
        PerfAudit entity = new PerfAudit();
        entity.setObjtype(objtype);
        entity.setObjid(objid);
        entity.setAction(action);
        entity.setBeforeval(before == null || before.isEmpty() ? null : FarmJsons.toJson(before));
        entity.setAfterval(after == null || after.isEmpty() ? null : FarmJsons.toJson(after));
        entity.setReason(reason);
        entity.setOptime(FarmTimeTool.getTimeDate14());
        entity.setCycleid(auditCycleResolver.resolve(objtype, objid));
        //业务意义操作人=当前登录人（代录场景由调用方另行扩展）；骨架 CUSERKEY=实际登录人，职责分离
        FarmUserContext currentUser = FarmUserContextLoader.getCurrentUser();
        if (currentUser != null) {
            entity.setOperkey(currentUser.getLoginname());
            entity.setOpername(currentUser.getName());
        }
        //审计字段自动填充（含 CUSERNAME 冗余）
        FarmDbFields.initInsertBean(entity, currentUser);
        perfAuditDao.insert(entity);
        return entity;
    }

    @Override
    public DataResult searchByObj(String objtype, String objid) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("OBJTYPE", objtype, "="))
                .addRule(new DBRule("OBJID", objid, "="))
                .addSort(new DBSort("OPTIME", DBSort.SORT_TYPE.DESC));
        return perfAuditDao.queryData(query);
    }

    @Override
    public int deleteCycleScopedAudits(String cycleId) {
        return perfAuditDao.deleteCycleScoped(cycleId);
    }
}
