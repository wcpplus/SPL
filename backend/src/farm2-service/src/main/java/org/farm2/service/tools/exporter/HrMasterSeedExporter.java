package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HR 主数据导出：岗位序列/职等/职级/职务。
 * 组内级联：职级→带所属序列与职等；职务→带所挂职等。
 * 选项 ID 带表名前缀（同面板多表区分），collect 解析前缀分表取数。
 */
@Component
public class HrMasterSeedExporter implements SeedExporter {

    private static final String SERIES = "hr_job_series";
    private static final String GRADE = "hr_job_grade";
    private static final String LEVEL = "hr_job_level";
    private static final String DUTY = "hr_duty";

    private final SeedTableReader reader;

    public HrMasterSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "hrmaster";
    }

    @Override
    public String getTitle() {
        return "HR主数据（序列/职等/职级/职务）";
    }

    @Override
    public int getOrder() {
        return 20;
    }

    @Override
    public List<SeedOption> options() {
        List<SeedOption> options = new ArrayList<>();
        addOptions(options, SERIES, "序列");
        addOptions(options, GRADE, "职等");
        addOptions(options, LEVEL, "职级");
        addOptions(options, DUTY, "职务");
        return options;
    }

    private void addOptions(List<SeedOption> options, String table, String typeName) {
        reader.all(table).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .forEach(row -> options.add(new SeedOption(table + ":" + row.get("ID"),
                        typeName + " · " + row.get("NAME"), String.valueOf(row.get("CODE")))));
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (String compositeId : selectedIds) {
            String[] parts = compositeId.split(":", 2);
            if (parts.length != 2) {
                continue;
            }
            String table = parts[0];
            String id = parts[1];
            Map<String, Object> row = reader.byId(table, id);
            if (row == null) {
                continue;
            }
            result.addRow(table, row);
            // 组内级联：职级→序列+职等；职务→职等
            if (LEVEL.equals(table)) {
                addIfPresent(result, SERIES, row.get("SERIESID"));
                addIfPresent(result, GRADE, row.get("GRADEID"));
            }
            if (DUTY.equals(table)) {
                addIfPresent(result, GRADE, row.get("GRADEID"));
            }
        }
        return result;
    }

    private void addIfPresent(SeedCollectResult result, String table, Object id) {
        if (id != null && !"NONE".equals(String.valueOf(id))) {
            result.addRow(table, reader.byId(table, String.valueOf(id)));
        }
    }
}
