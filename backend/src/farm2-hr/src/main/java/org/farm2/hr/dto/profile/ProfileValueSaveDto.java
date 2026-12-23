package org.farm2.hr.dto.profile;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.farm2.luser.dto.LocalContactDto;

import java.util.List;
import java.util.Map;

/**
 * 员工档案保存请求（raw 值对象，值形态按字段类型）
 *
 * @author SPL
 */
@Data
public class ProfileValueSaveDto {
    @NotBlank
    private String userkey;
    /** fieldkey → 值（字符串/字符串数组/数字） */
    private Map<String, Object> values;
    /**
     * 联系方式全量对账载荷（v0.17.0，档案窗内嵌区块）：
     * null=本次保存不触碰联系方式（流程档案动作/Excel 导入行为不变）；
     * 非 null（含空列表）=与档案字段同事务全量对账（新增/更新/软删/首选维护）。
     */
    private List<LocalContactDto> contacts;
}
