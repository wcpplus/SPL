package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：分类下知识查询 - 请求参数
 *
 * @author cbtg自动生成
 */
@Data
public class ApiTypeKnowQueryDto {
    /**
     * 分类id（必填），返回结果包含此分类及其所有子孙分类下的知识
     */
    private String typeId;

    /**
     * 当前页，从 1 开始；不传或 <=0 时按 1 处理
     */
    private int page;

    /**
     * 每页数量，<5 时按 10 处理（与 WebSearchService 行为一致）
     */
    private int pagesize;
}
