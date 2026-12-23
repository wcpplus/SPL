package org.farm2.service.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：知识分类列表项
 * <p>
 * 仅返回分类本身的元数据，不含人员信息（cuserkey / euserkey 等）。
 * 树形模式下 {@link #children} 递归返回子分类；扁平模式下 children 恒为空。
 *
 * @author cbtg
 */
@Data
public class ApiTypeItemDto {
    /**
     * 分类 id（外部系统调 /api/v1/know/upload 时 typeIds 传的就是这个）
     */
    private String id;

    /**
     * 分类名称
     */
    private String name;

    /**
     * 父分类 id；根节点为 "NONE"
     */
    private String parentId;

    /**
     * 树路径编码，每级 32 字符拼接而成；层级 level 由其长度 / 32 得出
     */
    private String treecode;

    /**
     * 层级（根=1，每下一级 +1；由 treecode.length()/32 计算得出）
     */
    private Integer level;

    /**
     * 排序码（升序）
     */
    private Integer sortcode;

    /**
     * 该分类自身下的知识数量（不含子分类；如需含子孙请调用方另行累加）
     */
    private Integer knownum;

    /**
     * 分类状态：1=启用，0=禁用
     */
    private String state;

    /**
     * 备注
     */
    private String note;

    /**
     * 子分类（仅 returnTree=true 时递归返回；扁平模式下为空数组）
     */
    private List<ApiTypeItemDto> children = new ArrayList<>();
}
