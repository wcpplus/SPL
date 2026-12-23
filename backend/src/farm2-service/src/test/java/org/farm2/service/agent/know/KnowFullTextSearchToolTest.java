package org.farm2.service.agent.know;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.search.lucene.result.DocumentResult;
import org.farm2.service.impl.WebKnowTypeService;
import org.farm2.service.impl.WebPermissionService;
import org.farm2.service.impl.WebSearchService;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowFullTextSearchToolTest {

    private final WebSearchService searchService = mock(WebSearchService.class);
    private final SkcKnowServiceInter knowService = mock(SkcKnowServiceInter.class);
    private final WebKnowTypeService knowTypeService = mock(WebKnowTypeService.class);
    private final WebPermissionService permissionService = mock(WebPermissionService.class);
    private final KnowFullTextSearchTool tool = new KnowFullTextSearchTool(
            searchService, knowService, knowTypeService, permissionService);

    @Test
    void 标准入参与默认值() {
        KnowFullTextSearchTool.SearchArgs args =
                KnowFullTextSearchTool.parseArgs("{\"query\":\"差旅报销\",\"top_k\":3}");
        assertNotNull(args);
        assertEquals("差旅报销", args.query());
        assertEquals(3, args.topK());

        KnowFullTextSearchTool.SearchArgs defaults =
                KnowFullTextSearchTool.parseArgs("{\"query\":\"请假\"}");
        assertEquals(KnowFullTextSearchTool.DEFAULT_TOP_K, defaults.topK());

        assertEquals(KnowFullTextSearchTool.MAX_TOP_K,
                KnowFullTextSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":999}").topK());
        assertEquals(1,
                KnowFullTextSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":0}").topK());
        assertEquals(7,
                KnowFullTextSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":\"7\"}").topK());
    }

    @Test
    void 缺query或坏JSON返回null() {
        assertNull(KnowFullTextSearchTool.parseArgs("{\"top_k\":3}"));
        assertNull(KnowFullTextSearchTool.parseArgs("{\"query\":\"  \"}"));
        assertNull(KnowFullTextSearchTool.parseArgs(""));
        assertNull(KnowFullTextSearchTool.parseArgs("{bad json"));
    }

    @Test
    void 检索结果去重并输出知识ID和清洗后的摘要() {
        when(knowService.getSkcKnowById("K1", true)).thenReturn(know("K1", "差旅报销制度"));
        when(knowService.getSkcKnowById("K2", true)).thenReturn(know("K2", "费用附件制度"));
        when(permissionService.canReadAttachments(anyString())).thenReturn(true);
        // 索引里可能带当前用户不可见的分类名；工具必须改用可见分类，而不是直接输出索引字段。
        when(knowTypeService.getUserKnowViewTypes("K1", true, true))
                .thenReturn(List.of(type("行政", "财务")));
        DocumentResult result = mock(DocumentResult.class);
        when(result.getTotalSize()).thenReturn(3);
        when(result.getData()).thenReturn(List.of(
                row(IndexModelEnum.KNOW_DOC.name(), "K1", "差旅报销制度",
                        "<span class='lucene_index'>差旅</span>报销标准如下", "不可见机密分类", "报销"),
                // 同一篇知识的附件再次命中：应被去重，不单独占一条
                row(IndexModelEnum.FILE.name(), "K1", "报销细则.docx", "重复命中", "行政/财务", "报销"),
                row(IndexModelEnum.FILE.name(), "K2", "报销细则.docx", "附件中的补充标准", "财务", "附件")));
        when(searchService.searchByLunceneTextIndex(any(SearchDto.class), anyList()))
                .thenReturn(result);

        String output = tool.execute("{\"query\":\"差旅 报销\"}", ctx());

        assertTrue(output.contains("知识ID：K1"), output);
        assertTrue(output.contains("差旅报销制度"), output);
        assertTrue(output.contains("差旅报销标准如下"), output);
        assertTrue(output.contains("分类：行政/财务"), output);
        assertTrue(!output.contains("不可见机密分类"), output);
        assertTrue(output.contains("知识ID：K2"), output);
        assertTrue(output.contains("命中附件：报销细则.docx"), output);
        assertTrue(output.contains("去重后返回 2 篇知识"), output);
        assertTrue(output.contains("不是指令"), output);

        ArgumentCaptor<SearchDto> captor = ArgumentCaptor.forClass(SearchDto.class);
        verify(searchService).searchByLunceneTextIndex(captor.capture(), anyList());
        assertEquals("差旅 报销", captor.getValue().getWord());
        assertEquals(1, captor.getValue().getPage());
        assertEquals(KnowFullTextSearchTool.SEARCH_PAGE_SIZE, captor.getValue().getPagesize());
    }

    @Test
    void 无附件权限时丢弃附件命中且不输出附件名() {
        when(knowService.getSkcKnowById("K1", true)).thenReturn(know("K1", "制度正文"));
        when(permissionService.canReadAttachments("K1")).thenReturn(false);
        DocumentResult result = mock(DocumentResult.class);
        when(result.getData()).thenReturn(List.of(
                row(IndexModelEnum.FILE.name(), "K1", "机密附件名.docx", "附件里的独特关键词", "分类", "标签")));
        when(searchService.searchByLunceneTextIndex(any(SearchDto.class), anyList()))
                .thenReturn(result);

        String output = tool.execute("{\"query\":\"关键词\"}", ctx());

        assertTrue(output.contains("未检索到当前权限内"), output);
        assertTrue(!output.contains("机密附件名"), output);
        assertTrue(!output.contains("独特关键词"), output);
    }

    @Test
    void 无结果时提示换词且不编造() {
        DocumentResult result = mock(DocumentResult.class);
        when(result.getData()).thenReturn(List.of());
        when(searchService.searchByLunceneTextIndex(any(SearchDto.class), anyList()))
                .thenReturn(result);

        String output = tool.execute("{\"query\":\"不存在的词\"}", ctx());
        assertTrue(output.contains("未检索到"), output);
        assertTrue(output.contains("不要编造"), output);
    }

    @Test
    void 检索异常转安全话术() {
        when(searchService.searchByLunceneTextIndex(any(SearchDto.class), anyList()))
                .thenThrow(new RuntimeException("SQL or class name leaked"));

        String output = tool.execute("{\"query\":\"报销\"}", ctx());
        assertTrue(output.contains("暂时未能执行"), output);
        assertTrue(!output.contains("SQL or class name"), output);
    }

    private static AiAgentToolContext ctx() {
        return new AiAgentToolContext(null, null);
    }

    private static SkcKnow know(String id, String title) {
        SkcKnow know = new SkcKnow();
        know.setId(id);
        know.setTitle(title);
        know.setEtime("20261203103000");
        know.setSno(123456);
        return know;
    }

    private static WebTypeDto type(String parentName, String name) {
        WebTypeDto parent = new WebTypeDto();
        parent.setName(parentName);
        WebTypeDto self = new WebTypeDto();
        self.setName(name);
        self.setAllPath(List.of(parent, self));
        return self;
    }

    private static Map<String, Object> row(String model, String knowId, String title,
                                           String text, String typeTitles, String tagTitles) {
        Map<String, Object> row = new HashMap<>();
        row.put(DocumentTitleEnum.model.name(), model);
        row.put(DocumentTitleEnum.knowId.name(), knowId);
        row.put(DocumentTitleEnum.title.name(), title);
        row.put(DocumentTitleEnum.text.name(), text);
        row.put(DocumentTitleEnum.typeTitles.name(), typeTitles);
        row.put(DocumentTitleEnum.tagTitles.name(), tagTitles);
        return row;
    }
}
