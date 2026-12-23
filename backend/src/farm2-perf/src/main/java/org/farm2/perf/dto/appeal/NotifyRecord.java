package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 代登记线下告知情况记录（perf_appeal.NOTIFYJSON 数组元素）。
 *
 * <p>R3b 拍板（2026-11-24）：线下告知在代登记时一次填完，不设事后补录口；
 * 一条=一次线下告知（方式/时间/经办人），不要求员工电子确认。
 * 代登记单未填时总台列表给「未记录线下告知」提示。
 *
 * @author farm2-perf
 */
@Data
public class NotifyRecord {

    /** 告知方式（电话/线下/邮件/其他等短文本，必填，≤32 字） */
    private String way;

    /** 告知时间 yyyyMMddHHmmss（必填 14 位） */
    private String notifyTime;

    /** 经办人姓名（必填，≤64 字） */
    private String operator;
}
