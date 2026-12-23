package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 圈人条件解析预览入参：传结构化圈人条件 JSON（机构/岗位/汇报线/手动四维）。
 *
 * @author farm2-perf
 */
@Data
public class TreviewScopeResolveDto {
    /** 圈人条件 JSON 字符串，结构见 TreviewScopeUtils */
    private String scopeJson;
}
