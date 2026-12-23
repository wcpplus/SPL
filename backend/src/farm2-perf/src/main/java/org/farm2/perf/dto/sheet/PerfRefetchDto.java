package org.farm2.perf.dto.sheet;

import lombok.Data;

/**
 * F6-5 考核表重新采集入参（点码 116 perfSheet.refetch）。
 *
 * <p>作用域=单考核表；groupId 可空：空=该表全部 7 型数据提取单元，
 * 非空=仅指定评价组内的提取单元（界面"单组重采"二次确认入口）。
 *
 * @author farm2-perf
 */
@Data
public class PerfRefetchDto {

    /** 考核表 ID（必填） */
    private String sheetId;

    /** 评价组 ID（可空；空=整表全部提取单元） */
    private String groupId;

    /**
     * 评价人单元 ID（F7-S4 可空；非空=仅重采该 7 型单元，支撑看板行内「立即取数」单单元触发）。
     */
    private String unitId;
}
