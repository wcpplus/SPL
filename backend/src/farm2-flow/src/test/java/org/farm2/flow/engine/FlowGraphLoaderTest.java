package org.farm2.flow.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.engine.model.FlowGraph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FlowGraphLoader 解析与缓存测试。
 */
@ExtendWith(MockitoExtension.class)
class FlowGraphLoaderTest {

    @Mock
    private FlowNodeDao flowNodeDao;

    private FlowGraphLoader loader;

    @BeforeEach
    void setUp() {
        loader = new FlowGraphLoader(new ObjectMapper(), flowNodeDao);
    }

    private FlowVersion version(String id, String flowjson) {
        FlowVersion v = new FlowVersion();
        v.setId(id);
        v.setFlowjson(flowjson);
        v.setDefineid("def1");
        return v;
    }

    @Test
    void parsesTopologyAndParas() {
        String json = "{"
                + "\"nodes\":["
                + "{\"id\":\"start\",\"type\":\"START\",\"data\":{\"title\":\"发起\"}},"
                + "{\"id\":\"n1\",\"type\":\"USER_FORM\",\"data\":{\"title\":\"初审\"}},"
                + "{\"id\":\"end\",\"type\":\"END\",\"data\":{\"title\":\"结束\"}}"
                + "],"
                + "\"edges\":["
                + "{\"id\":\"e1\",\"source\":\"start\",\"target\":\"n1\",\"data\":{\"condition\":\"\"}},"
                + "{\"id\":\"e2\",\"source\":\"n1\",\"target\":\"end\",\"data\":{\"condition\":\"x==1\"}}"
                + "]}";

        FlowNode nodeRow = new FlowNode();
        nodeRow.setNodeid("n1");
        nodeRow.setParas("{\"assigneeRule\":\"USER\",\"assigneeKeys\":[\"u1\"]}");
        when(flowNodeDao.findByVersionid("v1")).thenReturn(List.of(nodeRow));

        FlowGraph graph = loader.load(version("v1", json));

        assertEquals("start", graph.getStartId());
        assertEquals(3, graph.getNodes().size());
        assertEquals("初审", graph.node("n1").getTitle());
        assertEquals(1, graph.outOf("start").size());
        assertEquals(1, graph.outOf("n1").size());
        assertEquals("x==1", graph.outOf("n1").get(0).getCondition());
        assertNotNull(graph.node("n1").getParas());
        assertEquals("USER", graph.node("n1").getParas().getAssigneeRule());
        assertEquals(List.of("u1"), graph.node("n1").getParas().getAssigneeKeys());
    }

    @Test
    void parsedGraphIsCachedByVersionId() {
        String json = "{\"nodes\":[{\"id\":\"start\",\"type\":\"START\"}]}";
        when(flowNodeDao.findByVersionid("v1")).thenReturn(List.of());

        FlowVersion v = version("v1", json);
        loader.load(v);
        loader.load(v);

        verify(flowNodeDao, times(1)).findByVersionid("v1");
    }

    @Test
    void invalidFlowjsonThrows() {
        FlowVersion v = version("v1", "not-json");
        assertThrows(RuntimeException.class, () -> loader.load(v));
    }

    @Test
    void missingStartNodeThrows() {
        FlowVersion v = version("v1",
                "{\"nodes\":[{\"id\":\"n1\",\"type\":\"USER_FORM\"}]}");
        assertThrows(RuntimeException.class, () -> loader.load(v));
    }
}
