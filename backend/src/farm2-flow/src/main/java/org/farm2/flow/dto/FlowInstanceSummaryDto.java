package org.farm2.flow.dto;

import lombok.Data;

/**
 * 发起/办理后返回的实例摘要。
 *
 * @author SPL
 */
@Data
public class FlowInstanceSummaryDto {
    private String id;
    private String title;
    /** 1运行、2完成、5异常 */
    private String state;
    /** 会签 CUSTOM 完成表达式本次求值异常信息（非阻断提示；无异常/非会签为 null） */
    private String csExprError;
}
