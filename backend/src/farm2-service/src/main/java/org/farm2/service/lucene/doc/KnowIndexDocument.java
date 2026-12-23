package org.farm2.service.lucene.doc;

import lombok.Data;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.service.lucene.doc.enums.IndexModelEnum;
import org.farm2.skc.dto.web.WebTypeDto;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 主索引（知识/附件/任务/课程）文档构造器。
 *
 * <p>历史上用 {@code FarmDocument.addText} 写 typeIds/tagKeys，导致精确过滤字段被 IK 分词。
 * 现改为产出抽象层 {@link IndexDocument}：typeIds/tagKeys 用多值 KEYWORD（List），
 * 其中 tagKeys 写入端统一小写（查询端也 toLowerCase），typeIds 保持原大小写；
 * title/text/userName/tagTitles/typeTitles 用 TEXT。
 */
@Data
public class KnowIndexDocument {

    private IndexDocument.Builder builder;

    public KnowIndexDocument(String id, IndexModelEnum model, String knowId, String title, String text, String fileId) {
        this.builder = IndexDocument.builder(id)
                .keyword(DocumentTitleEnum.id.name(), id)
                .keyword(DocumentTitleEnum.model.name(), model.name())
                .keyword(DocumentTitleEnum.knowId.name(), knowId)
                .text(DocumentTitleEnum.title.name(), title)
                .keyword(DocumentTitleEnum.fileId.name(), fileId)
                .text(DocumentTitleEnum.text.name(), text);
    }

    public KnowIndexDocument(String id, IndexModelEnum model, String knowId, String title, String text) {
        this.builder = IndexDocument.builder(id)
                .keyword(DocumentTitleEnum.id.name(), id)
                .keyword(DocumentTitleEnum.model.name(), model.name())
                .keyword(DocumentTitleEnum.knowId.name(), knowId)
                .text(DocumentTitleEnum.title.name(), title)
                .text(DocumentTitleEnum.text.name(), text);
    }

    public KnowIndexDocument setUser(FarmUserContext user) {
        builder.keyword(DocumentTitleEnum.userKey.name(), user.getLoginname());
        builder.text(DocumentTitleEnum.userName.name(), user.getName());
        return this;
    }

    public KnowIndexDocument setTime(String etime) {
        builder.keyword(DocumentTitleEnum.etime.name(), etime);
        return this;
    }

    public IndexDocument build() {
        return builder.build();
    }

    public void setTypes(List<WebTypeDto> knowViewTypes) {
        // 直接分类 id 按顺序排列，与 typeTitles 一一对应（前端按 title 下标取 id 做结构化下钻）；
        // 祖先分类 id 追加在后面（仅用于按祖先分类下钻/权限收敛，不参与下标配对）。
        // 注意：必须用有序 List，不能用 HashSet，否则 typeIds 与 typeTitles 下标错位。
        List<String> directIds = new ArrayList<>();
        Set<String> ancestorIds = new LinkedHashSet<>();
        List<String> typeTitleList = new ArrayList<>();
        for (WebTypeDto type : knowViewTypes) {
            if (type.getId() == null) {
                continue;
            }
            directIds.add(type.getId());
            if (type.getAllPath() != null && !type.getAllPath().isEmpty()) {
                for (WebTypeDto node : type.getAllPath()) {
                    if (node.getId() != null && !node.getId().equals(type.getId())) {
                        ancestorIds.add(node.getId());
                    }
                }
                // 每个分类一条层级路径名，用逗号拼接供聚合与全文
                typeTitleList.add(type.getAllPath().stream()
                        .map(WebTypeDto::getName).collect(Collectors.joining("/")));
            } else {
                // 无层级路径（如课程/任务的单级分类）：用自身名称兜底，保证下标对齐
                typeTitleList.add(type.getName() == null ? "" : type.getName());
            }
        }
        List<String> typeIds = new ArrayList<>(directIds);
        typeIds.addAll(ancestorIds);
        if (!typeIds.isEmpty()) {
            // 多值 KEYWORD：每个 id 独立索引；typeIds 大小写与查询端传入的分类 id 保持一致（不大写转换），
            // 修复旧实现"逗号串被 IK 分词"的缺陷。
            builder.keyword(DocumentTitleEnum.typeIds.name(), typeIds);
            builder.text(DocumentTitleEnum.typeTitles.name(), String.join(",", typeTitleList));
        }
    }

    public KnowIndexDocument setTag(String tagKeys, String tagtitles) {
        // keys 与 titles 都按逗号拆分并丢弃空项，保证两者按下标一一对齐
        // （聚合层 LuceneHighlighter.aggregateTags 用同下标把 tagKey 配到 tagTitle）。
        List<String> keyList = (tagKeys == null) ? java.util.Collections.emptyList()
                : java.util.Arrays.stream(tagKeys.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty())
                        .map(String::toLowerCase).collect(Collectors.toList());
        List<String> titleList = (tagtitles == null) ? java.util.Collections.emptyList()
                : java.util.Arrays.stream(tagtitles.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty())
                        .collect(Collectors.toList());
        if (!keyList.isEmpty()) {
            // 多值 KEYWORD，写入端统一小写
            builder.keyword(DocumentTitleEnum.tagKeys.name(), keyList);
        }
        if (!titleList.isEmpty()) {
            builder.text(DocumentTitleEnum.tagTitles.name(), String.join(",", titleList));
        }
        return this;
    }
}
