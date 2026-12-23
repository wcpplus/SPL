package org.farm2.perf.dto.data;

import lombok.Data;

import java.util.List;

/**
 * 池行批量作废入参（F6-1，点码 114）。
 *
 * <p>作废原因必填，落 perf_audit.REASON 留痕；物理删除只由保留期清理执行。
 *
 * @author farm2-perf
 */
@Data
public class PerfValueCancelDto {

    /** 待作废池行 ID 列表（STATE 必须为 1，任一无效整体拒绝） */
    private List<String> ids;

    /** 作废原因（必填，trim 后非空） */
    private String reason;
}
