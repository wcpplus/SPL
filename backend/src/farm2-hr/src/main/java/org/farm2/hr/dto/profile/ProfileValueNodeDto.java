package org.farm2.hr.dto.profile;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 档案值节点
 *
 * @author SPL
 */
@Data
public class ProfileValueNodeDto {
    private Integer seq;
    private String value;
    private BigDecimal numval;
}
