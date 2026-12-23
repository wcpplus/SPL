package org.farm2.flow.taskwarn;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowTaskWarnDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowTaskWarn;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * 人工任务预警（v0.18.0 SLA）：排队（派发事务内预算落库）+ 认领发射（扫描器驱动）。
 * 通知对象全由 emsg 事件消息规则配置（见 docs/2-开发指南/开发规范/SPL事件与消息开发规范.md），引擎不内置接收人。
 *
 * @author SPL
 */
@Service
@Slf4j
public class FlowTaskWarnServiceImpl implements FlowTaskWarnServiceInter {

    @Autowired
    private FlowTaskWarnDao warnDao;
    @Autowired
    private FlowTaskDao taskDao;
    @Autowired
    private FlowInstanceDao instanceDao;
    @Autowired
    private FlowDefineDao defineDao;
    @Autowired
    private LocalUserDao localUserDao;

    @Override
    public void queueForNewTask(FlowRuntimeInstance instance, String nodeid, String nodeTitle,
                                NodeParas paras, FlowRuntimeTask task) {
        if (paras == null) {
            return;
        }
        double warn = hours(paras.getWarnHours());
        double due = hours(paras.getDueHours());
        if (warn <= 0 && due <= 0) {
            return;
        }
        String ctime = task.getCtime();
        //超期时刻两档共用（WARN 行也带，事件参数 deadline 直接可用）；未配超期为 NONE
        String deadline = due > 0
                ? FlowTaskWarnCalc.plusSeconds(ctime, FlowTaskWarnCalc.hoursToSeconds(due)) : "NONE";
        if (warn > 0) {
            insertRow(instance, nodeid, nodeTitle, task, FlowTaskWarnConstants.TIER_WARN,
                    FlowTaskWarnCalc.plusSeconds(ctime, FlowTaskWarnCalc.hoursToSeconds(warn)),
                    deadline);
        }
        if (due > 0) {
            insertRow(instance, nodeid, nodeTitle, task, FlowTaskWarnConstants.TIER_DUE,
                    deadline, deadline);
        }
    }

    private void insertRow(FlowRuntimeInstance instance, String nodeid, String nodeTitle,
                           FlowRuntimeTask task, String tier, String firetime, String deadline) {
        FlowTaskWarn row = new FlowTaskWarn();
        row.setTaskkey(task.getId());
        row.setInstanceid(instance.getId());
        row.setNodeid(nodeid);
        row.setNodetitle(nodeTitle == null ? nodeid : nodeTitle);
        row.setAssigneekey(task.getAssigneekey());
        row.setTier(tier);
        row.setFiretime(firetime);
        row.setDeadline(deadline);
        row.setNote("派发排队，任务创建于" + task.getCtime());
        row.setState("0");
        FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
        warnDao.insert(row);
    }

    @Override
    public void cancelPendingByInstance(String instanceid) {
        warnDao.cancelPendingByInstance(instanceid);
    }

    @Transactional
    @Override
    public boolean claimAndFire(FlowTaskWarn row) {
        //1.抢占认领 0→1（多服务器/多扫描器只一行成功；已发档位 uk_task_tier 天然不重）
        if (warnDao.claim(row.getId()) == 0) {
            return false;
        }
        //2.护栏：认领到发射的窗口内任务可能已办结/实例可能已停（findDue 已过滤，此处兜底）
        FlowRuntimeTask task = taskDao.findById(row.getTaskkey());
        FlowRuntimeInstance instance = instanceDao.findById(row.getInstanceid());
        if (task == null || !"1".equals(task.getState())
                || instance == null || !"1".equals(instance.getState())) {
            warnDao.cancelClaimed(row.getId());//1→9：不补发
            return true;
        }
        //3.发事件（参数与 EventDefinitionRegistry 规格同版钉死；异常不影响已认领终态）
        try {
            emit(row, instance);
        } catch (Exception e) {
            log.warn("任务预警事件发布失败（已认领不补发）: warn={} {}",
                    row.getId(), e.getMessage());
        }
        return true;
    }

    private void emit(FlowTaskWarn row, FlowRuntimeInstance instance) {
        boolean dueTier = FlowTaskWarnConstants.TIER_DUE.equals(row.getTier());
        String assigneeName = resolveUserName(row.getAssigneekey());
        FlowDefine define = defineDao.findByKey(instance.getFlowkey());
        String flowName = define == null ? instance.getFlowkey() : define.getName();
        F2EActionT action = dueTier ? F2EActionT.DUE : F2EActionT.WARN;
        org.farm2.base.event.F2EventBuilder builder = Farm2Events
                .builder(F2EObjectT.FLOW_TASK, row.getTaskkey(), action)
                .subject(instance.getTitle())
                .content(dueTier
                        ? I18n.msg("任务【?】（?）已超期，请立即办理", instance.getTitle(), row.getNodetitle())
                        : I18n.msg("任务【?】（?）即将到期，请及时办理", instance.getTitle(), row.getNodetitle()))
                .text("task_id", row.getTaskkey())
                .text("instance_id", row.getInstanceid())
                .text("instance_title", instance.getTitle())
                .text("node_title", row.getNodetitle())
                .text("flow_key", instance.getFlowkey())
                .text("flow_name", flowName)
                .text("assignee", row.getAssigneekey())
                .text("assignee_name", assigneeName)
                .operatorLoginName(row.getAssigneekey());
        //超期时刻仅在实际配置了 dueHours 时携带（warn-only 档位无硬期限，参数少传合法）
        if (row.getDeadline() != null && !"NONE".equals(row.getDeadline())) {
            builder.date("deadline", row.getDeadline());
        }
        builder.emit();
    }

    private String resolveUserName(String loginname) {
        try {
            DataResult result = localUserDao.queryData(DataQuery.getInstance()
                    .addRule(new DBRule("LOGINNAME", loginname, "="))
                    .setCount(false));
            for (LocalUser user : result.getData(LocalUser.class)) {
                if (user.getName() != null && !user.getName().isBlank()) {
                    return user.getName();
                }
            }
        } catch (Exception e) {
            log.warn("办理人姓名解析失败: {} {}", loginname, e.getMessage());
        }
        return loginname;
    }

    private double hours(Double value) {
        return value == null ? 0d : value;
    }
}
