package org.farm2.flow.engine;

import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * FlowDetailSpecFactory：明细分组识别、数字列收集、表单去重、无发布树安全跳过。
 */
@ExtendWith(MockitoExtension.class)
class FlowDetailSpecFactoryTest {

    @Mock
    private FormVersionServiceInter formVersionService;

    private FlowGraphNode formNode(String id, String formDefineId, String formKey) {
        NodeParas paras = new NodeParas();
        paras.setFormDefineId(formDefineId);
        paras.setFormKey(formKey);
        FlowGraphNode node = new FlowGraphNode();
        node.setId(id);
        node.setType(org.farm2.flow.enums.FlowNodeType.USER_FORM);
        node.setParas(paras);
        return node;
    }

    private FormGroupNodeDto group(String gtype, String groupkey, String... fieldTypes) {
        FormGroupNodeDto g = new FormGroupNodeDto();
        g.setGtype(gtype);
        g.setGroupkey(groupkey);
        List<FormFieldNodeDto> fields = new java.util.ArrayList<>();
        int i = 1;
        for (String t : fieldTypes) {
            FormFieldNodeDto f = new FormFieldNodeDto();
            f.setFieldtype(t);
            f.setFieldkey("f00" + i++);
            fields.add(f);
        }
        g.setFields(fields);
        return g;
    }

    @Test
    void detailSpecsAreBuiltWithNumericFieldsAndFormsDeduped() {
        FlowGraph graph = new FlowGraph("start");
        //两个节点引用同一 formDefineId → 只加载一次
        graph.putNode(formNode("n1", "fd1", "FLOW_X"));
        graph.putNode(formNode("n2", "fd1", "FLOW_X"));

        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(
                group("1", "normal", "1"),               //普通分组不产出
                group("2", "items", "1", "3")            //明细：f002 数字列
        ));
        when(formVersionService.getPublished("fd1")).thenReturn(tree);

        List<DetailSpec> specs = new FlowDetailSpecFactory(formVersionService).create(graph);

        assertEquals(1, specs.size());
        assertEquals("FLOW_X.items", specs.get(0).getVkey());
        assertEquals(java.util.Set.of("f002"), specs.get(0).getNumericFieldkeys());
    }

    @Test
    void unpublishedAndNullFormTreesAreSkipped() {
        FlowGraph graph = new FlowGraph("start");
        graph.putNode(formNode("n1", "fd1", "FLOW_X"));
        graph.putNode(formNode("n2", "fd2", "FLOW_Y"));

        when(formVersionService.getPublished(anyString())).thenReturn(null);
        List<DetailSpec> specs = new FlowDetailSpecFactory(formVersionService).create(graph);
        assertTrue(specs.isEmpty());
    }
}
