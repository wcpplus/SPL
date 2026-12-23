package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 机构导出：选节点=含下级子树 + 祖先链（PARENTID/TREECODE 树）。
 */
@Component
public class OrgSeedExporter implements SeedExporter {

    private static final String TABLE = "farm2_local_org";

    private final SeedTableReader reader;

    public OrgSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "org";
    }

    @Override
    public String getTitle() {
        return "机构（选节点含下级）";
    }

    @Override
    public int getOrder() {
        return 30;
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
            // 下级子树（TREECODE 前缀，含自身）
            Object treecode = node.get("TREECODE");
            if (treecode != null) {
                result.addRows(TABLE, reader.subtree(TABLE, String.valueOf(treecode)));
            }
            // 祖先链（父未选中时保持树不断链）
            result.addRows(TABLE, reader.ancestors(TABLE, id));
        }
        return result;
    }
}
