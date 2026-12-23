package org.farm2.service.dto.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 接口：标签类别创建/修改请求。
 * <p>
 * 创建按 name 幂等：同名类别已存在时直接返回其 id（{@link #updateIfExists}=true 时同时更新非空字段）。
 *
 * @author cbtg
 */
@Data
public class ApiCategorySaveDto {
    /**
     * 类别名称（必填，最长 256）。
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(max = 256, message = "{farm2.validate.template.size}")
    private String name;

    /**
     * 标签分级：DOMAIN/ENTITY/SCENE/MANAGE，为空表示不设分级。
     */
    private String taglevel;

    /**
     * 排序码（可空）。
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
     * 应用模式（可空）；实体里以逗号拼接存储。
     */
    private List<String> appmodel;

    /**
     * 幂等更新开关：同名已存在且为 true 时，用非空字段更新该类别。
     */
    private Boolean updateIfExists;
}
