package org.farm2.llm.service.impl;

import org.farm2.llm.dao.LlmClientDao;
import org.farm2.llm.domain.LlmClient;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link LlmClientServiceImpl#getAutoToolableClient} 单测：MODELLEVEL 最高者优先、
 * 空候选返回 null。isCache=false 旁路缓存直跑 creator（TOOLABLE=1 过滤在 SQL 层，
 * 此处喂入即"已过滤"候选；SQL 过滤条件随联调验收）。
 */
@ExtendWith(MockitoExtension.class)
class LlmClientServiceImplToolableTest {

    @Mock
    private LlmClientDao llmClientDao;
    @InjectMocks
    private LlmClientServiceImpl service;

    private static Map<String, Object> row(String modelkey, Integer modellevel) {
        Map<String, Object> row = new HashMap<>();
        row.put("MODELKEY", modelkey);
        row.put("MODELLEVEL", modellevel);
        return row;
    }

    @Test
    void 取MODELLEVEL最高者() {
        when(llmClientDao.queryData(any())).thenReturn(new DataResult(List.of(
                row("qwen-low", 0), row("qwen-high", 2), row("qwen-mid", 1)), 3));

        LlmClient client = service.getAutoToolableClient(false);

        assertEquals("qwen-high", client.getModelkey());
    }

    @Test
    void MODELLEVEL空值视为0() {
        when(llmClientDao.queryData(any())).thenReturn(new DataResult(List.of(
                row("qwen-null", null), row("qwen-low", 0)), 2));

        LlmClient client = service.getAutoToolableClient(false);

        // 同级（都视为 0）保持库返回序取先出现者
        assertEquals("qwen-null", client.getModelkey());
    }

    @Test
    void 无候选返回null() {
        when(llmClientDao.queryData(any())).thenReturn(new DataResult(List.of(), 0));

        assertNull(service.getAutoToolableClient(false));
    }
}
