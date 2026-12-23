package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据字典导出：字典实体 + 字典项（dictype.ENTITYID 挂实体行 ID）。
 */
@Component
public class DictSeedExporter implements SeedExporter {

    private final SeedTableReader reader;

    public DictSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "dict";
    }

    @Override
    public String getTitle() {
        return "数据字典";
    }

    @Override
    public int getOrder() {
        return 10;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all("farm2_auth_dicentity").stream()
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("KEYID"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (Map<String, Object> entity : reader.byIds("farm2_auth_dicentity", selectedIds)) {
            result.addRow("farm2_auth_dicentity", entity);
            result.addRows("farm2_auth_dictype",
                    reader.whereEq("farm2_auth_dictype", "ENTITYID", entity.get("ID")));
        }
        return result;
    }
}
