package org.farm2.aiflow.app.face;

/**
 * 知识正文作为 AI 素材（依赖倒置接口，由 farm2-service 的 WebKnowAiContentService 实现并注入）。
 *
 * <p>AI 运行器在后台校验阅读权限后组装知识正文+附件解析文本作为提问背景，
 * 该能力在业务聚合层；ai-flow 作为基础模块不依赖 service，由其实现本接口。</p>
 */
public interface KnowAiContentFace {

    /** 知识正文 + 当前用户有权限的附件解析文本（供 AI 提问背景使用） */
    String getKnowContentForAi(String knowId);
}
