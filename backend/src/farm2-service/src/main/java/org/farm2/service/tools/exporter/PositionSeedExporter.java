package org.farm2.service.tools.exporter;

import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 岗位导出：岗位行 + 默认角色行（hr_position_role）。
 * 引用声明：机构/序列/职级/职等/职务（包内含则满足，否则 preview 警示）+ 默认角色（级联）。
 */
@Component
public class PositionSeedExporter implements SeedExporter {

    private static final String TABLE = "hr_position";

    private final SeedTableReader reader;

    public PositionSeedExporter(SeedTableReader reader) {
        this.reader = reader;
    }

    @Override
    public String getKey() {
        return "position";
    }

    @Override
    public String getTitle() {
        return "岗位";
    }

    @Override
    public int getOrder() {
        return 35;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(TABLE).stream()
                .filter(row -> !"9".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("CODE"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (Map<String, Object> position : reader.byIds(TABLE, selectedIds)) {
            result.addRow(TABLE, position);
            String name = String.valueOf(position.get("NAME"));
            addRef(result, "ORG", position.get("ORGID"), "岗位「" + name + "」所属机构");
            addRef(result, "HR_SERIES", position.get("SERIESID"), "岗位「" + name + "」所属序列");
            addRef(result, "HR_LEVEL", position.get("LEVELID"), "岗位「" + name + "」职级");
            addRef(result, "HR_GRADE", position.get("GRADEID"), "岗位「" + name + "」职等");
            addRef(result, "DUTY", position.get("DUTYID"), "岗位「" + name + "」职务");
            Object positionId = position.get("ID");
            for (Map<String, Object> roleRel : reader.whereEq("hr_position_role", "POSITIONID", positionId)) {
                result.addRow("hr_position_role", roleRel);
                addRef(result, "ROLE_ID", roleRel.get("ROLEID"), "岗位「" + name + "」默认角色");
            }
        }
        return result;
    }

    private void addRef(SeedCollectResult result, String kind, Object refId, String label) {
        if (refId != null && !String.valueOf(refId).isBlank()
                && !"NONE".equals(String.valueOf(refId))) {
            result.getRefs().add(new SeedRef(kind, String.valueOf(refId), label));
        }
    }
}
