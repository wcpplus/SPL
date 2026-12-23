package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识标签导出：标签 + 标签分类 + 分类关联（skc_tag / skc_tag_category / skc_tag_category_rel）。
 * skc_tag_type / skc_type_tag 为未使用的遗留结构，不导。
 */
@Component
public class KnowTagSeedExporter implements SeedExporter {

    private final SeedTableReader reader;

    public KnowTagSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "knowtag";
    }

    @Override
    public String getTitle() {
        return "知识标签";
    }

    @Override
    public int getOrder() {
        return 55;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all("skc_tag").stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("TAGKEY"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (Map<String, Object> tag : reader.byIds("skc_tag", selectedIds)) {
            result.addRow("skc_tag", tag);
            Object tagId = tag.get("ID");
            for (Map<String, Object> rel : reader.whereEq("skc_tag_category_rel", "TAGID", tagId)) {
                result.addRow("skc_tag_category_rel", rel);
                Object categoryId = rel.get("CATEGORYID");
                if (categoryId != null) {
                    result.addRow("skc_tag_category",
                            reader.byId("skc_tag_category", String.valueOf(categoryId)));
                }
            }
        }
        return result;
    }
}
