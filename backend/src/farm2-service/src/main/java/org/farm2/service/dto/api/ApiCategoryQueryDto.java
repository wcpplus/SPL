package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：标签类别列表查询请求。
 * <p>
 * 供外部智能体在绑标签前查询可用的类别 id；支持按名称模糊、按标签分级过滤，分页返回。
 *
 * @author cbtg
 */
@Data
public class ApiCategoryQueryDto {
    /**
     * 类别名称模糊匹配（可空）。
     */
    private String word;

    /**
     * 标签分级：DOMAIN/ENTITY/SCENE/MANAGE（可空）。
     */
    private String taglevel;

    /**
     * 是否仅返回启用（state=1）类别，默认 true。
     */
    private Boolean onlyEnabled;

    /**
     * 当前页，<=0 按 1 处理。
     */
    private Integer page;

    /**
     * 每页数量，<5 按 20 处理，>200 按 200 处理。
     */
    private Integer pagesize;
}
