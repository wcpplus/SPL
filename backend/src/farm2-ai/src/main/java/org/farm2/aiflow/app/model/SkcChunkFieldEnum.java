package org.farm2.aiflow.app.model;

import lombok.Getter;

import java.util.function.Function;

/**
 * 知识切片可装载字段枚举。
 * <p>
 * 用于 {@link org.farm2.aiflow.app.component.impl.FarmAppComponentChunkQueryImpl} 等组件配置
 * "装载内容字段"时的多选项；同时作为参考资料组装与去重的字段元数据，避免在多处硬编码字段名。
 * </p>
 * <p>
 * 注意：枚举常量名（如 {@code title}）有意与 {@link SkcChunkIndexDoc} 字段名保持一致，
 * 因此用 {@code label} 而不是 {@code title} 作为人类可读名的字段名，避免与同名枚举常量冲突。
 * </p>
 */
public enum SkcChunkFieldEnum {

    id("切片ID", SkcChunkIndexDoc::getId),
    appId("应用ID", SkcChunkIndexDoc::getAppId),
    fileId("文件ID", SkcChunkIndexDoc::getFileId),
    text("切片文本", SkcChunkIndexDoc::getText),
    title("标题", SkcChunkIndexDoc::getTitle),
    model("内容模型", SkcChunkIndexDoc::getModel),
    typeIds("分类ID", SkcChunkIndexDoc::getTypeIds),
    typeTitles("分类名称", SkcChunkIndexDoc::getTypeTitles),
    tagKeys("标签KEY", SkcChunkIndexDoc::getTagKeys),
    tagTitles("标签名称", SkcChunkIndexDoc::getTagTitles),
    //仅 TAG 切片有值（检索命中后实时判定填充，非索引字段）；渲染时空值自动跳过
    tagLevel("标签等级", SkcChunkIndexDoc::getTagLevel),
    etime("更新时间", SkcChunkIndexDoc::getEtime),
    ;

    /**
     * -- GETTER --
     *  人类可读名称（前端展示用）。
     */
    @Getter
    private final String label;
    private final Function<SkcChunkIndexDoc, String> getter;

    SkcChunkFieldEnum(String label, Function<SkcChunkIndexDoc, String> getter) {
        this.label = label;
        this.getter = getter;
    }

    /**
     * 兼容旧调用：保留 {@code getTitle()} 别名。
     */
    public String getTitle() {
        return label;
    }

    /**
     * 从切片中提取该字段的字符串值；缺失统一返回空串，便于拼接与去重。
     */
    public String extract(SkcChunkIndexDoc doc) {
        if (doc == null) {
            return "";
        }
        String v = getter.apply(doc);
        return v == null ? "" : v;
    }

    /**
     * 大小写不敏感地按枚举名匹配；匹配不到返回 null。
     */
    public static SkcChunkFieldEnum safeOf(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (SkcChunkFieldEnum e : values()) {
            if (e.name().equalsIgnoreCase(trimmed)) {
                return e;
            }
        }
        return null;
    }
}
