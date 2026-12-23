package org.farm2.flow.engine;

import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowRuntimeRecord;
import org.farm2.flow.domain.FlowRuntimeTask;
import org.farm2.flow.domain.FlowAiSnapshot;
import org.farm2.flow.domain.FlowRuntimeVariable;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.flow.engine.model.ParallelBlock;
import org.farm2.flow.enums.FlowNodeType;
import org.farm2.flow.enums.FlowRecordAction;
import org.farm2.flow.face.AiAppRunFace;
import org.farm2.flow.face.AiNodeResult;
import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionRegistry;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.flow.segment.FlowSegmentConstants;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventParamSpec;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.tools.json.FarmJsons;
import org.farm2.flow.event.FlowEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.List;
import java.util.Map;

/**
 * 工作流推进引擎：以人工节点为界把流程切成"执行段"，非人工节点由后台 worker 异步推进。
 *
 * <p>段内逐节点走 ENTER→执行→FINISH 步协议（见 {@link FlowSegmentStepBoundary}）：
 * ENTER 落游标与作业进度并提交，慢调用（AI/动作）发生在两事务之间、不持连接，
 * FINISH 落变量/留痕/快照/派单并推进作业。作业租约被回收时更新 0 行随 FINISH 回滚，
 * 不产生重复效果。本引擎不自开 Controller；段事务由步边界开启。
 *
 * @author SPL
 */
@Component
public class FlowEngine {
    private static final Logger log = LoggerFactory.getLogger(FlowEngine.class);

    /** 段内最大步数（防环路烧资源） */
    private static final int MAX_FLOW_STEPS = 50;
    /** 单节点单次推进内最多重访次数（拒绝/退回循环的业务兜底） */
    private static final int MAX_NODE_REVISITS = 4;
    /** 动作失败原因上下文变量 key（后续节点/条件可引用） */
    private static final String SYS_LAST_ERROR_KEY = "sys.lastError";
    /** 无人分支边标记（人工节点解析不出执行人时走此边） */
    private static final String RESULT_NOASSIGNEE = "noassignee";
    /** 无待消费的短路/失败边 */
    private static final String EDGE_NONE = "NONE";

    private final FlowGraphLoader graphLoader;
    private final FlowDetailSpecFactory detailSpecFactory;
    private final FlowConditionEvaluator conditionEvaluator;
    private final FlowEnvBuilder envBuilder;
    private final FlowTitleRenderer titleRenderer;
    private final FlowAssigneeResolver assigneeResolver;
    private final FlowDefineDao defineDao;
    private final FlowVariableDao variableDao;
    private final FlowInstanceDao instanceDao;
    private final FlowTaskDao taskDao;
    private final FlowRecordDao recordDao;
    private final FlowVersionDao versionDao;
    private final FlowBizActionRegistry bizActionRegistry;
    /** 动作执行的事务隔离（REQUIRES_NEW）：动作失败只滚自身 */
    private final FlowBizActionTxRunner bizActionTxRunner;
    /** 动态字段 schema 提供者（动态映射解析的字段类型口径） */
    private final org.farm2.flow.node.FlowDynamicFieldRegistry dynamicFieldRegistry;
    /** 消息服务异常/缺席不阻断推进 */
    private final FlowEventPublisher flowEventPublisher;
    /** AI 能力 SPI（实现在 farm2-service）；缺席运行到 AI 节点按能力缺席置失败 */
    private final AiAppRunFace aiRunFace;
    /** JSON 容错档解析（节点覆盖 → farm 参数 → 默认） */
    private final AiToleranceResolver aiToleranceResolver;
    /** AI 调用边界（无外层事务时退化为直跑；保留 bean） */
    private final FlowAiCallTxBoundary aiCallBoundary;
    /** AI 节点整体超时（farm 参数 ai.node.timeout） */
    private final AiNodeTimeoutResolver aiNodeTimeoutResolver;
    /** AI 执行快照（成功/失败都写；实例详情懒拉回顾） */
    private final org.farm2.flow.dao.FlowAiSnapshotDao aiSnapshotDao;
    /** 自动推进作业表 */
    private final FlowSegmentJobDao segmentJobDao;
    /** 并行块运行时支撑（支路游标/fork 激活/arriveAtJoin，v0.10.0） */
    private final FlowParallelRuntime parallelRuntime;
    /** 会签运行时支撑（批次行开启/收口协议，v0.11.0） */
    private final FlowCountersignRuntime countersignRuntime;
    /** 定时等待队列 */
    private final org.farm2.flow.dao.FlowTimerDao flowTimerDao;
    /** TIMER 触发时间解析（渲染/校验/计算） */
    private final FlowTimerTriggerResolver timerTriggerResolver;
    /** 步协议事务边界（单测中 new 出退化为直跑） */
    private final FlowSegmentStepBoundary stepBoundary;
    /** 定时行到期即发事件（提交后立即认领，扫描器兜底；v0.10.0 联调优化） */
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    /** 附件归属注销（办结/异常时释放 FLOW_INSTANCE 归属） */
    private final FlowAttachmentService attachmentService;
    /** 人工任务预警排队（v0.18.0 SLA；派发事务内按节点时长预算落库；单测传 null 跳过） */
    private final org.farm2.flow.taskwarn.FlowTaskWarnServiceInter taskWarnService;

    @Autowired
    public FlowEngine(FlowGraphLoader graphLoader,
                      FlowDetailSpecFactory detailSpecFactory,
                      FlowConditionEvaluator conditionEvaluator,
                      FlowEnvBuilder envBuilder,
                      FlowTitleRenderer titleRenderer,
                      FlowAssigneeResolver assigneeResolver,
                      FlowDefineDao defineDao,
                      FlowVariableDao variableDao,
                      FlowInstanceDao instanceDao,
                      FlowTaskDao taskDao,
                      FlowRecordDao recordDao,
                      FlowVersionDao versionDao,
                      FlowBizActionRegistry bizActionRegistry,
                      FlowBizActionTxRunner bizActionTxRunner,
                      org.farm2.flow.node.FlowDynamicFieldRegistry dynamicFieldRegistry,
                      FlowEventPublisher flowEventPublisher,
                      @Autowired(required = false) AiAppRunFace aiRunFace,
                      AiToleranceResolver aiToleranceResolver,
                      FlowAiCallTxBoundary aiCallBoundary,
                      AiNodeTimeoutResolver aiNodeTimeoutResolver,
                      org.farm2.flow.dao.FlowAiSnapshotDao aiSnapshotDao,
                      FlowSegmentJobDao segmentJobDao,
                      FlowParallelRuntime parallelRuntime,
                      FlowCountersignRuntime countersignRuntime,
                      org.farm2.flow.dao.FlowTimerDao flowTimerDao,
                      FlowTimerTriggerResolver timerTriggerResolver,
                      FlowSegmentStepBoundary stepBoundary,
                      org.springframework.context.ApplicationEventPublisher eventPublisher,
                      FlowAttachmentService attachmentService,
                      @Autowired(required = false) org.farm2.flow.taskwarn.FlowTaskWarnServiceInter taskWarnService) {
        this.graphLoader = graphLoader;
        this.detailSpecFactory = detailSpecFactory;
        this.conditionEvaluator = conditionEvaluator;
        this.envBuilder = envBuilder;
        this.titleRenderer = titleRenderer;
        this.assigneeResolver = assigneeResolver;
        this.defineDao = defineDao;
        this.variableDao = variableDao;
        this.instanceDao = instanceDao;
        this.taskDao = taskDao;
        this.recordDao = recordDao;
        this.versionDao = versionDao;
        this.bizActionRegistry = bizActionRegistry;
        this.bizActionTxRunner = bizActionTxRunner;
        this.dynamicFieldRegistry = dynamicFieldRegistry;
        this.flowEventPublisher = flowEventPublisher;
        this.aiRunFace = aiRunFace;
        this.aiToleranceResolver = aiToleranceResolver;
        this.aiCallBoundary = aiCallBoundary;
        this.aiNodeTimeoutResolver = aiNodeTimeoutResolver;
        this.aiSnapshotDao = aiSnapshotDao;
        this.segmentJobDao = segmentJobDao;
        this.parallelRuntime = parallelRuntime;
        this.countersignRuntime = countersignRuntime;
        this.flowTimerDao = flowTimerDao;
        this.timerTriggerResolver = timerTriggerResolver;
        this.stepBoundary = stepBoundary;
        this.eventPublisher = eventPublisher;
        this.attachmentService = attachmentService;
        this.taskWarnService = taskWarnService;
    }

    // ================= 入口 =================

    /**
     * worker 执行一条已认领的自动推进作业。
     *
     * @return WAIT=到达人工节点（已派单，作业完成）；COMPLETE=办结；ERROR=确定性异常（作业失败）
     */
    public FlowEngineResult runSegment(FlowSegmentJob job) {
        FlowRuntimeInstance instance = instanceDao.findById(job.getInstanceid());
        if (instance == null) {
            return FlowEngineResult.ERROR;
        }
        //非运行态防御：实例可能在投递途中被停止/办结（闭合"停止 vs 入队"竞态窗口）
        if (!"1".equals(instance.getState())) {
            segmentJobDao.markFailed(job.getId(), FlowSegmentConstants.now14(),
                    job.getOperatorkey(), "实例已不在运行中（STATE=" + instance.getState() + "），作业终止");
            return FlowEngineResult.ERROR;
        }
        String operatorKey = job.getOperatorkey();
        LoadedContext ctx = loadContext(instance, operatorKey);
        if (ctx == null) {
            //loadContext 已将实例置异常；同步把作业置失败
            segmentJobDao.markFailed(job.getId(), FlowSegmentConstants.now14(), operatorKey,
                    "实例加载失败");
            return FlowEngineResult.ERROR;
        }
        SegmentDrive drive = new SegmentDrive(job, instance.getDebug());

        //崩溃重放：ATTEMPTNODE 非空=该节点 ENTER 已提交、FINISH 未提交，经 ATTEMPTEDGE 重新进入
        if (job.getAttemptnode() != null) {
            FlowGraphEdge reEdge = ctx.graph.edge(job.getAttemptedge());
            if (reEdge == null) {
                return abort(drive, instance, job.getBoundarynode(), job.getAttemptnode(),
                        operatorKey, "重放入边不存在：" + job.getAttemptedge(), null);
            }
            return runLoop(instance, ctx, operatorKey, drive, reEdge.getSource(), reEdge);
        }

        //零长支路（f→join 实线直连）：支路作业锚点即 join，首轮不选边、不 enterNode，
        //直接 arriveAtJoin
        String be = job.getBranchedge();
        if (be != null && !EDGE_NONE.equals(be)) {
            ParallelBlock branchBlock = parallelRuntime.blockOfEdge(ctx.graph, be);
            if (branchBlock != null && branchBlock.joinId().equals(job.getBoundarynode())) {
                return arriveAtJoin(drive, instance, branchBlock, operatorKey);
            }
        }

        //正常起步；FORWARDEDGE 非 NONE（TESTACTION 失败恢复 / 崩溃落在 FINISH 与下一 ENTER 之间）优先消费
        FlowGraphEdge forced = EDGE_NONE.equals(job.getForwardedge()) ? null
                : ctx.graph.edge(job.getForwardedge());
        if (!EDGE_NONE.equals(job.getForwardedge()) && forced == null) {
            return abort(drive, instance, job.getBoundarynode(), null,
                    operatorKey, "待消费连线不存在：" + job.getForwardedge(), null);
        }
        //起点=作业锚点（v0.10.0：支路作业锚定支路首节点/join，主干作业锚定边界节点；
        //不再读实例游标——支路推进期间实例游标冻结在 fork。四个存量入队点锚点==游标已逐一核实）
        return runLoop(instance, ctx, operatorKey, drive, job.getBoundarynode(), forced);
    }

    /**
     * 系统性重试/回收超限时由 worker/scanner 调用：置实例异常 + ERROR 留痕（作业由调用方置失败）。
     * 正式实例补发 ABORT 事件（本线程无事务，写入自动提交后直接入队）；试运行/实例已消失不发。
     */
    public void failInstanceForSegment(FlowSegmentJob job, String reason) {
        instanceDao.markError(job.getInstanceid());
        recordDao.insert(newRecord(job.getInstanceid(), FlowRecordAction.ERROR,
                null, null, job.getOperatorkey(), reason, EDGE_NONE));
        FlowRuntimeInstance instance = instanceDao.findById(job.getInstanceid());
        if (instance != null && !"1".equals(instance.getDebug())) {
            try {
                flowEventPublisher.aborted(instance, job.getOperatorkey(), null, null, reason);
            } catch (Exception e) {
                log.warn("流程异常终结事件发布异常: instance={} {}",
                        job.getInstanceid(), e.getMessage());
            }
        }
    }

    /**
     * 试运行决策落库（调用方 decideTestAction 事务内）：把决策对应的写入提交，返回下一步要消费的边。
     *
     * @return EDGE id=失败恢复走该边；NONE=成功/通过后正常选路；null=确定性致命（无失败边，实例已置异常）
     */
    public String applyTestDecision(FlowRuntimeInstance instance, TestActionDecision decision,
                                    String operatorKey, String bizNodeId) {
        LoadedContext ctx = loadContext(instance, operatorKey);
        if (ctx == null) {
            return null;
        }
        FlowGraphNode bizNode = ctx.graph.node(bizNodeId);
        if (bizNode == null || !FlowNodeType.BIZ_ACTION.equals(bizNode.getType())) {
            markErrorWithRecord(instance, bizNodeId, null, operatorKey,
                    "试运行决策恢复时当前节点不是业务动作节点:" + bizNodeId);
            return null;
        }
        NodeParas paras = bizNode.getParas();
        FlowBizActionHandler handler = paras == null ? null
                : bizActionRegistry.get(paras.getActionKey());
        if (handler == null) {
            markErrorWithRecord(instance, bizNodeId, null, operatorKey,
                    "业务动作节点「" + bizNode.getTitle() + "」未配置有效业务动作");
            return null;
        }

        switch (decision.getOutcome()) {
            case TestActionDecision.OUTCOME_FAIL -> {
                String reason = decision.getErrorReason();
                writeStringVar(instance, ctx.env, SYS_LAST_ERROR_KEY, reason);
                writeStringVar(instance, ctx.env, nodeErrorKey(bizNodeId), reason);
                FlowGraphEdge errorEdge = ctx.graph.outOf(bizNodeId).stream()
                        .filter(e -> "error".equals(e.getResult()))
                        .findFirst().orElse(null);
                if (errorEdge == null) {
                    markErrorWithRecord(instance, bizNodeId, null, operatorKey,
                            "业务动作失败且无失败分支：" + reason);
                    return null;
                }
                return errorEdge.getId();
            }
            case TestActionDecision.OUTCOME_SUCCESS -> {
                Map<String, Object> updates = coerceTestOutputs(handler, decision.getRawOutputs());
                applyContextUpdates(instance, ctx.env, updates);
                recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                        null, null, operatorKey,
                        "【试运行·模拟成功】" + (decision.getMessage() == null ? "" : decision.getMessage()),
                        EDGE_NONE));
                return EDGE_NONE;
            }
            default -> {
                recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                        null, null, operatorKey,
                        "【试运行·直接通过】不回写、不落业务数据", EDGE_NONE));
                return EDGE_NONE;
            }
        }
    }

    /** 加载版本/图/环境/流程名；版本缺失返回 null（已写失败态） */
    private LoadedContext loadContext(FlowRuntimeInstance instance, String operatorKey) {
        FlowVersion versionRow = versionDao.findById(instance.getVersionid());
        if (versionRow == null) {
            markErrorWithRecord(instance, null, null, operatorKey,
                    "实例锚定的版本已不存在:" + instance.getVersionid());
            return null;
        }
        FlowGraph graph = graphLoader.load(versionRow);
        Map<String, Object> env = envBuilder.build(
                variableDao.findValidByInstance(instance.getId()),
                detailSpecFactory.create(graph), operatorKey);
        FlowDefine define = defineDao.findById(versionRow.getDefineid());
        String flowName = define == null ? instance.getFlowkey() : define.getName();
        return new LoadedContext(versionRow, graph, env, flowName);
    }

    /** 一次推进已加载的上下文（版本/图/环境/流程名） */
    private record LoadedContext(FlowVersion version, FlowGraph graph,
                                 Map<String, Object> env, String flowName) {}

    // ================= 主循环 =================

    /** 段内驱动状态：作业（进度）+ 试运行标志 */
    private static final class SegmentDrive {
        private final FlowSegmentJob job;
        private final String testRunnerKey;

        private SegmentDrive(FlowSegmentJob job, String debug) {
            this.job = job;
            this.testRunnerKey = "1".equals(debug) ? job.getOperatorkey() : null;
        }
    }

    /**
     * 单节点处理结果（runLoop → processNode 协议）：terminal 非空=段已终止（WAIT/COMPLETE/ERROR）；
     * 否则本轮继续，routedEdge 非空=下一轮首轮强制消费（无人/失败边），null=正常选路。
     */
    private record NodeStep(FlowEngineResult terminal, FlowGraphEdge routedEdge) {
        static NodeStep terminal(FlowEngineResult result) {
            return new NodeStep(result, null);
        }

        static NodeStep proceed() {
            return new NodeStep(null, null);
        }

        static NodeStep proceed(FlowGraphEdge forcedEdge) {
            return new NodeStep(null, forcedEdge);
        }
    }

    /**
     * 节点出边求值结果（v0.10.0 routeFrom）：singleEdge=普通选路（含 null=无路可走）；
     * parallelEdges=本轮命中的实线（≥1 条即全部激活开支路，虚线全部忽略；允许仅 1 条命中）。
     */
    private record ForkRoute(FlowGraphEdge singleEdge, List<FlowGraphEdge> parallelEdges) {
        static ForkRoute single(FlowGraphEdge edge) {
            return new ForkRoute(edge, null);
        }

        static ForkRoute parallel(List<FlowGraphEdge> edges) {
            return new ForkRoute(null, edges);
        }
    }

    /**
     * 段主循环。
     *
     * @param startNodeId 起点节点；forcedEdge 非 null 时为该边来源节点
     * @param forcedEdge  非 null=第一轮直接消费（短路/重放），否则从起点 selectEdge
     */
    private FlowEngineResult runLoop(FlowRuntimeInstance instance,
                                     LoadedContext ctx,
                                     String operatorKey,
                                     SegmentDrive drive,
                                     String startNodeId,
                                     FlowGraphEdge forcedEdge) {
        FlowGraph graph = ctx.graph;
        Map<String, Object> env = ctx.env;
        String currentNodeId = startNodeId;
        Map<String, Integer> visitCounts = new HashMap<>();
        FlowGraphEdge routedEdge = forcedEdge;

        //支路身份（支路作业）：用于中途到 join 的 arriveAtJoin 判定
        String be = drive.job.getBranchedge();
        boolean branchJob = be != null && !EDGE_NONE.equals(be);
        ParallelBlock branchBlock = branchJob
                ? parallelRuntime.blockOfEdge(graph, be) : null;
        //首轮执行锚点节点自身的两类作业（锚点尚未执行，不能沿用"从锚点选路"惯例——
        //否则锚点节点被静默跳过）：
        // JOIN 作业——锚点=join（汇合续跑），先执行 join 自身再消费出边；
        // FORK 支路作业——锚点=支路首节点（fork 激活时尚未执行；联调修复：此前无此特判，
        // 支路首节点如 TIMER 会被跳过、不挂起直奔 join，表现为"该支路没走流程就结束了"）
        boolean joinJob = FlowParallelRuntime.TRIGGER_JOIN.equals(drive.job.getTriggertype());
        boolean forkBranchJob = branchJob
                && FlowParallelRuntime.TRIGGER_FORK.equals(drive.job.getTriggertype());
        FlowGraphNode anchorFirst = (joinJob || forkBranchJob) ? graph.node(startNodeId) : null;
        FlowGraphEdge anchorEdge = null;
        if (anchorFirst != null) {
            if (forkBranchJob) {
                //进入边=真实 fork 实线边（ATTEMPTEDGE/过边留痕用真实边 id，画布高亮正确）
                anchorEdge = graph.edge(be);
            }
            if (anchorEdge == null) {
                //JOIN 作业（合成自环边，id=NONE）或边查不到时的防御回退
                anchorEdge = new FlowGraphEdge(EDGE_NONE, anchorFirst.getId(),
                        anchorFirst.getId(), "", "");
            }
        }

        for (int step = 0; step < MAX_FLOW_STEPS; step++) {
            FlowGraphNode nextNode;
            FlowGraphEdge edge;
            if (step == 0 && anchorFirst != null) {
                //首轮：节点=锚点自身（JOIN=join 节点 / FORK 支路=支路首节点），跳过选边
                nextNode = anchorFirst;
                edge = anchorEdge;
            } else {
                //routedEdge（短路/失败/重放）优先绕过求值；否则 routeFrom 虚实分流
                if (routedEdge != null) {
                    edge = routedEdge;
                    routedEdge = null;
                } else {
                    ForkRoute route = routeFrom(graph, currentNodeId, env);
                    if (route.parallelEdges() != null) {
                        //实线命中：fork 激活（主作业 done + N token + N 支路作业）→ 段结束 WAIT
                        return activateFork(drive, instance, ctx,
                                currentNodeId, route.parallelEdges(), operatorKey);
                    }
                    edge = route.singleEdge();
                }
                if (edge == null) {
                    return abort(drive, instance, currentNodeId, null, operatorKey,
                            "节点「" + titleOf(graph, currentNodeId) + "」没有可走的连线", null);
                }
                //支路中途到 join：不做普通 ENTER，直接 arriveAtJoin
                if (branchBlock != null
                        && branchBlock.joinId().equals(edge.getTarget())) {
                    return arriveAtJoin(drive, instance, branchBlock, operatorKey);
                }
                nextNode = graph.node(edge.getTarget());
                if (nextNode == null) {
                    return abort(drive, instance, currentNodeId, edge.getTarget(), operatorKey,
                            "节点「" + titleOf(graph, currentNodeId) + "」连线目标节点不存在："
                                    + edge.getTarget(), null);
                }
            }
            int visits = visitCounts.merge(nextNode.getId(), 1, Integer::sum);
            if (visits > MAX_NODE_REVISITS) {
                return abort(drive, instance, currentNodeId, nextNode.getId(), operatorKey,
                        "节点「" + nextNode.getTitle() + "」单次推进内重访超 "
                                + MAX_NODE_REVISITS + " 次，疑似死循环", null);
            }

            //单节点处理（M2 重构提取）：终止信号直接返回，否则游标推进到该节点、按信号进入下一轮
            NodeStep nodeStep = processNode(instance, ctx, operatorKey, drive,
                    currentNodeId, edge, nextNode);
            if (nodeStep.terminal() != null) {
                return nodeStep.terminal();
            }
            currentNodeId = nextNode.getId();
            routedEdge = nodeStep.routedEdge();
        }
        return abort(drive, instance, currentNodeId, null, operatorKey,
                "单次推进超过 " + MAX_FLOW_STEPS + " 步，疑似死循环", null);
    }

    /**
     * 处理单个节点（ENTER→执行→FINISH 步协议；由 runLoop 在选边与访问计数后调用）。
     * 参数 currentNodeId=进入该节点之前的游标（留痕/abort 溯源用）；节点 ENTER 后失败路径
     * 需要新游标处直接以 nextNode.getId() 表达。
     */
    private NodeStep processNode(FlowRuntimeInstance instance,
                                 LoadedContext ctx,
                                 String operatorKey,
                                 SegmentDrive drive,
                                 String currentNodeId,
                                 FlowGraphEdge edge,
                                 FlowGraphNode nextNode) {
        FlowGraph graph = ctx.graph;
        Map<String, Object> env = ctx.env;
        switch (nextNode.getType()) {
                case FlowNodeType.USER_FORM -> {
                    UserFormStep prep = prepareUserForm(instance, nextNode, env, graph);
                    if (prep.fatalReason != null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, prep.fatalReason, null));
                    }
                    if (prep.skipEdge != null) {
                        //无执行人：ENTER→FINISH(过边留痕)→下一轮消费无人边
                        final String fromNode = currentNodeId;
                        int stepno = nextStepNo(drive);
                        enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                        finishNode(drive, operatorKey, prep.skipEdge.getId(), () ->
                                recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                        fromNode, nextNode.getId(), operatorKey,
                                        "无执行人，跳过该节点走无人分支", edge.getId())));
                        return NodeStep.proceed(prep.skipEdge);
                    }
                    //有人：ENTER→FINISH(派单 + 作业完成)；提交后通知
                    final String fromNode = currentNodeId;
                    NodeParas nodeParas = nextNode.getParas();
                    boolean isCountersign = nodeParas != null
                            && "1".equals(nodeParas.getCountersign());
                    //派单口径：会签试运行=真实人数 N 条全挂测试人（验证完成条件）；
                    //          非会签试运行=单条；正式=候选全量
                    final List<String> assignees;
                    if (isCountersign && drive.testRunnerKey != null) {
                        assignees = java.util.Collections.nCopies(
                                prep.assignees.size(), drive.testRunnerKey);
                    } else if (drive.testRunnerKey != null) {
                        assignees = List.of(drive.testRunnerKey);
                    } else {
                        assignees = prep.assignees;
                    }
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    //派单结果（与执行人对齐的任务ID，事件参数task_id用）
                    final java.util.List<String> insertedTaskIds = new java.util.ArrayList<>();
                    finishSegment(drive, operatorKey, () -> {
                        //过边留痕（实际进入该节点的连线）
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                fromNode, nextNode.getId(), operatorKey, null, edge.getId()));
                        //会签：本事务内开启批次（MIKEY+open 批次行）；非会签恒 NONE（显式置值）
                        final String mikey = isCountersign
                                ? countersignRuntime.openBatch(instance, nextNode.getId())
                                : "NONE";
                        for (String assignee : assignees) {
                            FlowRuntimeTask task = new FlowRuntimeTask();
                            task.setInstanceid(instance.getId());
                            task.setNodeid(nextNode.getId());
                            task.setTasktype("INPUT");
                            task.setAssigneekey(assignee);
                            task.setSourcetaskid("NONE");
                            FarmDbFields.initInsertBean(task, FarmUserContextLoader.getCurrentUser());
                            //支路身份继承本作业（支路任务=实线边 id；主干 NONE）
                            task.setBranchedge(drive.job.getBranchedge());
                            //会签批次键：同批共享；非会签 NONE
                            task.setMikey(mikey);
                            taskDao.insert(task);
                            insertedTaskIds.add(task.getId());
                            //v0.18.0 SLA：正式实例按节点 warn/due 时长排队预警（试运行不排；
                            //service 单测可空——旧测试构造不传时跳过，不排队不 NPE）
                            if (taskWarnService != null && drive.testRunnerKey == null) {
                                taskWarnService.queueForNewTask(instance, nextNode.getId(),
                                        nextNode.getTitle(), nodeParas, task);
                            }
                        }
                    });
                    //提交后发布人工待办事件（测试运行不发，避免测试数据刷通知）
                    if (drive.testRunnerKey == null) {
                        for (int i = 0; i < assignees.size(); i++) {
                            try {
                                flowEventPublisher.todo(instance, nextNode.getTitle(), assignees.get(i),
                                        FlowEventPublisher.SOURCE_NEW, insertedTaskIds.get(i));
                            } catch (Exception e) {
                                //发布器契约不抛异常，此处兜底保证事件侧故障永不阻断办理
                                log.warn("人工待办事件发布异常，不阻断办理: assignee={} {}",
                                        assignees.get(i), e.getMessage());
                            }
                        }
                    }
                    return NodeStep.terminal(FlowEngineResult.WAIT);
                }
                case FlowNodeType.END -> {
                    final String fromNode = currentNodeId;
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    String resultText = nextNode.getParas() == null ? null
                            : titleRenderer.render(nextNode.getParas().getResultTemplate(), env);
                    finishSegment(drive, operatorKey, () -> {
                        instanceDao.complete(instance.getId(), resultText);
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.COMPLETE,
                                fromNode, nextNode.getId(), operatorKey, null, edge.getId()));
                        //注销流程附件归属：被业务动作接手的保留，其余翻回临时态并清预览
                        attachmentService.releaseByInstance(instance.getId());
                    });
                    //办结后发布完结事件（试运行不发），通知由事件消息规则触发
                    if (drive.testRunnerKey == null) {
                        try {
                            flowEventPublisher.finished(instance, operatorKey, resultText);
                        } catch (Exception e) {
                            //发布器契约不抛异常，兜底保证事件侧故障不影响办结结果
                            log.warn("流程完结事件发布异常: instance={} {}",
                                    instance.getId(), e.getMessage());
                        }
                    }
                    return NodeStep.terminal(FlowEngineResult.COMPLETE);
                }
                case FlowNodeType.BIZ_ACTION -> {
                    //试运行：到达即暂停（段结束），决策后另入 TESTACTION 作业
                    if (drive.testRunnerKey != null) {
                        final String fromNode = currentNodeId;
                        int stepno = nextStepNo(drive);
                        enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                        finishSegment(drive, operatorKey, () ->
                                recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                        fromNode, nextNode.getId(), operatorKey,
                                        "试运行到达业务动作，等待指示", edge.getId())));
                        return NodeStep.terminal(FlowEngineResult.WAIT);
                    }
                    BizConfig config = prepareBizConfig(nextNode);
                    if (config.fatalReason != null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, config.fatalReason, null));
                    }
                    Map<String, Object> params = assembleBizParams(config.handler,
                            config.paras.getParamMap(), env, fatal -> config.fatalReason = fatal);
                    if (config.fatalReason != null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, config.fatalReason, null));
                    }
                    List<org.farm2.flow.node.FlowDynamicArg> dynamicArgs =
                            resolveDynamicArgs(config.handler, config.paras, env,
                                    fatal -> config.fatalReason = fatal);
                    if (config.fatalReason != null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, config.fatalReason, null));
                    }
                    final String fromNode = currentNodeId;
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    currentNodeId = nextNode.getId();

                    FlowBizActionResult result;
                    try {
                        result = bizActionTxRunner.execute(config.handler, new FlowBizActionContext(
                                instance.getId(), instance.getFlowkey(), operatorKey, params,
                                drive.job.getId() + ":" + stepno, dynamicArgs));
                    } catch (Throwable e) {
                        String reason = reasonOf(e);
                        log.warn("业务动作执行失败: instance={} action={} {}",
                                instance.getId(), config.handler.getActionKey(), reason);
                        FlowGraphEdge errorEdge = firstEdge(graph, nextNode.getId(), "error");
                        if (errorEdge == null) {
                            return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                    operatorKey, "业务动作失败且无失败分支：" + reason,
                                    () -> writeNodeErrorVars(instance, env, nextNode, reason)));
                        }
                        finishNode(drive, operatorKey, errorEdge.getId(), () -> {
                            writeNodeErrorVars(instance, env, nextNode, reason);
                            recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                    fromNode, nextNode.getId(), operatorKey,
                                    "业务动作执行失败：" + reason, edge.getId()));
                        });
                        return NodeStep.proceed(errorEdge);
                    }
                    if (result == null || !result.isSuccess()) {
                        String reason = "动作未返回成功结果";
                        FlowGraphEdge errorEdge = firstEdge(graph, nextNode.getId(), "error");
                        if (errorEdge == null) {
                            return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                    operatorKey, "业务动作失败且无失败分支：" + reason,
                                    () -> writeNodeErrorVars(instance, env, nextNode, reason)));
                        }
                        finishNode(drive, operatorKey, errorEdge.getId(), () -> {
                            writeNodeErrorVars(instance, env, nextNode, reason);
                            recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                    fromNode, nextNode.getId(), operatorKey,
                                    "业务动作执行失败：" + reason, edge.getId()));
                        });
                        return NodeStep.proceed(errorEdge);
                    }
                    String message = result.getMessage();
                    finishNode(drive, operatorKey, EDGE_NONE, () -> {
                        applyContextUpdates(instance, env, result.getContextUpdates());
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                fromNode, nextNode.getId(), operatorKey, message, edge.getId()));
                    });
                    return NodeStep.proceed();
                }
                case FlowNodeType.EVENT_TRIGGER -> {
                    NodeParas eventParas = nextNode.getParas();
                    if (eventParas == null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, "事件触发节点「" + nextNode.getTitle() + "」缺少业务参数", null));
                    }
                    //事件身份（必选，不再默认；空白/非法/未注册均中止）——试运行同样需先选事件
                    final F2EObjectT eventObj;
                    final F2EActionT eventAct;
                    final EventDefinition eventDef;
                    try {
                        eventObj = requireEventEnum(F2EObjectT.class, eventParas.getEventObject());
                        eventAct = requireEventEnum(F2EActionT.class, eventParas.getEventAction());
                        eventDef = EventDefinitionRegistry.get(new EventKey(eventObj, eventAct));
                        if (eventDef == null) {
                            throw new RuntimeException("选择的事件不存在："
                                    + eventObj.name() + "." + eventAct.name());
                        }
                    } catch (RuntimeException ex) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, reasonOf(ex), null));
                    }
                    //构造事件（模板渲染/人员解析/参数类型转换；严格中止，失败即 abort）
                    final F2EventBuilder eventBuilder;
                    try {
                        eventBuilder = buildNodeEvent(instance, nextNode, eventParas, eventObj,
                                eventAct, eventDef, env, operatorKey);
                    } catch (RuntimeException ex) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, reasonOf(ex), null));
                    }
                    final String fromNode = currentNodeId;
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    if (drive.testRunnerKey != null) {
                        //试运行：正常过节点、AUTO 留痕，但不发事件（全系统 DEBUG 不发事件）
                        finishNode(drive, operatorKey, EDGE_NONE, () ->
                                recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                        fromNode, nextNode.getId(), operatorKey,
                                        "【试运行·事件触发】" + eventObj.name() + "." + eventAct.name()
                                                + "（不发事件）", edge.getId())));
                        return NodeStep.proceed();
                    }
                    //正式运行：FINISH 事务内留痕 + 发事件
                    //（NORMAL 注册 afterCommit 提交后入队；AUDIT 在同事务同步写审计）
                    finishNode(drive, operatorKey, EDGE_NONE, () -> {
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.EVENT,
                                fromNode, nextNode.getId(), operatorKey,
                                eventObj.name() + "." + eventAct.name(), edge.getId()));
                        eventBuilder.emit();
                    });
                    return NodeStep.proceed();
                }
                case FlowNodeType.TIMER -> {
                    final String fromNode = currentNodeId;
                    int stepno = nextStepNo(drive);
                    //先 ENTER（游标落 TIMER）；失败路由需在 ENTER 后做 finishNode/abort
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    currentNodeId = nextNode.getId();
                    final String triggerTime;
                    try {
                        triggerTime = timerTriggerResolver.resolveTriggerTime(nextNode, env);
                    } catch (RuntimeException ex) {
                        //与 BIZ_ACTION/AI_NODE 同口径：先走失败边，无失败边再终止
                        String reason = reasonOf(ex);
                        log.warn("定时等待失败: instance={} node={} {}",
                                instance.getId(), nextNode.getId(), reason);
                        FlowGraphEdge errorEdge = firstEdge(graph, nextNode.getId(), "error");
                        if (errorEdge == null) {
                            return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                    operatorKey, "定时等待失败且无失败分支：" + reason,
                                    () -> writeNodeErrorVars(instance, env, nextNode, reason)));
                        }
                        finishNode(drive, operatorKey, errorEdge.getId(), () -> {
                            writeNodeErrorVars(instance, env, nextNode, reason);
                            recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                    fromNode, nextNode.getId(), operatorKey,
                                    "定时等待失败：" + reason, edge.getId()));
                        });
                        return NodeStep.proceed(errorEdge);
                    }
                    finishSegment(drive, operatorKey, () -> {
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                fromNode, nextNode.getId(), operatorKey,
                                "进入定时等待，将于 " + triggerTime + " 触发", edge.getId()));
                        FlowTimer timerRow = new FlowTimer();
                        timerRow.setInstanceid(instance.getId());
                        timerRow.setNodeid(nextNode.getId());
                        timerRow.setTrigertime(triggerTime);
                        timerRow.setState("0");
                        FarmDbFields.initInsertBean(timerRow, FarmUserContextLoader.getCurrentUser());
                        //支路身份继承本作业
                        timerRow.setBranchedge(drive.job.getBranchedge());
                        flowTimerDao.insert(timerRow);
                        //触发时间已过（指定时间/TEMPLATE 渲染出过去时间）：提交后立即认领推进，
                        //不干等扫描器下一轮（最长60s）；14位时间编码可直接字符串比较
                        if (triggerTime.compareTo(FlowSegmentConstants.now14()) <= 0) {
                            eventPublisher.publishEvent(
                                    new org.farm2.flow.timer.FlowTimerDueEvent(timerRow.getId()));
                        }
                    });
                    return NodeStep.terminal(FlowEngineResult.WAIT);
                }
                case FlowNodeType.AI_NODE -> {
                    NodeParas paras = nextNode.getParas();
                    if (paras == null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, "AI 节点「" + nextNode.getTitle() + "」缺少业务参数", null));
                    }
                    if (aiRunFace == null) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, "AI 节点「" + nextNode.getTitle() + "」无法执行：AI 能力未接入", null));
                    }
                    final String fromNode = currentNodeId;
                    long timeout = aiNodeTimeoutResolver.timeoutSeconds(paras.getNodeTimeout());
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    currentNodeId = nextNode.getId();

                    AiCallTelemetry telemetry = new AiCallTelemetry();
                    boolean callOk;
                    try {
                        aiCallBoundary.runWithoutTransaction(() -> {
                            AiNodeResult aiResult;
                            if ("CHAT".equals(paras.getAiMode())) {
                                String user = renderAiPrompt(paras.getUserPrompt(), env);
                                String clientId = paras.getLlmClientId();
                                if (clientId == null || clientId.isBlank() || user.isBlank()) {
                                    throw new IllegalArgumentException("CHAT 形态未配置模型客户端或用户提示词");
                                }
                                telemetry.renderedSysPrompt = renderAiPrompt(paras.getSysPrompt(), env);
                                telemetry.renderedUserPrompt = user;
                                aiResult = aiRunFace.runChat(clientId.trim(),
                                        telemetry.renderedSysPrompt, user, timeout);
                            } else if ("APP".equals(paras.getAiMode())) {
                                if (paras.getAppId() == null || paras.getAppId().isBlank()) {
                                    throw new IllegalArgumentException("APP 形态未配置智能应用");
                                }
                                telemetry.slotInputs = assembleSlotInputs(paras.getInputs(), env);
                                aiResult = aiRunFace.runApp(paras.getAppId().trim(),
                                        telemetry.slotInputs, timeout);
                            } else {
                                throw new IllegalArgumentException(
                                        "AI 节点形态非法（应为 APP/CHAT）:" + paras.getAiMode());
                            }
                            telemetry.aiResult = aiResult;
                            String tolerance = aiToleranceResolver.resolve(paras.getTolerance());
                            AiExtractResult extracted;
                            if ("JSON".equals(paras.getOutputMode())) {
                                extracted = AiOutputExtractor.extractJson(
                                        paras.getJsonTemplate(), aiResult.getText(), tolerance);
                            } else if ("TEXT".equals(paras.getOutputMode())) {
                                extracted = AiOutputExtractor.extractText(paras.getOutputs(), aiResult.getText());
                            } else {
                                throw new IllegalArgumentException(
                                        "AI 节点输出模式非法（应为 TEXT/JSON）:" + paras.getOutputMode());
                            }
                            telemetry.extracted = extracted;
                            return null;
                        });
                        callOk = true;
                    } catch (Throwable e) {
                        String reason = reasonOf(e);
                        log.warn("AI 节点执行失败: instance={} node={} {}",
                                instance.getId(), nextNode.getId(), reason);
                        FlowAiSnapshot failSnapshot = buildAiSnapshot(instance, nextNode, paras,
                                telemetry, false, reason);
                        FlowGraphEdge errorEdge = firstEdge(graph, nextNode.getId(), "error");
                        if (errorEdge == null) {
                            return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                    operatorKey, "AI 节点失败且无失败分支：" + reason, () -> {
                                        aiSnapshotDao.insert(failSnapshot);
                                        writeNodeErrorVars(instance, env, nextNode, reason);
                                    }));
                        }
                        finishNode(drive, operatorKey, errorEdge.getId(), () -> {
                            aiSnapshotDao.insert(failSnapshot);
                            writeNodeErrorVars(instance, env, nextNode, reason);
                            recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                    fromNode, nextNode.getId(), operatorKey,
                                    "AI 节点执行失败：" + reason, edge.getId()));
                        });
                        return NodeStep.proceed(errorEdge);
                    }

                    AiNodeResult aiResult = telemetry.aiResult;
                    AiExtractResult extracted = telemetry.extracted;
                    FlowAiSnapshot okSnapshot = buildAiSnapshot(instance, nextNode, paras,
                            telemetry, true, null);
                    Map<String, Object> aiUpdates = new LinkedHashMap<>();
                    extracted.getValues().forEach((name, value) ->
                            aiUpdates.put("ai." + nextNode.getId() + "." + name, value));
                    String recoverNote = "JSON".equals(paras.getOutputMode()) && extracted.getRecoveredLevel() > 1
                            ? "（容错级别 " + extracted.getRecoveredLevel() + " 修复）" : "";
                    finishNode(drive, operatorKey, EDGE_NONE, () -> {
                        aiSnapshotDao.insert(okSnapshot);
                        applyContextUpdates(instance, env, aiUpdates);
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                fromNode, nextNode.getId(), operatorKey,
                                "AI 节点执行完成，已提取 " + aiUpdates.size() + " 个输出" + recoverNote
                                        + "（耗时 " + aiResult.getCostMs() + "ms）", edge.getId()));
                    });
                    return NodeStep.proceed();
                }
                case FlowNodeType.VAR_SET -> {
                    final String fromNode = currentNodeId;
                    //计算赋值（按目标声明类型转换）；转换失败严格中止：实例置异常、提示目标key，不静默
                    final VarSetUpdates updates;
                    try {
                        updates = computeVarSet(nextNode, env);
                    } catch (RuntimeException ex) {
                        return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                                operatorKey, reasonOf(ex), null));
                    }
                    int stepno = nextStepNo(drive);
                    enterNode(drive, instance, nextNode, edge.getId(), stepno, operatorKey);
                    finishNode(drive, operatorKey, EDGE_NONE, () -> {
                        applyContextUpdates(instance, env, updates.values(), updates.declaredVtypes());
                        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.AUTO,
                                fromNode, nextNode.getId(), operatorKey,
                                updates.values().isEmpty() ? "纯流转" : "变量赋值 " + updates.values().size() + " 项",
                                edge.getId()));
                    });
                    return NodeStep.proceed();
                }
                case FlowNodeType.START -> {
                    return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                            operatorKey, "流程异常回到启动节点，无法继续", null));
                }
                default -> {
                    return NodeStep.terminal(abort(drive, instance, currentNodeId, nextNode.getId(),
                            operatorKey, "当前版本不支持的节点类型:" + nextNode.getType(), null));
                }
            }
        //switch 带 default、各分支均 return：JLS 判定不可正常完成，方法在此合法结束
    }

    // ---------------- 步协议检查点 ----------------

    /** 下一个步号（段内累计；超 MAX 由调用方在 enter 前判断） */
    private int nextStepNo(SegmentDrive drive) {
        int n = (drive.job.getStepno() == null ? 0 : drive.job.getStepno()) + 1;
        if (n > MAX_FLOW_STEPS) {
            throw new RuntimeException("段内步数超过 " + MAX_FLOW_STEPS);
        }
        return n;
    }

    /** ENTER：落游标 + 作业登记 ATTEMPT/STEP/续租；0 行 ⇒ StaleLease */
    private void enterNode(SegmentDrive drive, FlowRuntimeInstance instance,
                           FlowGraphNode node, String edgeId, int stepno, String operatorKey) {
        String now = FlowSegmentConstants.now14();
        String lease = FlowSegmentConstants.lease14();
        stepBoundary.enter(() -> {
            String branchedge = drive.job.getBranchedge();
            if (branchedge == null || EDGE_NONE.equals(branchedge)) {
                //主干：实例游标推进
                instanceDao.updateCurrentNode(instance.getId(), node.getId());
            } else {
                //支路（v0.10.0）：只推进令牌游标，实例游标冻结在 fork。
                //guard 先于作业行 CAS（与办理护栏同顺序）：0 行=令牌已作废/到达，StaleLease 退出
                int branchRows = parallelRuntime.enterBranch(
                        instance.getId(), branchedge, node.getId());
                if (branchRows == 0) {
                    throw new StaleLeaseException("支路令牌已失效: " + branchedge);
                }
            }
            int rows = segmentJobDao.enterStep(drive.job.getId(), now, operatorKey,
                    drive.job.getWorkertoken(), node.getId(), edgeId, stepno, lease);
            if (rows == 0) {
                throw new StaleLeaseException("ENTER 租约已失: " + drive.job.getId());
            }
        });
        drive.job.setAttemptnode(node.getId());
        drive.job.setAttemptedge(edgeId);
        drive.job.setStepno(stepno);
        drive.job.setLeaseexpiretime(lease);
    }

    /** FINISH 后继续段：落写入 + finishStep；0 行 ⇒ StaleLease */
    private void finishNode(SegmentDrive drive, String operatorKey,
                            String forwardedge, Runnable writes) {
        String now = FlowSegmentConstants.now14();
        stepBoundary.finish(() -> {
            writes.run();
            int rows = segmentJobDao.finishStep(drive.job.getId(), now, operatorKey,
                    drive.job.getWorkertoken(), forwardedge);
            if (rows == 0) {
                throw new StaleLeaseException("FINISH 租约已失: " + drive.job.getId());
            }
        });
        drive.job.setAttemptnode(null);
        drive.job.setAttemptedge(null);
        drive.job.setForwardedge(forwardedge);
    }

    /** FINISH 结束段：落写入 + job done；0 行 ⇒ StaleLease（派单随 FINISH 回滚，防重复待办） */
    private void finishSegment(SegmentDrive drive, String operatorKey, Runnable writes) {
        String now = FlowSegmentConstants.now14();
        stepBoundary.finish(() -> {
            writes.run();
            int rows = segmentJobDao.done(drive.job.getId(), now, operatorKey,
                    drive.job.getWorkertoken());
            if (rows == 0) {
                throw new StaleLeaseException("段结束租约已失: " + drive.job.getId());
            }
        });
        drive.job.setState("2");
        drive.job.setAttemptnode(null);
        drive.job.setAttemptedge(null);
        drive.job.setForwardedge(EDGE_NONE);
        drive.job.setWorkertoken(null);
        drive.job.setLeaseexpiretime(null);
    }

    /**
     * fork 激活（v0.10.0）：主作业 done 的同一 FINISH 事务内，由并行运行时插入
     * 本轮命中支路的令牌与支路作业；实例游标冻结在 fork 不动。
     */
    private FlowEngineResult activateFork(SegmentDrive drive, FlowRuntimeInstance instance,
                                          LoadedContext ctx, String forkId,
                                          List<FlowGraphEdge> hits, String operatorKey) {
        ParallelBlock block = ctx.graph.parallelBlockOf(forkId);
        if (block == null) {
            //防御：实线命中但图未登记块（发布校验已拦，正常不可达）
            return abort(drive, instance, forkId, null, operatorKey,
                    "非法并行状态：节点「" + titleOf(ctx.graph, forkId)
                            + "」存在并行连线但未登记并行块", null);
        }
        finishSegment(drive, operatorKey, () ->
                parallelRuntime.activateFork(instance, block, hits, drive.job));
        return FlowEngineResult.WAIT;
    }

    /**
     * 支路到达 join：三段式在支路作业的 FINISH 事务内执行（最后者同事务入队 JOIN 作业）；
     * 支路作业无论是否最后都 done，返回 WAIT。
     */
    private FlowEngineResult arriveAtJoin(SegmentDrive drive, FlowRuntimeInstance instance,
                                          ParallelBlock block, String operatorKey) {
        finishSegment(drive, operatorKey, () ->
                parallelRuntime.arriveAtJoin(instance, block, drive.job));
        return FlowEngineResult.WAIT;
    }

    /**
     * 确定性致命：FINISH 内落额外写入 + 实例置异常 + ERROR 留痕 + 作业置失败。
     */
    private FlowEngineResult abort(SegmentDrive drive, FlowRuntimeInstance instance,
                                   String fromNodeId, String toNodeId,
                                   String operatorKey, String reason, Runnable extraWrites) {
        String now = FlowSegmentConstants.now14();
        stepBoundary.finish(() -> {
            if (extraWrites != null) {
                extraWrites.run();
            }
            instanceDao.markError(instance.getId());
            //v0.18.0 SLA：实例异常终结作废全部待发预警（审查修复 M2；service 单测可空）
            if (taskWarnService != null) {
                taskWarnService.cancelPendingByInstance(instance.getId());
            }
            recordDao.insert(newRecord(instance.getId(), FlowRecordAction.ERROR,
                    fromNodeId, toNodeId, operatorKey, reason, EDGE_NONE));
            segmentJobDao.markFailed(drive.job.getId(), now, operatorKey, reason);
            //异常终结：业务未成立，注销流程附件归属
            attachmentService.releaseByInstance(instance.getId());
        });
        drive.job.setState("3");
        //异常终结事件（FINISH 短事务提交后发；试运行不发，与 todo/finished 同口径）；
        //发布器契约不抛异常，try/catch 兜底保证事件侧故障不改变 ERROR 结果
        if (drive.testRunnerKey == null) {
            try {
                flowEventPublisher.aborted(instance, operatorKey, fromNodeId, toNodeId, reason);
            } catch (Exception e) {
                log.warn("流程异常终结事件发布异常: instance={} {}",
                        instance.getId(), e.getMessage());
            }
        }
        return FlowEngineResult.ERROR;
    }

    /**
     * 不经过段检查点的直接失败（loadContext / 试运行决策阶段；各 DAO 在调用方事务/自动提交）。
     * 正式实例补发 ABORT 事件（调用方有事务时注册 afterCommit，回滚自然不发）；试运行决策不发。
     */
    private void markErrorWithRecord(FlowRuntimeInstance instance, String fromNodeId,
                                     String toNodeId, String operatorKey, String reason) {
        log.warn("流程推进异常: instance={} reason={}", instance.getId(), reason);
        instanceDao.markError(instance.getId());
        recordDao.insert(newRecord(instance.getId(), FlowRecordAction.ERROR,
                fromNodeId, toNodeId, operatorKey, reason, EDGE_NONE));
        if (!"1".equals(instance.getDebug())) {
            try {
                flowEventPublisher.aborted(instance, operatorKey, fromNodeId, toNodeId, reason);
            } catch (Exception e) {
                log.warn("流程异常终结事件发布异常: instance={} {}",
                        instance.getId(), e.getMessage());
            }
        }
    }

    // ---------------- 节点准备/计算（只读） ----------------

    /** AI 执行现场（调用块内回填；快照组装数据源；各字段可能为空） */
    private static final class AiCallTelemetry {
        private Map<String, String> slotInputs;
        private String renderedSysPrompt;
        private String renderedUserPrompt;
        private AiNodeResult aiResult;
        private AiExtractResult extracted;
    }

    /** 人工节点准备结果：fatal / skip(无人边) / assignees */
    private static final class UserFormStep {
        private String fatalReason;
        private FlowGraphEdge skipEdge;
        private List<String> assignees;
    }

    private UserFormStep prepareUserForm(FlowRuntimeInstance instance, FlowGraphNode node,
                                         Map<String, Object> env, FlowGraph graph) {
        UserFormStep step = new UserFormStep();
        NodeParas paras = node.getParas();
        if (paras == null) {
            step.fatalReason = "人工节点「" + node.getTitle() + "」缺少业务参数";
            return step;
        }
        FlowAssigneeRule rule = FlowAssigneeRule.parse(paras.getAssigneeRule());
        List<String> candidates = assigneeResolver.resolve(rule, paras.getAssigneeKeys(),
                paras.getDutyid(), instance.getStarterkey(),
                resolveAnchorVar(paras.getAnchorUserVar(), env, "基准人"),
                resolveAnchorVar(paras.getAnchorPositionVar(), env, "基准岗位"));
        if (candidates.isEmpty()) {
            step.skipEdge = graph.outOf(node.getId()).stream()
                    .filter(e -> RESULT_NOASSIGNEE.equals(e.getResult()))
                    .findFirst().orElse(null);
            if (step.skipEdge == null) {
                step.fatalReason = "人工节点「" + node.getTitle()
                        + "」无有效候选人，且无无人分支";
            }
            return step;
        }
        step.assignees = candidates;
        return step;
    }

    /** 业务动作配置（handler/paras）；fatalReason 非空=配置非法 */
    private static final class BizConfig {
        private NodeParas paras;
        private FlowBizActionHandler handler;
        private String fatalReason;
    }

    private BizConfig prepareBizConfig(FlowGraphNode node) {
        BizConfig config = new BizConfig();
        config.paras = node.getParas();
        config.handler = config.paras == null ? null
                : bizActionRegistry.get(config.paras.getActionKey());
        if (config.handler == null) {
            config.fatalReason = "业务动作节点「" + node.getTitle() + "」未配置有效业务动作";
        }
        return config;
    }

    /** 装配动作参数（动作声明 ← paramMap ← env）；缺必填经 fatalSink 回填致命原因。
     * 多值参数（multiType 非空）：上下文 JSON 数组文本解码为 List&lt;String&gt;（复用动态映射解码），
     * 必填时空列表同等拦截。 */
    private Map<String, Object> assembleBizParams(FlowBizActionHandler handler,
                                                  Map<String, String> paramMap,
                                                  Map<String, Object> env,
                                                  java.util.function.Consumer<String> fatalSink) {
        Map<String, String> map = paramMap == null ? Map.of() : paramMap;
        Map<String, Object> params = new HashMap<>();
        for (FlowBizActionParam declared : handler.getParams()) {
            String varKey = map.get(declared.getName());
            Object value = varKey == null ? null : readEnvPath(env, varKey);
            if (declared.getMultiType() != null && !declared.getMultiType().isBlank()) {
                List<String> decoded = decodeJsonArray(value);
                if (decoded.isEmpty() && declared.isRequired()) {
                    fatalSink.accept("业务动作「" + handler.getTitle() + "」参数 "
                            + declared.getName() + " 未提供");
                    return params;
                }
                params.put(declared.getName(), decoded);
                continue;
            }
            if (value == null && declared.isRequired()) {
                fatalSink.accept("业务动作「" + handler.getTitle() + "」参数 "
                        + declared.getName() + " 未提供");
                return params;
            }
            params.put(declared.getName(), value);
        }
        return params;
    }

    /** 动态映射解析用 JSON（多值字段上下文存 JSON 数组文本） */
    private static final com.fasterxml.jackson.databind.ObjectMapper BIZ_JSON =
            new com.fasterxml.jackson.databind.ObjectMapper();
    /** 写入模式（PARAS 缺省 OVERWRITE） */
    private static final String MODE_OVERWRITE = "OVERWRITE";
    private static final String MODE_APPEND = "APPEND";

    /**
     * 解析动态字段映射（ENTER 之前；配置/取值问题经 fatalSink 回填致命原因）。
     * 未绑定(source 空)的行跳过；多值目标(6/7/12)把上下文 JSON 数组文本解析为 List，
     * ""/"[]" 判空；绑定但运行时为空：abortOnEmpty=true 中止，否则跳过该字段。
     */
    private List<org.farm2.flow.node.FlowDynamicArg> resolveDynamicArgs(
            FlowBizActionHandler handler, NodeParas paras,
            Map<String, Object> env, java.util.function.Consumer<String> fatalSink) {
        List<org.farm2.flow.node.FlowDynamicArg> args = new ArrayList<>();
        String schema = handler.getDynamicSchema();
        if (schema == null || schema.isBlank()) {
            return args;
        }
        if (!dynamicFieldRegistry.isRegistered(schema)) {
            fatalSink.accept("业务动作「" + handler.getTitle()
                    + "」动态字段定义不存在：" + schema);
            return args;
        }
        Map<String, org.farm2.flow.node.FlowDynamicField> fieldMap = new LinkedHashMap<>();
        List<org.farm2.flow.node.FlowDynamicField> schemaFields =
                dynamicFieldRegistry.getFields(schema);
        if (schemaFields != null) {
            for (org.farm2.flow.node.FlowDynamicField f : schemaFields) {
                fieldMap.put(f.getFieldkey(), f);
            }
        }
        List<org.farm2.flow.node.FlowBizMapping> mappings = paras.getDynamicMappings();
        if (mappings == null || mappings.isEmpty()) {
            return args;
        }
        Set<String> targets = new HashSet<>();
        for (org.farm2.flow.node.FlowBizMapping mapping : mappings) {
            if (mapping == null || mapping.getTarget() == null || mapping.getTarget().isBlank()) {
                continue;
            }
            String target = mapping.getTarget().trim();
            org.farm2.flow.node.FlowDynamicField field = fieldMap.get(target);
            //运行时契约：目标字段在当前发布表单中找不到（表单改版/删字段）=抛错，禁止静默跳过
            if (field == null) {
                fatalSink.accept("业务动作「" + handler.getTitle()
                        + "」目标字段已不存在（档案表单可能已改版）：" + target);
                return args;
            }
            if (!targets.add(target)) {
                fatalSink.accept("业务动作「" + handler.getTitle()
                        + "」目标字段重复映射：" + field.getName());
                return args;
            }
            String mode = mapping.getMode() == null || mapping.getMode().isBlank()
                    ? MODE_OVERWRITE : mapping.getMode().trim();
            if (!MODE_OVERWRITE.equals(mode) && !MODE_APPEND.equals(mode)) {
                fatalSink.accept("业务动作「" + handler.getTitle() + "」字段「"
                        + field.getName() + "」写入模式非法：" + mode);
                return args;
            }
            if (MODE_APPEND.equals(mode) && !field.isMulti()) {
                fatalSink.accept("业务动作「" + handler.getTitle() + "」字段「"
                        + field.getName() + "」不是多值字段，不支持追加");
                return args;
            }
            String source = mapping.getSource() == null ? "" : mapping.getSource().trim();
            if (source.isEmpty()) {
                continue;//未绑定=不写入
            }
            Object raw = readEnvPath(env, source);
            Object resolved;
            boolean empty;
            if (field.isMulti()) {
                List<String> decoded = decodeJsonArray(raw);
                empty = decoded.isEmpty();
                resolved = decoded;
            } else {
                empty = raw == null || (raw instanceof String s && s.isBlank());
                resolved = raw == null ? null : String.valueOf(raw);
            }
            if (empty) {
                if (Boolean.TRUE.equals(mapping.getAbortOnEmpty())) {
                    fatalSink.accept("业务动作「" + handler.getTitle() + "」字段「"
                            + field.getName() + "」绑定的变量无值");
                    return args;
                }
                continue;
            }
            args.add(new org.farm2.flow.node.FlowDynamicArg(target, resolved, mode));
        }
        return args;
    }

    /** 多值字段源解码：上下文存 JSON 数组文本（兼容内存 List）；非法/非数组/空给空列表 */
    private List<String> decodeJsonArray(Object raw) {
        List<String> list = new ArrayList<>();
        if (raw == null) {
            return list;
        }
        if (raw instanceof List<?> fromList) {
            for (Object o : fromList) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    list.add(String.valueOf(o));
                }
            }
            return list;
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            return list;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode array = BIZ_JSON.readTree(text);
            if (array.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode item : array) {
                    if (!item.isNull() && !item.asText("").isBlank()) {
                        list.add(item.asText());
                    }
                }
            }
        } catch (Exception ignore) {
            //标量文本误绑多值目标：发布校验按类型拦截；运行时给空列表不产生脏写
        }
        return list;
    }

    /** VAR_SET 计算结果：值集 + 各目标声明类型（U/P/O 等标注型须随身携带——值类推断会把文本误判 S） */
    private record VarSetUpdates(Map<String, Object> values, Map<String, String> declaredVtypes) {
    }

    /** 计算业务流转节点的赋值（COPY/TPL/CONST，读 env；纯计算） */
    private VarSetUpdates computeVarSet(FlowGraphNode node, Map<String, Object> env) {
        NodeParas paras = node.getParas();
        List<org.farm2.flow.engine.model.VarRule> rules = paras == null ? null : paras.getVarRules();
        Map<String, Object> updates = new LinkedHashMap<>();
        Map<String, String> declaredVtypes = new LinkedHashMap<>();
        if (rules != null) {
            for (org.farm2.flow.engine.model.VarRule rule : rules) {
                String target = rule.getTargetKey() == null ? "" : rule.getTargetKey().trim();
                if (target.isEmpty()) {
                    continue;
                }
                Object raw = switch (rule.getMode() == null ? "" : rule.getMode()) {
                    case "COPY" -> readEnvPath(env,
                            rule.getSourceKey() == null ? "" : rule.getSourceKey().trim());
                    case "TPL" -> titleRenderer.render(rule.getTpl(), env);
                    case "CONST" -> rule.getValue();
                    default -> null;
                };
                if (raw == null) {
                    continue;//渲染未命中/空：不写（保持现有口径）
                }
                //按目标声明类型转换（S 默认；COPY 数字声明 S 会转为文本——用户须显式选 N）
                String vtype = rule.getVtype() == null ? "" : rule.getVtype().trim();
                updates.put(target, convertRuleValue(target, vtype, raw));
                if (!vtype.isEmpty()) {
                    declaredVtypes.put(target, vtype);
                }
            }
        }
        return new VarSetUpdates(updates, declaredVtypes);
    }

    /** VAR_SET 原始值按目标类型转换；非法（如文本无法解析为数字）抛异常（上层 abort 中止实例） */
    private static Object convertRuleValue(String target, String vtype, Object raw) {
        try {
            return switch (vtype) {
                case FlowVariableType.NUMBER -> toRuleNumber(raw);
                case FlowVariableType.BOOLEAN -> toRuleBoolean(raw);
                default -> String.valueOf(raw);//S 或空白：文本
            };
        } catch (RuntimeException e) {
            throw new RuntimeException("变量「" + target + "」无法按类型["
                    + (vtype.isEmpty() ? "S" : vtype) + "]写入，值：" + raw, e);
        }
    }

    private static Object toRuleNumber(Object raw) {
        if (raw instanceof Number number) {
            return number;//保持 Long/Double
        }
        String text = String.valueOf(raw).trim();
        if (text.contains(".") || text.contains("e") || text.contains("E")) {
            return Double.parseDouble(text);
        }
        return Long.parseLong(text);
    }

    private static Boolean toRuleBoolean(Object raw) {
        if (raw instanceof Boolean bool) {
            return bool;
        }
        String text = String.valueOf(raw).trim().toLowerCase();
        return switch (text) {
            case "true", "1" -> Boolean.TRUE;
            case "false", "0" -> Boolean.FALSE;
            default -> throw new IllegalArgumentException("布尔仅接受 true/false/1/0");
        };
    }

    // ---------------- 事件触发节点（EVENT_TRIGGER） ----------------

    /**
     * 构造事件触发节点的事件 Builder（只构造不 emit）：
     * 模板渲染、人员变量解析、参数按注册表规格类型化转换。
     * 严格策略：未绑定/无值/转换失败抛 RuntimeException（上层 abort，实例置异常，不发残缺事件）。
     */
    private F2EventBuilder buildNodeEvent(FlowRuntimeInstance instance, FlowGraphNode node, NodeParas paras,
                                          F2EObjectT eventObj, F2EActionT eventAct, EventDefinition def,
                                          Map<String, Object> env, String operatorKey) {
        //对象ID：模板渲染；空白兜底=实例ID（FLOW_INSTANCE/SYSTEM 仅作溯源）
        String objectId = blankToNull(titleRenderer.render(paras.getObjectIdTpl(), env));
        if (objectId == null) {
            objectId = instance.getId();
        }
        //操作人模板渲染（字面key原样返回，{变量}渲染成值）；空白回退当前办理人
        String operator = blankToNull(titleRenderer.render(paras.getOperatorVar(), env));
        if (operator == null) {
            operator = operatorKey;
        }
        F2EventBuilder builder = Farm2Events.builder(eventObj, objectId, eventAct)
                .operatorLoginName(operator);
        //对象归属人模板渲染；空白=不传（走对象自身属主）
        String objectOwner = blankToNull(titleRenderer.render(paras.getObjectOwnerVar(), env));
        if (objectOwner != null) {
            builder.objectOwner(objectOwner);
        }
        String subject = blankToNull(titleRenderer.render(paras.getEventSubjectTpl(), env));
        if (subject != null) {
            builder.subject(subject);
        }
        String content = blankToNull(titleRenderer.render(paras.getEventContentTpl(), env));
        if (content != null) {
            builder.content(content);
        }
        //参数：按该事件注册表规格逐个绑定+转换（未绑定即抛异常，发布校验已前置拦，此处兜底）
        Map<String, String> paramMap = paras.getEventParamMap() == null
                ? Map.of() : paras.getEventParamMap();
        for (EventParamSpec spec : def.getParamSpecs().values()) {
            String varKey = paramMap.get(spec.getName());
            if (varKey == null || varKey.isBlank()) {
                throw new RuntimeException("事件参数「" + spec.getTitle()
                        + "」未绑定上下文变量");
            }
            Object value = readEnvPath(env, varKey.trim());
            if (value == null) {
                throw new RuntimeException("事件参数「" + spec.getTitle()
                        + "」绑定变量[" + varKey + "]无值");
            }
            appendEventParam(builder, node, spec, value);
        }
        return builder;
    }

    /** 按事件参数规格把上下文值类型化写入 Builder；转换失败抛含参数名的异常 */
    private static void appendEventParam(F2EventBuilder builder, FlowGraphNode node,
                                         EventParamSpec spec, Object value) {
        String name = spec.getName();
        try {
            switch (spec.getType()) {
                case INT -> builder.number(name, toEventInt(value));
                case LONG -> builder.number(name, toEventLong(value));
                case DECIMAL -> builder.decimal(name, toEventDecimal(value));
                case BOOL -> builder.bool(name, toEventBool(value));
                case TEXT -> builder.text(name, String.valueOf(value));
                case DATETIME -> builder.date(name, toEventTime14(value));
            }
        } catch (RuntimeException e) {
            throw new RuntimeException("事件参数[" + name + "]值[" + value
                    + "]类型转换失败：" + e.getMessage(), e);
        }
    }

    private static int toEventInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        return Integer.parseInt(String.valueOf(value).trim());
    }

    private static long toEventLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value).trim());
    }

    private static double toEventDecimal(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return Double.parseDouble(String.valueOf(value).trim());
    }

    private static boolean toEventBool(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        String text = String.valueOf(value).trim().toLowerCase();
        if ("true".equals(text) || "1".equals(text)) {
            return true;
        }
        if ("false".equals(text) || "0".equals(text)) {
            return false;
        }
        throw new IllegalArgumentException("布尔参数仅接受 true/false/1/0");
    }

    /** DATETIME 参数：严格校验 8/12/14 位时间编码（Builder.date 对非法值过于宽容，前置拦） */
    private static String toEventTime14(Object value) {
        String text = String.valueOf(value).trim();
        int len = text.length();
        String pattern;
        if (len == 14) {
            pattern = "yyyyMMddHHmmss";
        } else if (len == 12) {
            pattern = "yyyyMMddHHmm";
        } else if (len == 8) {
            pattern = "yyyyMMdd";
        } else {
            throw new IllegalArgumentException("时间参数须为 8/12/14 位数字时间编码");
        }
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isDigit(text.charAt(i))) {
                throw new IllegalArgumentException("时间参数须为纯数字时间编码");
            }
        }
        try {
            if (len == 8) {
                java.time.LocalDate.parse(text, java.time.format.DateTimeFormatter.ofPattern(pattern));
            } else {
                java.time.LocalDateTime.parse(text, java.time.format.DateTimeFormatter.ofPattern(pattern));
            }
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("时间编码不可解析（如月份/日期越界）:" + text);
        }
        return text;
    }

    /**
     * 解析事件身份码（事件必选、不再默认）：空白抛"请选择事件"，非法码抛"不存在"。
     */
    private static <E extends Enum<E>> E requireEventEnum(Class<E> enumClass, String code) {
        if (code == null || code.isBlank()) {
            throw new RuntimeException("请选择事件");
        }
        String name = code.trim();
        for (E e : enumClass.getEnumConstants()) {
            if (e.name().equals(name)) {
                return e;
            }
        }
        throw new RuntimeException("选择的事件不存在，事件身份码：" + name);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** 失败原因变量双写（sys.lastError + node.<id>.error）；在 FINISH 内调用 */
    /** 写失败原因变量：通用 sys.lastError + 节点专属 node.<节点ID>.error */
    private void writeNodeErrorVars(FlowRuntimeInstance instance, Map<String, Object> env,
                                   FlowGraphNode node, String reason) {
        writeStringVar(instance, env, SYS_LAST_ERROR_KEY, reason);
        writeStringVar(instance, env, nodeErrorKey(node.getId()), reason);
    }

    /** 第一条指定 result 标记的出边 */
    private FlowGraphEdge firstEdge(FlowGraph graph, String nodeId, String resultTag) {
        return graph.outOf(nodeId).stream()
                .filter(e -> resultTag.equals(e.getResult()))
                .findFirst().orElse(null);
    }

    private static String reasonOf(Throwable e) {
        return e.getMessage() == null || e.getMessage().isBlank()
                ? e.getClass().getSimpleName() : e.getMessage();
    }

    // ---------------- 上下文变量 ----------------

    /** 把一组上下文更新 upsert 进 flow_variable 并同步 env（调用处须在 FINISH 事务内） */
    private void applyContextUpdates(FlowRuntimeInstance instance,
                                     Map<String, Object> env,
                                     Map<String, Object> updates) {
        applyContextUpdates(instance, env, updates, null);
    }

    /**
     * @param declaredVtypes VAR_SET 各目标声明类型（可空）；声明优先于值类推断——
     *                       U/P/O 标注型值是文本，推断会误判 S，须按声明落 VTYPE
     */
    private void applyContextUpdates(FlowRuntimeInstance instance,
                                     Map<String, Object> env,
                                     Map<String, Object> updates,
                                     Map<String, String> declaredVtypes) {
        if (updates == null || updates.isEmpty()) {
            return;
        }
        List<FlowRuntimeVariable> rows = new ArrayList<>();
        for (Map.Entry<String, Object> e : updates.entrySet()) {
            String declared = declaredVtypes == null ? null : declaredVtypes.get(e.getKey());
            FlowRuntimeVariable row = new FlowRuntimeVariable();
            row.setVkey(e.getKey());
            row.setVvalue(e.getValue() == null ? "" : String.valueOf(e.getValue()));
            row.setVtype(declared == null || declared.isBlank() ? inferVtype(e.getValue()) : declared);
            rows.add(row);
            writeEnvPath(env, e.getKey(), e.getValue());
        }
        variableDao.upsert(instance.getId(), rows);
    }

    private static String nodeErrorKey(String nodeId) {
        return "node." + nodeId + ".error";
    }

    /** 写一个字符串变量（upsert + 同步 env） */
    private void writeStringVar(FlowRuntimeInstance instance, Map<String, Object> env,
                                String key, String value) {
        FlowRuntimeVariable variable = new FlowRuntimeVariable();
        variable.setVkey(key);
        variable.setVtype(FlowVariableType.STRING);
        variable.setVvalue(value);
        variableDao.upsert(instance.getId(), List.of(variable));
        writeEnvPath(env, key, value);
    }

    /** 按值推断回写变量 VTYPE */
    private String inferVtype(Object value) {
        if (value instanceof Number) {
            return FlowVariableType.NUMBER;
        }
        if (value instanceof Boolean) {
            return FlowVariableType.BOOLEAN;
        }
        return FlowVariableType.STRING;
    }

    // ---------------- 试运行输出转换 ----------------

    private Map<String, Object> coerceTestOutputs(FlowBizActionHandler handler,
                                                  Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> vtypeMap = new HashMap<>();
        List<FlowBizActionOutput> declared = handler.getOutputs();
        if (declared != null) {
            for (FlowBizActionOutput o : declared) {
                vtypeMap.put(o.getName(), o.getVtype());
            }
        }
        Map<String, Object> converted = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String value = e.getValue() == null ? "" : e.getValue().trim();
            if (value.isEmpty()) {
                continue;
            }
            String vtype = vtypeMap.getOrDefault(e.getKey(), FlowVariableType.STRING);
            if (FlowVariableType.NUMBER.equals(vtype)) {
                try {
                    converted.put(e.getKey(),
                            value.contains(".") ? Double.valueOf(value) : Long.valueOf(value));
                } catch (NumberFormatException ex) {
                    throw new RuntimeException("输出「" + e.getKey() + "」不是有效数字:" + value);
                }
            } else if (FlowVariableType.BOOLEAN.equals(vtype)) {
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw new RuntimeException("输出「" + e.getKey() + "」不是有效布尔(true/false):" + value);
                }
                converted.put(e.getKey(), Boolean.valueOf(value));
            } else {
                converted.put(e.getKey(), value);
            }
        }
        return converted;
    }

    // ---------------- AI 快照 ----------------

    /** 构造一条 AI 快照（count 读取 RUNSEQ；插入由 FINISH 执行） */
    private FlowAiSnapshot buildAiSnapshot(FlowRuntimeInstance instance, FlowGraphNode node,
                                           NodeParas paras, AiCallTelemetry telemetry,
                                           boolean success, String errorReason) {
        int runseq = aiSnapshotDao.countByInstanceNode(instance.getId(), node.getId()) + 1;
        FlowAiSnapshot snapshot = new FlowAiSnapshot();
        snapshot.setInstanceid(instance.getId());
        snapshot.setNodeid(node.getId());
        snapshot.setRunseq(runseq);
        snapshot.setSuccess(success ? "1" : "0");
        snapshot.setSnapshot(buildAiSnapshotJson(paras, telemetry, success, errorReason));
        FarmDbFields.initInsertBean(snapshot, FarmUserContextLoader.getCurrentUser());
        return snapshot;
    }

    private String buildAiSnapshotJson(NodeParas p, AiCallTelemetry t,
                                       boolean success, String errorReason) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("aiMode", p.getAiMode());
        if ("APP".equals(p.getAiMode())) {
            json.put("appId", p.getAppId());
            json.put("inputs", p.getInputs());
            if (t.slotInputs != null) {
                json.put("slotInputs", t.slotInputs);
            }
        } else if ("CHAT".equals(p.getAiMode())) {
            json.put("llmClientId", p.getLlmClientId());
            json.put("sysPrompt", p.getSysPrompt());
            json.put("userPrompt", p.getUserPrompt());
            json.put("renderedSysPrompt", t.renderedSysPrompt);
            json.put("renderedUserPrompt", t.renderedUserPrompt);
        }
        json.put("outputMode", p.getOutputMode());
        json.put("success", success);
        AiNodeResult r = t.aiResult;
        if (r != null) {
            json.put("rawText", r.getText());
            json.put("modelInput", r.getModelInput());
            json.put("modelOutput", r.getModelOutput());
            json.put("costMs", r.getCostMs());
        }
        if (t.extracted != null) {
            json.put("recoveredLevel", t.extracted.getRecoveredLevel());
            json.put("extracted", t.extracted.getValues());
        }
        if (!success) {
            json.put("errorReason", errorReason);
        }
        //快照列 utf8（3字节）：剔除 4 字节字符防 1366
        return FarmJsons.toJson(json).codePoints().filter(cp -> cp <= 0xFFFF)
                .collect(StringBuilder::new,
                        StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** APP 输入装配：槽位 ← 模板渲染；空不灌槽 */
    private Map<String, String> assembleSlotInputs(Map<String, String> inputs, Map<String, Object> env) {
        Map<String, String> slotInputs = new LinkedHashMap<>();
        if (inputs != null) {
            for (Map.Entry<String, String> e : inputs.entrySet()) {
                if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) {
                    continue;
                }
                String value = renderAiPrompt(e.getValue(), env);
                if (!value.isBlank()) {
                    slotInputs.put(e.getKey().trim(), value);
                }
            }
        }
        return slotInputs;
    }

    private String renderAiPrompt(String prompt, Map<String, Object> env) {
        if (prompt == null || prompt.isBlank()) {
            return "";
        }
        String rendered = titleRenderer.render(prompt, env);
        return rendered == null ? "" : rendered;
    }

    // ---------------- 锚点解析 ----------------

    private String resolveAnchorVar(String varKey, Map<String, Object> env, String label) {
        if (varKey == null || varKey.isBlank()) {
            return null;
        }
        Object value = readEnvPath(env, varKey.trim());
        if (value == null) {
            log.warn("{}变量无值，相对规则跳过该锚点: {}", label, varKey);
            return null;
        }
        return String.valueOf(value);
    }

    // ---------------- 选路 / env 路径 ----------------

    /**
     * 出边求值（v0.10.0 实线分流，对标 BPMN 包容分裂 + default flow）：
     * 当前节点登记了并行块（Analyzer 产出：实线出边 ≥2、系统边已全局禁实线）→
     * 实线命中（条件空或求值 true，异常按不成立）任意条即 PARALLEL 激活、虚线忽略；
     * 0 命中（或非 fork 节点）→ 退虚线 selectEdge 兜底（null=abort，由调用方处理）。
     * fork 判定不再本地扫描——直接以 Analyzer 登记的块为准，口径只有一个源头。
     */
    private ForkRoute routeFrom(FlowGraph graph, String currentNodeId,
                                Map<String, Object> env) {
        ParallelBlock block = graph.parallelBlockOf(currentNodeId);
        if (block != null) {
            List<FlowGraphEdge> hits = block.solidEdges().stream()
                    .filter(e -> e.getCondition() == null || e.getCondition().trim().isEmpty()
                            || conditionEvaluator.evaluate(e.getCondition(), env))
                    .toList();
            //命中 ≥1 即激活：hits 几条开几条支路（仅 1 条条件命中也合法，
            //join 按本轮命中数计数、该支路到达即触发）
            if (!hits.isEmpty()) {
                return ForkRoute.parallel(hits);
            }
        }
        //0 实线命中（或非 fork 的普通节点/单实线节点）：按虚线规则选一条兜底
        //（无虚线 → null → 调用方 abort，发布校验已拦）
        return ForkRoute.single(selectEdge(graph, currentNodeId, env));
    }

    private FlowGraphEdge selectEdge(FlowGraph graph, String currentNodeId,
                                     Map<String, Object> env) {
        List<FlowGraphEdge> outgoing = graph.outOf(currentNodeId);
        FlowGraphEdge fallback = null;
        for (FlowGraphEdge edge : outgoing) {
            if ("error".equals(edge.getResult())
                    || RESULT_NOASSIGNEE.equals(edge.getResult())) {
                continue;
            }
            if (edge.getCondition() == null || edge.getCondition().trim().isEmpty()) {
                if (fallback == null) {
                    fallback = edge;
                }
                continue;
            }
            if (conditionEvaluator.evaluate(edge.getCondition(), env)) {
                return edge;
            }
        }
        if (fallback == null) {
            return null;
        }
        long defaults = outgoing.stream()
                .filter(e -> !"error".equals(e.getResult()))
                .filter(e -> e.getCondition() == null || e.getCondition().trim().isEmpty())
                .count();
        if (defaults > 1) {
            log.warn("节点 {} 存在 {} 条无条件边，使用第一条", currentNodeId, defaults);
        }
        return fallback;
    }

    private Object readEnvPath(Map<String, Object> env, String dottedKey) {
        Object current = env;
        for (String seg : dottedKey.split("\\.", -1)) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = map.get(seg);
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private void writeEnvPath(Map<String, Object> env, String dottedKey, Object value) {
        String[] segments = dottedKey.split("\\.", -1);
        Map<String, Object> current = env;
        for (int i = 0; i < segments.length - 1; i++) {
            Object next = current.get(segments[i]);
            if (!(next instanceof Map<?, ?>)) {
                Map<String, Object> created = new HashMap<>();
                current.put(segments[i], created);
                next = created;
            }
            current = (Map<String, Object>) next;
        }
        current.put(segments[segments.length - 1], value);
    }

    // ---------------- 记录 / 杂项 ----------------

    private FlowRuntimeRecord newRecord(String instanceId, String action,
                                        String fromNodeId, String toNodeId,
                                        String operatorKey, String comment, String edgeId) {
        FlowRuntimeRecord record = new FlowRuntimeRecord();
        record.setInstanceid(instanceId);
        record.setAction(action);
        record.setFromnodeid(fromNodeId);
        record.setTonodeid(toNodeId);
        record.setEdgeid(edgeId == null ? EDGE_NONE : edgeId);
        record.setOperatorkey(operatorKey == null ? "SYS" : operatorKey);
        record.setComment(comment);
        FarmDbFields.initInsertBean(record, FarmUserContextLoader.getCurrentUser());
        return record;
    }

    private String titleOf(FlowGraph graph, String nodeId) {
        FlowGraphNode node = graph.node(nodeId);
        return node == null ? nodeId : node.getTitle();
    }
}
