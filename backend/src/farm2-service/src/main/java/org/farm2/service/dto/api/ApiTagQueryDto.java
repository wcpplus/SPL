package org.farm2.service.dto.api;

import lombok.Data;

import java.util.List;

/**
 * 接口：标签查询请求
 * <p>
 * 供外部 AI 系统在创建知识前查询合法的标签 tagkey；支持按标签等级、标签类别、名称模糊、
 * 精确 tagkey 列表等条件灵活组合。
 *
 * @author cbtg
 */
@Data
public class ApiTagQueryDto {
    /**
     * 标签名称模糊匹配（不直接匹配 tagkey；tagkey 精确校验请用 tagKeys 字段，可空）
     */
    private String word;

    /**
     * 标签等级过滤：DOMAIN(领域) / ENTITY(实体) / SCENE(场景) / MANAGE(管理)；
     * 空表示不限。
     * <p>
     * 该字段对应标签类别（SkcTagCategory.taglevel），一个标签的等级来自其所属类别；
     * 若某标签所属类别的 taglevel 命中，该标签被保留。
     */
    private String taglevel;

    /**
     * 标签类别 id 列表（多个之间 OR），可空
     */
    private List<String> categoryIds;

    /**
     * 标签类别名称列表（多个之间 OR，模糊匹配），可空；便于外部 AI 只知类别名不知 id 时使用
     */
    private List<String> categoryNames;

    /**
     * 精确匹配的 tagkey 列表（可空）；常用于外部 AI 批量校验已选中的 tagkey 是否合法
     */
    private List<String> tagKeys;

    /**
     * 是否仅返回启用状态（state=1）的标签，默认 true
     */
    private Boolean onlyEnabled;

    /**
     * 当前页，<=0 按 1 处理
     */
    private Integer page;

    /**
     * 每页数量，<5 按 20 处理，>200 按 200 处理
     */
    private Integer pagesize;
}
