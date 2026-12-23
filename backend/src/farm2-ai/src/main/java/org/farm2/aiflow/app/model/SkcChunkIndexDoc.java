package org.farm2.aiflow.app.model;

/**
 * 存储切片索引信息
 */

import lombok.Data;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 存储切片索引信息
 */
@Data
public class SkcChunkIndexDoc implements Serializable {

    private static final long serialVersionUID = 1L;
    private String id;

    /**
     * 对应: doc.addString(DocumentTitleEnum.appId.name(), info.getAppid());
     * 应用ID
     */
    private String appId;

    /**
     * 对应: doc.addString(DocumentTitleEnum.fileId.name(), info.getFileid());
     * 文件ID
     */
    private String fileId;

    /**
     * 对应: doc.addText(DocumentTitleEnum.text.name(), info.getChunktext());
     * 切片文本内容
     */
    private String text;

    /**
     * 对应: doc.addString(DocumentTitleEnum.title.name(), info.getApptitle());
     * 应用/文档标题
     */
    private String title;

    /**
     * 对应: doc.addString(DocumentTitleEnum.model.name(), info.getAppmodel());
     * 应用模型类型 (例如: FQA, KNOW)
     */
    private String model;

    /**
     * 对应: doc.addString(DocumentTitleEnum.typeIds.name(), ...);
     * 分类ID集合 (逗号分隔字符串)
     * 来源: FQA模式下的 fqa.getTypes() 或 KNOW模式下的 types
     */
    private String typeIds;

    /**
     * 对应: doc.addString(DocumentTitleEnum.typeTitles.name(), ...);
     * 分类名称集合 (逗号分隔字符串)
     * 来源: FQA模式下的 fqa.getTypes() 或 KNOW模式下的 types
     */
    private String typeTitles;

    /**
     * 对应: doc.addString(DocumentTitleEnum.tagKeys.name(), ...);
     * 标签Key集合 (逗号分隔字符串)
     * 来源: FQA模式下的 fqa.getTags() 或 KNOW模式下的 tags
     */
    private String tagKeys;

    /**
     * 对应: doc.addString(DocumentTitleEnum.tagTitles.name(), ...);
     * 标签名称/标题集合 (逗号分隔字符串)
     * 来源: FQA模式下的 fqa.getTags() 或 KNOW模式下的 tags
     */
    private String tagTitles;

    private String etime;

    /**
     * 标签等级中文名（领域/实体/场景/管理），仅 TAG 切片有值。
     * 非索引字段：检索命中后由 FarmAppComponentChunkQueryImpl 实时判定填充
     * （SkcTagServiceInter#resolveTagLevel，带缓存，与标签分级判定同源），
     * 不从索引/库表读取，因此等级变更即时生效、无需重建索引。
     */
    private String tagLevel;

    public static List<Map<String, Object>> getListMap(List<SkcChunkIndexDoc> docs) {
        return docs.stream().map(SkcChunkIndexDoc::toMap).collect(Collectors.toList());
    }

    private Map<String, Object> toMap() {
        Map<String, Object> map = new java.util.HashMap<>();
        map.put("id", id);
        map.put("appId", appId);
        map.put("fileId", fileId);
        map.put("text", text);
        map.put("title", title);
        map.put("model", model);
        map.put("typeIds", typeIds);
        map.put("typeTitles", typeTitles);
        map.put("tagKeys", tagKeys);
        map.put("tagTitles", tagTitles);
        map.put("etime", etime);
        map.put("tagLevel", tagLevel);
        return map;
    }

    public SkcChunkIndexDoc() {
        super();
    }

    public SkcChunkIndexDoc(Map<String, Object> map) {
        this.setId(asString(map.get(DocumentTitleEnum.id.name())));
        this.setEtime(asString(map.get(DocumentTitleEnum.etime.name())));
        // tagKeys/typeIds 在新引擎中是多值 KEYWORD，命中文档里可能是 String 或 List<String>，
        // 这里统一还原为逗号分隔串，保持对外字段契约不变。
        this.setTagKeys(joinMulti(map.get(DocumentTitleEnum.tagKeys.name())));
        this.setTagTitles(asString(map.get(DocumentTitleEnum.tagTitles.name())));
        this.setAppId(asString(map.get(DocumentTitleEnum.appId.name())));
        this.setFileId(asString(map.get(DocumentTitleEnum.fileId.name())));
        this.setText(asString(map.get(DocumentTitleEnum.text.name())));
        this.setTitle(asString(map.get(DocumentTitleEnum.title.name())));
        this.setModel(asString(map.get(DocumentTitleEnum.model.name())));
        this.setTypeIds(joinMulti(map.get(DocumentTitleEnum.typeIds.name())));
        this.setTypeTitles(asString(map.get(DocumentTitleEnum.typeTitles.name())));
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    private static String joinMulti(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.util.List<?>) {
            return ((java.util.List<?>) value).stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining(","));
        }
        return value.toString();
    }
}