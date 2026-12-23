package org.farm2.flow.dto;

import lombok.Data;

import java.util.Map;

/**
 * 发起流程入参。
 *
 * @author SPL
 */
@Data
public class FlowStartDto {
    /** 流程标识 flow_define.FLOWKEY */
    private String flowkey;
    /** 启动表单数据（key=FIELDKEY） */
    private Map<String, Object> formData;
}
