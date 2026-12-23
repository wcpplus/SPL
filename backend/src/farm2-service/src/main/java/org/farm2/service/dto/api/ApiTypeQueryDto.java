package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：知识分类查询请求
 * <p>
 * 供外部 AI 系统在创建知识前查询合法的分类 id 列表；
 * 默认返回扁平分页（便于按名称筛选后取 id），传 {@link #returnTree}=true 时返回完整树形结构（不分页）。
 *
 * @author cbtg
 */
@Data
public class ApiTypeQueryDto {
    /**
     * 分类名称模糊匹配（可空）
     */
    private String word;

    /**
     * 父分类 id 过滤（可空）；根节点值为 "NONE"，不传表示不按父级过滤
     */
    private String parentId;

    /**
     * 是否仅返回启用状态（state=1）的分类，默认 true
     */
    private Boolean onlyEnabled;

    /**
     * 是否返回树形结构：false=扁平分页（默认），true=返回完整树（不分页）
     */
    private Boolean returnTree;

    /**
     * 扁平模式当前页，<=0 时按 1 处理；树形模式忽略
     */
    private Integer page;

    /**
     * 扁平模式每页数量，<5 按 20 处理，>200 按 200 处理；树形模式忽略
     */
    private Integer pagesize;
}
