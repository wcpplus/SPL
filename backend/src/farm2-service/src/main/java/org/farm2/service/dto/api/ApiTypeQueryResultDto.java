package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：知识分类查询结果（含分页）
 * <p>
 * 扁平模式下分页字段有效；树形模式下 totalSize=data.size()、totalPage=1、page=1、pageSize=totalSize。
 *
 * @author cbtg
 */
@Data
public class ApiTypeQueryResultDto {
    private int page;
    private int pageSize;
    private int totalSize;
    private int totalPage;
    /**
     * 返回模式：flat=扁平，tree=树形
     */
    private String returnMode;
    private List<ApiTypeItemDto> data = new ArrayList<>();
}
