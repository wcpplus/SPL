package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：标签查询结果（含分页）
 *
 * @author cbtg
 */
@Data
public class ApiTagQueryResultDto {
    private int page;
    private int pageSize;
    private int totalSize;
    private int totalPage;
    private List<ApiTagItemDto> data = new ArrayList<>();
}
