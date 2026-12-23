package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.flow.service.FlowInstanceServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowDefineServiceImpl.delete：正式运行中/异常实例拒删；
 * DEBUG 试运行实例不拦截且随删除级联物理回收。
 */
@ExtendWith(MockitoExtension.class)
class FlowDefineServiceImplDeleteTest {

    @Mock private FlowDefineDao flowDefineDao;
    @Mock private FlowVersionDao flowVersionDao;
    @Mock private FlowNodeDao flowNodeDao;
    @Mock private FlowInstanceDao flowInstanceDao;
    @Mock private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Mock private FlowInstanceServiceInter flowInstanceService;
    @InjectMocks private FlowDefineServiceImpl service;

    private FlowDefine define() {
        FlowDefine define = new FlowDefine();
        define.setId("def1");
        define.setFlowkey("FLOW_X");
        define.setName("分支测试");
        return define;
    }

    @Test
    void deleteBlockedByActiveFormalInstance() {
        //正式实例运行中/异常：拒删，且不触碰试运行级联
        when(flowDefineDao.findById("def1")).thenReturn(define());
        when(flowInstanceDao.countByFlowkeyAndStates(eq("FLOW_X"), anySet())).thenReturn(1);

        assertThrows(RuntimeException.class, () -> service.delete("def1"));

        verify(flowInstanceService, never()).clearDebugInstances(anyString());
        verify(flowDefineDao, never()).deleteById(anyString());
    }

    @Test
    void deleteCascadesDebugInstancesWhenNoActiveFormal() {
        //无正式活跃实例（DEBUG 已被 DAO 层排除计数）：放行并级联回收试运行实例
        when(flowDefineDao.findById("def1")).thenReturn(define());
        when(flowInstanceDao.countByFlowkeyAndStates(eq("FLOW_X"), anySet())).thenReturn(0);
        FlowVersion version = new FlowVersion();
        version.setId("ver1");
        when(flowVersionDao.findByDefineid("def1")).thenReturn(List.of(version));

        service.delete("def1");

        //级联顺序：先清试运行实例，再删节点参数/内联表单/版本/定义
        verify(flowInstanceService).clearDebugInstances("FLOW_X");
        verify(flowNodeDao).deleteByVersionid("ver1");
        verify(flowInlineFormServiceImpl).recycleByPrefix("FLOW_FLOW_X_");
        verify(flowVersionDao).deleteByDefineid("def1");
        verify(flowDefineDao).deleteById("def1");
    }

    @Test
    void deleteCascadeOrderDebugBeforeVersions() {
        //回归：试运行级联必须发生在版本行删除之前（实例锚定版本快照，先删实例行）
        when(flowDefineDao.findById("def1")).thenReturn(define());
        when(flowInstanceDao.countByFlowkeyAndStates(eq("FLOW_X"), anySet())).thenReturn(0);
        when(flowVersionDao.findByDefineid("def1")).thenReturn(List.of());

        service.delete("def1");

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(
                flowInstanceService, flowVersionDao);
        order.verify(flowInstanceService).clearDebugInstances("FLOW_X");
        order.verify(flowVersionDao).deleteByDefineid("def1");
    }
}
