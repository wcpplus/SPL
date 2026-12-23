package org.farm2.service.portal.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 档案维度分布项（性别/学历）：展示名 + 在职人数。
 * 未填桶 code="" label="未填"。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PortalDistItemDto {

    /** 选项 code（未填桶为空串） */
    private String code;
    private String label;
    private int count;
}
