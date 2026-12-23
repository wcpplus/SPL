package org.farm2.flow.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.segment.FlowSegmentDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * FlowSegmentServiceImpl 入队测试（v0.10.0 支路身份）：6 参主干签名落 BRANCHEDGE='NONE'；
 * 7 参签名支路值透传；null/空归一 NONE（SuperDao 插入会显式带列，不能依赖列 DEFAULT）。
 */
class FlowSegmentServiceImplTest {

    private FlowSegmentJobDao segmentJobDao;
    private FlowSegmentDispatcher dispatcher;
    private FlowSegmentServiceImpl service;

    @BeforeEach
    void setUp() {
        segmentJobDao = mock(FlowSegmentJobDao.class);
        dispatcher = mock(FlowSegmentDispatcher.class);
        service = new FlowSegmentServiceImpl();
        //注入私有依赖（测试不启 Spring）
        org.farm2.tools.bean.FarmBeanUtils.copyProperties(
                java.util.Map.of("segmentJobDao", segmentJobDao, "dispatcher", dispatcher),
                service);
        //审计骨架需要当前用户上下文（worker/请求线程外为空会容错，显式放一个避免环境差异）
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("tester");
        FarmUserContextLoader.put(user);
    }

    private FlowSegmentJob enqueuedJob() {
        ArgumentCaptor<FlowSegmentJob> captor = ArgumentCaptor.forClass(FlowSegmentJob.class);
        verify(segmentJobDao).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    void sixArgSignatureDefaultsBranchedgeToNone() {
        service.enqueue("ins1", "START", "n1", "tester", "测试员", "NONE");
        FlowSegmentJob job = enqueuedJob();
        assertEquals("NONE", job.getBranchedge());
    }

    @Test
    void sevenArgSignatureCarriesBranchedge() {
        service.enqueue("ins1", "COMPLETE", "n2", "tester", "测试员", "NONE", "solid-edge-1");
        assertEquals("solid-edge-1", enqueuedJob().getBranchedge());
    }

    @Test
    void blankBranchedgeNormalizedToNone() {
        service.enqueue("ins1", "JOIN", "j", "tester", "测试员", "NONE", "  ");
        assertEquals("NONE", enqueuedJob().getBranchedge());
    }

    // ---------- v0.21 ACTIVEGUARD 代码维护口径：入队（STATE=0 活跃）必须置 实例:支路 ----------

    @Test
    void enqueueSetsActiveguardForMainBranch() {
        service.enqueue("ins1", "START", "n1", "tester", "测试员", "NONE");
        // 主干作业：BRANCHEDGE='NONE'，守卫值=实例:NONE（唯一索引挡同实例第二个主干活跃作业）
        assertEquals("ins1:NONE", enqueuedJob().getActiveguard());
    }

    @Test
    void enqueueSetsActiveguardForSideBranch() {
        service.enqueue("ins1", "COMPLETE", "n2", "tester", "测试员", "NONE", "solid-edge-1");
        // 支路作业：守卫值=实例:支路边（不同支路可并存活跃，同支路互斥）
        assertEquals("ins1:solid-edge-1", enqueuedJob().getActiveguard());
    }

    @Test
    void enqueueActiveguardUsesNormalizedBranchedge() {
        // 支路空白归一 NONE 后守卫同样归一（与旧生成列表达式 CONCAT(INSTANCEID,':',BRANCHEDGE) 同口径）
        service.enqueue("ins1", "JOIN", "j", "tester", "测试员", "NONE", "  ");
        assertEquals("ins1:NONE", enqueuedJob().getActiveguard());
    }
}
