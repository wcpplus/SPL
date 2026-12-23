package org.farm2.service.dto.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 接口：标签创建/修改请求。
 * <p>
 * 创建按 name 幂等：同名标签已存在时直接返回其 tagkey/id（{@link #updateIfExists}=true 时同时更新非空字段）。
 * tagkey 通常由系统按名称拼音自动生成，不需要调用方传；改名时不会自动改 tagkey（保持知识引用稳定）。
 *
 * @author cbtg
 */
@Data
public class ApiTagCreateDto {
    /**
     * 标签名称（必填，最长 256）。
     */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(max = 256, message = "{farm2.validate.template.size}")
    private String name;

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
     * 创建时绑定的标签类别 id 列表（可空）。一个标签可同时归属多个类别；已绑定的会幂等跳过。
     * 修改（PUT）时忽略本字段——调整类别绑定请用 POST /api/v1/tag/{id}/categories 全量覆盖接口。
     */
    private List<String> categoryIds;

    /**
     * 幂等更新开关：同名已存在且为 true 时，用非空字段更新该标签。
     */
    private Boolean updateIfExists;
}
