package org.farm2.aiflow.app.face;

import lombok.Data;

/**
 * 知识标签最小视图（face 层 DTO），对应 know 模块的 SkcTag/WebTagDto。
 */
@Data
public class FaceTag {
    private String id;
    private String tagkey;
    private String name;
    /** 索引词/同义词（逗号分隔），标签分块文本拼接用 */
    private String note;
}
