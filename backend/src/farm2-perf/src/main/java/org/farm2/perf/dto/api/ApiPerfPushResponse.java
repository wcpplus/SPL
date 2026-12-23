package org.farm2.perf.dto.api;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * F6-2 推送接收结果（data 载荷）。全成 errors 为空；部分成功（含全败）带 errors[]。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfPushResponse {

    private String batchId;
    private int total;
    private int success;
    private int fail;
    /** 同号同体重放为 true，本次未重复写数据 */
    private boolean replayed;
    /** 失败行明细（行级 9 码） */
    private List<ApiPerfErrorLine> errors = new ArrayList<>();
}
