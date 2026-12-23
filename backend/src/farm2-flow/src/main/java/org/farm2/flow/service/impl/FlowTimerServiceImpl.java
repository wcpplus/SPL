package org.farm2.flow.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.farm2.flow.service.FlowTimerServiceInter;
import org.farm2.flow.timer.FlowTimerConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定时等待认领：抢占 → 实例护栏 → 活动作业检查 → 留痕 → 入段作业，单事务原子完成。
 *
 * @author SPL
 */
@Service
public class FlowTimerServiceImpl implements FlowTimerServiceInter {
    private static final Logger log = LoggerFactory.getLogger(FlowTimerServiceImpl.class);

    @Autowired
    private FlowTimerDao timerDao;
    /** 支路护栏（令牌游标 CAS，v0.10.0） */
    @Autowired
    private org.farm2.flow.dao.FlowBranchDao branchDao;
    @Autowired
    private FlowInstanceDao instanceDao;
    @Autowired
    private FlowSegmentJobDao segmentJobDao;
    @Autowired
    private FlowRecordDao recordDao;
    @Autowired
    private FlowSegmentServiceInter segmentService;
    @Autowired
    private org.farm2.luser.dao.LocalUserDao localUserDao;

    @Override
    @Transactional
    public boolean claimAndEnqueue(FlowTimer due) {
        //1.抢占认领 0→1（多服务器/多扫描器只一行成功）
        if (timerDao.claim(due.getId()) == 0) {
            return false;
        }
        //2.读实例定驱动人：正式=SYSTEM（到期系统自动推进）；
        //   DEBUG 试运行=试运行人本人（STARTERKEY）——段作业 operatorkey 决定人工节点代位派单，
        //   若传 SYSTEM，到期后待办会派给 SYSTEM、试运行人点办理报"待办不属于您"（对齐 TESTACTION 先例）
        String opKey = FlowTimerConstants.SYSTEM_KEY;
        String opName = FlowTimerConstants.SYSTEM_NAME;
        FlowRuntimeInstance instance = instanceDao.findById(due.getInstanceid());
        if (instance != null && "1".equals(instance.getDebug())
                && instance.getStarterkey() != null && !instance.getStarterkey().isBlank()) {
            opKey = instance.getStarterkey();
            opName = resolveUserName(opKey);
        }
        //3.护栏（条件 UPDATE 同时持行锁）：主干=实例游标停留在 TIMER；
        //   支路=令牌游标停留在 TIMER（实例游标此时冻结在 fork）
        String be = due.getBranchedge() == null || due.getBranchedge().isBlank()
                ? "NONE" : due.getBranchedge();
        boolean guardOk;
        if ("NONE".equals(be)) {
            guardOk = instanceDao.casTouchForTimer(due.getInstanceid(), due.getNodeid());
        } else {
            guardOk = branchDao.casTouchBranch(
                    due.getInstanceid(), be, due.getNodeid()) == 1;
        }
        if (!guardOk) {
            timerDao.cancel(due.getId());//1→9：实例已停/游标已离开
            return false;
        }
        //4.无活动段作业不变量（理论不可达；违反则释放认领等下轮，绝不重复入队）。
        //   支路按支路身份查（兄弟支路作业不算冲突），主干按实例查最新一条
        boolean hasActive;
        if ("NONE".equals(be)) {
            FlowSegmentJob latest = segmentJobDao.findLatestByInstance(due.getInstanceid());
            hasActive = latest != null
                    && ("0".equals(latest.getState()) || "1".equals(latest.getState()));
        } else {
            hasActive = !segmentJobDao.findActiveByInstanceAndBranch(
                    due.getInstanceid(), be).isEmpty();
        }
        if (hasActive) {
            log.warn("定时认领时存在活动段作业，释放认领等下轮: instance={} branch={}",
                    due.getInstanceid(), be);
            timerDao.releaseClaim(due.getId());
            return false;
        }
        //5.到期留痕（TIMER）
        FlowRuntimeRecord record = new FlowRuntimeRecord();
        record.setInstanceid(due.getInstanceid());
        record.setAction(FlowRecordAction.TIMER);
        record.setFromnodeid(due.getNodeid());
        record.setTonodeid(null);
        record.setEdgeid("NONE");
        record.setOperatorkey(opKey);
        record.setComment("定时等待到期，自动继续推进");
        FarmDbFields.initInsertBean(record, FarmUserContextLoader.getCurrentUser());
        recordDao.insert(record);

        //6.入新段作业（同事务插 STATE=0；afterCommit 才投递，回滚则不投递），透传支路身份
        segmentService.enqueue(due.getInstanceid(), FlowTimerConstants.TRIGGER_TIMER,
                due.getNodeid(), opKey, opName, "NONE", be);
        return true;
    }

    /** 登录名 → 姓名（查不到回退登录名；试运行驱动人姓名用） */
    private String resolveUserName(String loginname) {
        try {
            org.farm2.tools.db.DataResult result = localUserDao.queryData(
                    org.farm2.tools.db.DataQuery.getInstance()
                            .addRule(new org.farm2.tools.db.commons.DBRule(
                                    "LOGINNAME", loginname, "="))
                            .setCount(false));
            for (org.farm2.luser.domain.LocalUser u : result.getData(
                    org.farm2.luser.domain.LocalUser.class)) {
                if (u.getName() != null && !u.getName().isBlank()) {
                    return u.getName();
                }
            }
        } catch (Exception e) {
            log.warn("试运行驱动人姓名解析失败，回退登录名: {} {}", loginname, e.getMessage());
        }
        return loginname;
    }
}
