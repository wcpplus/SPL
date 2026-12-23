package org.farm2.flow.service.impl;

import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * FlowDefineServiceImpl.search：批量回填当前发布版本号 PUBVERSION。
 */
@ExtendWith(MockitoExtension.class)
class FlowDefineServiceImplSearchTest {

    @Mock private FlowDefineDao flowDefineDao;
    @Mock private FlowVersionDao flowVersionDao;
    @InjectMocks private FlowDefineServiceImpl service;

    @Test
    void searchFillsPubVersionForPublishedDefines() {
        DataResult page = new DataResult(List.of(
                new java.util.HashMap<>(Map.of("ID", "def1")),
                new java.util.HashMap<>(Map.of("ID", "def2"))), 2);
        when(flowDefineDao.queryData(any())).thenReturn(page);
        //仅 def1 有发布版本
        FlowVersion v = new FlowVersion();
        v.setDefineid("def1");
        v.setVersion(3);
        when(flowVersionDao.findPublishedByDefineids(any())).thenReturn(List.of(v));

        DataResult result = service.search(DataQuery.getInstance());

        List<Map<String, Object>> rows = result.getData();
        assertEquals(3, rows.get(0).get("PUBVERSION"));
        assertFalse(rows.get(1).containsKey("PUBVERSION"));//未发布不回填
    }

    @Test
    void searchEmptyPageSkipsVersionQuery() {
        when(flowDefineDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));
        DataResult result = service.search(DataQuery.getInstance());
        assertTrue(result.getData().isEmpty());
    }
}
