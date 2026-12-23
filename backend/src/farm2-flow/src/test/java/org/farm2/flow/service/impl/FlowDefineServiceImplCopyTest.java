package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.flow.service.FlowInstanceServiceInter;
import org.farm2.flow.service.FlowNodeServiceInter;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowDefineServiceImpl.copyDefine：底本=草稿优先/无草稿取当前发布；
 * 定义属性继承、内联表单重映射覆盖节点 PARAS；无版本仅继承属性。
 */
@ExtendWith(MockitoExtension.class)
class FlowDefineServiceImplCopyTest {

    @Mock private FlowDefineDao flowDefineDao;
    @Mock private org.farm2.flow.dao.FlowCategoryDao flowCategoryDao;
    @Mock private FlowVersionDao flowVersionDao;
    @Mock private FlowNodeDao flowNodeDao;
    @Mock private FlowInstanceDao flowInstanceDao;
    @Mock private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Mock private FlowInstanceServiceInter flowInstanceService;
    @Mock private FlowNodeServiceInter flowNodeServiceImpl;
    @Mock private org.farm2.flow.service.FlowBiztypeServiceInter flowBiztypeService;
    @InjectMocks private FlowDefineServiceImpl service;

    private final AtomicReference<FlowDefine> insertedDefine = new AtomicReference<>();

    private FlowDefine source() {
        FlowDefine define = new FlowDefine();
        define.setId("def1");
        define.setFlowkey("SRC");
        define.setName("源流程");
        define.setScopetype("1");
        define.setScopekeys("[\"R1\"]");
        define.setTitletpl("{sys.starterName}的申请");
        define.setCategoryid("ctg1");
        define.setIcon("Promotion");
        define.setPortalTypes("leave");
        define.setStartintro("1");
        return define;
    }

    /**insert 主链最小桩：KEY 唯一 + 捕获新定义 + 同分类组含新行（位次制追加组尾） */
    private void stubInsertChain(String newKey) {
        //业务类型校验透传（动态分组表口径不在本测试范围）
        when(flowBiztypeService.normalizePortalTypes(any())).thenAnswer(inv -> inv.getArgument(0));
        when(flowDefineDao.findByKey(newKey)).thenReturn(null);
        doAnswer(inv -> {
            FlowDefine entity = inv.getArgument(0);
            entity.setId("newDef1");//模拟 SuperDao 落库时生成主键（位次制重排依赖 ID）
            insertedDefine.set(entity);
            return null;
        }).when(flowDefineDao).insert(any(FlowDefine.class));
        when(flowDefineDao.queryData(any())).thenAnswer(inv -> {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", insertedDefine.get().getId());
            row.put("SORTCODE", 0);
            return new DataResult(List.of(row), 1);
        });
    }

    private FlowNode userNode() {
        FlowNode node = new FlowNode();
        node.setNodeid("N1");
        node.setNodetype("USER_FORM");
        node.setParas("{\"formDefineId\":\"fdOld\"}");
        return node;
    }

    @Test
    void copyPrefersDraftAndRemapsInlineForms() {
        FlowDefine src = source();
        when(flowDefineDao.findById("def1")).thenReturn(src);
        stubInsertChain("SRC_COPY");
        FlowVersion draft = new FlowVersion();
        draft.setId("verD");
        draft.setFlowjson("{\"nodes\":[]}");
        draft.setNote("草稿备注");
        when(flowVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of(draft));
        List<FlowNode> nodes = List.of(userNode());
        when(flowNodeDao.findByVersionid("verD")).thenReturn(nodes);
        Map<String, String> overrides = Map.of("N1", "{\"formDefineId\":\"fdNew\"}");
        //copyDefine 会把前缀替换后的节点副本传给 copyInlineForms（非原列表），按内容用 any 桩
        when(flowInlineFormServiceImpl.copyInlineForms(eq(src), any(FlowDefine.class), any()))
                .thenReturn(overrides);

        FlowDefine copied = service.copyDefine("def1", "源流程-副本", "SRC_COPY", null);

        //定义属性继承 + 新名称/新标识/默认启用
        assertEquals("源流程-副本", copied.getName());
        assertEquals("SRC_COPY", copied.getFlowkey());
        assertEquals("ctg1", copied.getCategoryid());
        assertEquals("[\"R1\"]", copied.getScopekeys());
        assertEquals("1", copied.getState());
        //草稿版本落新定义：state=0、version=0、图与备注沿用
        ArgumentCaptor<FlowVersion> versionCap = ArgumentCaptor.forClass(FlowVersion.class);
        verify(flowVersionDao).insert(versionCap.capture());
        assertEquals(copied.getId(), versionCap.getValue().getDefineid());
        assertEquals("0", versionCap.getValue().getState());
        assertEquals(0, versionCap.getValue().getVersion());
        assertEquals("{\"nodes\":[]}", versionCap.getValue().getFlowjson());
        //节点复制带内联表单重映射覆盖；草稿命中后不再查发布
        verify(flowNodeServiceImpl).copyNodes("verD", versionCap.getValue().getId(), overrides);
        verify(flowVersionDao, never()).findByDefineidAndState("def1", "1");
    }

    @Test
    void copyFallsBackToPublishedWhenNoDraft() {
        when(flowDefineDao.findById("def1")).thenReturn(source());
        stubInsertChain("SRC_COPY");
        when(flowVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of());
        FlowVersion published = new FlowVersion();
        published.setId("verP");
        published.setFlowjson("{\"nodes\":[]}");
        when(flowVersionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of(published));
        when(flowNodeDao.findByVersionid("verP")).thenReturn(List.of());
        when(flowInlineFormServiceImpl.copyInlineForms(any(), any(), any())).thenReturn(Map.of());

        service.copyDefine("def1", "副本", "SRC_COPY", null);

        ArgumentCaptor<FlowVersion> versionCap = ArgumentCaptor.forClass(FlowVersion.class);
        verify(flowVersionDao).insert(versionCap.capture());
        verify(flowNodeServiceImpl).copyNodes(eq("verP"), eq(versionCap.getValue().getId()), any());
    }

    @Test
    void copyWithoutAnyVersionOnlyInheritsAttributes() {
        when(flowDefineDao.findById("def1")).thenReturn(source());
        stubInsertChain("SRC_COPY");
        when(flowVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of());
        when(flowVersionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of());

        FlowDefine copied = service.copyDefine("def1", "副本", "SRC_COPY", null);

        assertEquals("SRC_COPY", copied.getFlowkey());
        verify(flowVersionDao, never()).insert(any());
        verify(flowNodeServiceImpl, never()).copyNodes(anyString(), anyString(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void copyRemapsVariablePrefixEverywhere() {
        //M1 回归：表单变量引用前缀 FLOW_<源KEY>_ 须随新标识替换（图/标题模板/非表单节点 PARAS），
        //否则副本静默引用不存在的变量（发布校验对 FLOW_ 前缀 key 不做存在性硬拦）
        FlowDefine src = source();
        src.setTitletpl("{FLOW_SRC_N1.f001}的申请");
        when(flowDefineDao.findById("def1")).thenReturn(src);
        stubInsertChain("SRC2");
        FlowVersion draft = new FlowVersion();
        draft.setId("verD");
        draft.setFlowjson("{\"edges\":[{\"condition\":\"FLOW_SRC_N1.f001>3\"}]}");
        when(flowVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of(draft));
        FlowNode varNode = new FlowNode();
        varNode.setNodeid("V1");
        varNode.setNodetype("VAR_SET");
        varNode.setParas("{\"rules\":[{\"source\":\"FLOW_SRC_N1.f001\"}]}");
        when(flowNodeDao.findByVersionid("verD")).thenReturn(List.of(varNode));
        when(flowInlineFormServiceImpl.copyInlineForms(any(), any(), any())).thenReturn(Map.of());

        FlowDefine copied = service.copyDefine("def1", "副本", "SRC2", null);

        //标题模板与图 JSON 前缀已换
        assertEquals("{FLOW_SRC2_N1.f001}的申请", copied.getTitletpl());
        ArgumentCaptor<FlowVersion> versionCap = ArgumentCaptor.forClass(FlowVersion.class);
        verify(flowVersionDao).insert(versionCap.capture());
        assertEquals("{\"edges\":[{\"condition\":\"FLOW_SRC2_N1.f001>3\"}]}",
                versionCap.getValue().getFlowjson());
        //非表单节点的 PARAS 前缀替换后进入覆盖表（mock 下版本行 ID 为 null，与首用例同取捕获值比对）
        ArgumentCaptor<Map<String, String>> mapCap = ArgumentCaptor.forClass(Map.class);
        verify(flowNodeServiceImpl).copyNodes(eq("verD"), eq(versionCap.getValue().getId()), mapCap.capture());
        assertEquals("{\"rules\":[{\"source\":\"FLOW_SRC2_N1.f001\"}]}", mapCap.getValue().get("V1"));
    }

    @Test
    void copyUsesSpecifiedCategory() {
        when(flowDefineDao.findById("def1")).thenReturn(source());
        stubInsertChain("SRC_COPY");
        when(flowCategoryDao.findById("ctg2")).thenReturn(new org.farm2.flow.domain.FlowCategory());
        when(flowVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of());
        when(flowVersionDao.findByDefineidAndState("def1", "1")).thenReturn(List.of());

        FlowDefine copied = service.copyDefine("def1", "副本", "SRC_COPY", "ctg2");

        assertEquals("ctg2", copied.getCategoryid());
    }

    @Test
    void copyRejectsMissingCategory() {
        when(flowDefineDao.findById("def1")).thenReturn(source());
        when(flowCategoryDao.findById("ctgX")).thenReturn(null);

        assertThrows(RuntimeException.class,
                () -> service.copyDefine("def1", "副本", "SRC_COPY", "ctgX"));

        verify(flowDefineDao, never()).insert(any(FlowDefine.class));
    }

    @Test
    void copyRejectsOccupiedFlowkey() {
        when(flowDefineDao.findById("def1")).thenReturn(source());
        when(flowDefineDao.findByKey("SRC_COPY")).thenReturn(new FlowDefine());

        assertThrows(RuntimeException.class, () -> service.copyDefine("def1", "副本", "SRC_COPY", null));

        verify(flowDefineDao, never()).insert(any(FlowDefine.class));
    }

    @Test
    void copyRejectsBlankName() {
        when(flowDefineDao.findById("def1")).thenReturn(source());

        assertThrows(RuntimeException.class, () -> service.copyDefine("def1", " ", "SRC_COPY", null));

        verify(flowDefineDao, never()).insert(any(FlowDefine.class));
    }
}
