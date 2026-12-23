package org.farm2.service.dto.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 接口：批量创建分类树请求。
 * <p>
 * 以 {@link #baseParentId} 为根，递归创建 {@link #nodes}；同 parentId 下按 name 幂等判重，
 * 已存在节点复用、不重复创建。
 *
 * @author cbtg
 */
@Data
public class ApiTypeTreeCreateDto {
    /**
     * 树根挂载的父分类 id；为空时默认根节点 "NONE"。
     */
    @Size(max = 64, message = "{farm2.validate.template.size}")
    private String baseParentId;

    /**
     * 待创建的顶层节点列表（每个节点可携带 children），至少一个。
     */
    @NotEmpty(message = "{farm2.validate.template.notnull}")
    @Valid
    private List<ApiTypeTreeNodeDto> nodes;
}
