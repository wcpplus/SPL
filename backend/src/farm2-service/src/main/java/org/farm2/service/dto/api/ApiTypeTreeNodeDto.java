package org.farm2.service.dto.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口：批量建树的单个分类节点（递归）。
 * <p>
 * name 必填，children 为子节点；整棵树最终挂载到请求 DTO 的 baseParentId 下。
 *
 * @author cbtg
 */
@Data
public class ApiTypeTreeNodeDto {
    /**
     * 分类名称（必填）。同级下按名称幂等判重。
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(max = 512, message = "{farm2.validate.template.size}")
    private String name;

    /**
     * 备注（可空）。
     */
    @Size(max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /**
     * 状态：1=启用，0=禁用；空时默认启用。
     */
    private String state;

    /**
     * 排序码（可空）。
     */
    private Integer sortcode;

    /**
     * 子节点列表；为空表示叶子节点。
     */
    @Valid
    private List<ApiTypeTreeNodeDto> children = new ArrayList<>();
}
