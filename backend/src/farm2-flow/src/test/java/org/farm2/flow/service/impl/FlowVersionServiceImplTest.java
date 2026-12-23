package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.flow.service.FlowNodeServiceInter;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowVersionServiceImpl：保存草稿时委托内联表单服务做节点专属表单自动绑定（ensure）。
 */
@ExtendWith(MockitoExtension.class)
class FlowVersionServiceImplTest {

    @Mock private FlowVersionDao flowVersionDao;
    @Mock private FlowNodeServiceInter flowNodeServiceImpl;
    @Mock private FormDefineServiceInter formDefineServiceImpl;
    @Mock private FormVersionServiceInter formVersionServiceImpl;
    @Mock private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Mock private org.farm2.flow.engine.FlowConditionEvaluator conditionEvaluator;
    @InjectMocks private FlowVersionServiceImpl service;

    @Test
    void saveDraftDelegatesEnsureThenPersistsNodes() {
        FlowNodeDto node = new FlowNodeDto();
        node.setNodeid("N1");
        node.setNodetype("USER_FORM");
        node.setParas("{}");
        FlowDraftDto draftDto = new FlowDraftDto();
        draftDto.setNodes(List.of(node));

        FlowVersion draftRow = new FlowVersion();
        draftRow.setId("v1");
        draftRow.setDefineid("def1");
        when(flowVersionDao.findByDefineidAndState("def1", FlowVersionState.DRAFT))
                .thenReturn(List.of(draftRow));
        //孤儿回收差集：loadNodes 无 FLOW 引用 → 不触发 getByKey
        when(flowNodeServiceImpl.loadNodes("v1")).thenReturn(List.of());

        service.saveDraft("def1", draftDto);

        //关键：先委托 ensure（含全部节点），再落节点
        verify(flowInlineFormServiceImpl).ensureNodeForms(eq("def1"), eq(List.of(node)));
        verify(flowNodeServiceImpl).saveNodes(eq("v1"), any());
    }

    @Test
    void resetToPublishedRestoresFlowDraftAndFormDrafts() {
        //当前发布版本 → 流程草稿；引用表单草稿重置为已发布
        FlowVersion published = new FlowVersion();
        published.setId("vpub");
        published.setDefineid("def1");
        published.setState(FlowVersionState.PUBLISHED);
        published.setVersion(3);
        when(flowVersionDao.findByDefineidAndState("def1", FlowVersionState.PUBLISHED))
                .thenReturn(List.of(published));
        //节点引用一个内联表单（buildDto.loadNodes）
        FlowNodeDto node = new FlowNodeDto();
        node.setParas("{\"formKey\":\"FLOW_X_N1\",\"formDefineId\":\"fdForm\"}");
        when(flowNodeServiceImpl.loadNodes("vpub")).thenReturn(List.of(node));
        FlowVersion draftRow = new FlowVersion();
        draftRow.setId("vdraft");
        when(flowVersionDao.findByDefineidAndState("def1", FlowVersionState.DRAFT))
                .thenReturn(List.of(draftRow));
        //persistDraft 孤儿回收差集
        when(flowNodeServiceImpl.loadNodes("vdraft")).thenReturn(List.of());
        //表单已发布树（用于重置表单草稿）
        org.farm2.form.dto.FormTreeDto formPublished = new org.farm2.form.dto.FormTreeDto();
        formPublished.setGroups(List.of());
        org.mockito.Mockito.when(formVersionServiceImpl.getPublished("fdForm"))
                .thenReturn(formPublished);

        service.resetToPublished("def1");

        verify(flowNodeServiceImpl).saveNodes(eq("vdraft"), any());
        verify(formVersionServiceImpl).saveDraft(eq("fdForm"), any());
    }

    @Test
    void persistDraftDelegatesOrphanRecyclingToInlineFormService() {
        //孤儿回收已收敛进 FlowInlineFormService（getRefs 预检口径）：
        //此处只验委托参数——保存前旧引用 FLOW_X_N1，saveNodes 重建后不再引用
        FlowVersion draftRow = new FlowVersion();
        draftRow.setId("v1");
        when(flowVersionDao.findByDefineidAndState("def1", FlowVersionState.DRAFT))
                .thenReturn(List.of(draftRow));
        FlowNodeDto oldNode = new FlowNodeDto();
        oldNode.setNodeid("N1");
        oldNode.setParas("{\"formKey\":\"FLOW_X_N1\",\"formDefineId\":\"fdForm\"}");
        when(flowNodeServiceImpl.loadNodes("v1"))
                .thenReturn(List.of(oldNode))
                .thenReturn(List.of());

        service.saveDraft("def1", new FlowDraftDto());

        verify(flowInlineFormServiceImpl).recycleOrphans(
                java.util.Set.of("FLOW_X_N1"), java.util.Set.of());
    }

    @Test
    void resetToPublishedRejectsWhenNeverPublished() {
        when(flowVersionDao.findByDefineidAndState("def1", FlowVersionState.PUBLISHED))
                .thenReturn(List.of());
        assertThrows(RuntimeException.class, () -> service.resetToPublished("def1"));
    }

    @Test
    void getVersionsPutsDraftFirstThenVersionDesc() {
        FlowVersion draft = versionRow("vd", FlowVersionState.DRAFT, 0);
        FlowVersion pub = versionRow("vp", FlowVersionState.PUBLISHED, 2);
        FlowVersion hist = versionRow("vh", FlowVersionState.HISTORY, 1);
        //DAO 按版本倒序返回（草稿因版本=0 在最后）
        when(flowVersionDao.findByDefineid("def1")).thenReturn(List.of(pub, hist, draft));

        List<FlowVersion> rows = service.getVersions("def1");

        assertEquals(List.of("vd", "vp", "vh"),
                rows.stream().map(FlowVersion::getId).collect(java.util.stream.Collectors.toList()));
    }

    private FlowVersion versionRow(String id, String state, int version) {
        FlowVersion v = new FlowVersion();
        v.setId(id);
        v.setState(state);
        v.setVersion(version);
        return v;
    }
}
