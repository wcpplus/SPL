package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.service.FlowDefineServiceInter;
import org.farm2.form.domain.FormCategory;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.face.FormRefInfo;
import org.farm2.form.service.FormCategoryServiceInter;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowInlineFormServiceImpl.ensureNodeForms：节点 1:1 专属表单自动绑定测试。
 */
@ExtendWith(MockitoExtension.class)
class FlowInlineFormServiceImplTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock private FlowDefineServiceInter flowDefineServiceImpl;
    @Mock private FormDefineServiceInter formDefineServiceImpl;
    @Mock private FormVersionServiceInter formVersionServiceImpl;
    @Mock private FormCategoryServiceInter formCategoryServiceImpl;
    @InjectMocks private FlowInlineFormServiceImpl service;

    private FlowDefine flowDefine() {
        FlowDefine d = new FlowDefine();
        d.setFlowkey("LEAVE");
        d.setName("请假流程");
        d.setState("1");
        return d;
    }

    /** 建表单所需的最小桩：分类路径逐级新建 + 表单插入回填 ID */
    private void stubCreation() {
        when(flowDefineServiceImpl.getById("def1")).thenReturn(flowDefine());
        when(formDefineServiceImpl.getByKey("FLOW_LEAVE_N1")).thenReturn(null);
        when(formCategoryServiceImpl.getChildren(anyString())).thenReturn(List.of());
        when(formCategoryServiceImpl.insert(any(FormCategory.class))).thenAnswer(inv -> {
            FormCategory c = inv.getArgument(0);
            c.setId("cid");
            return c;
        });
        when(formDefineServiceImpl.insert(any(FormDefine.class))).thenAnswer(inv -> {
            FormDefine f = inv.getArgument(0);
            f.setId("fd1");
            return f;
        });
    }

    @Test
    void unboundUserNodeCreatesFormAndWritesParas() throws Exception {
        FlowNodeDto node = new FlowNodeDto();
        node.setNodeid("N1");
        node.setNodetype("USER_FORM");
        node.setParas("{}");

        stubCreation();
        service.ensureNodeForms("def1", List.of(node));

        JsonNode written = MAPPER.readTree(node.getParas());
        assertEquals("fd1", written.get("formDefineId").asText());
        assertEquals("FLOW_LEAVE_N1", written.get("formKey").asText());
        assertEquals("请假流程-N1", written.get("formName").asText());
        verify(formDefineServiceImpl).insert(any(FormDefine.class));
    }

    @Test
    void alreadyBoundNodeSkipsCreation() {
        FlowNodeDto node = new FlowNodeDto();
        node.setNodeid("N1");
        node.setNodetype("USER_FORM");
        node.setParas("{\"formDefineId\":\"fd9\"}");

        service.ensureNodeForms("def1", List.of(node));

        verify(flowDefineServiceImpl, never()).getById(anyString());
        verify(formDefineServiceImpl, never()).insert(any());
        assertTrue(node.getParas().contains("fd9"));
    }

    @Test
    void nonFormNodeLeftUntouched() {
        FlowNodeDto node = new FlowNodeDto();
        node.setNodeid("NE");
        node.setNodetype("END");
        node.setParas("{}");

        service.ensureNodeForms("def1", List.of(node));

        verify(flowDefineServiceImpl, never()).getById(anyString());
        assertEquals("{}", node.getParas());
    }

    // ================= 孤儿回收 =================

    @Test
    void recycleOrphansSkipsKeysStillInNewSet() {
        service.recycleOrphans(Set.of("FLOW_X_N1"), Set.of("FLOW_X_N1"));

        verify(formDefineServiceImpl, never()).getByKey(anyString());
    }

    @Test
    void recycleOrphansKeepsFormStillReferenced() {
        //回归 UnexpectedRollbackException：仍被引用必须预检保留、不发起 delete
        //（旧实现 delete 抛错被 catch 吞掉，但事务已被毒化 rollback-only）
        FormDefine form = new FormDefine();
        form.setId("fd1");
        when(formDefineServiceImpl.getByKey("FLOW_X_N1")).thenReturn(form);
        when(formDefineServiceImpl.getRefs("FLOW_X_N1"))
                .thenReturn(List.of(new FormRefInfo("流程", "X（v1·历史）")));

        service.recycleOrphans(Set.of("FLOW_X_N1"), Set.of());

        verify(formDefineServiceImpl, never()).delete(anyString());
    }

    @Test
    void recycleOrphansDeletesUnreferencedForm() {
        FormDefine form = new FormDefine();
        form.setId("fd1");
        when(formDefineServiceImpl.getByKey("FLOW_X_N1")).thenReturn(form);
        when(formDefineServiceImpl.getRefs("FLOW_X_N1")).thenReturn(List.of());

        service.recycleOrphans(Set.of("FLOW_X_N1"), Set.of());

        verify(formDefineServiceImpl).delete("fd1");
    }

    // ================= 流程复制 =================

    private FlowDefine newFlowDefine() {
        FlowDefine d = new FlowDefine();
        d.setFlowkey("LEAVE2");
        d.setName("请假流程2");
        return d;
    }

    private org.farm2.flow.domain.FlowNode boundNode(String paras) {
        org.farm2.flow.domain.FlowNode node = new org.farm2.flow.domain.FlowNode();
        node.setNodeid("N1");
        node.setNodetype("USER_FORM");
        node.setParas(paras);
        return node;
    }

    @Test
    void copyInlineFormsCopiesBoundFormAndRemapsParas() throws Exception {
        FormDefine sourceForm = new FormDefine();
        sourceForm.setId("fdOld");
        sourceForm.setFormkey("FLOW_LEAVE_N1");
        sourceForm.setName("请假流程-部门审批");
        when(formDefineServiceImpl.getById("fdOld")).thenReturn(sourceForm);
        when(formCategoryServiceImpl.getChildren(anyString())).thenReturn(List.of());
        when(formCategoryServiceImpl.insert(any(FormCategory.class))).thenAnswer(inv -> {
            FormCategory c = inv.getArgument(0);
            c.setId("cid");
            return c;
        });
        when(formDefineServiceImpl.insert(any(FormDefine.class))).thenAnswer(inv -> {
            FormDefine f = inv.getArgument(0);
            f.setId("fdNew");
            return f;
        });

        java.util.Map<String, String> overrides = service.copyInlineForms(
                flowDefine(), newFlowDefine(), List.of(boundNode("{\"formDefineId\":\"fdOld\"}")));

        //新表单：新 KEY/新名称/新分类路径；内容树整批复制
        org.mockito.ArgumentCaptor<FormDefine> formCap =
                org.mockito.ArgumentCaptor.forClass(FormDefine.class);
        verify(formDefineServiceImpl).insert(formCap.capture());
        assertEquals("FLOW_LEAVE2_N1", formCap.getValue().getFormkey());
        assertEquals("请假流程2-部门审批", formCap.getValue().getName());
        verify(formVersionServiceImpl).copyTreeToDefine("fdOld", "fdNew");
        //PARAS 重映射回写新绑定，原 PARAS 其他字段保留
        JsonNode remapped = MAPPER.readTree(overrides.get("N1"));
        assertEquals("fdNew", remapped.get("formDefineId").asText());
        assertEquals("FLOW_LEAVE2_N1", remapped.get("formKey").asText());
        assertEquals("请假流程2-部门审批", remapped.get("formName").asText());
    }

    @Test
    void copyInlineFormsKeepsOtherParasFields() throws Exception {
        FormDefine sourceForm = new FormDefine();
        sourceForm.setId("fdOld");
        sourceForm.setFormkey("FLOW_LEAVE_N1");
        sourceForm.setName("请假流程-N1");
        when(formDefineServiceImpl.getById("fdOld")).thenReturn(sourceForm);
        when(formCategoryServiceImpl.getChildren(anyString())).thenReturn(List.of());
        when(formCategoryServiceImpl.insert(any(FormCategory.class))).thenAnswer(inv -> {
            FormCategory c = inv.getArgument(0);
            c.setId("cid");
            return c;
        });
        when(formDefineServiceImpl.insert(any(FormDefine.class))).thenAnswer(inv -> {
            FormDefine f = inv.getArgument(0);
            f.setId("fdNew");
            return f;
        });

        java.util.Map<String, String> overrides = service.copyInlineForms(flowDefine(), newFlowDefine(),
                List.of(boundNode("{\"formDefineId\":\"fdOld\",\"days\":\"3\"}")));

        JsonNode remapped = MAPPER.readTree(overrides.get("N1"));
        assertEquals("3", remapped.get("days").asText());
        //节点名回退：源表单名=「流程名-节点ID」时剥离前缀得节点 ID
        assertEquals("请假流程2-N1", remapped.get("formName").asText());
    }

    @Test
    void copyInlineFormsSkipsMismatchedFormKey() {
        //防御：绑定指向的表单 KEY 与本流程节点对不上（共享/悬空），不复制、不产生覆盖
        FormDefine alien = new FormDefine();
        alien.setId("fdOld");
        alien.setFormkey("FLOW_OTHER_N1");
        when(formDefineServiceImpl.getById("fdOld")).thenReturn(alien);

        java.util.Map<String, String> overrides = service.copyInlineForms(
                flowDefine(), newFlowDefine(), List.of(boundNode("{\"formDefineId\":\"fdOld\"}")));

        assertTrue(overrides.isEmpty());
        verify(formDefineServiceImpl, never()).insert(any(FormDefine.class));
        verify(formVersionServiceImpl, never()).copyTreeToDefine(anyString(), anyString());
    }

    @Test
    void copyInlineFormsSkipsUnboundNode() {
        java.util.Map<String, String> overrides = service.copyInlineForms(
                flowDefine(), newFlowDefine(), List.of(boundNode("{}")));

        assertTrue(overrides.isEmpty());
        verify(formDefineServiceImpl, never()).getById(anyString());
    }

    @Test
    void recycleByPrefixDeletesOnlyUnreferenced() {
        FormDefine kept = new FormDefine();
        kept.setId("fdK");
        kept.setFormkey("FLOW_X_K");
        FormDefine gone = new FormDefine();
        gone.setId("fdG");
        gone.setFormkey("FLOW_X_G");
        when(formDefineServiceImpl.findByKeyPrefix("FLOW_X_")).thenReturn(List.of(kept, gone));
        when(formDefineServiceImpl.getByKey("FLOW_X_K")).thenReturn(kept);
        when(formDefineServiceImpl.getRefs("FLOW_X_K"))
                .thenReturn(List.of(new FormRefInfo("流程", "Y（草稿）")));
        when(formDefineServiceImpl.getByKey("FLOW_X_G")).thenReturn(gone);
        when(formDefineServiceImpl.getRefs("FLOW_X_G")).thenReturn(List.of());

        service.recycleByPrefix("FLOW_X_");

        verify(formDefineServiceImpl, never()).delete("fdK");
        verify(formDefineServiceImpl).delete("fdG");
    }

    @Test
    void buildInlineFormKeyRejectsOverflowFlowkey() {
        //flowkey=59 位：room=-1（旧实现 substring(0,-1) 越界崩）→ 清晰业务错
        String key59 = "A".repeat(59);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.buildInlineFormKey(key59, "N1"));
        assertTrue(e.getMessage().contains("流程标识过长"), e.getMessage());
    }

    @Test
    void buildInlineFormKeyRejectsZeroRoomFlowkey() {
        //flowkey=58 位：room=0（旧实现节点 ID 截成空串，全节点共享同一 KEY 静默串表）→ 清晰业务错
        String key58 = "A".repeat(58);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.buildInlineFormKey(key58, "N1"));
        assertTrue(e.getMessage().contains("流程标识过长"), e.getMessage());
        //边界放行：flowkey=57 位 room=1，节点 ID 截断为 1 位仍可得 KEY
        assertEquals("FLOW_" + "A".repeat(57) + "_N", service.buildInlineFormKey("A".repeat(57), "N1"));
    }
}
