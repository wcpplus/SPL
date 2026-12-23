package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识分类导出：选节点含下级子树 + 祖先链；含分类-标签关联行（skc_type_tag）。
 * 知识条目本身不导（内容数据非种子）。
 */
@Component
public class KnowTypeSeedExporter implements SeedExporter {

    private static final String TABLE = "skc_type";

    private final SeedTableReader reader;

    public KnowTypeSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "knowtype";
    }

    @Override
    public String getTitle() {
        return "知识分类（选节点含下级）";
    }

    @Override
    public int getOrder() {
        return 50;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(TABLE).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("TREECODE"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (String id : selectedIds) {
            Map<String, Object> node = reader.byId(TABLE, id);
            if (node == null) {
                continue;
            }
            Object treecode = node.get("TREECODE");
            if (treecode != null) {
                result.addRows(TABLE, reader.subtree(TABLE, String.valueOf(treecode)));
            }
            result.addRows(TABLE, reader.ancestors(TABLE, id));
        }
        // 分类-标签关联（随分类带出；标签本体由知识标签导出项承载）
        for (String typeId : result.rowIdsOf(TABLE)) {
            result.addRows("skc_type_tag", reader.whereEq("skc_type_tag", "TYPEID", typeId));
        }
        return result;
    }
}
