package org.farm2.aiflow.app.face;

import lombok.Data;

import java.util.List;

/**
 * 知识分类最小视图（face 层 DTO），对应 know 模块的 WebTypeDto。
 * allPath 为全部上级分类路径（实现方按 getKnowViewTypes(loadPath=true) 语义加载）。
 */
@Data
public class FaceType {
    private String id;
    private String name;
    private List<FaceType> allPath;

    public FaceType() {
        super();
    }

    public FaceType(String id, String name) {
        this.id = id;
        this.name = name;
    }
}
