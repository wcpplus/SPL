package org.farm2.aiflow.app.agent.tool.impl;

import org.farm2.aiflow.app.face.KnowAttachmentAccessFace;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link KnowRagSearchTool} 单测：入参解析（弱模型漏参/乱参兜底）与长度预算常量。
 * 检索执行路径依赖 Spring 上下文（Farm2BeanFactory），留测试面板联调验证。
 */
class KnowRagSearchToolTest {

    @Test
    void 标准入参解析() {
        KnowRagSearchTool.RagArgs args = KnowRagSearchTool.parseArgs(
                "{\"query\":\"请假制度\",\"top_k\":3}");
        assertNotNull(args);
        assertEquals("请假制度", args.query());
        assertEquals(3, args.topK());
    }

    @Test
    void 缺topk给默认值() {
        KnowRagSearchTool.RagArgs args = KnowRagSearchTool.parseArgs("{\"query\":\"报销流程\"}");
        assertNotNull(args);
        assertEquals(KnowRagSearchTool.DEFAULT_TOP_K, args.topK());
    }

    @Test
    void topk超界收敛到硬上限() {
        assertEquals(KnowRagSearchTool.MAX_TOP_K,
                KnowRagSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":999}").topK());
        assertEquals(1, KnowRagSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":0}").topK());
        assertEquals(1, KnowRagSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":-5}").topK());
    }

    @Test
    void topk乱参给默认值() {
        // 弱模型把数字写成字符串数字：尽量兼容
        assertEquals(7, KnowRagSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":\"7\"}").topK());
        // 完全无法解析：回退默认
        assertEquals(KnowRagSearchTool.DEFAULT_TOP_K,
                KnowRagSearchTool.parseArgs("{\"query\":\"x\",\"top_k\":\"abc\"}").topK());
    }

    @Test
    void 缺query返回null() {
        assertNull(KnowRagSearchTool.parseArgs("{\"top_k\":3}"));
        assertNull(KnowRagSearchTool.parseArgs("{\"query\":\"  \"}"));
        assertNull(KnowRagSearchTool.parseArgs("{}"));
        assertNull(KnowRagSearchTool.parseArgs(""));
        assertNull(KnowRagSearchTool.parseArgs(null));
        assertNull(KnowRagSearchTool.parseArgs("{not json"));
    }

    @Test
    void 长度预算常量符合方案三档() {
        // 方案第七节：top_k 默认 5 上限 10、单片段 800 字、总量 6000 字
        assertEquals(5, KnowRagSearchTool.DEFAULT_TOP_K);
        assertEquals(10, KnowRagSearchTool.MAX_TOP_K);
        assertEquals(800, KnowRagSearchTool.MAX_CHUNK_CHARS);
        assertEquals(6000, KnowRagSearchTool.MAX_TOTAL_CHARS);
    }

    @Test
    void schema声明query必填() {
        String schema = new KnowRagSearchTool().parametersJsonSchema();
        assertTrue(schema.contains("\"query\""));
        assertTrue(schema.contains("\"required\":[\"query\"]"));
    }

    @Test
    void 附件切片按附件权限过滤且正文切片保留() {
        SkcChunkIndexDoc main = chunk("K1", "NONE");
        SkcChunkIndexDoc deniedFile = chunk("K1", "F1");
        SkcChunkIndexDoc allowedFile = chunk("K2", "F2");
        KnowAttachmentAccessFace face = knowId -> "K2".equals(knowId);

        List<SkcChunkIndexDoc> result = KnowRagSearchTool.filterByAttachmentPermission(
                List.of(main, deniedFile, allowedFile), face);

        assertEquals(2, result.size());
        assertTrue(result.contains(main));
        assertTrue(result.contains(allowedFile));
        assertTrue(!result.contains(deniedFile));

        // 权限实现缺失或抛异常时均失败关闭：附件不返回，知识正文仍可用。
        List<SkcChunkIndexDoc> noFace = KnowRagSearchTool.filterByAttachmentPermission(
                List.of(main, deniedFile), null);
        assertEquals(1, noFace.size());
        assertTrue(noFace.contains(main));

        KnowAttachmentAccessFace throwingFace = knowId -> {
            throw new IllegalStateException("perm cache down");
        };
        List<SkcChunkIndexDoc> errorFace = KnowRagSearchTool.filterByAttachmentPermission(
                List.of(main, deniedFile), throwingFace);
        assertEquals(1, errorFace.size());
        assertTrue(errorFace.contains(main));
    }

    private static SkcChunkIndexDoc chunk(String knowId, String fileId) {
        SkcChunkIndexDoc doc = new SkcChunkIndexDoc();
        doc.setAppId(knowId);
        doc.setFileId(fileId);
        doc.setTitle("知识" + knowId);
        doc.setText("片段内容");
        return doc;
    }

    @Test
    void 回灌片段带知识ID供详情工具接力() {
        SkcChunkIndexDoc doc = new SkcChunkIndexDoc();
        doc.setAppId("K1001");
        doc.setTitle("差旅制度");
        doc.setText("住宿标准为……");

        String output = new KnowRagSearchTool().render(List.of(doc), 5, "测试检索");

        assertTrue(output.contains("差旅制度"), output);
        assertTrue(output.contains("知识ID：K1001"), output);
        assertTrue(output.contains("know_detail_get"), output);
    }
}
