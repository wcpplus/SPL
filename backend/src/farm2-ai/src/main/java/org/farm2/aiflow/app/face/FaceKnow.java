package org.farm2.aiflow.app.face;

import lombok.Data;

/**
 * 知识本体最小视图（face 层 DTO）。
 * ai-flow 分块管道仅消费这些字段，由 farm2-know 的 {@link ChunkKnowFace} 实现从 SkcKnow 转换，
 * 使 ai-flow 不反向依赖知识模块的领域类（ai-flow 下沉为基础模块的依赖倒置约定）。
 */
@Data
public class FaceKnow {
    private String id;
    private String title;
    private String etime;
    private String state;
}
