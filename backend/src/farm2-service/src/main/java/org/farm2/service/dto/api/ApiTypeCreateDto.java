package org.farm2.service.dto.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 接口：知识分类创建/修改请求。
 * <p>
 * 创建：name 必填，parentId 为空时默认挂到根节点 "NONE"。
 * 修改：PUT 时路径 id 指定目标分类，本对象中非空字段会被更新。
 *
 * @author cbtg
 */
@Data
public class ApiTypeCreateDto {
    /**
     * 分类名称（必填，最长 512）。
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(max = 512, message = "{farm2.validate.template.size}")
    private String name;

    /**
     * 父分类 id；为空时默认根节点 "NONE"。
     */
    @Size(max = 64, message = "{farm2.validate.template.size}")
    private String parentId;

    /**
     * 排序码（可空，空时自动追加到同级末尾）。
     */
    private Integer sortcode;

    /**
     * 状态：1=启用，0=禁用；空时默认启用。
     */
    private String state;

    /**
     * 备注（可空，最长 512）。
     */
    @Size(max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /**
     * 幂等创建开关：true 且同 parentId+name 已存在时，用非空字段更新该节点并返回其 id；
     * false（默认）命中已存在节点时直接返回其 id、不修改。
     */
    private Boolean updateIfExists;
}
