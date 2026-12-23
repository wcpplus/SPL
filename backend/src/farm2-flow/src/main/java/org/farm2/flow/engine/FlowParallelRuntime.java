package org.farm2.flow.engine;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowBranchDao;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.ParallelBlock;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 实线并行块运行时支撑（v0.10.0）：把 fork 激活、支路令牌游标推进、arriveAtJoin
 * 三段式等并行专属逻辑收敛于此，避免 FlowEngine 随并行特性继续膨胀。
 *
 * <p>发布期结构保证（{@link FlowParallelBlockAnalyzer}）是此处一切计数判定的前提：
 * "本轮激活集=可能到达集"在结构上成立，join 等待计数因此可判定。
 *
 * @author SPL
 */
@Component
public class FlowParallelRuntime {

    /** 支路作业入队触发（fork 激活开支路）；JOIN 汇合续跑作业触发="JOIN" */
    public static final String TRIGGER_FORK = "FORK";

    private final FlowBranchDao branchDao;
    private final FlowSegmentServiceInter segmentService;

    public FlowParallelRuntime(FlowBranchDao branchDao,
                               //@Lazy 破启动期循环：Engine→Runtime→SegmentService→Worker→Engine。
                               //segmentService 仅 fork 激活运行期才调用，启动期注入延迟代理即可
                               @Lazy FlowSegmentServiceInter segmentService) {
        this.branchDao = branchDao;
        this.segmentService = segmentService;
    }

    /**
     * fork 激活（主作业 done 的同一事务内调用）：每条命中支路插一个 STATE='0' 令牌
     * 并入队一条支路作业（锚定支路首节点=实线目标、携带支路身份；afterCommit 才投递）。
     * 零长支路（实线目标即 join）：作业锚定 join，由引擎首轮特判直达 arriveAtJoin。
     */
    public void activateFork(FlowRuntimeInstance instance, ParallelBlock block,
                             List<FlowGraphEdge> hits, FlowSegmentJob mainJob) {
        for (FlowGraphEdge edge : hits) {
            FlowBranchToken token = new FlowBranchToken();
            FarmDbFields.initInsertBean(token, FarmUserContextLoader.getCurrentUser());
            token.setState("0");
            token.setInstanceid(instance.getId());
            token.setSplitnodeid(block.forkId());
            token.setEdgeid(edge.getId());
            token.setJoinnodeid(block.joinId());
            token.setCurrentnodeid("NONE");//尚未进入任何支路节点
            branchDao.insert(token);

            segmentService.enqueue(instance.getId(), TRIGGER_FORK, edge.getTarget(),
                    mainJob.getOperatorkey(), mainJob.getOperatorname(), "NONE", edge.getId());
        }
    }

    /**
     * 支路 ENTER：推进支路令牌游标（支路内节点的进入只动 token，<b>不</b>动实例游标——
     * 实例游标在并行期间冻结在 fork）。
     *
     * @return 1=令牌存活、游标已推进；0=令牌已作废/到达（调用方按 StaleLease 退出）
     */
    public int enterBranch(String instanceId, String edgeId, String nodeId) {
        return branchDao.updateCurrentNode(instanceId, edgeId, nodeId);
    }

    /** JOIN 汇合续跑作业入队触发；主干作业（BRANCHEDGE=NONE），锚点=join */
    public static final String TRIGGER_JOIN = "JOIN";

    /**
     * 按实线边 id 反查所属并行块（支路作业只携带支路身份，推进/到 join 需定位块）；
     * 不属于任何块返回 null。
     */
    public ParallelBlock blockOfEdge(FlowGraph graph, String edgeId) {
        for (ParallelBlock block : graph.getParallelBlocks().values()) {
            if (block.solidEdges().stream().anyMatch(e -> e.getId().equals(edgeId))) {
                return block;
            }
        }
        return null;
    }

    /**
     * 支路到达 join 三段式（在支路作业的 FINISH 短事务内调用，行锁持至提交）：
     * <ol>
     *   <li>lockJoinTokens 同序锁该 join 全部令牌；锁集含 STATE='9'（停止竞态）或
     *       找不到本支路令牌 → 抛异常回滚；</li>
     *   <li>arrive 0→1：<b>0 行同样抛异常回滚</b>，严禁当幂等吞掉（停止作废后
     *       否则会误判最后到达者）；</li>
     *   <li>计数从<b>已锁定的令牌行</b>（FOR UPDATE 锁定读=最新版本）在 Java 侧完成：
     *       除本支路外无 STATE='0' 令牌者为最后到达，同事务入队 JOIN 作业（主干、锚点 join），
     *       afterCommit 才投递。<b>不能再做普通 COUNT</b>——REPEATABLE-READ 下事务快照
     *       建于本方法之前，普通 COUNT 会把已到达票读成 STATE='0'，对称对撞时无人触发续跑。</li>
     * </ol>
     * 旧轮令牌恒为 STATE='1'、本轮恒为 '0'、停止恒为 '9'，三态天然区分轮次——
     * 无需显式"本轮支路数"参数（部分命中/F4 旧轮并存均不误判）。
     *
     * @return true=最后到达（JOIN 作业已入队）；false=非最后，本支路 done 等待
     */
    public boolean arriveAtJoin(FlowRuntimeInstance instance, ParallelBlock block,
                                FlowSegmentJob branchJob) {
        String instanceId = instance.getId();
        String joinId = block.joinId();
        String edgeId = branchJob.getBranchedge();

        List<org.farm2.flow.domain.FlowBranchToken> locked =
                branchDao.lockJoinTokens(instanceId, joinId);
        for (org.farm2.flow.domain.FlowBranchToken token : locked) {
            if ("9".equals(token.getState())) {
                throw new IllegalStateException(
                        "汇合点令牌已被作废（实例可能已停止），支路终止：" + edgeId);
            }
        }
        //本支路令牌必须限定 STATE='0'（本轮）：重入场景（join 拒绝→退回 fork 再激活）
        //下同一 EDGEID 存在旧轮 STATE='1' + 本轮 STATE='0' 两行，锁集仅按 EDGEID 排序
        //（同 EDGEID 行序不保证）——若选中旧轮令牌，arrive 的 WHERE STATE='0' 必 0 行，
        //误报"并发重复到达"（联调缺陷：退回重走第二轮全部支路到达即致命）
        org.farm2.flow.domain.FlowBranchToken own = locked.stream()
                .filter(t -> edgeId.equals(t.getEdgeid()) && "0".equals(t.getState()))
                .findFirst().orElse(null);
        if (own == null) {
            throw new IllegalStateException(
                    "锁集找不到本轮(STATE=0)支路令牌：" + edgeId
                            + "（实例=" + instanceId + "，可能为旧轮重复到达）");
        }
        if (branchDao.arrive(own.getId()) == 0) {
            throw new IllegalStateException(
                    "支路令牌置到达 0 行（已作废/并发重复到达），严禁幂等吞掉：" + edgeId);
        }

        //计数来自锁集（FOR UPDATE 读取时为当前版本）：除 own（刚 0→1）外仍有 STATE='0'
        //令牌即非最后。普通 COUNT 在 RR 下读事务旧快照（v0.10.1 热修）
        boolean hasPending = locked.stream()
                .anyMatch(t -> t != own && "0".equals(t.getState()));
        if (hasPending) {
            return false;//非最后：本支路 done 等待
        }
        //最后到达：同事务入队 JOIN 作业（主干；boundary=join，首轮先执行 join 自身）
        segmentService.enqueue(instanceId, TRIGGER_JOIN, joinId,
                branchJob.getOperatorkey(), branchJob.getOperatorname(), "NONE", "NONE");
        return true;
    }
}
