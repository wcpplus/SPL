package org.farm2.flow.engine;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowBranchDao;
import org.farm2.flow.domain.FlowBranchToken;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphEdge;
import org.farm2.flow.engine.model.ParallelBlock;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * FlowParallelRuntime fork 激活测试：每命中支路插一个 STATE='0' 令牌
 * （溯源 fork / 计数键 join / 支路游标 NONE），并入队锚定首节点的支路作业；
 * 零长支路（目标=join）作业锚定 join。
 */
class FlowParallelRuntimeTest {

    private FlowBranchDao branchDao;
    private FlowSegmentServiceInter segmentService;
    private FlowParallelRuntime runtime;

    @BeforeEach
    void setUp() {
        branchDao = mock(FlowBranchDao.class);
        segmentService = mock(FlowSegmentServiceInter.class);
        runtime = new FlowParallelRuntime(branchDao, segmentService);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("starter");
        FarmUserContextLoader.put(user);
    }

    @Test
    void activateForkInsertsTokensAndBranchJobs() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        FlowGraphEdge s1 = new FlowGraphEdge("s1", "f", "b1", "", "", true);
        FlowGraphEdge s2 = new FlowGraphEdge("s2", "f", "b2", "", "", true);
        ParallelBlock block = new ParallelBlock("f", "j", List.of(s1, s2),
                Set.of("b1", "b2"),
                java.util.Map.of("s1", Set.of("b1"), "s2", Set.of("b2")));
        FlowSegmentJob mainJob = new FlowSegmentJob();
        mainJob.setOperatorkey("starter");
        mainJob.setOperatorname("张三");

        runtime.activateFork(instance, block, List.of(s1, s2), mainJob);

        ArgumentCaptor<FlowBranchToken> tokens = ArgumentCaptor.forClass(FlowBranchToken.class);
        verify(branchDao, org.mockito.Mockito.times(2)).insert(tokens.capture());
        FlowBranchToken t1 = tokens.getAllValues().get(0);
        assertEquals("0", t1.getState());
        assertEquals("ins1", t1.getInstanceid());
        assertEquals("f", t1.getSplitnodeid());
        assertEquals("s1", t1.getEdgeid());
        assertEquals("j", t1.getJoinnodeid());
        assertEquals("NONE", t1.getCurrentnodeid());

        verify(segmentService).enqueue("ins1", FlowParallelRuntime.TRIGGER_FORK,
                "b1", "starter", "张三", "NONE", "s1");
        verify(segmentService).enqueue("ins1", FlowParallelRuntime.TRIGGER_FORK,
                "b2", "starter", "张三", "NONE", "s2");
    }

    @Test
    void activateForkZeroLengthBranchJobAnchorsJoin() {
        //零长支路 f→j：支路作业锚点=join（引擎首轮直达 arriveAtJoin）
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        FlowGraphEdge s1 = new FlowGraphEdge("s1", "f", "j", "", "", true);
        ParallelBlock block = new ParallelBlock("f", "j", List.of(s1),
                Set.of(), java.util.Map.of("s1", Set.of()));
        FlowSegmentJob mainJob = new FlowSegmentJob();
        mainJob.setOperatorkey("starter");
        mainJob.setOperatorname("张三");

        runtime.activateFork(instance, block, List.of(s1), mainJob);

        verify(branchDao).insert(org.mockito.ArgumentMatchers.any(FlowBranchToken.class));
        verify(segmentService).enqueue("ins1", FlowParallelRuntime.TRIGGER_FORK,
                "j", "starter", "张三", "NONE", "s1");
    }

    //------------------------------------------------------------- blockOfEdge / arriveAtJoin（M2-5）

    private FlowBranchToken token(String id, String edgeId, String state) {
        FlowBranchToken t = new FlowBranchToken();
        t.setId(id);
        t.setEdgeid(edgeId);
        t.setState(state);
        return t;
    }

    private FlowSegmentJob branchJob() {
        FlowSegmentJob j = new FlowSegmentJob();
        j.setBranchedge("s1");
        j.setOperatorkey("starter");
        j.setOperatorname("张三");
        return j;
    }

    private ParallelBlock arriveBlock() {
        FlowGraphEdge s1 = new FlowGraphEdge("s1", "f", "b1", "", "", true);
        return new ParallelBlock("f", "j", List.of(s1),
                Set.of("b1"), java.util.Map.of("s1", Set.of("b1")));
    }

    @Test
    void blockOfEdgeFindsBlock() {
        FlowGraph graph = new FlowGraph("start");
        graph.putParallelBlock(arriveBlock());
        assertEquals("f", runtime.blockOfEdge(graph, "s1").forkId());
        assertNull(runtime.blockOfEdge(graph, "nope"));
    }

    @Test
    void arriveNotLastDoesNotEnqueueJoin() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        //锁集含另一支路 STATE='0' 令牌：Java 侧计数 pending=1（不调 countPending）
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tok1", "s1", "0"), token("tok2", "s2", "0")));
        org.mockito.Mockito.when(branchDao.arrive("tok1")).thenReturn(1);

        assertFalse(runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        //顺序固化：lock → arrive（计数来自锁集，无 countPending 调用）
        var io = inOrder(branchDao);
        io.verify(branchDao).lockJoinTokens("ins1", "j");
        io.verify(branchDao).arrive("tok1");
        verify(segmentService, never()).enqueue(
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void arriveLastEnqueuesJoinJob() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tok1", "s1", "0")));
        org.mockito.Mockito.when(branchDao.arrive("tok1")).thenReturn(1);

        assertTrue(runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        verify(segmentService).enqueue("ins1", FlowParallelRuntime.TRIGGER_JOIN,
                "j", "starter", "张三", "NONE", "NONE");
    }

    @Test
    void arriveVoidedTokenRejected() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tok1", "s1", "9")));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        verify(branchDao, never()).arrive(any());
    }

    @Test
    void arriveZeroRowRejected() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tok1", "s1", "0")));
        org.mockito.Mockito.when(branchDao.arrive("tok1")).thenReturn(0);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
    }

    @Test
    void arriveOwnTokenMissingRejected() {
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tok2", "s2", "0")));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        verify(branchDao, never()).arrive(any());
    }

    @Test
    void arriveSecondRoundArrivesCurrentTokenOverOldRound() {
        //回归（联调：退回重走第二轮到达即报"0 行"）：同 EDGEID 下旧轮 STATE='1'
        //+ 本轮 STATE='0' 两行——必须选中【本轮】令牌 arrive，旧轮行不碰
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tokOld", "s1", "1"), token("tokNew", "s1", "0")));
        org.mockito.Mockito.when(branchDao.arrive("tokNew")).thenReturn(1);

        assertTrue(runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        verify(branchDao).arrive("tokNew");
        verify(branchDao, never()).arrive("tokOld");
    }

    @Test
    void arriveOnlyOldRoundTokenRejected() {
        //锁集只有旧轮 STATE='1'（本轮令牌缺失）→ 拒，arrive 不发起
        FlowRuntimeInstance instance = new FlowRuntimeInstance();
        instance.setId("ins1");
        org.mockito.Mockito.when(branchDao.lockJoinTokens("ins1", "j"))
                .thenReturn(List.of(token("tokOld", "s1", "1")));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> runtime.arriveAtJoin(instance, arriveBlock(), branchJob()));
        verify(branchDao, never()).arrive(any());
    }
}
