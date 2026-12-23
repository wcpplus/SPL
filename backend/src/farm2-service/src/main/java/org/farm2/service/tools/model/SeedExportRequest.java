package org.farm2.service.tools.model;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 导出请求：selections = 导出项 key -> 选中行 ID 列表。
 */
@Data
public class SeedExportRequest {
    private Map<String, List<String>> selections;
    /** 是否级联带出引用到的角色（默认 true） */
    private boolean includeCascadeRoles = true;
}
