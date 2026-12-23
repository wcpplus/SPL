package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：知识检索结果（带分页）
 *
 * @author cbtg自动生成
 */
@Data
public class ApiKnowSearchResultDto {
    private int page;
    private int pageSize;
    private int totalSize;
    private int totalPage;
    private List<ApiKnowItemDto> data = new ArrayList<>();
}
