package org.farm2.perf.dto.api;

import lombok.Data;

/**
 * F6-2 逐行失败元素（部分成功 code=2 响应 errors[] 的成员，只允许行级 9 码）。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfErrorLine {

    /** 规范化行号（显式值或数组序） */
    private int lineNo;
    /** 行级错误码（PerfPushErrorCode 枚举名） */
    private String errorCode;
    /** 中文文案（枚举标准文案+细节，不含 token/IP/异常原文） */
    private String errorMessage;

    public static ApiPerfErrorLine of(int lineNo, String errorCode, String errorMessage) {
        ApiPerfErrorLine line = new ApiPerfErrorLine();
        line.lineNo = lineNo;
        line.errorCode = errorCode;
        line.errorMessage = errorMessage;
        return line;
    }
}
