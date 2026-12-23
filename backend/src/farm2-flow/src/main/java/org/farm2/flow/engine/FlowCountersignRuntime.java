package org.farm2.flow.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowMiBatchDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.domain.FlowMiBatch;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeAction;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 节点会签运行时支撑（v0.11.0）：把批次行开启/收口协议、票批计数等会签专属逻辑
 * 收敛于此，避免 FlowEngine 与 FlowTaskServiceImpl 随会签特性膨胀（对标
 * {@link FlowParallelRuntime} 的收敛模式）。
 *
 * <p>并发正确性以 {@link FlowMiBatchDao} 批次行 {@code FOR UPDATE} 为串行化点：
 * beginVote 锁批次行（closed 拒收）+ 锁本批票（当前读）；收口 = 聚合变量 +
 * 作废剩余票 + 批次行 0→1 + 一次 enqueue。不依赖 REPEATABLE-READ 事务快照
 * （普通 COUNT 读旧快照曾致漏收口/双重收口）。
 *
 * @author SPL
 */
@Component
public class FlowCountersignRuntime {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final FlowMiBatchDao miBatchDao;
    private final FlowTaskDao taskDao;
    private final FlowVariableDao variableDao;
    private final FlowConditionEvaluator conditionEvaluator;
    private final FlowSegmentServiceInter segmentService;
    /** v0.18.0 SLA：短路收口作废剩余票时联动作废其待发预警 */
    private final org.farm2.flow.dao.FlowTaskWarnDao taskWarnDao;

    public FlowCountersignRuntime(FlowMiBatchDao miBatchDao,
                                  FlowTaskDao taskDao,
                                  FlowVariableDao variableDao,
                                  FlowConditionEvaluator conditionEvaluator,
                                  //@Lazy 破启动期循环：Runtime→SegmentService→Worker→Engine→Runtime
                                  @Lazy FlowSegmentServiceInter segmentService,
                                  org.farm2.flow.dao.FlowTaskWarnDao taskWarnDao) {
        this.miBatchDao = miBatchDao;
        this.taskDao = taskDao;
        this.variableDao = variableDao;
        this.conditionEvaluator = conditionEvaluator;
        this.segmentService = segmentService;
        this.taskWarnDao = taskWarnDao;
    }

    /**
     * 开启会签批次（派单 FINISH 事务内调用）：生成 MIKEY + 插 open 批次行，返回 MIKEY。
     * 本批所有任务行（含转交/追加派生行）携带该 MIKEY。
     */
    public String openBatch(FlowRuntimeInstance instance, String nodeId) {
        String mikey = FarmUUID.getUUID32();
        FlowMiBatch batch = new FlowMiBatch();
        batch.setInstanceid(instance.getId());
        batch.setNodeid(nodeId);
        batch.setMikey(mikey);
        batch.setState("0");//open
        org.farm2.base.db.FarmDbFields.initInsertBean(batch,
                FarmUserContextLoader.getCurrentUser());
        miBatchDao.insert(batch);
        return mikey;
    }

    /** beginVote 票批视图（ServiceImpl 不透明持有，assessAndClose 时传回） */
    public record CsVoteView(FlowMiBatch batch, List<FlowRuntimeTask> tasks) {}

    /**
     * 协议第一步：锁批次行 + 锁本批全部任务行。
     * 批次已收口（STATE=1）→ 抛"会签已收口"；批次缺失同样抛错（本人票不动：
     * 本方法在任务行 CAS 之前调用）。
     */
    public CsVoteView beginVote(String instanceId, String mikey) {
        FlowMiBatch batch = miBatchDao.lockByMikey(mikey);
        if (batch == null) {
            throw new RuntimeException("会签批次不存在，请刷新待办列表");
        }
        if ("1".equals(batch.getState())) {
            throw new RuntimeException("会签已收口，请刷新待办列表");
        }
        return new CsVoteView(batch, taskDao.lockByMikey(instanceId, mikey));
    }

    /**
     * 计数 + 完成条件评估；非 CONTINUE 时同调用事务执行收口动作
     * （节点总决策/聚合变量/votesJson + 作废剩余票 + 批次行关闭 + 一次 enqueue）。
     *
     * @param ownTask     本次办理任务（提供 MIKEY/支路身份）
     * @param actionValue 本次按钮 value
     */
    public CsVoteAssessment.Result assessAndClose(FlowRuntimeInstance instance,
                                                  FlowGraphNode node, CsVoteView view,
                                                  FlowRuntimeTask ownTask,
                                                  String actionValue) {
        var paras = node.getParas();
        String mode = paras.getCsMode() == null || paras.getCsMode().isBlank()
                ? CsVoteAssessment.VETO : paras.getCsMode().trim();

        //按钮 value → 投票归类
        Map<String, String> decisionVote = new HashMap<>();
        if (paras.getActions() != null) {
            for (NodeAction a : paras.getActions()) {
                if (a.getValue() != null && a.getVote() != null) {
                    decisionVote.put(a.getValue(), a.getVote());
                }
            }
        }

        CsVoteAssessment.Counts c = CsVoteAssessment.count(view.tasks(),
                ownTask.getId(), actionValue, decisionVote);
        //比例仅 RATIO 模式需要（急切解析会让其余模式因空值误抛"比例非法"——冒烟缺陷）
        long ratio = CsVoteAssessment.RATIO.equals(mode)
                ? parseRatio(paras.getCsRatio()) : 0L;
        CsVoteAssessment.Result result = CsVoteAssessment.assess(mode, ratio, c,
                paras.getCsPassExpr(), paras.getCsRejectExpr(), conditionEvaluator);
        if (result.outcome() == CsVoteAssessment.Outcome.CONTINUE) {
            return result;
        }
        close(instance, node, view, ownTask, actionValue, c,
                result.outcome() == CsVoteAssessment.Outcome.PASS);
        return result;
    }

    /** 收口：聚合变量 + 作废剩余票 + 批次行 0→1 + 一次 enqueue（同一事务） */
    private void close(FlowRuntimeInstance instance, FlowGraphNode node, CsVoteView view,
                       FlowRuntimeTask ownTask, String actionValue,
                       CsVoteAssessment.Counts c, boolean pass) {
        String mikey = view.batch().getMikey();
        String prefix = "countersign." + node.getId() + "." + mikey + ".";

        List<FlowRuntimeVariable> agg = new ArrayList<>();
        //节点总决策（后续条件边据此选路）
        agg.add(aggVar("node." + node.getId() + ".result", "S", pass ? "1" : "2"));
        //免 mikey 稳定键：供连线条件按票数分流（mikey 键设计期无法引用；仅会签节点写入）
        agg.add(aggVar("node." + node.getId() + ".csTotal", "N", Long.toString(c.total())));
        agg.add(aggVar("node." + node.getId() + ".csApproveCount", "N", Long.toString(c.approve)));
        agg.add(aggVar("node." + node.getId() + ".csRejectCount", "N", Long.toString(c.reject)));
        agg.add(aggVar(prefix + "total", "N", Long.toString(c.total())));
        agg.add(aggVar(prefix + "approveCount", "N", Long.toString(c.approve)));
        agg.add(aggVar(prefix + "rejectCount", "N", Long.toString(c.reject)));
        agg.add(aggVar(prefix + "votesJson", "S",
                buildVotesJson(view, ownTask.getId(), actionValue)));
        variableDao.upsert(instance.getId(), agg);

        //作废本批剩余待办（SHORT_CIRCUIT；pending=0 时 0 行）
        taskDao.voidByMikey(instance.getId(), mikey,
                org.farm2.flow.dao.FlowTaskMapper.VOID_REASON_SHORT_CIRCUIT);
        //v0.18.0 SLA：被作废剩余票的待发预警一并作废（审查修复 M2：节点同时刻仅一个在批，
        //按实例+节点维度清理即本批剩余票；0=待发语义不残留僵尸行）
        taskWarnDao.cancelPendingByInstanceNode(instance.getId(), node.getId());
        //批次行 0→1 CAS：必须 1 行（0 行=并发破损，抛错回滚全部收口动作）
        if (miBatchDao.closeByMikey(mikey) != 1) {
            throw new IllegalStateException("会签批次收口失败（状态非 open）：" + mikey);
        }

        //一次 enqueue（透传支路身份）；afterCommit 投递
        String be = ownTask.getBranchedge() == null
                ? "NONE" : ownTask.getBranchedge();
        var user = FarmUserContextLoader.getCurrentUser();
        segmentService.enqueue(instance.getId(), "COMPLETE", node.getId(),
                user.getLoginname(), user.getName(), "NONE", be);
    }

    /** 投票快照 JSON（已办/转交离开票；本人按本次新态） */
    private String buildVotesJson(CsVoteView view, String ownTaskId, String actionValue) {
        List<Map<String, String>> votes = new ArrayList<>();
        String now = org.farm2.tools.time.FarmTimeTool.getTimeDate14();
        for (FlowRuntimeTask t : view.tasks()) {
            boolean isOwn = t.getId().equals(ownTaskId);
            String state = isOwn ? "2" : t.getState();
            if (!"2".equals(state)) {
                continue;//仅离开票（办理/转交）入快照
            }
            Map<String, String> v = new LinkedHashMap<>();
            v.put("assigneekey", t.getAssigneekey());
            v.put("decision", isOwn ? actionValue : t.getDecision());
            v.put("donetime", isOwn ? now : t.getDonetime());
            votes.add(v);
        }
        try {
            return MAPPER.writeValueAsString(votes);
        } catch (Exception e) {
            throw new RuntimeException("投票快照构造失败", e);
        }
    }

    private FlowRuntimeVariable aggVar(String key, String vtype, String vvalue) {
        FlowRuntimeVariable v = new FlowRuntimeVariable();
        v.setVkey(key);
        v.setVtype(vtype);
        v.setVvalue(vvalue);
        return v;
    }

    private long parseRatio(String ratio) {
        long r;
        try {
            r = Long.parseLong(ratio == null ? "" : ratio.trim());
        } catch (NumberFormatException e) {
            //发布校验已拦 RATIO 比例非法；运行时到此=口径破损
            throw new RuntimeException("会签 RATIO 比例非法：" + ratio);
        }
        if (r < 1 || r > 100) {
            throw new RuntimeException("会签 RATIO 比例非法：" + ratio);
        }
        return r;
    }
}
