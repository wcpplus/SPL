package org.farm2.flow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.enums.FlowVersionState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * FlowAppReferenceScanner 测试：命中 APP 引用；CHAT/异 key 不算；标题回退。
 */
class FlowAppReferenceScannerTest {

    private FlowVersion version(String id, String state, String flowjson) {
        FlowVersion v = new FlowVersion();
        v.setId(id);
        v.setDefineid("d1");
        v.setState(state);
        v.setFlowjson(flowjson);
        return v;
    }

    private FlowNode node(String versionid, String nodeid, String paras) {
        FlowNode n = new FlowNode();
        n.setVersionid(versionid);
        n.setNodeid(nodeid);
        n.setNodetype("AI_NODE");
        n.setParas(paras);
        return n;
    }

    private static final String FLOWJSON =
            "{\"nodes\":[{\"id\":\"ai1\",\"data\":{\"title\":\"AI 评审\"}}]}";

    private FlowAppReferenceScanner scanner(List<FlowVersion> versions,
                                            List<FlowNode> nodes) {
        FlowDefineDao defineDao = mock(FlowDefineDao.class);
        FlowDefine define = new FlowDefine();
        define.setId("d1");
        define.setName("审批流程");
        when(defineDao.findById("d1")).thenReturn(define);
        FlowVersionDao versionDao = mock(FlowVersionDao.class);
        when(versionDao.findAllNonTest()).thenReturn(versions);
        FlowNodeDao nodeDao = mock(FlowNodeDao.class);
        when(nodeDao.findAllValid()).thenReturn(nodes);
        return new FlowAppReferenceScanner(versionDao, nodeDao, defineDao,
                new ObjectMapper());
    }

    @Test
    void findsAppReference() {
        FlowVersion v = version("v1", FlowVersionState.PUBLISHED, FLOWJSON);
        FlowNode n = node("v1", "ai1",
                "{\"aiMode\":\"APP\",\"appId\":\"APPKEY\"}");

        List<FlowAppReferenceScanner.FlowAppReference> refs =
                scanner(List.of(v), List.of(n)).scan("APPKEY");

        assertEquals(1, refs.size());
        FlowAppReferenceScanner.FlowAppReference r = refs.get(0);
        assertEquals("审批流程", r.defineName());
        assertEquals("AI 评审", r.nodeName());
        assertEquals("已发布", r.versionState());
    }

    @Test
    void chatModeAndOtherAppNotReferenced() {
        FlowVersion v = version("v1", FlowVersionState.DRAFT, FLOWJSON);
        //CHAT 形态不算（无 appId 引用）
        FlowNode chat = node("v1", "ai1",
                "{\"aiMode\":\"CHAT\",\"llmClientId\":\"c1\"}");
        assertEquals(0, scanner(List.of(v), List.of(chat)).scan("APPKEY").size());

        //APP 但引用别的应用
        FlowNode other = node("v1", "ai1",
                "{\"aiMode\":\"APP\",\"appId\":\"OTHER\"}");
        assertEquals(0, scanner(List.of(v), List.of(other)).scan("APPKEY").size());
    }

    @Test
    void nodeTitleFallsBackToNodeid() {
        //flowjson 不含该节点标题 → 引用仍报，名称回退 nodeid
        FlowVersion v = version("v1", FlowVersionState.HISTORY,
                "{\"nodes\":[]}");
        FlowNode n = node("v1", "ai1",
                "{\"aiMode\":\"APP\",\"appId\":\"APPKEY\"}");

        List<FlowAppReferenceScanner.FlowAppReference> refs =
                scanner(List.of(v), List.of(n)).scan("APPKEY");

        assertEquals(1, refs.size());
        assertEquals("ai1", refs.get(0).nodeName());
        assertTrue("历史版本".equals(refs.get(0).versionState()));
    }

    @Test
    void blankAppKeyReturnsEmpty() {
        assertEquals(0, scanner(List.of(), List.of()).scan("").size());
    }
}
