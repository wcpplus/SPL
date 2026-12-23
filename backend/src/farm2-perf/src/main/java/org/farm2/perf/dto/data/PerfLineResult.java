package org.farm2.perf.dto.data;

import lombok.Data;
import org.farm2.perf.constant.PerfPushErrorCode;

/**
 * F6-2 逐行处理结果（成功/失败统一形态，失败行进批次响应 errors[] 与 DETAILJSON）。
 *
 * @author farm2-perf
 */
@Data
public class PerfLineResult {

    /** 规范化后的行号（显式值或数组序，从 1 起） */
    private int lineNo;
    /** 本行是否入池成功 */
    private boolean success;
    /** 失败错误码（PerfPushErrorCode 枚举名，行级 9 码之一；成功为 null） */
    private String errorCode;
    /** 面向调用方的中文文案（枚举标准文案+可选细节，不含 token/IP/异常原文） */
    private String errorMessage;
    /** 成功入池的池行 ID（失败为 null） */
    private String valueId;

    public static PerfLineResult ok(int lineNo, String valueId) {
        PerfLineResult r = new PerfLineResult();
        r.lineNo = lineNo;
        r.success = true;
        r.valueId = valueId;
        return r;
    }

    public static PerfLineResult fail(int lineNo, PerfPushErrorCode code, String detail) {
        PerfLineResult r = new PerfLineResult();
        r.lineNo = lineNo;
        r.success = false;
        r.errorCode = code.name();
        r.errorMessage = detail == null || detail.isBlank()
                ? code.getMessage() : code.getMessage() + "：" + detail;
        return r;
    }
}
