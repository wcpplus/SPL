package org.farm2.service.dto.api;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 接口：批量创建标签请求。
 * <p>
 * 按名称逐个幂等创建：同名已存在则复用，不存在则新建；若指定 categoryId 则统一绑定到该类别。
 *
 * @author cbtg
 */
@Data
public class ApiTagBatchDto {
    /**
     * 标签名称列表，至少一个；单个名称最长 20 字符（与后台批量创建一致）。
     */
    @NotEmpty(message = "{farm2.validate.template.notnull}")
    private List<String> names;

    /**
     * 统一绑定的标签类别 id（可空）。
     */
    private String categoryId;
}
