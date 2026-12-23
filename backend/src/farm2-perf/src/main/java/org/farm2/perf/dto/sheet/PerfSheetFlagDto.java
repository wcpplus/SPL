package org.farm2.perf.dto.sheet;

import lombok.Data;

/**
 * 花名册单行标记调整（P4-F1-5）：特殊处理 EXEMPT / 个人说明 NOTE 两个小端点共用形状。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheetFlagDto {

    private String sheetid;
    /** 特殊处理：0正常、1试用期不定档、2病事假超半年、3立案未结、4其他 */
    private String exempttype;
    /** 个人说明（≤512 字；note 端点用） */
    private String note;
}
